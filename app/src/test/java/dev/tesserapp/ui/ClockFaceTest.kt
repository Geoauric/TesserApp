package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ClockFaceTest {
    @Test
    fun anglesGoClockwiseFromTwelve() {
        assertEquals(0.0, ClockFace.minuteAngle(0), 1e-9)
        assertEquals(PI / 2, ClockFace.minuteAngle(15), 1e-9)
        assertEquals(PI, ClockFace.hourAngle(6, 0), 1e-9)
        assertEquals(PI / 2 + PI / 24, ClockFace.hourAngle(3, 15), 1e-9) // a quarter past three
        assertEquals(0.0, ClockFace.hourAngle(12, 0), 1e-9)
    }

    @Test
    fun directionPointsUpAtTwelveAndRightAtThree() {
        val (x0, y0) = ClockFace.direction(0.0)
        assertEquals(0.0, x0, 1e-9); assertEquals(-1.0, y0, 1e-9)
        val (x3, y3) = ClockFace.direction(PI / 2)
        assertEquals(1.0, x3, 1e-9); assertEquals(0.0, y3, 1e-9)
    }

    @Test
    fun reachStopsAtTheNearerEdge() {
        assertEquals(50.0, ClockFace.reachToEdge(100.0, 50.0, 0.0, 1.0), 1e-9)  // straight down: half height
        assertEquals(100.0, ClockFace.reachToEdge(100.0, 50.0, 1.0, 0.0), 1e-9) // right: half width
    }

    @Test
    fun onlyDialAndAnalogHaveHands() {
        assertTrue(ClockFace.hasHands("dial"))
        assertTrue(ClockFace.hasHands("analog"))
        assertTrue(!ClockFace.hasHands("fan"))
    }

    @Test
    fun sparklineKeepsGapsAndScales() {
        val points = Sparkline.normalize(listOf(10.0, null, 20.0, 15.0))
        assertEquals(4, points.size)
        assertEquals(1f, points[0]!!.second, 1e-6f) // lowest value at the bottom
        assertNull(points[1])
        assertEquals(0f, points[2]!!.second, 1e-6f) // highest at the top
        assertEquals(1f, points[3]!!.first, 1e-6f)  // last point at the right edge
    }

    @Test
    fun flatHistoryIsInTheMiddle() {
        assertEquals(0.5f, Sparkline.normalize(listOf(3.0, 3.0, 3.0))[1]!!.second, 1e-6f)
    }

    @Test
    fun tileReadsItsHistoryAndDisplay() {
        val tile = Tile.from(0, JSONObject("""{"slot":0,"entity":"sensor.t","state":"21","history":{"hours":24,"values":[1.5,null,2]},"o":{"display":"dial"}}"""))!!
        assertEquals(listOf(1.5, null, 2.0), tile.history)
        assertEquals("dial", tile.display)
    }

    @Test
    fun flipBlocksSideBySideOnAWideCard() {
        val b = FlipLayout.blocks(700f, 300f, 24f, 12f, 40f)
        assertTrue(!b.stacked)
        assertTrue(b.width > b.height * 0.9f)
        assertTrue(2 * b.width + 12f <= 700f - 48f + 0.01f)
    }

    @Test
    fun flipBlocksStackOnATallCard() {
        val b = FlipLayout.blocks(340f, 800f, 24f, 12f, 40f)
        assertTrue(b.stacked)
        assertTrue(2 * b.height + 12f + 40f + 12f <= 800f - 48f + 0.01f)
    }

    @Test
    fun flipHasNoRoomOnATinyCard() {
        val b = FlipLayout.blocks(40f, 40f, 24f, 12f, 40f)
        assertEquals(0f, b.width, 0f)
    }

    @Test
    fun flipDigitsFitTheBlock() {
        assertEquals(85f, FlipLayout.digitSize(200f, 100f), 1e-3f)   // height limits
        assertEquals(40f, FlipLayout.digitSize(50f, 100f), 1e-3f)    // width limits
    }
}

