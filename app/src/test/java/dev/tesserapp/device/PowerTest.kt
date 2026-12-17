package dev.tesserapp.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerTest {
    @Test
    fun nightRunsPastMidnight() {
        val start = 22 * 60
        val end = 7 * 60
        assertTrue(NightWindow.active(23 * 60, start, end))
        assertTrue(NightWindow.active(0, start, end))
        assertTrue(NightWindow.active(6 * 60 + 59, start, end))
        assertFalse(NightWindow.active(7 * 60, start, end))   // the end itself is day
        assertFalse(NightWindow.active(12 * 60, start, end))
        assertTrue(NightWindow.active(22 * 60, start, end))   // the start itself is night
    }

    @Test
    fun nightWithinOneDay() {
        assertTrue(NightWindow.active(13 * 60, 12 * 60, 14 * 60))
        assertFalse(NightWindow.active(15 * 60, 12 * 60, 14 * 60))
    }

    @Test
    fun noNightWhenStartEqualsEnd() {
        assertFalse(NightWindow.active(0, 600, 600))
    }

    @Test
    fun brightnessByDayNightAndStandby() {
        // day, normal 80 set: 80; the system's own when none is set
        assertEquals(80, Brightness.target(80, 50, false, 10, false, 20))
        assertNull(Brightness.target(-1, 50, false, 10, false, 20))
        // night replaces the normal one
        assertEquals(10, Brightness.target(80, 50, true, 10, false, 20))
        // standby dims to its own level but never brightens
        assertEquals(20, Brightness.target(80, 50, false, 10, true, 20))
        assertEquals(10, Brightness.target(80, 50, true, 10, true, 20))
        assertEquals(15, Brightness.target(15, 50, false, 10, true, 20))
        // standby with the system's brightness compares with it
        assertEquals(20, Brightness.target(-1, 50, false, 10, true, 20))
        assertEquals(5, Brightness.target(-1, 5, false, 10, true, 20))
    }

    @Test
    fun idleNeedsToBeOnAndLongEnough() {
        assertFalse(Idle.reached(true, 599_999, 600))
        assertTrue(Idle.reached(true, 600_000, 600))
        assertFalse(Idle.reached(false, 10_000_000, 600))
    }
}
