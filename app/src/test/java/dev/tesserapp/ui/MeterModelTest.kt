package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class MeterModelTest {
    private fun meter(options: String) =
        Meters.of(Tile.from(0, JSONObject("""{"slot":0,"entity":"sensor.t","name":"T","state":"50","o":$options}"""))!!)

    @Test
    fun defaultsAreARingFromZeroToAHundredInTheTilesOwnColour() {
        val m = meter("""{"display":"meter"}""")
        assertEquals("ring", m.look)
        assertEquals(0.0, m.min, 0.0)
        assertEquals(100.0, m.max, 0.0)
        assertEquals(1, m.segments)
        assertEquals(1, m.colors.size)
        assertEquals(emptyList<Double>(), m.thresholds)
    }

    @Test
    fun twoColoursSwitchAtEightyPercentOfTheRange() {
        val m = meter("""{"meter":"bar","min":10,"max":60,"colors":[4437087,15022389]}""")
        assertEquals(listOf(50.0), m.thresholds) // 10 + 50 * 0.8
        assertEquals(m.colors[0], Meters.colorAt(m, 30.0))
        assertEquals(m.colors[1], Meters.colorAt(m, 55.0))
    }

    @Test
    fun threeColoursAndGivenThresholds() {
        val m = meter("""{"colors":[1,2,3],"thresholds":[30,70]}""")
        assertEquals(listOf(30.0, 70.0), m.thresholds)
        assertEquals(0xFF000001.toInt(), Meters.colorAt(m, 10.0))
        assertEquals(0xFF000002.toInt(), Meters.colorAt(m, 30.0)) // on the threshold is the next colour
        assertEquals(0xFF000003.toInt(), Meters.colorAt(m, 99.0))
    }

    @Test
    fun aWrongLookOrRangeFallsBack() {
        val m = meter("""{"meter":"dial","min":5,"max":5}""")
        assertEquals("ring", m.look)
        assertEquals(105.0, m.max, 0.0) // an empty range becomes 100 wide
    }

    @Test
    fun fractionAndCells() {
        val m = meter("""{"min":0,"max":200,"segments":10}""")
        assertEquals(0.5f, Meters.fraction(m, 100.0), 1e-6f)
        assertEquals(0f, Meters.fraction(m, -5.0), 1e-6f)
        assertEquals(1f, Meters.fraction(m, 500.0), 1e-6f)
        assertEquals(5, Meters.litCells(m, 100.0, 10))
        assertEquals(10, m.segments)
    }

    @Test
    fun cellColoursFollowTheThresholds() {
        val m = meter("""{"colors":[1,2],"thresholds":[80]}""")
        assertEquals(0xFF000001.toInt(), Meters.cellColor(m, 7, 10)) // middle at 75
        assertEquals(0xFF000002.toInt(), Meters.cellColor(m, 8, 10)) // middle at 85
    }
}
