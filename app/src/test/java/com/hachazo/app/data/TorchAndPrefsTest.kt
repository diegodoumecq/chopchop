package com.hachazo.app.data

import com.hachazo.app.torch.TorchController
import org.junit.Assert.assertEquals
import org.junit.Test

class TorchAndPrefsTest {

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
    fun enumFromNameParsesValidAndFallsBackToDefaults() {
        assertEquals(Sensitivity.LOW, Sensitivity.fromName("LOW"))
        assertEquals(Sensitivity.HIGH, Sensitivity.fromName("HIGH"))
        assertEquals(Sensitivity.MEDIUM, Sensitivity.fromName(null))
        assertEquals(Sensitivity.MEDIUM, Sensitivity.fromName("UNKNOWN"))

        assertEquals(PowerMode.ALWAYS_ON, PowerMode.fromName("ALWAYS_ON"))
        assertEquals(PowerMode.SCREEN_ON_ONLY, PowerMode.fromName("SCREEN_ON_ONLY"))
        assertEquals(PowerMode.SMART_WAKE, PowerMode.fromName(null))
        assertEquals(PowerMode.SMART_WAKE, PowerMode.fromName("INVALID"))

        assertEquals(AutoShutoff.OFF, AutoShutoff.fromName("OFF"))
        assertEquals(AutoShutoff.TEN_MIN, AutoShutoff.fromName("TEN_MIN"))
        assertEquals(AutoShutoff.FIVE_MIN, AutoShutoff.fromName(null))
        assertEquals(AutoShutoff.FIVE_MIN, AutoShutoff.fromName("INVALID"))
    }
}
