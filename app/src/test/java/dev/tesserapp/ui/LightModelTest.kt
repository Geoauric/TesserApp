package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LightModelTest {
    private fun light(state: String, attrs: String) =
        Tile.from(0, JSONObject("""{"slot":0,"entity":"light.k","name":"K","state":"$state","a":$attrs}"""))!!

    @Test
    fun percentOfHomeAssistantsBrightness() {
        assertEquals(100, Lights.percentOf(255))
        assertEquals(50, Lights.percentOf(128))
        assertEquals(0, Lights.percentOf(1))
        assertEquals(0, Lights.percentOf(0))
    }

    @Test
    fun aDimmableLightOn() {
        val info = Lights.of(light("on", """{"brightness":191,"supported_color_modes":["brightness"]}"""))
        assertTrue(info.on)
        assertTrue(info.dimmable)
        assertEquals(75, info.percent)
        assertNull(info.kelvinRange)
    }

    @Test
    fun aPlainOnOffLightHasNoSlider() {
        val info = Lights.of(light("on", """{"supported_color_modes":["onoff"]}"""))
        assertFalse(info.dimmable)
        assertEquals(100, info.percent)
    }

    @Test
    fun anOffLightIsZeroPercent() {
        assertEquals(0, Lights.of(light("off", """{"supported_color_modes":["color_temp"]}""")).percent)
    }

    @Test
    fun colourTemperatureNeedsTheModeAndARange() {
        val info = Lights.of(
            light("on", """{"brightness":255,"supported_color_modes":["color_temp","xy"],"min_color_temp_kelvin":2000,"max_color_temp_kelvin":6500,"color_temp_kelvin":2700}"""),
        )
        assertEquals(2000..6500, info.kelvinRange)
        assertEquals(2700, info.kelvin)
        // a range without the mode, or a mode without a range, gives no slider
        assertNull(Lights.of(light("on", """{"supported_color_modes":["xy"],"min_color_temp_kelvin":2000,"max_color_temp_kelvin":6500}""")).kelvinRange)
        assertNull(Lights.of(light("on", """{"supported_color_modes":["color_temp"]}""")).kelvinRange)
    }

    @Test
    fun withoutAModeListABrightnessSaysDimmable() {
        assertTrue(Lights.of(light("on", """{"brightness":10}""")).dimmable)
        assertFalse(Lights.of(light("on", "{}")).dimmable)
    }
}
