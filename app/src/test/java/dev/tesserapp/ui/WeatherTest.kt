package dev.tesserapp.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test
    fun hoursInTheOlderFormatCarryTheirTime() {
        val x = JSONObject("""{"hours":[{"t":"15:00","c":"rainy","h":12.3,"p":40,"r":0.4},{"t":"16:00","c":"cloudy","h":11}]}""")
        val hours = Weather.hours(x)
        assertEquals(2, hours.size)
        assertEquals("15:00", hours[0].label)
        assertEquals("rainy", hours[0].condition)
        assertEquals(12.3, hours[0].high!!, 1e-9)
        assertEquals(40.0, hours[0].chance!!, 1e-9)
        assertNull(hours[1].chance)
    }

    @Test
    fun hoursOfTheWeekFormatCountFromMidnight() {
        val x = JSONObject("""{"hours":[{"o":27,"c":"sunny","h":10},{"o":14,"c":"sunny","h":12}]}""")
        val hours = Weather.hours(x)
        assertEquals("03:00", hours[0].label) // the next day's third hour
        assertEquals("14:00", hours[1].label)
    }

    @Test
    fun daysHaveHighLowAndChance() {
        val x = JSONObject("""{"days":[{"d":"Mo","c":"sunny","h":21,"l":11,"p":30,"r":1.2},{"d":"Di","c":"snowy","h":-1.5}]}""")
        val days = Weather.days(x)
        assertEquals("Mo", days[0].label)
        assertEquals(11.0, days[0].low!!, 1e-9)
        assertEquals(1.2, days[0].rain!!, 1e-9)
        assertEquals(-1.5, days[1].high!!, 1e-9)
        assertNull(days[1].low)
    }

    @Test
    fun noForecastGivesNoColumns() {
        assertTrue(Weather.hours(null).isEmpty())
        assertTrue(Weather.days(JSONObject("{}")).isEmpty())
    }

    @Test
    fun conditionsHaveGlyphsAndWords() {
        assertEquals(0xF0597, Weather.iconOf("rainy"))
        assertEquals(0xF0595, Weather.iconOf("partlycloudy"))
        assertEquals(0xF0A39, Weather.iconOf("something-new"))
        assertEquals("Partly cloudy", Weather.word("partlycloudy", false))
        assertEquals("Gewitter", Weather.word("lightning-rainy", true))
        assertEquals("Something new", Weather.word("something_new", false))
    }

    @Test
    fun layoutFormAndColumnCount() {
        assertTrue(ForecastLayout.side(700f, 400f))
        assertTrue(!ForecastLayout.side(400f, 400f))
        assertEquals(5, ForecastLayout.columnCount(1000f, 100f, 8)) // never more than five
        assertEquals(3, ForecastLayout.columnCount(330f, 100f, 8))  // as many as fit
        assertEquals(2, ForecastLayout.columnCount(1000f, 100f, 2)) // or as many as there are
        assertEquals(0, ForecastLayout.columnCount(50f, 100f, 8))
    }

    @Test
    fun factsFromTheAttributes() {
        val a = JSONObject("""{"apparent_temperature":17.5,"humidity":64,"wind_speed":12.0,"wind_speed_unit":"km/h","pressure":1013,"pressure_unit":"hPa"}""")
        assertEquals("Feels like 17.5°  ·  Humidity 64 %  ·  Wind 12 km/h  ·  Pressure 1013 hPa", Weather.facts(a, false))
        assertEquals("Gefühlt 17.5°  ·  Luftfeuchte 64 %  ·  Wind 12 km/h  ·  Druck 1013 hPa", Weather.facts(a, true))
        assertEquals("", Weather.facts(JSONObject("{}"), false))
    }

    @Test
    fun keyWords() {
        assertEquals("Daily", Weather.keyWord(false, false))
        assertEquals("Stündlich", Weather.keyWord(true, true))
    }

    @Test
    fun factItemsOnlyWhereHomeAssistantGivesThem() {
        val a = JSONObject("""{"humidity":64,"pressure":1013.2,"pressure_unit":"hPa","wind_speed":12,"wind_speed_unit":"km/h"}""")
        val items = Weather.factItems(a)
        assertEquals(listOf("64 %", "1013.2 hPa", "12 km/h"), items.map { it.second })
        assertEquals(listOf(0xF058E, 0xF029A, 0xF059D), items.map { it.first })
        assertEquals(listOf("64 %"), Weather.factItems(JSONObject("""{"humidity":64}""")).map { it.second })
        assertTrue(Weather.factItems(JSONObject("{}")).isEmpty())
    }
}

