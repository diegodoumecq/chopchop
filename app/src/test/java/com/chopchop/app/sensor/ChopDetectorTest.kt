package com.chopchop.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChopDetectorTest {

    private fun feedRealDoubleChop(
        detector: ChopDetector,
        startMs: Long = 1000L,
        peakX: Float = 20f,
        centrifugalY: Float = 8f,
        gyroZ: Float = 5.5f
    ): Boolean {
        var triggered = false
        // Chop 1: downward X swing + Z gyro + opposite braking snap
        detector.onGyroSample(0.3f, 0.4f, gyroZ, startMs)
        if (detector.onLinearSample(-peakX, centrifugalY, 1.5f, startMs)) triggered = true
        detector.onGyroSample(0.3f, 0.4f, -gyroZ, startMs + 50L)
        if (detector.onLinearSample(0f, 3f, 0.5f, startMs + 50L)) triggered = true
        if (detector.onLinearSample(peakX * 0.8f, 4f, 1.0f, startMs + 100L)) triggered = true

        // Brief lift pause before Chop 2
        if (detector.onLinearSample(2f, 1f, 0.5f, startMs + 160L)) triggered = true

        // Chop 2: second downward X swing (same sign) + Z gyro + opposite braking snap
        detector.onGyroSample(0.4f, 0.3f, gyroZ, startMs + 220L)
        if (detector.onLinearSample(-peakX, centrifugalY, 1.5f, startMs + 220L)) triggered = true
        detector.onGyroSample(0.2f, 0.3f, -gyroZ, startMs + 270L)
        if (detector.onLinearSample(0f, 2f, 0.5f, startMs + 270L)) triggered = true
        if (detector.onLinearSample(peakX * 0.8f, 3f, 1.0f, startMs + 320L)) triggered = true

        return triggered
    }

    @Test
    fun realKarateDoubleChopTriggersOnSecondBrakeAndEnforcesCooldown() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)

        // Chop 1 down + brake should NOT trigger yet
        detector.onGyroSample(0.3f, 0.4f, 5.5f, 1000L)
        assertFalse(detector.onLinearSample(-20f, 8f, 1.5f, 1000L))
        assertEquals(ChopDetector.Phase.CHOP1_WAIT_BRAKE, detector.lastTelemetry.phase)

        assertFalse(detector.onLinearSample(16f, 4f, 1.0f, 1090L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        // Chop 2 down should enter CHOP2_WAIT_BRAKE (not trigger until brake snap)
        detector.onGyroSample(0.3f, 0.4f, 5.5f, 1220L)
        assertFalse(detector.onLinearSample(-19f, 7f, 1.2f, 1220L))
        assertEquals(ChopDetector.Phase.CHOP2_WAIT_BRAKE, detector.lastTelemetry.phase)

        // Chop 2 brake snap -> TRIGGERS!
        assertTrue(detector.onLinearSample(16f, 3f, 1.0f, 1310L))

        // Immediate extra double chop inside 1100ms cooldown must NOT re-trigger
        assertFalse(feedRealDoubleChop(detector, startMs = 1500L))
    }

    @Test
    fun singleKarateChopNeverTriggers() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        detector.onGyroSample(0.2f, 0.3f, 6.0f, 1000L)
        assertFalse(detector.onLinearSample(-24f, 6f, 1f, 1000L))
        detector.onGyroSample(0.2f, 0.3f, -6.0f, 1060L)
        assertFalse(detector.onLinearSample(24f, 4f, 1f, 1090L))
        assertFalse(detector.onLinearSample(0f, 0f, 0f, 1200L))
        assertFalse(detector.onLinearSample(0f, 0f, 0f, 1600L))
    }

    @Test
    fun screenFacingZAxisShakeIsRejected() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Aggressive double shake perpendicular to screen (Z axis)
        detector.onGyroSample(5.5f, 0.2f, 0.5f, 1000L)
        assertFalse(detector.onLinearSample(2f, 1f, 24f, 1000L))
        assertFalse(detector.onLinearSample(-2f, 1f, -24f, 1090L))
        detector.onGyroSample(5.5f, 0.2f, 0.5f, 1220L)
        assertFalse(detector.onLinearSample(2f, 1f, 24f, 1220L))
        assertFalse(detector.onLinearSample(-2f, 1f, -24f, 1310L))
        assertEquals(ChopDetector.RejectReason.WRONG_AXIS_Z, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun verticalYAxisShakeIsRejected() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Aggressive double shake along phone length (Y axis)
        detector.onGyroSample(0.5f, 0.2f, 0.5f, 1000L)
        assertFalse(detector.onLinearSample(2f, 26f, 1f, 1000L))
        assertFalse(detector.onLinearSample(-2f, -26f, 1f, 1090L))
        assertFalse(detector.onLinearSample(2f, 26f, 1f, 1220L))
        assertFalse(detector.onLinearSample(-2f, -26f, 1f, 1310L))
        assertEquals(ChopDetector.RejectReason.WRONG_AXIS_Y, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun flatLinearXShakeWithoutGyroSwingIsRejected() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Pure linear side-to-side slide along X with almost zero wrist rotation
        detector.onGyroSample(0.2f, 0.2f, 0.5f, 1000L)
        assertFalse(detector.onLinearSample(-22f, 1f, 1f, 1000L))
        assertFalse(detector.onLinearSample(22f, 1f, 1f, 1090L))
        detector.onGyroSample(0.2f, 0.2f, 0.5f, 1220L)
        assertFalse(detector.onLinearSample(-22f, 1f, 1f, 1220L))
        assertFalse(detector.onLinearSample(22f, 1f, 1f, 1310L))
        assertEquals(ChopDetector.RejectReason.LOW_GYRO_Z, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun wristTwistCameraGestureIsRejected() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Dominant gyro Y (twisting phone like Moto camera gesture)
        detector.onGyroSample(0.5f, 9.5f, 3.5f, 1000L)
        assertFalse(detector.onLinearSample(-18f, 2f, 2f, 1000L))
        assertEquals(ChopDetector.RejectReason.WRONG_GYRO_TWIST, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun screenPitchMotionIsRejected() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Dominant gyro X (pitching screen toward/away from user)
        detector.onGyroSample(8.5f, 0.5f, 3.5f, 1000L)
        assertFalse(detector.onLinearSample(-18f, 2f, 2f, 1000L))
        assertEquals(ChopDetector.RejectReason.WRONG_GYRO_PITCH, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun fastChopWithCentrifugalYStillTriggers() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Fast chop: peakX = 24, centrifugal Y = 22 (ratio 24 >= 0.85 * 22 = 18.7) -> MUST trigger!
        assertTrue(feedRealDoubleChop(detector, startMs = 1000L, peakX = 24f, centrifugalY = 22f, gyroZ = 7.5f))
    }

    @Test
    fun suppressForBlocksSelfVibrationHaptics() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        detector.suppressFor(nowMs = 1000L, durationMs = 400L)

        assertFalse(feedRealDoubleChop(detector, startMs = 1050L))
        assertTrue(feedRealDoubleChop(detector, startMs = 1500L))
    }

    @Test
    fun rawAccelerometerFallbackWorksAfterWarmup() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        var t = 1000L
        repeat(6) {
            assertFalse(detector.onAccelerometerSample(-9.81f, 0f, 0f, t))
            t += 20L
        }

        // Chop 1 + Chop 2 along X with phone held sideways (gravity on -X)
        detector.onGyroSample(0.2f, 0.2f, 5.5f, t)
        assertFalse(detector.onAccelerometerSample(-32f, 4f, 1f, t))
        assertFalse(detector.onAccelerometerSample(12f, 2f, 1f, t + 90L))

        detector.onGyroSample(0.2f, 0.2f, 5.5f, t + 220L)
        assertFalse(detector.onAccelerometerSample(-32f, 4f, 1f, t + 220L))
        assertTrue(detector.onAccelerometerSample(12f, 2f, 1f, t + 310L))
    }

    @Test
    fun sensitivityControlsRequiredForceAndGyro() {
        val lowDetector = ChopDetector(thresholdXMs2 = 21.0f, minGyroZRadS = 4.0f)
        val highDetector = ChopDetector(thresholdXMs2 = 11.0f, minGyroZRadS = 2.2f)

        assertFalse(feedRealDoubleChop(lowDetector, peakX = 14f, centrifugalY = 4f, gyroZ = 3.0f))
        assertTrue(feedRealDoubleChop(highDetector, peakX = 14f, centrifugalY = 4f, gyroZ = 3.0f))
    }

    @Test
    fun requireGyroFalseAllowsChopWithoutGyroscope() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, requireGyro = false)
        // Zero gyro samples fed -> must still trigger on valid X-axis bipolar double chop
        assertFalse(detector.onLinearSample(-20f, 6f, 1f, 1000L))
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1090L))
        assertFalse(detector.onLinearSample(-19f, 5f, 1f, 1220L))
        assertTrue(detector.onLinearSample(16f, 3f, 1f, 1310L))
    }

    @Test
    fun oppositeDirectionSecondChopDoesNotTrigger() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Chop 1 in -X with +X brake
        detector.onGyroSample(0.2f, 0.2f, 5.5f, 1000L)
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1090L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        // Second stroke in opposite (+X) direction -> must NOT enter CHOP2_WAIT_BRAKE
        detector.onGyroSample(0.2f, 0.2f, 5.5f, 1220L)
        assertFalse(detector.onLinearSample(20f, 5f, 1f, 1220L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)
        assertFalse(detector.onLinearSample(-16f, 3f, 1f, 1310L))
    }

    @Test
    fun expiredWaitChop2ReevaluatesFreshDoubleChop() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Chop 1 + brake at t=1000..1090
        detector.onGyroSample(0.2f, 0.2f, 5.5f, 1000L)
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1090L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        // Wait past maxDoubleChopWindowMs (850ms) and immediately start a fresh double chop
        assertTrue(feedRealDoubleChop(detector, startMs = 2000L))
    }

    @Test
    fun expiredChop1BrakeReevaluatesFreshDoubleChop() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        // Start Chop 1 at t=1000 without ever braking
        detector.onGyroSample(0.2f, 0.2f, 5.5f, 1000L)
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        assertEquals(ChopDetector.Phase.CHOP1_WAIT_BRAKE, detector.lastTelemetry.phase)

        // Past maxBrakeMs (280ms), a fresh double chop must be accepted immediately on its first sample
        assertTrue(feedRealDoubleChop(detector, startMs = 1350L))
    }

    @Test
    fun tooFastBrakeOrSecondStrokeIsIgnored() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        detector.onGyroSample(0.2f, 0.2f, 5.5f, 1000L)
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        // Brake at +10ms (< minBrakeMs 25ms) -> ignored, remains in CHOP1_WAIT_BRAKE
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1010L))
        assertEquals(ChopDetector.Phase.CHOP1_WAIT_BRAKE, detector.lastTelemetry.phase)

        // Valid brake at +80ms -> WAIT_CHOP2
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1080L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        // Second chop at +20ms after brake (< minBetweenBrakeAndChop2Ms 45ms) -> ignored
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1100L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)
    }

    @Test
    fun highFrequency400HzGyroPreservesPeakAcrossWindow() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)

        // Peak at t=1000 followed by 60 low-gyro samples (~400 Hz) over 150ms
        detector.onGyroSample(0.2f, 0.2f, 6.0f, 1000L)
        for (i in 1..60) {
            val t = 1000L + (i * 5L) / 2L // 2.5ms spacing -> ends at t=1150L
            detector.onGyroSample(0.1f, 0.1f, 0.2f, t)
        }

        // At t=1150L (150ms <= 180ms window), the peak from t=1000L must still be retained
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1150L))
        assertEquals(ChopDetector.Phase.CHOP1_WAIT_BRAKE, detector.lastTelemetry.phase)
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1230L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        // Second chop also preceded by a 400 Hz burst
        detector.onGyroSample(0.2f, 0.2f, 6.0f, 1300L)
        for (i in 1..48) {
            val t = 1300L + (i * 5L) / 2L // ends at t=1420L (120ms <= 180ms)
            detector.onGyroSample(0.1f, 0.1f, 0.2f, t)
        }
        assertFalse(detector.onLinearSample(-19f, 5f, 1f, 1420L))
        assertEquals(ChopDetector.Phase.CHOP2_WAIT_BRAKE, detector.lastTelemetry.phase)
        assertTrue(detector.onLinearSample(16f, 3f, 1f, 1500L))
    }

    @Test
    fun expiredGyroBucketOutsideWindowIsIgnored() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        detector.onGyroSample(0.2f, 0.2f, 6.5f, 1000L)

        // 250ms later (> 180ms window), the old gyro peak must have expired
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1250L))
        assertEquals(ChopDetector.Phase.IDLE, detector.lastTelemetry.phase)
        assertEquals(ChopDetector.RejectReason.LOW_GYRO_Z, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun gyroSlightlyLeadingLinearAccelerationStillValidatesChop() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)

        // Raw gyro arrives with timestamp 15ms ahead of fused linear acceleration
        detector.onGyroSample(0.2f, 0.2f, 5.8f, 1015L)
        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        assertEquals(ChopDetector.Phase.CHOP1_WAIT_BRAKE, detector.lastTelemetry.phase)
        assertFalse(detector.onLinearSample(16f, 3f, 1f, 1090L))
        assertEquals(ChopDetector.Phase.WAIT_CHOP2, detector.lastTelemetry.phase)

        detector.onGyroSample(0.2f, 0.2f, 5.8f, 1235L)
        assertFalse(detector.onLinearSample(-19f, 5f, 1f, 1220L))
        assertEquals(ChopDetector.Phase.CHOP2_WAIT_BRAKE, detector.lastTelemetry.phase)
        assertTrue(detector.onLinearSample(16f, 3f, 1f, 1310L))
    }

    @Test
    fun gyroFarInFutureBeyondLeadToleranceIsIgnored() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        detector.onGyroSample(0.2f, 0.2f, 6.5f, 1080L)

        assertFalse(detector.onLinearSample(-20f, 5f, 1f, 1000L))
        assertEquals(ChopDetector.Phase.IDLE, detector.lastTelemetry.phase)
        assertEquals(ChopDetector.RejectReason.LOW_GYRO_Z, detector.lastTelemetry.lastRejectReason)
    }

    @Test
    fun nonFiniteSensorSamplesAreIgnoredWithoutPoisoningState() {
        val detector = ChopDetector(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f)
        var t = 1000L
        repeat(6) {
            assertFalse(detector.onAccelerometerSample(-9.81f, 0f, 0f, t))
            t += 20L
        }

        // Feed corrupt NaN / Infinity values into gyro, accelerometer, and linear paths
        detector.onGyroSample(Float.NaN, 0f, Float.POSITIVE_INFINITY, t)
        assertFalse(detector.onAccelerometerSample(Float.NaN, 0f, 0f, t))
        assertFalse(detector.onLinearSample(Float.NEGATIVE_INFINITY, 0f, 0f, t))

        // Subsequent valid chop on raw accelerometer must still detect cleanly
        detector.onGyroSample(0.2f, 0.2f, 5.5f, t + 20L)
        assertFalse(detector.onAccelerometerSample(-32f, 4f, 1f, t + 20L))
        assertFalse(detector.onAccelerometerSample(12f, 2f, 1f, t + 110L))

        detector.onGyroSample(0.2f, 0.2f, 5.5f, t + 240L)
        assertFalse(detector.onAccelerometerSample(-32f, 4f, 1f, t + 240L))
        assertTrue(detector.onAccelerometerSample(12f, 2f, 1f, t + 330L))
    }
}
