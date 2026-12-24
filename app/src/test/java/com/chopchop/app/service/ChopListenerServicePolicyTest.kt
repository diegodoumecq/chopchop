package com.chopchop.app.service

import com.chopchop.app.data.PowerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChopListenerServicePolicyTest {

    @Test
    fun shouldListenMotionHonorsScreenTorchAndPowerModes() {
        assertTrue(ChopListenerService.shouldListenMotion(screenOn = true, torchOn = false, PowerMode.SCREEN_ON_ONLY, inSmartWakeWindow = false))
        assertTrue(ChopListenerService.shouldListenMotion(screenOn = false, torchOn = true, PowerMode.SCREEN_ON_ONLY, inSmartWakeWindow = false))
        assertTrue(ChopListenerService.shouldListenMotion(screenOn = false, torchOn = false, PowerMode.ALWAYS_ON, inSmartWakeWindow = false))
        assertTrue(ChopListenerService.shouldListenMotion(screenOn = false, torchOn = false, PowerMode.SMART_WAKE, inSmartWakeWindow = true))
        assertFalse(ChopListenerService.shouldListenMotion(screenOn = false, torchOn = false, PowerMode.SMART_WAKE, inSmartWakeWindow = false))
        assertFalse(ChopListenerService.shouldListenMotion(screenOn = false, torchOn = false, PowerMode.SCREEN_ON_ONLY, inSmartWakeWindow = true))
    }

    @Test
    fun computeWakeLockTimeoutCoversEveryPowerScenario() {
        assertEquals(0L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = true, torchOn = true, PowerMode.ALWAYS_ON, autoShutoffMs = 300_000L, smartWakeRemainingMs = 5_000L))
        assertEquals(12 * 60 * 60 * 1000L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = false, PowerMode.ALWAYS_ON, autoShutoffMs = 0L, smartWakeRemainingMs = 0L))
        assertEquals(310_000L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = true, PowerMode.SMART_WAKE, autoShutoffMs = 300_000L, smartWakeRemainingMs = 0L))
        assertEquals(30 * 60 * 1000L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = true, PowerMode.SMART_WAKE, autoShutoffMs = 0L, smartWakeRemainingMs = 0L))
        assertEquals(4_500L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = false, PowerMode.SMART_WAKE, autoShutoffMs = 0L, smartWakeRemainingMs = 4_000L))
        assertEquals(1_000L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = false, PowerMode.SMART_WAKE, autoShutoffMs = 0L, smartWakeRemainingMs = 100L))
        assertEquals(0L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = false, PowerMode.SMART_WAKE, autoShutoffMs = 0L, smartWakeRemainingMs = 0L))
        assertEquals(0L, ChopListenerService.computeWakeLockTimeoutMs(screenOn = false, torchOn = false, PowerMode.SCREEN_ON_ONLY, autoShutoffMs = 0L, smartWakeRemainingMs = 5_000L))
    }

    @Test
    fun computeWakeLockRenewalDelayRenewsOnlyContinuousScreenOffLocks() {
        assertEquals(
            29 * 60 * 1000L,
            ChopListenerService.computeWakeLockRenewalDelayMs(
                screenOn = false,
                torchOn = true,
                powerMode = PowerMode.SMART_WAKE,
                autoShutoffMs = 0L,
                wakeLockTimeoutMs = 30 * 60 * 1000L
            )
        )
        assertEquals(
            12 * 60 * 60 * 1000L - 60_000L,
            ChopListenerService.computeWakeLockRenewalDelayMs(
                screenOn = false,
                torchOn = false,
                powerMode = PowerMode.ALWAYS_ON,
                autoShutoffMs = 300_000L,
                wakeLockTimeoutMs = 12 * 60 * 60 * 1000L
            )
        )
        assertEquals(
            0L,
            ChopListenerService.computeWakeLockRenewalDelayMs(
                screenOn = false,
                torchOn = true,
                powerMode = PowerMode.SMART_WAKE,
                autoShutoffMs = 300_000L,
                wakeLockTimeoutMs = 310_000L
            )
        )
        assertEquals(
            0L,
            ChopListenerService.computeWakeLockRenewalDelayMs(
                screenOn = true,
                torchOn = true,
                powerMode = PowerMode.ALWAYS_ON,
                autoShutoffMs = 0L,
                wakeLockTimeoutMs = 30 * 60 * 1000L
            )
        )
    }

    @Test
    fun pocketGuardBlocksNearAndInitialSettleWindowOnly() {
        // Disabled or missing sensor -> never blocks
        assertFalse(ChopListenerService.isPocketGuardBlocked(false, true, true, true, true, 0L))
        assertFalse(ChopListenerService.isPocketGuardBlocked(true, false, true, true, true, 0L))

        // Covered sensor -> blocks
        assertTrue(ChopListenerService.isPocketGuardBlocked(true, true, true, true, true, 500L))

        // Freshly registered proximity without first reading -> blocks within 250ms settle window
        assertTrue(ChopListenerService.isPocketGuardBlocked(true, true, false, true, false, 100L))
        // After 250ms settle window (e.g. silent/broken sensor) -> fails open
        assertFalse(ChopListenerService.isPocketGuardBlocked(true, true, false, true, false, 250L))
        // Once far reading arrives -> allows immediately even at 10ms
        assertFalse(ChopListenerService.isPocketGuardBlocked(true, true, false, true, true, 10L))
    }

    @Test
    fun shouldForceForegroundCallHonorsStartForegroundServiceContract() {
        assertTrue(ChopListenerService.shouldForceForegroundCall(ChopListenerService.ACTION_START))
        assertTrue(ChopListenerService.shouldForceForegroundCall(null))
        assertFalse(ChopListenerService.shouldForceForegroundCall(ChopListenerService.ACTION_REFRESH_CONFIG))
        assertFalse(ChopListenerService.shouldForceForegroundCall(ChopListenerService.ACTION_STOP))
    }
}
