package com.hachazo.app.sensor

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
}
