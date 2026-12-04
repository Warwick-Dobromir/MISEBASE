package com.culinary.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeTimerLogicTest {
    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("00:00", formatTimerDuration(0))
        assertEquals("00:09", formatTimerDuration(9))
        assertEquals("05:00", formatTimerDuration(300))
        assertEquals("99:59", formatTimerDuration(5999))
        assertEquals("01:00:00", formatTimerDuration(3600))
        assertEquals("99:59:59", formatTimerDuration(359999))
    }

    @Test
    fun keepsSixSlotsVisibleAndAddsAnotherSixWhenFull() {
        assertEquals(6, timerPresetSlotCount(0))
        assertEquals(6, timerPresetSlotCount(5))
        assertEquals(12, timerPresetSlotCount(6))
        assertEquals(12, timerPresetSlotCount(7))
        assertEquals(18, timerPresetSlotCount(12))
    }
}
