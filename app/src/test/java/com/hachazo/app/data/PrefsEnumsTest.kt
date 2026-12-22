package com.hachazo.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PrefsEnumsTest {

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
