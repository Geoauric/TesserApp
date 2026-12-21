package dev.tesserapp.ui

import org.json.JSONArray

/**
 * A sensor tile set to the face "meter" (docs/METER.md): a look (ring, tape or bar), the range, the colours and where
 * the colour changes. Free of Android so it can be tested.
 */
class Meter(
    val look: String,
    val min: Double,
    val max: Double,
    /** Cells of the bar or ring; 1 is a continuous one. */
    val segments: Int,
    val colors: List<Int>,
    /** Where the colour changes, one fewer than the colours, ascending. */
    val thresholds: List<Double>,
)

object Meters {
    private const val DEFAULT_COLOR = 0xFF2196F3.toInt()
    private val GREEN = 0xFF43A047.toInt()
    private val ORANGE = 0xFFFB8C00.toInt()
    private val RED = 0xFFE53935.toInt()

    fun of(tile: Tile): Meter {
        val o = tile.options
        val look = o.optString("meter", "ring").takeIf { it == "ring" || it == "tape" || it == "bar" } ?: "ring"
        val min = o.optDouble("min", 0.0)
        val max = o.optDouble("max", 100.0).let { if (it > min) it else min + 100.0 }
        val segments = o.optInt("segments", 1).coerceIn(1, 60)
        val given = numbers(o.optJSONArray("colors")).map { 0xFF000000.toInt() or (it.toInt() and 0xFFFFFF) }
        // No colours: one, the tile's own. Two default to green and red, three to green, orange and red.
        val colors = when (given.size) { 0 -> listOf(DEFAULT_COLOR); else -> given }
        val thresholds = numbers(o.optJSONArray("thresholds")).ifEmpty {
            // The editor fills these in; a screen without them puts them at 80 % and 90 % of the range.
            when (colors.size) {
                2 -> listOf(min + (max - min) * 0.8)
                3 -> listOf(min + (max - min) * 0.8, min + (max - min) * 0.9)
                else -> emptyList()
            }
        }
        return Meter(look, min, max, segments, colors, thresholds.take(colors.size - 1).sorted())
    }

    /** How full the meter is for a value, 0..1. */
    fun fraction(m: Meter, value: Double): Float = ((value - m.min) / (m.max - m.min)).coerceIn(0.0, 1.0).toFloat()

    /** The colour for a value: the first colour below the first threshold, the next above it, and so on. */
    fun colorAt(m: Meter, value: Double): Int {
        val above = m.thresholds.count { value >= it }
        return m.colors[above.coerceIn(0, m.colors.size - 1)]
    }

    /** The colour of one cell of [count], by the value at its middle, so the colours stand where the thresholds are. */
    fun cellColor(m: Meter, cell: Int, count: Int): Int = colorAt(m, m.min + (m.max - m.min) * (cell + 0.5) / count)

    /** How many of [count] cells are lit for a value. */
    fun litCells(m: Meter, value: Double, count: Int): Int = Math.round(fraction(m, value) * count)

    private fun numbers(array: JSONArray?): List<Double> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i -> array.optDouble(i).takeIf { !it.isNaN() } }
    }
}
