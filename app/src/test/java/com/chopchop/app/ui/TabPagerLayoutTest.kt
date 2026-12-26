package com.chopchop.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabPagerLayoutTest {

    @Test
    fun resolveTargetPageSnapsByPositionWhenSlow() {
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 0, pageWidth = 400, velocityX = 0f, minFlingVelocity = 400f, pageCount = 2))
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 180, pageWidth = 400, velocityX = 0f, minFlingVelocity = 400f, pageCount = 2))
        assertEquals(1, TabPagerLayout.resolveTargetPage(scrollX = 210, pageWidth = 400, velocityX = 0f, minFlingVelocity = 400f, pageCount = 2))
        assertEquals(1, TabPagerLayout.resolveTargetPage(scrollX = 400, pageWidth = 400, velocityX = 0f, minFlingVelocity = 400f, pageCount = 2))
    }

    @Test
    fun resolveTargetPageHonorsFlingDirectionAndCancelsCleanly() {
        // Quick left swipe from Control -> Settings even before midpoint
        assertEquals(1, TabPagerLayout.resolveTargetPage(scrollX = 40, pageWidth = 400, velocityX = -900f, minFlingVelocity = 400f, pageCount = 2))
        // Quick right swipe from Settings -> Control even before midpoint
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 360, pageWidth = 400, velocityX = 900f, minFlingVelocity = 400f, pageCount = 2))
        // Dragged slightly left from Control then flicked back right -> cancels to Control
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 70, pageWidth = 400, velocityX = 800f, minFlingVelocity = 400f, pageCount = 2))
        // Dragged slightly right from Settings then flicked back left -> cancels to Settings
        assertEquals(1, TabPagerLayout.resolveTargetPage(scrollX = 330, pageWidth = 400, velocityX = -800f, minFlingVelocity = 400f, pageCount = 2))
    }

    @Test
    fun resolveTargetPageClampsAtBounds() {
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 0, pageWidth = 400, velocityX = 1200f, minFlingVelocity = 400f, pageCount = 2))
        assertEquals(1, TabPagerLayout.resolveTargetPage(scrollX = 400, pageWidth = 400, velocityX = -1200f, minFlingVelocity = 400f, pageCount = 2))
        assertEquals(0, TabPagerLayout.resolveTargetPage(scrollX = 100, pageWidth = 0, velocityX = -1200f, minFlingVelocity = 400f, pageCount = 2))
    }
}
