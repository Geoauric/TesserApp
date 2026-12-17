package dev.tesserapp.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Geometry of the analog clock faces, free of Android so it can be tested. Angles run clockwise from 12 o'clock. */
object ClockFace {
    /** Clock faces drawn with hands; every other face key (fan, stack, ring, ...) still shows the time as digits. */
    private val HANDS = setOf("dial", "analog")

    fun hasHands(display: String) = display in HANDS

    /** The hour hand angle in radians: 12 hours around, moving smoothly with the minutes. */
    fun hourAngle(hour: Int, minute: Int): Double = ((hour % 12) + minute / 60.0) / 12.0 * 2 * PI

    fun minuteAngle(minute: Int): Double = minute / 60.0 * 2 * PI

    /** Unit direction (dx, dy) on screen for an angle from 12 o'clock, clockwise (y grows downwards). */
    fun direction(angle: Double): Pair<Double, Double> = sin(angle) to -cos(angle)

    /**
     * Distance from the centre to the edge of a box of half-size ([halfWidth], [halfHeight]) along a direction:
     * the rim face lets its ticks and hands reach the card's outline.
     */
    fun reachToEdge(halfWidth: Double, halfHeight: Double, dx: Double, dy: Double): Double {
        val tx = if (abs(dx) < 1e-9) Double.MAX_VALUE else halfWidth / abs(dx)
        val ty = if (abs(dy) < 1e-9) Double.MAX_VALUE else halfHeight / abs(dy)
        return min(tx, ty)
    }
}

/** The line of a history: where each point goes inside a box, with gaps kept as null. */
object Sparkline {
    /**
     * Points (x, y) in 0..1 for each value, y = 0 at the top; null for a missing value. A flat or single-valued
     * history sits in the middle.
     */
    fun normalize(values: List<Double?>): List<Pair<Float, Float>?> {
        if (values.size < 2) return values.map { null }
        val known = values.filterNotNull()
        if (known.isEmpty()) return values.map { null }
        val low = known.min()
        val high = known.max()
        val span = high - low
        return values.mapIndexed { i, v ->
            v?.let {
                val y = if (span < 1e-12) 0.5f else 1f - ((it - low) / span).toFloat()
                (i.toFloat() / (values.size - 1)) to y
            }
        }
    }
}

/** The two blocks of a flip clock (hours, minutes) in a room, side by side or one over the other. */
class FlipBlocks(val stacked: Boolean, val width: Float, val height: Float)

object FlipLayout {
    /**
     * The largest blocks that fit with a line for the date under them: side by side, or stacked when that gives clearly
     * taller blocks (a tall card), as Tessera's flip clock chooses.
     */
    fun blocks(width: Float, height: Float, pad: Float, gap: Float, lineHeight: Float): FlipBlocks {
        val availW = width - 2 * pad
        val availH = height - 2 * pad - lineHeight - (if (lineHeight > 0f) gap else 0f)
        if (availW <= 0f || availH <= 0f) return FlipBlocks(false, 0f, 0f)
        val rowW = (availW - gap) / 2
        val rowH = minOf(availH, rowW * 1.08f)
        val colH = (availH - gap) / 2
        val colW = minOf(availW, colH * 1.08f)
        return if (colH > rowH * 1.1f) FlipBlocks(true, colW, colH) else FlipBlocks(false, rowW, rowH)
    }

    /** The font size whose digits fill a block: the digits are about 0.72 of the size tall and 0.55 wide, two of them. */
    fun digitSize(blockWidth: Float, blockHeight: Float): Float = minOf(blockHeight * 0.85f, blockWidth * 0.8f)
}
