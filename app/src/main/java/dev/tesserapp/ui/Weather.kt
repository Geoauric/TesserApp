package dev.tesserapp.ui

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.min

/** One column of a forecast: an hour or a day. A null number is one Home Assistant did not give. */
class ForecastColumn(
    val label: String,
    val condition: String,
    val high: Double?,
    val low: Double? = null,
    /** The chance of rain in percent. */
    val chance: Double? = null,
    /** The amount of rain in the entity's unit (mm). */
    val rain: Double? = null,
)

/**
 * A weather tile's forecast. The add-on puts it in the tile's extras (core.extras): `days` with {d name, c condition,
 * h high, l low, p chance of rain, r rain} and `hours` with {t "15:00", c, h temperature, p, r}; a screen that draws the
 * week gets the hours with `o`, the hour since midnight, in place of `t`.
 */
object Weather {
    // Codepoints of the Material Design Icons font that ships with the app.
    private const val SUNNY = 0xF0599
    private const val NIGHT = 0xF0594
    private const val CLOUDY = 0xF0590
    private const val PARTLY_CLOUDY = 0xF0595
    private const val RAINY = 0xF0597
    private const val POURING = 0xF0596
    private const val SNOWY = 0xF0598
    private const val SNOWY_RAINY = 0xF067F
    private const val FOG = 0xF0591
    private const val HAIL = 0xF0592
    private const val LIGHTNING = 0xF0593
    private const val LIGHTNING_RAINY = 0xF067E
    private const val WINDY = 0xF059D
    private const val WINDY_VARIANT = 0xF059E
    private const val EXCEPTIONAL = 0xF05D6
    private const val UNKNOWN = 0xF0A39

    /** The glyph for a Home Assistant weather condition ("partlycloudy", "rainy", ...). */
    fun iconOf(condition: String): Int = when (condition) {
        "sunny" -> SUNNY
        "clear-night" -> NIGHT
        "cloudy" -> CLOUDY
        "partlycloudy" -> PARTLY_CLOUDY
        "rainy" -> RAINY
        "pouring" -> POURING
        "snowy" -> SNOWY
        "snowy-rainy" -> SNOWY_RAINY
        "fog" -> FOG
        "hail" -> HAIL
        "lightning" -> LIGHTNING
        "lightning-rainy" -> LIGHTNING_RAINY
        "windy" -> WINDY
        "windy-variant" -> WINDY_VARIANT
        "exceptional" -> EXCEPTIONAL
        else -> UNKNOWN
    }

    /** The glyph's colour: sun amber, rain blue, night indigo, the rest grey. */
    fun colorOf(condition: String): Int = when (condition) {
        "sunny" -> 0xFFE0A100.toInt()
        "clear-night" -> 0xFF5C6BC0.toInt()
        "rainy", "pouring", "lightning-rainy" -> 0xFF2196F3.toInt()
        "snowy", "snowy-rainy", "hail" -> 0xFF64B5F6.toInt()
        "lightning" -> 0xFFFFB300.toInt()
        "exceptional" -> 0xFFE53935.toInt()
        else -> 0xFF78909C.toInt()
    }

    private val english = mapOf(
        "sunny" to "Sunny", "clear-night" to "Clear night", "cloudy" to "Cloudy", "partlycloudy" to "Partly cloudy",
        "rainy" to "Rainy", "pouring" to "Pouring", "snowy" to "Snowy", "snowy-rainy" to "Sleet", "fog" to "Fog",
        "hail" to "Hail", "lightning" to "Lightning", "lightning-rainy" to "Thunderstorm", "windy" to "Windy",
        "windy-variant" to "Windy, cloudy", "exceptional" to "Exceptional",
    )
    private val german = mapOf(
        "sunny" to "Sonnig", "clear-night" to "Klare Nacht", "cloudy" to "Bewölkt", "partlycloudy" to "Teils bewölkt",
        "rainy" to "Regen", "pouring" to "Starkregen", "snowy" to "Schnee", "snowy-rainy" to "Schneeregen", "fog" to "Nebel",
        "hail" to "Hagel", "lightning" to "Blitze", "lightning-rainy" to "Gewitter", "windy" to "Windig",
        "windy-variant" to "Windig, bewölkt", "exceptional" to "Außergewöhnlich",
    )

    /** The condition in words, German on a German device. */
    fun word(condition: String, german: Boolean): String =
        (if (german) Weather.german else english)[condition] ?: TileText.pretty(condition)

    /** The labels of the card's key; Tessera calls them Daily and Hourly. */
    fun keyWord(hourly: Boolean, german: Boolean): String = when {
        german -> if (hourly) "Stündlich" else "Täglich"
        else -> if (hourly) "Hourly" else "Daily"
    }

    private fun num(attrs: JSONObject, key: String): String? {
        if (!attrs.has(key) || attrs.isNull(key)) return null
        val v = attrs.optDouble(key)
        if (v.isNaN()) return null
        return if (v == Math.rint(v)) v.toInt().toString() else "%.1f".format(v)
    }

    private fun unit(attrs: JSONObject, key: String): String = attrs.optString(key).let { if (it.isEmpty()) "" else " $it" }

    /**
     * The facts a tile can show beside the weather now, as (glyph, text): humidity, pressure and wind, each only where
     * Home Assistant gives it.
     */
    fun factItems(attrs: JSONObject): List<Pair<Int, String>> {
        val items = mutableListOf<Pair<Int, String>>()
        num(attrs, "humidity")?.let { items += 0xF058E to "$it %" }
        num(attrs, "pressure")?.let { items += 0xF029A to it + unit(attrs, "pressure_unit") }
        num(attrs, "wind_speed")?.let { items += 0xF059D to it + unit(attrs, "wind_speed_unit") }
        return items
    }

    /** The small facts under the temperature in the card: feels like, humidity, wind, pressure. */
    fun facts(attrs: JSONObject, german: Boolean): String {
        val parts = mutableListOf<String>()
        num(attrs, "apparent_temperature")?.let { parts += (if (german) "Gefühlt " else "Feels like ") + it + "°" }
        num(attrs, "humidity")?.let { parts += (if (german) "Luftfeuchte " else "Humidity ") + it + " %" }
        num(attrs, "wind_speed")?.let { parts += "Wind " + it + unit(attrs, "wind_speed_unit") }
        num(attrs, "pressure")?.let { parts += (if (german) "Druck " else "Pressure ") + it + unit(attrs, "pressure_unit") }
        return parts.joinToString("  ·  ")
    }

    fun hours(extras: JSONObject?): List<ForecastColumn> = columns(extras?.optJSONArray("hours")) { item ->
        val label = when {
            item.has("t") -> item.optString("t")
            item.has("o") -> "%02d:00".format(((item.optInt("o") % 24) + 24) % 24)
            else -> ""
        }
        ForecastColumn(label, item.optString("c"), number(item, "h"), null, number(item, "p"), number(item, "r"))
    }

    fun days(extras: JSONObject?): List<ForecastColumn> = columns(extras?.optJSONArray("days")) { item ->
        ForecastColumn(item.optString("d"), item.optString("c"), number(item, "h"), number(item, "l"), number(item, "p"), number(item, "r"))
    }

    private fun columns(array: JSONArray?, make: (JSONObject) -> ForecastColumn): List<ForecastColumn> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(make) }
    }

    private fun number(item: JSONObject, key: String): Double? =
        if (item.has(key) && !item.isNull(key)) item.optDouble(key).takeIf { !it.isNaN() } else null
}

/** Where a forecast tile puts its parts; free of Android so it can be tested. */
object ForecastLayout {
    /** At most this many columns, as the firmware shows. */
    const val MAX_COLUMNS = 5

    /** A wide card puts the weather now at the left and the columns beside it; any other puts it on top. */
    fun side(width: Float, height: Float) = width >= height * 1.45f

    /** How many columns of at least [minColumn] fit in [areaWidth], of the [available] ones. */
    fun columnCount(areaWidth: Float, minColumn: Float, available: Int): Int =
        min(min(available, MAX_COLUMNS), floor(areaWidth / minColumn).toInt()).coerceAtLeast(0)
}
