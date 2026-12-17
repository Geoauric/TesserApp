package dev.tesserapp.ui

/** What a light tile's attributes say about the light. */
class LightInfo(
    val on: Boolean,
    /** Whether the light has a brightness to set; a light that is only on or off has just the power key. */
    val dimmable: Boolean,
    val percent: Int,
    /** The range of its colour temperature in kelvin, when it has one. */
    val kelvinRange: IntRange?,
    val kelvin: Int?,
)

object Lights {
    /** Home Assistant's brightness 0..255 as a percentage. */
    fun percentOf(brightness: Int): Int = ((brightness * 100 + 127) / 255).coerceIn(0, 100)

    fun of(tile: Tile): LightInfo {
        val a = tile.attrs
        val modes = a.optJSONArray("supported_color_modes")?.let { m -> (0 until m.length()).map { m.optString(it) } } ?: emptyList()
        val on = tile.state == "on"
        // Home Assistant lists a plain on/off light as "onoff" and nothing else; with no list, a brightness says it.
        val dimmable = if (modes.isNotEmpty()) modes.any { it != "onoff" } else a.has("brightness") && !a.isNull("brightness")
        val brightness = a.optInt("brightness", -1)
        val percent = when {
            !on -> 0
            brightness >= 0 -> percentOf(brightness)
            else -> 100
        }
        val min = a.optInt("min_color_temp_kelvin", 0)
        val max = a.optInt("max_color_temp_kelvin", 0)
        val range = if ("color_temp" in modes && max > min) min..max else null
        val kelvin = a.optInt("color_temp_kelvin", -1).takeIf { it > 0 }
        return LightInfo(on, dimmable, percent, range, kelvin)
    }
}
