package com.chopchop.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PrefsEnumsTest {

    @Test
    fun sensitivityCurveInterpolatesClampsAndMigratesLegacyValues() {
        assertEquals(22.0f, ChopSensitivity.thresholdXMs2(0), 0.001f)
        assertEquals(22.0f, ChopSensitivity.thresholdXMs2(-10), 0.001f)
        assertEquals(15.0f, ChopSensitivity.thresholdXMs2(50), 0.001f)
        assertEquals(10.0f, ChopSensitivity.thresholdXMs2(100), 0.001f)
        assertEquals(10.0f, ChopSensitivity.thresholdXMs2(150), 0.001f)

        assertEquals(4.2f, ChopSensitivity.minGyroZRadS(0), 0.001f)
        assertEquals(3.0f, ChopSensitivity.minGyroZRadS(50), 0.001f)
        assertEquals(2.0f, ChopSensitivity.minGyroZRadS(100), 0.001f)

        assertEquals(15, ChopSensitivity.fromLegacyName("LOW"))
        assertEquals(50, ChopSensitivity.fromLegacyName("MEDIUM"))
        assertEquals(85, ChopSensitivity.fromLegacyName("HIGH"))
        assertEquals(50, ChopSensitivity.fromLegacyName(null))
        assertEquals(50, ChopSensitivity.fromLegacyName("UNKNOWN"))
    }

    @Test
    fun enumFromNameAndSliderIndexParseValidAndFallBackToDefaults() {
        assertEquals(PowerMode.ALWAYS_ON, PowerMode.fromName("ALWAYS_ON"))
        assertEquals(PowerMode.SCREEN_ON_ONLY, PowerMode.fromName("SCREEN_ON_ONLY"))
        assertEquals(PowerMode.SMART_WAKE, PowerMode.fromName(null))
        assertEquals(PowerMode.SMART_WAKE, PowerMode.fromName("INVALID"))

        assertEquals(AutoShutoff.OFF, AutoShutoff.fromName("OFF"))
        assertEquals(AutoShutoff.TEN_MIN, AutoShutoff.fromName("TEN_MIN"))
        assertEquals(AutoShutoff.THIRTY_MIN, AutoShutoff.fromName("THIRTY_MIN"))
        assertEquals(AutoShutoff.FIVE_MIN, AutoShutoff.fromName(null))
        assertEquals(AutoShutoff.FIVE_MIN, AutoShutoff.fromName("INVALID"))

        assertEquals(AutoShutoff.OFF, AutoShutoff.fromSliderIndex(-1))
        assertEquals(AutoShutoff.OFF, AutoShutoff.fromSliderIndex(0))
        assertEquals(AutoShutoff.ONE_MIN, AutoShutoff.fromSliderIndex(1))
        assertEquals(AutoShutoff.FIVE_MIN, AutoShutoff.fromSliderIndex(3))
        assertEquals(AutoShutoff.THIRTY_MIN, AutoShutoff.fromSliderIndex(6))
        assertEquals(AutoShutoff.THIRTY_MIN, AutoShutoff.fromSliderIndex(99))
    }
}
