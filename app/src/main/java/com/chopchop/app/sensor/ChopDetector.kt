package com.chopchop.app.sensor

import kotlin.math.abs
import kotlin.math.sign

/**
 * Pure JVM Motorola-style Karate Chop-Chop detector.
 *
 * Unlike generic 3D shake detectors, this enforces the actual rigid-body physics of a
 * narrow-edge karate chop (screen facing sideways, chopping downward twice at the wrist/elbow):
 *
 * 1. Axis purity (X-axis chop):
 *    - Primary linear acceleration MUST be on the phone's X axis (narrow-edge chop direction).
 *    - Rejects screen-facing Z shakes (`|lx| >= 1.45 * |lz|`).
 *    - Rejects vertical Y shakes (`|lx| >= 0.85 * |ly|`, allowing natural centrifugal Y on fast chops).
 *
 * 2. Gyroscope swing verification (Z-axis rotation):
 *    - A karate chop pivots in the X-Y plane, producing strong angular velocity around Z (`|gz|`).
 *    - Rejects flat linear side-to-side shakes (low `|gz|`), camera wrist twists (`|gy| > |gz|`),
 *      and screen-pitching shakes (`|gx| > |gz|`).
 *    - Evaluates rolling peak gyro over a 180 ms window because angular velocity peaks between
 *      acceleration and braking (out of phase with `lx`).
 *
 * 3. Two FULL bipolar chop strokes (accel -> brake, twice in the same direction):
 *    - Stroke 1: strong X stroke in sign `S` followed by sharp opposite braking in `-S`.
 *    - Stroke 2: second strong X stroke in the SAME sign `S` followed by sharp braking in `-S`.
 *    - Guarantees a single flick/shake (just `S` -> `-S`) NEVER triggers.
 */
class ChopDetector(
    @Volatile var thresholdXMs2: Float = 15.0f,
    @Volatile var minGyroZRadS: Float = 3.0f,
    @Volatile var requireGyro: Boolean = true,
    private val brakeRatio: Float = 0.50f,
    private val secondStrokeRatio: Float = 0.85f,
    private val minXOverZRatio: Float = 1.45f,
    private val minXOverYRatio: Float = 0.85f,
    private val minBrakeMs: Long = 25L,
    private val maxBrakeMs: Long = 280L,
    private val minBetweenBrakeAndChop2Ms: Long = 45L,
    private val maxDoubleChopWindowMs: Long = 850L,
    private val gyroWindowMs: Long = 180L,
    private val maxGyroLeadMs: Long = 30L,
    private val cooldownMs: Long = 1100L,
    private val rawWarmupMs: Long = 80L
) {
    enum class Phase {
        IDLE,
        CHOP1_WAIT_BRAKE,
        WAIT_CHOP2,
        CHOP2_WAIT_BRAKE,
        COOLDOWN
    }

    enum class RejectReason {
        NONE,
        WRONG_AXIS_Z,
        WRONG_AXIS_Y,
        LOW_GYRO_Z,
        WRONG_GYRO_TWIST,
        WRONG_GYRO_PITCH
    }

    data class Telemetry(
        val currentAbsXMs2: Float,
        val recentPeakXMs2: Float,
        val recentPeakYMs2: Float,
        val recentPeakZMs2: Float,
        val recentPeakGyroZRadS: Float,
        val thresholdXMs2: Float,
        val phase: Phase,
        val lastRejectReason: RejectReason,
        val triggeredNow: Boolean
    )

    private val gravity = FloatArray(3)
    private var rawInitialized = false
    private var rawWarmupUntilMs = 0L
    private var lastRawTimeMs = 0L

    // Fixed time-bucketed sliding window of gyro peaks (Hz-independent, zero allocations)
    private val gyroBucketMs = 10L
    private val gyroBucketCount =
        ((gyroWindowMs + maxGyroLeadMs + gyroBucketMs - 1L) / gyroBucketMs).toInt() + 2
    private val gyroBucketIds = LongArray(gyroBucketCount) { Long.MIN_VALUE }
    private val gyroBucketMaxX = FloatArray(gyroBucketCount)
    private val gyroBucketMaxY = FloatArray(gyroBucketCount)
    private val gyroBucketMaxZ = FloatArray(gyroBucketCount)

    private var recentGyroMaxX = 0f
    private var recentGyroMaxY = 0f
    private var recentGyroMaxZ = 0f

    private var phase = Phase.IDLE
    private var chop1Sign = 0f
    private var chop1StartMs = 0L
    private var chop1BrakeMs = 0L
    private var chop2StartMs = 0L

    private var cooldownUntilMs = 0L
    private var suppressedUntilMs = 0L

    private var lastCurrentAbsX = 0f
    private var lastReportedPhase = Phase.IDLE
    private var lastTriggeredNow = false
    private var recentPeakX = 0f
    private var recentPeakY = 0f
    private var recentPeakZ = 0f
    private var recentPeakGz = 0f
    private var recentPeakWindowStartMs = Long.MIN_VALUE
    private var lastRejectReason = RejectReason.NONE
    private var lastRejectTimeMs = Long.MIN_VALUE
    private val displayHoldMs = 2000L

    /**
     * Built lazily on read so the 100 Hz sensor hot path performs zero heap allocations
     * when no UI telemetry listener is attached.
     */
    val lastTelemetry: Telemetry
        get() = Telemetry(
            currentAbsXMs2 = lastCurrentAbsX,
            recentPeakXMs2 = recentPeakX,
            recentPeakYMs2 = recentPeakY,
            recentPeakZMs2 = recentPeakZ,
            recentPeakGyroZRadS = recentPeakGz,
            thresholdXMs2 = thresholdXMs2,
            phase = lastReportedPhase,
            lastRejectReason = lastRejectReason,
            triggeredNow = lastTriggeredNow
        )

    fun reset() {
        rawInitialized = false
        rawWarmupUntilMs = 0L
        lastRawTimeMs = 0L
        gyroBucketIds.fill(Long.MIN_VALUE)
        recentGyroMaxX = 0f
        recentGyroMaxY = 0f
        recentGyroMaxZ = 0f
        phase = Phase.IDLE
        chop1Sign = 0f
        chop1StartMs = 0L
        chop1BrakeMs = 0L
        chop2StartMs = 0L
        cooldownUntilMs = 0L
        suppressedUntilMs = 0L
        recentPeakX = 0f
        recentPeakY = 0f
        recentPeakZ = 0f
        recentPeakGz = 0f
        recentPeakWindowStartMs = Long.MIN_VALUE
        lastRejectReason = RejectReason.NONE
        lastRejectTimeMs = Long.MIN_VALUE
        recordTelemetryState(0f, false)
    }

    /**
     * Suppresses recognition until [nowMs] + [durationMs] (e.g. during haptic feedback).
     */
    fun suppressFor(nowMs: Long, durationMs: Long) {
        val target = nowMs + durationMs
        if (target > suppressedUntilMs) {
            suppressedUntilMs = target
        }
        clearGestureState()
    }

    /**
     * Feed a gyroscope sample in rad/s and monotonic timestamp in ms.
     */
    fun onGyroSample(gx: Float, gy: Float, gz: Float, timestampMs: Long) {
        val bucketId = gyroBucketId(timestampMs)
        val rem = (bucketId % gyroBucketCount).toInt()
        val idx = if (rem < 0) rem + gyroBucketCount else rem
        val agx = abs(gx)
        val agy = abs(gy)
        val agz = abs(gz)
        val existing = gyroBucketIds[idx]
        if (bucketId > existing) {
            gyroBucketIds[idx] = bucketId
            gyroBucketMaxX[idx] = agx
            gyroBucketMaxY[idx] = agy
            gyroBucketMaxZ[idx] = agz
        } else if (bucketId == existing) {
            if (agx > gyroBucketMaxX[idx]) gyroBucketMaxX[idx] = agx
            if (agy > gyroBucketMaxY[idx]) gyroBucketMaxY[idx] = agy
            if (agz > gyroBucketMaxZ[idx]) gyroBucketMaxZ[idx] = agz
        }
    }

    /**
     * Feed a raw accelerometer sample (m/s^2, including gravity) and monotonic timestamp in ms.
     */
    fun onAccelerometerSample(x: Float, y: Float, z: Float, timestampMs: Long): Boolean {
        if (!rawInitialized) {
            gravity[0] = x
            gravity[1] = y
            gravity[2] = z
            lastRawTimeMs = timestampMs
            rawWarmupUntilMs = timestampMs + rawWarmupMs
            rawInitialized = true
            return false
        }

        val dtSec = ((timestampMs - lastRawTimeMs).coerceIn(5L, 200L)) / 1000f
        lastRawTimeMs = timestampMs

        val tau = 0.45f
        val alpha = tau / (tau + dtSec)
        gravity[0] = alpha * gravity[0] + (1f - alpha) * x
        gravity[1] = alpha * gravity[1] + (1f - alpha) * y
        gravity[2] = alpha * gravity[2] + (1f - alpha) * z

        if (timestampMs < rawWarmupUntilMs) {
            return false
        }

        return onLinearSample(
            lx = x - gravity[0],
            ly = y - gravity[1],
            lz = z - gravity[2],
            timestampMs = timestampMs
        )
    }

    /**
     * Feed a gravity-free linear acceleration sample (m/s^2) and monotonic timestamp in ms.
     * Returns true once when a strict Motorola-style double karate chop is detected.
     */
    fun onLinearSample(lx: Float, ly: Float, lz: Float, timestampMs: Long): Boolean {
        val ax = abs(lx)
        val ay = abs(ly)
        val az = abs(lz)

        updateRecentGyroPeaks(timestampMs)
        val maxGx = recentGyroMaxX
        val maxGy = recentGyroMaxY
        val maxGz = recentGyroMaxZ

        // Reset UI display peaks on a fixed cadence so minor axis noise cannot keep stale peaks alive
        if (recentPeakWindowStartMs == Long.MIN_VALUE || timestampMs - recentPeakWindowStartMs > displayHoldMs) {
            recentPeakX = ax
            recentPeakY = ay
            recentPeakZ = az
            recentPeakGz = maxGz
            recentPeakWindowStartMs = timestampMs
        } else {
            if (ax > recentPeakX) recentPeakX = ax
            if (ay > recentPeakY) recentPeakY = ay
            if (az > recentPeakZ) recentPeakZ = az
            if (maxGz > recentPeakGz) recentPeakGz = maxGz
        }
        if (lastRejectTimeMs != Long.MIN_VALUE && timestampMs - lastRejectTimeMs > displayHoldMs) {
            lastRejectReason = RejectReason.NONE
        }

        if (timestampMs < suppressedUntilMs || timestampMs < cooldownUntilMs) {
            clearGestureState()
            recordTelemetryState(ax, false, overridePhase = Phase.COOLDOWN)
            return false
        }

        val threshold = thresholdXMs2
        val brakeThreshold = threshold * brakeRatio
        var triggered = false

        when (phase) {
            Phase.IDLE -> {
                tryStartChop1(lx, ax, ay, az, maxGx, maxGy, maxGz, threshold, timestampMs)
            }

            Phase.CHOP1_WAIT_BRAKE -> {
                val elapsed = timestampMs - chop1StartMs
                if (elapsed > maxBrakeMs) {
                    clearGestureState()
                    tryStartChop1(lx, ax, ay, az, maxGx, maxGy, maxGz, threshold, timestampMs)
                } else if (elapsed >= minBrakeMs &&
                    lx * chop1Sign < 0f &&
                    ax >= brakeThreshold &&
                    ax >= az * 1.2f
                ) {
                    chop1BrakeMs = timestampMs
                    phase = Phase.WAIT_CHOP2
                }
            }

            Phase.WAIT_CHOP2 -> {
                val sinceChop1 = timestampMs - chop1StartMs
                val sinceBrake = timestampMs - chop1BrakeMs
                if (sinceChop1 > maxDoubleChopWindowMs) {
                    clearGestureState()
                    tryStartChop1(lx, ax, ay, az, maxGx, maxGy, maxGz, threshold, timestampMs)
                } else if (sinceBrake >= minBetweenBrakeAndChop2Ms &&
                    lx * chop1Sign > 0f &&
                    ax >= threshold * secondStrokeRatio
                ) {
                    val reject = validateChopStroke(ax, ay, az, maxGx, maxGy, maxGz)
                    if (reject == RejectReason.NONE) {
                        chop2StartMs = timestampMs
                        phase = Phase.CHOP2_WAIT_BRAKE
                    } else {
                        recordReject(reject, timestampMs)
                    }
                }
            }

            Phase.CHOP2_WAIT_BRAKE -> {
                val sinceChop2 = timestampMs - chop2StartMs
                val sinceChop1 = timestampMs - chop1StartMs
                if (sinceChop2 > maxBrakeMs || sinceChop1 > maxDoubleChopWindowMs + maxBrakeMs) {
                    clearGestureState()
                    tryStartChop1(lx, ax, ay, az, maxGx, maxGy, maxGz, threshold, timestampMs)
                } else if (sinceChop2 >= minBrakeMs &&
                    lx * chop1Sign < 0f &&
                    ax >= brakeThreshold &&
                    ax >= az * 1.2f
                ) {
                    clearGestureState()
                    cooldownUntilMs = timestampMs + cooldownMs
                    lastRejectReason = RejectReason.NONE
                    triggered = true
                }
            }

            Phase.COOLDOWN -> {
                phase = Phase.IDLE
            }
        }

        recordTelemetryState(ax, triggered, overridePhase = if (triggered) Phase.COOLDOWN else phase)
        return triggered
    }

    private fun tryStartChop1(
        lx: Float,
        ax: Float,
        ay: Float,
        az: Float,
        maxGx: Float,
        maxGy: Float,
        maxGz: Float,
        threshold: Float,
        timestampMs: Long
    ) {
        if (ax >= threshold) {
            val reject = validateChopStroke(ax, ay, az, maxGx, maxGy, maxGz)
            if (reject == RejectReason.NONE) {
                chop1Sign = sign(lx)
                chop1StartMs = timestampMs
                lastRejectReason = RejectReason.NONE
                phase = Phase.CHOP1_WAIT_BRAKE
            } else {
                recordReject(reject, timestampMs)
            }
        } else if (az >= threshold && az > ax * 1.3f) {
            recordReject(RejectReason.WRONG_AXIS_Z, timestampMs)
        } else if (ay >= threshold && ay > ax * 1.3f) {
            recordReject(RejectReason.WRONG_AXIS_Y, timestampMs)
        }
    }

    private fun validateChopStroke(
        ax: Float,
        ay: Float,
        az: Float,
        maxGx: Float,
        maxGy: Float,
        maxGz: Float
    ): RejectReason {
        if (ax < az * minXOverZRatio) return RejectReason.WRONG_AXIS_Z
        if (ax < ay * minXOverYRatio) return RejectReason.WRONG_AXIS_Y

        if (requireGyro) {
            if (maxGz < minGyroZRadS) return RejectReason.LOW_GYRO_Z
            if (maxGy > maxGz * 1.05f) return RejectReason.WRONG_GYRO_TWIST
            if (maxGx > maxGz * 1.05f) return RejectReason.WRONG_GYRO_PITCH
        }
        return RejectReason.NONE
    }

    private fun updateRecentGyroPeaks(nowMs: Long) {
        val maxBucketId = gyroBucketId(nowMs + maxGyroLeadMs)
        val minBucketId = gyroBucketId(nowMs - gyroWindowMs)
        var mx = 0f
        var my = 0f
        var mz = 0f
        for (i in 0 until gyroBucketCount) {
            val id = gyroBucketIds[i]
            if (id in minBucketId..maxBucketId) {
                if (gyroBucketMaxX[i] > mx) mx = gyroBucketMaxX[i]
                if (gyroBucketMaxY[i] > my) my = gyroBucketMaxY[i]
                if (gyroBucketMaxZ[i] > mz) mz = gyroBucketMaxZ[i]
            }
        }
        recentGyroMaxX = mx
        recentGyroMaxY = my
        recentGyroMaxZ = mz
    }

    private fun gyroBucketId(timestampMs: Long): Long =
        if (timestampMs >= 0L) {
            timestampMs / gyroBucketMs
        } else {
            (timestampMs - gyroBucketMs + 1L) / gyroBucketMs
        }

    private fun recordReject(reason: RejectReason, timestampMs: Long) {
        lastRejectReason = reason
        lastRejectTimeMs = timestampMs
    }

    private fun clearGestureState() {
        phase = Phase.IDLE
        chop1Sign = 0f
        chop1StartMs = 0L
        chop1BrakeMs = 0L
        chop2StartMs = 0L
    }

    private fun recordTelemetryState(
        currentAbsX: Float,
        triggered: Boolean,
        overridePhase: Phase = phase
    ) {
        lastCurrentAbsX = currentAbsX
        lastReportedPhase = overridePhase
        lastTriggeredNow = triggered
    }
}
