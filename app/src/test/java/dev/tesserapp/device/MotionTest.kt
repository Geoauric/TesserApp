package dev.tesserapp.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @Test
    fun positionFromTheReadingThatPointsUp() {
        assertEquals("Face up", Position.of(0f, 0f, 9.8f))
        assertEquals("Face down", Position.of(0f, 0f, -9.8f))
        assertEquals("Top edge up", Position.of(0.2f, 9.7f, 1f))
        assertEquals("Top edge down", Position.of(0f, -9.8f, 0f))
        assertEquals("Left edge down", Position.of(9.8f, 0f, 0f))
        assertEquals("Right edge down", Position.of(-9.8f, 0f, 0f))
        assertEquals("Tilted", Position.of(5f, 5f, 5f))
    }

    @Test
    fun orientationSetting() {
        assertEquals(-1, Rotations.requested(Rotations.AUTO_MODE))
        assertEquals(1, Rotations.requested(Rotations.PORTRAIT_MODE))
        assertEquals(0, Rotations.requested(Rotations.LANDSCAPE_MODE))
        assertEquals(2, Rotations.modeOf("Landscape"))
        assertNull(Rotations.modeOf("Sideways"))
        assertEquals(listOf("Auto", "Portrait", "Landscape"), Rotations.NAMES)
    }

    @Test
    fun surfaceRotationInDegrees() {
        assertEquals(0, Rotations.degrees(0))
        assertEquals(90, Rotations.degrees(1))
        assertEquals(270, Rotations.degrees(3))
    }

    @Test
    fun throttleWaitsAndIgnoresSmallChanges() {
        val t = Throttle<Float>(1_000) { old, new -> Math.abs(new - old) >= 1f }
        assertTrue(t.accept(10f, 0))        // the first reading always goes
        assertFalse(t.accept(20f, 500))     // too soon
        assertFalse(t.accept(10.5f, 2_000)) // late enough but hardly changed
        assertTrue(t.accept(12f, 2_000))
    }

    @Test
    fun luxThrottleNeedsTwoLuxAndATenth() {
        val t = Throttle.lux()
        assertTrue(t.accept(100f, 0))
        assertFalse(t.accept(105f, 10_000)) // 5 lx but below a tenth
        assertTrue(t.accept(115f, 20_000))
        assertTrue(t.accept(1f, 30_000))
        assertFalse(t.accept(2f, 40_000))   // a tenth of 1 is below 2 lx
    }
}
