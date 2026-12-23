package dev.tesserapp.ui

import org.json.JSONObject

/** Where a tile sits: page, first cell and how many cells it spans. */
data class Placement(val page: Int, val column: Int, val row: Int, val columns: Int, val rows: Int)

/**
 * A tile as Tessera sends it (add-on: core.state_message; firmware: runtime_tiles).
 * `slot` counts cells over all pages: page = slot / (columns*rows), then row-major inside the page.
 */
class Tile(
    val index: Int,
    val slot: Int,
    val entity: String,
    val name: String,
    val state: String,
    val attrs: JSONObject,
    val options: JSONObject,
    private val history_: JSONObject? = null,
    /** The tile's extras (`x` in the message): a custom tap action, media target, ... */
    val extras: JSONObject? = null,
) {
    val domain: String get() = entity.substringBefore('.')
    val size: String get() = options.optString("size", "single")
    val background: String get() = options.optString("background", "auto")

    /** Which face or view the tile asks for (`o.display`): a clock face such as "dial" or "analog", ... */
    val display: String get() = options.optString("display", "")

    /**
     * The history line of a sensor tile: the add-on's 24 averages over `hours` (state message `history`),
     * null where there was no value. Empty when the tile carries none.
     */
    val history: List<Double?>
        get() {
            val values = history_?.optJSONArray("values") ?: return emptyList()
            return List(values.length()) { if (values.isNull(it)) null else values.optDouble(it).takeIf { v -> !v.isNaN() } }
        }

    /** The icon as an MDI codepoint (the add-on sends it resolved, as a number or hex text), or null. */
    val iconCodepoint: Int?
        get() = when (val raw = options.opt("icon")) {
            is Number -> raw.toInt().takeIf { it > 0 }
            is String -> raw.removePrefix("0x").toIntOrNull(16)?.takeIf { it > 0 }
            else -> null
        }

    /** Sunrise and sunset for the sun clock face (the add-on's extras: `rise`, `set`, as "HH:MM"). */
    val sun: SunTimes?
        get() = extras?.let { x -> SunTimes(x.optString("rise").ifEmpty { null }, x.optString("set").ifEmpty { null }) }?.takeIf { it.rise != null || it.set != null }

    fun placement(gridColumns: Int, gridRows: Int): Placement {
        val cells = gridColumns * gridRows
        val cell = slot % cells
        val column = cell % gridColumns
        val row = cell / gridColumns
        val (c, r) = span(gridColumns, gridRows)
        return Placement(slot / cells, column, row, c.coerceAtMost(gridColumns - column), r.coerceAtMost(gridRows - row))
    }

    private fun span(gridColumns: Int, gridRows: Int): Pair<Int, Int> = when (size) {
        "single" -> 1 to 1
        "wide" -> 2 to 1
        "tall" -> 1 to 2
        "square" -> 2 to 2
        "full" -> gridColumns to gridRows
        else -> SPAN.matchEntire(size)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() } ?: (1 to 1)
    }

    companion object {
        private val SPAN = Regex("([1-9])x([1-9])")

        /** Tiles without a slot (bedside-clock keys, top-bar cards) are not part of the page grid yet. */
        fun from(index: Int, json: JSONObject): Tile? {
            val slot = json.optInt("slot", -1)
            if (slot < 0) return null
            return Tile(
                index, slot,
                json.optString("entity"), json.optString("name"), json.optString("state"),
                json.optJSONObject("a") ?: JSONObject(), json.optJSONObject("o") ?: JSONObject(),
                json.optJSONObject("history"), json.optJSONObject("x"),
            )
        }
    }
}

/** What a tile shows as its value, per domain (the first, plain version of the firmware's cards). */
object TileText {
    fun state(t: Tile): String {
        val s = t.state
        if (s == "unavailable" || s == "unknown") return "–"
        val unit = t.attrs.optString("unit_of_measurement")
        return when (t.domain) {
            "sensor", "number", "input_number" -> if (unit.isEmpty()) s else "$s $unit"
            "light" -> if (s == "on") {
                val brightness = t.attrs.optInt("brightness", -1)
                if (brightness >= 0) "${(brightness * 100 + 127) / 255}%" else "On"
            } else "Off"
            "climate" -> {
                val current = t.attrs.optDouble("current_temperature", Double.NaN)
                if (current.isNaN()) pretty(s) else "${number(current)}°"
            }
            "weather" -> {
                val temperature = t.attrs.optDouble("temperature", Double.NaN)
                if (temperature.isNaN()) pretty(s) else "${number(temperature)}°"
            }
            "scene", "script", "button", "screen" -> ""
            else -> pretty(s)
        }
    }

    /** "heat_cool" becomes "Heat cool". */
    fun pretty(text: String): String =
        text.replace('_', ' ').replaceFirstChar { it.uppercase() }

    private fun number(value: Double): String =
        if (value == Math.rint(value)) value.toInt().toString() else "%.1f".format(value)
}

/** Tessera's pastel card colours (add-on core.TILE_BACKGROUNDS), as ARGB. */
object Palette {
    // The firmware's swatches (theme.h SWATCHES): the pastel for dark text, and the same hue deep enough for light text.
    private val light = mapOf(
        "red" to 0xFFFADADD, "orange" to 0xFFFFE1C6, "yellow" to 0xFFFFF0C2, "green" to 0xFFD9EEDC,
        "mint" to 0xFFD5F0EA, "blue" to 0xFFD9EAFB, "purple" to 0xFFE9DDF5, "pink" to 0xFFF7DDEC,
        "gray" to 0xFFE5E7EB,
    )
    private val deep = mapOf(
        "red" to 0xFF4A2422, "orange" to 0xFF472F17, "yellow" to 0xFF3E3516, "green" to 0xFF243A26,
        "mint" to 0xFF163631, "blue" to 0xFF1C3448, "purple" to 0xFF342C40, "pink" to 0xFF46202E,
        "gray" to 0xFF2A2D32,
    )

    /** @return the card colour, or null for "none" (no card). "auto" and unknown names give a plain card. */
    fun card(background: String, dark: Boolean): Int? {
        if (background == "none") return null
        val tone = (if (dark) deep else light)[background] ?: return if (dark) 0xFF2A2C31.toInt() else 0xFFFFFFFF.toInt()
        return tone.toInt()
    }

    /** The colour of a sensor's icon, by what it measures; the circle behind it is the same colour, faint. */
    fun iconColor(deviceClass: String, dark: Boolean): Int = when (deviceClass) {
        "temperature" -> if (dark) 0xFFFF8A50.toInt() else 0xFFE65100.toInt()
        "humidity", "moisture" -> if (dark) 0xFF4DB6AC.toInt() else 0xFF00897B.toInt()
        "pressure", "atmospheric_pressure" -> if (dark) 0xFF64B5F6.toInt() else 0xFF1E88E5.toInt()
        "battery" -> if (dark) 0xFF81C784.toInt() else 0xFF43A047.toInt()
        "illuminance", "power", "energy", "voltage", "current" -> if (dark) 0xFFFFCA28.toInt() else 0xFFF9A825.toInt()
        else -> if (dark) 0xFF4DA3FF.toInt() else 0xFF2196F3.toInt()
    }

    fun screen(dark: Boolean): Int = if (dark) 0xFF121316.toInt() else 0xFFF2F3F5.toInt()
    fun text(dark: Boolean): Int = if (dark) 0xFFECEDEF.toInt() else 0xFF1B1C1F.toInt()
    fun subtle(dark: Boolean): Int = if (dark) 0xFF9A9DA5.toInt() else 0xFF5F6368.toInt()

}
