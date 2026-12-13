package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileModelTest {
    private fun tile(json: String) = Tile.from(0, JSONObject(json))!!

    @Test
    fun placementCountsSlotsAcrossPages() {
        val t = tile("""{"slot":13,"entity":"light.a","name":"A","state":"on"}""")
        val p = t.placement(4, 3)
        assertEquals(1, p.page)
        assertEquals(1, p.column)
        assertEquals(0, p.row)
    }

    @Test
    fun spansAreClampedToTheGrid() {
        val wide = tile("""{"slot":3,"entity":"light.a","state":"on","o":{"size":"wide"}}""")
        assertEquals(1, wide.placement(4, 3).columns) // starts in the last column
        val span = tile("""{"slot":0,"entity":"light.a","state":"on","o":{"size":"3x2"}}""")
        assertEquals(3, span.placement(4, 3).columns)
        assertEquals(2, span.placement(4, 3).rows)
    }

    @Test
    fun tileWithoutSlotIsSkipped() {
        assertNull(Tile.from(0, JSONObject("""{"entity":"screen.clock","bar":1}""")))
    }

    @Test
    fun stateTexts() {
        assertEquals("21.5 °C", TileText.state(tile("""{"slot":0,"entity":"sensor.t","state":"21.5","a":{"unit_of_measurement":"°C"}}""")))
        assertEquals("50%", TileText.state(tile("""{"slot":0,"entity":"light.l","state":"on","a":{"brightness":128}}""")))
        assertEquals("Off", TileText.state(tile("""{"slot":0,"entity":"light.l","state":"off"}""")))
        assertEquals("Heat cool", TileText.state(tile("""{"slot":0,"entity":"switch.s","state":"heat_cool"}""")))
        assertEquals("–", TileText.state(tile("""{"slot":0,"entity":"sensor.t","state":"unavailable"}""")))
    }

    @Test
    fun iconCodepointFromHexText() {
        assertEquals(0xF12E6, tile("""{"slot":0,"entity":"light.l","state":"on","o":{"icon":"F12E6"}}""").iconCodepoint)
    }
}
