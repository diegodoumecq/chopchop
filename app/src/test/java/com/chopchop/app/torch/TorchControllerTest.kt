package com.chopchop.app.torch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorchControllerTest {

    @Test
    fun percentToStrengthLevelClampsAndScales() {
        assertEquals(1, TorchController.percentToStrengthLevel(100, 1))
        assertEquals(1, TorchController.percentToStrengthLevel(50, 0))
        assertEquals(1, TorchController.percentToStrengthLevel(0, 5))
        assertEquals(1, TorchController.percentToStrengthLevel(10, 5))
        assertEquals(3, TorchController.percentToStrengthLevel(50, 5))
        assertEquals(5, TorchController.percentToStrengthLevel(100, 5))
        assertEquals(5, TorchController.percentToStrengthLevel(150, 5))
        assertEquals(10, TorchController.percentToStrengthLevel(10, 100))
        assertEquals(75, TorchController.percentToStrengthLevel(75, 100))
    }

    @Test
    fun staleOffCallbackIsIgnoredOnlyWithinPendingGraceWindow() {
        assertFalse(TorchController.shouldIgnoreStaleOffCallback(nowElapsedMs = 1000L, pendingTorchOnUntilMs = 0L))
        assertTrue(TorchController.shouldIgnoreStaleOffCallback(nowElapsedMs = 1000L, pendingTorchOnUntilMs = 1500L))
        assertTrue(TorchController.shouldIgnoreStaleOffCallback(nowElapsedMs = 1499L, pendingTorchOnUntilMs = 1500L))
        assertFalse(TorchController.shouldIgnoreStaleOffCallback(nowElapsedMs = 1500L, pendingTorchOnUntilMs = 1500L))
        assertFalse(TorchController.shouldIgnoreStaleOffCallback(nowElapsedMs = 1600L, pendingTorchOnUntilMs = 1500L))
    }
}
