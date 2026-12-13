package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapRouteTest {
    private fun tile(entity: String, state: String, options: String = "{}", extras: String? = null): Tile {
        val x = if (extras == null) "" else ""","x":$extras"""
        return Tile.from(0, JSONObject("""{"slot":0,"entity":"$entity","name":"n","state":"$state","o":$options$x}"""))!!
    }

    @Test
    fun lightsAreSwitchedByTheStateTheyShow() {
        val off = TapRoute.of(tile("light.k", "off"))!!
        assertEquals("light.turn_on", off.service)
        assertEquals(listOf("entity_id" to "light.k"), off.data)
        assertEquals("light.turn_off", TapRoute.of(tile("light.k", "on"))!!.service)
        assertEquals("switch.turn_on", TapRoute.of(tile("switch.s", "off"))!!.service)
        assertEquals("fan.turn_off", TapRoute.of(tile("fan.f", "on"))!!.service)
    }

    @Test
    fun scenesScriptsAndButtons() {
        assertEquals("scene.turn_on", TapRoute.of(tile("scene.movie", "unknown"))!!.service)
        assertEquals("script.turn_on", TapRoute.of(tile("script.go", "off"))!!.service)
        assertEquals("button.press", TapRoute.of(tile("button.bell", "unknown"))!!.service)
        assertEquals("timer.pause", TapRoute.of(tile("timer.t", "active"))!!.service)
        assertEquals("timer.start", TapRoute.of(tile("timer.t", "idle"))!!.service)
    }

    @Test
    fun tilesThatOnlyShowOrOpenACardDoNothing() {
        assertNull(TapRoute.of(tile("sensor.t", "21")))
        assertNull(TapRoute.of(tile("lock.door", "locked")))
        assertNull(TapRoute.of(tile("light.k", "on", """{"tap":"none"}""")))
        assertNull(TapRoute.of(tile("light.k", "on", """{"tap":"detail"}""")))
    }

    @Test
    fun toggleSettingOnOtherDomainsUsesTheDomainsToggle() {
        assertEquals("cover.toggle", TapRoute.of(tile("cover.garage", "closed", """{"tap":"toggle"}"""))!!.service)
        // a switchable domain still goes by the shown state
        assertEquals("light.turn_off", TapRoute.of(tile("light.k", "on", """{"tap":"toggle"}"""))!!.service)
    }

    @Test
    fun customActionFromTheExtras() {
        val t = tile(
            "light.k", "off", """{"tap":"action"}""",
            """{"action":{"s":"light.turn_on","d":[["brightness_pct","40"]],"t":[["rgb_color","{{ x }}"]]}}""",
        )
        val call = TapRoute.of(t)!!
        assertEquals("light.turn_on", call.service)
        assertEquals(listOf("entity_id" to "light.k", "brightness_pct" to "40"), call.data)
        assertEquals(listOf("rgb_color" to "{{ x }}"), call.templates)
    }

    @Test
    fun customActionInTheStoredForm() {
        val t = tile("light.k", "off", """{"tap":"action","action":{"action":"scene.turn_on","data":{"transition":"2"}}}""")
        val call = TapRoute.of(t)!!
        assertEquals("scene.turn_on", call.service)
        assertEquals(listOf("entity_id" to "light.k", "transition" to "2"), call.data)
    }
}
