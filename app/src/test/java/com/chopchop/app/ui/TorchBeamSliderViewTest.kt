package com.chopchop.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TorchBeamSliderViewTest {

    @Test
    fun xToPercentMapsAndClampsLinearlyAcrossBeamRange() {
        assertEquals(10, TorchBeamSliderView.xToPercent(x = 0f, startX = 100f, endX = 500f))
        assertEquals(10, TorchBeamSliderView.xToPercent(x = 100f, startX = 100f, endX = 500f))
        assertEquals(55, TorchBeamSliderView.xToPercent(x = 300f, startX = 100f, endX = 500f))
        assertEquals(100, TorchBeamSliderView.xToPercent(x = 500f, startX = 100f, endX = 500f))
        assertEquals(100, TorchBeamSliderView.xToPercent(x = 900f, startX = 100f, endX = 500f))
        assertEquals(100, TorchBeamSliderView.xToPercent(x = 200f, startX = 500f, endX = 100f))
    }

    @Test
    fun percentToClipRadiusKeepsFullLedOriginVisibleAndRevealsFullBeamAt100() {
        assertEquals(11.0f, TorchBeamSliderView.percentToClipRadius(10), 0.001f)
        assertEquals(11.0f, TorchBeamSliderView.percentToClipRadius(0), 0.001f)
        assertEquals(25.5f, TorchBeamSliderView.percentToClipRadius(55), 0.001f)
        assertEquals(40.0f, TorchBeamSliderView.percentToClipRadius(100), 0.001f)
        assertEquals(40.0f, TorchBeamSliderView.percentToClipRadius(150), 0.001f)
    }
}
