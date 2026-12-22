package com.hachazo.app.sensor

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

    // Fixed ring buffer of recent gyro samples (no per-sample allocations)
    private val gyroCap = 32
    private val gyroTimes = LongArray(gyroCap)
    private val gyroAbsX = FloatArray(gyroCap)
    private val gyroAbsY = FloatArray(gyroCap)
    private val gyroAbsZ = FloatArray(gyroCap)
    private var gyroHead = 0
    private var gyroCount = 0

    private var phase = Phase.IDLE
    private var chop1Sign = 0f
    private var chop1StartMs = 0L
    private var chop1BrakeMs = 0L
    private var chop2StartMs = 0L

    private var cooldownUntilMs = 0L
    private var suppressedUntilMs = 0L

    private var recentPeakX = 0f
    private var recentPeakY = 0f
    private var recentPeakZ = 0f
    private var recentPeakGz = 0f
    private var recentPeakTimeMs = 0L
    private var lastRejectReason = RejectReason.NONE
    private var lastRejectTimeMs = 0L

    @Volatile
    var lastTelemetry: Telemetry = Telemetry(
        currentAbsXMs2 = 0f,
        recentPeakXMs2 = 0f,
        recentPeakYMs2 = 0f,
        recentPeakZMs2 = 0f,
        recentPeakGyroZRadS = 0f,
        thresholdXMs2 = thresholdXMs2,
        phase = Phase.IDLE,
        lastRejectReason = RejectReason.NONE,
        triggeredNow = false
    )
        private set

    fun reset() {
        rawInitialized = false
        rawWarmupUntilMs = 0L
        lastRawTimeMs = 0L
        gyroHead = 0
        gyroCount = 0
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
        recentPeakTimeMs = 0L
        lastRejectReason = RejectReason.NONE
        lastRejectTimeMs = 0L
        publishTelemetry(0f, false)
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
        val idx = (gyroHead + gyroCount) % gyroCap
        if (gyroCount == gyroCap) {
            gyroHead = (gyroHead + 1) % gyroCap
        } else {
            gyroCount++
        }
        gyroTimes[idx] = timestampMs
        gyroAbsX[idx] = abs(gx)
        gyroAbsY[idx] = abs(gy)
        gyroAbsZ[idx] = abs(gz)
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

        val gyroPeaks = computeRecentGyroPeaks(timestampMs)
        val maxGx = gyroPeaks[0]
        val maxGy = gyroPeaks[1]
        val maxGz = gyroPeaks[2]

        // Decay UI display peaks every 1.5s
        if (timestampMs - recentPeakTimeMs > 1500L) {
            recentPeakX = ax
            recentPeakY = ay
            recentPeakZ = az
            recentPeakGz = maxGz
            recentPeakTimeMs = timestampMs
        } else {
            if (ax > recentPeakX) { recentPeakX = ax; recentPeakTimeMs = timestampMs }
            if (ay > recentPeakY) { recentPeakY = ay; recentPeakTimeMs = timestampMs }
            if (az > recentPeakZ) { recentPeakZ = az; recentPeakTimeMs = timestampMs }
            if (maxGz > recentPeakGz) { recentPeakGz = maxGz; recentPeakTimeMs = timestampMs }
        }
        if (timestampMs - lastRejectTimeMs > 1500L) {
            lastRejectReason = RejectReason.NONE
        }

        if (timestampMs < suppressedUntilMs || timestampMs < cooldownUntilMs) {
            clearGestureState()
            publishTelemetry(ax, false, overridePhase = Phase.COOLDOWN)
            return false
        }

        val threshold = thresholdXMs2
        val brakeThreshold = threshold * brakeRatio
        var triggered = false

        when (phase) {
            Phase.IDLE -> {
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

            Phase.CHOP1_WAIT_BRAKE -> {
                val elapsed = timestampMs - chop1StartMs
                if (elapsed > maxBrakeMs) {
                    clearGestureState()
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
                    // Re-evaluate this sample as a fresh Chop 1 if strong enough
                    if (ax >= threshold && validateChopStroke(ax, ay, az, maxGx, maxGy, maxGz) == RejectReason.NONE) {
                        chop1Sign = sign(lx)
                        chop1StartMs = timestampMs
                        phase = Phase.CHOP1_WAIT_BRAKE
                    }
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

        publishTelemetry(ax, triggered, overridePhase = if (triggered) Phase.COOLDOWN else phase)
        return triggered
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

    private fun computeRecentGyroPeaks(nowMs: Long): FloatArray {
        var mx = 0f
        var my = 0f
        var mz = 0f
        for (i in 0 until gyroCount) {
            val idx = (gyroHead + i) % gyroCap
            val age = nowMs - gyroTimes[idx]
            if (age in 0L..gyroWindowMs) {
                if (gyroAbsX[idx] > mx) mx = gyroAbsX[idx]
                if (gyroAbsY[idx] > my) my = gyroAbsY[idx]
                if (gyroAbsZ[idx] > mz) mz = gyroAbsZ[idx]
            }
        }
        return floatArrayOf(mx, my, mz)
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

    private fun publishTelemetry(
        currentAbsX: Float,
        triggered: Boolean,
        overridePhase: Phase = phase
    ) {
        lastTelemetry = Telemetry(
            currentAbsXMs2 = currentAbsX,
            recentPeakXMs2 = recentPeakX,
            recentPeakYMs2 = recentPeakY,
            recentPeakZMs2 = recentPeakZ,
            recentPeakGyroZRadS = recentPeakGz,
            thresholdXMs2 = thresholdXMs2,
            phase = overridePhase,
            lastRejectReason = lastRejectReason,
            triggeredNow = triggered
        )
    }
}
