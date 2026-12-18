package dev.tesserapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ClockGeometryTest {
    @Test
    fun outlineStartsAtTheTopMiddleAndPassesTheSides() {
        val (x0, y0) = ClockGeometry.outlineAt(0f, 100f, 60f, 10f)
        assertEquals(0f, x0, 1e-3f); assertEquals(-60f, y0, 1e-3f)
        val (xq, yq) = ClockGeometry.outlineAt(0.25f, 50f, 50f, 10f) // a square: a quarter round is the right middle
        assertEquals(50f, xq, 1e-2f); assertEquals(0f, yq, 1e-2f)
        val (xb, yb) = ClockGeometry.outlineAt(0.5f, 50f, 50f, 10f)  // half round: the bottom middle
        assertEquals(0f, xb, 1e-2f); assertEquals(50f, yb, 1e-2f)
    }

    @Test
    fun ringEdgeOfARectangle() {
        assertEquals(60f, ClockGeometry.ringEdge(0f, 100f, 60f, 0f), 1e-3f)                  // up: half height
        assertEquals(100f, ClockGeometry.ringEdge((PI / 2).toFloat(), 100f, 60f, 0f), 1e-2f) // right: half width
        // a corner of a square: the diagonal reaches the corner point
        assertEquals(Math.sqrt(2.0).toFloat() * 50f, ClockGeometry.ringEdge((PI / 4).toFloat(), 50f, 50f, 0f), 1e-2f)
    }

    @Test
    fun ringEdgeOfARoundedSquareIsACircleAtTheDiagonal() {
        // a corner radius as large as the half size is a circle: every direction reaches the same distance
        assertEquals(50f, ClockGeometry.ringEdge((PI / 4).toFloat(), 50f, 50f, 50f), 1e-2f)
        assertEquals(50f, ClockGeometry.ringEdge(0.3f, 50f, 50f, 50f), 1e-2f)
    }

    @Test
    fun sunStandsAtNoonOnTop() {
        assertEquals(0f, ClockGeometry.sunPosition(12 * 60), 1e-6f)
        assertEquals(0.5f, ClockGeometry.sunPosition(0), 1e-6f)
        assertEquals(0.75f, ClockGeometry.sunPosition(6 * 60), 1e-6f)  // sunrise on the left
        assertEquals(0.25f, ClockGeometry.sunPosition(18 * 60), 1e-6f) // sunset on the right
    }

    @Test
    fun dayMinutesParsesClockText() {
        assertEquals(8 * 60 + 5, ClockGeometry.dayMinutes("08:05"))
        assertEquals(-1, ClockGeometry.dayMinutes(null))
        assertEquals(-1, ClockGeometry.dayMinutes("xx"))
    }

    @Test
    fun mixLaysOneColourOverAnother() {
        assertEquals(0xFF000000.toInt(), ClockGeometry.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 255))
        assertEquals(0xFFFFFFFF.toInt(), ClockGeometry.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0))
        assertEquals(0xFF808080.toInt(), ClockGeometry.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 127))
    }

    @Test
    fun glyphsAndSegments() {
        assertEquals(35, Glyphs.fiveBySeven('7')!!.length)
        assertEquals(null, Glyphs.fiveBySeven(':'))
        assertEquals(0x3f, Glyphs.sevenSegments('0'))
        assertEquals(0x7f, Glyphs.sevenSegments('8'))
        assertEquals(0, Glyphs.sevenSegments(' '))
    }

    private fun spoken(h: Int, m: Int) = WordClock.lit(h, m).second

    @Test
    fun wordClockSpeaksTheTime() {
        assertEquals("quarter past three", spoken(3, 15))
        assertEquals("quarter to four", spoken(3, 45))
        assertEquals("twelve o'clock", spoken(12, 0))
        assertEquals("half past ten", spoken(22, 30))
        assertEquals("twenty-five to seven", spoken(6, 35))
        assertEquals("five past one", spoken(13, 7)) // rounded down to the five minutes
    }

    @Test
    fun wordClockLightsTheRightLetters() {
        val (lit, _) = WordClock.lit(3, 15)
        fun word(l: WordClock.Lit) = WordClock.ROWS[l.row].substring(l.from, l.to + 1)
        assertEquals(listOf("IT", "IS", "A", "QUARTER", "PAST", "THREE"), lit.map { word(it) })
        assertTrue(WordClock.ROWS.all { it.length == WordClock.COLUMNS })
        val (full, _) = WordClock.lit(12, 0)
        assertEquals(listOf("IT", "IS", "O'CLOCK".replace("'", ""), "TWELVE"), full.map { word(it) })
    }
}
