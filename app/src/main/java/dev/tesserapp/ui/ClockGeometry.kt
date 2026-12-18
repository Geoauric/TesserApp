package dev.tesserapp.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The pure geometry and data behind Tessera's clock faces (components/smart_display/module_clock_faces.cpp). */
object ClockGeometry {
    /** A point at [u] (0..1) along a rounded rectangle centred on (0, 0), clockwise from the top middle. */
    fun outlineAt(u: Float, hx: Float, hy: Float, r: Float): Pair<Float, Float> {
        val sx = 2 * (hx - r)
        val sy = 2 * (hy - r)
        val arc = (PI * r / 2).toFloat()
        val total = 2 * sx + 2 * sy + 4 * arc
        var d = u * total
        fun seg(len: Float): Boolean {
            if (d <= len) return true
            d -= len
            return false
        }
        val rr = max(1f, r)
        if (seg(sx / 2)) return d to -hy
        if (seg(arc)) { val a = d / rr; return (hx - r + r * sin(a)) to (-(hy - r) - r * cos(a)) }
        if (seg(sy)) return hx to (-(hy - r) + d)
        if (seg(arc)) { val a = d / rr; return (hx - r + r * cos(a)) to ((hy - r) + r * sin(a)) }
        if (seg(sx)) return ((hx - r) - d) to hy
        if (seg(arc)) { val a = d / rr; return (-(hx - r) - r * sin(a)) to ((hy - r) + r * cos(a)) }
        if (seg(sy)) return -hx to ((hy - r) - d)
        if (seg(arc)) { val a = d / rr; return (-(hx - r) - r * cos(a)) to (-(hy - r) - r * sin(a)) }
        return (min(d, sx / 2) - sx / 2) to -hy
    }

    /** How far from the centre the outline of a rounded rectangle lies along an angle (clockwise from 12 o'clock). */
    fun ringEdge(angle: Float, hx: Float, hy: Float, r: Float): Float {
        val dx = sin(angle)
        val dy = -cos(angle)
        val tx = if (abs(dx) < 1e-6f) Float.MAX_VALUE else hx / abs(dx)
        val ty = if (abs(dy) < 1e-6f) Float.MAX_VALUE else hy / abs(dy)
        val t = min(tx, ty)
        val px = t * dx
        val py = t * dy
        if (r > 0f && abs(px) > hx - r && abs(py) > hy - r) {
            // in a corner: the circle of the corner, centred (±(hx - r), ±(hy - r))
            val cx = if (px >= 0) hx - r else -(hx - r)
            val cy = if (py >= 0) hy - r else -(hy - r)
            val b = dx * cx + dy * cy
            val disc = b * b - (cx * cx + cy * cy - r * r)
            if (disc >= 0f) return b + sqrt(disc)
        }
        return t
    }

    /** Where a time of day stands on the sun face's outline: noon at the top (0), midnight at the bottom (0.5). */
    fun sunPosition(minutes: Int): Float {
        val u = (minutes / 60f - 12f) / 24f
        return u - floor(u)
    }

    /** Minutes of the day of "HH:MM", -1 when it is none. */
    fun dayMinutes(hhmm: String?): Int {
        if (hhmm == null || hhmm.length < 4) return -1
        val colon = hhmm.indexOf(':')
        if (colon < 0) return -1
        val h = hhmm.substring(0, colon).toIntOrNull() ?: return -1
        val m = hhmm.substring(colon + 1).take(2).toIntOrNull() ?: return -1
        return h * 60 + m
    }

    /** [top] laid over [bottom] with [amount] (0..255) of its strength, both opaque ARGB. */
    fun mix(top: Int, bottom: Int, amount: Int): Int {
        val a = amount.coerceIn(0, 255)
        fun ch(shift: Int) = (((top shr shift) and 0xFF) * a + ((bottom shr shift) and 0xFF) * (255 - a)) / 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun hourFraction(hour: Int, minute: Int): Float = (hour % 12) + minute / 60f
}

/** The 5 x 7 dot glyphs of the dots face and the seven segment masks of the LCD face. */
object Glyphs {
    private val FIVE_BY_SEVEN = arrayOf(
        "01110100011000110001100011000101110", "00100011000010000100001000010001110", "01110100010000100010001000100011111",
        "11111000100010000010000011000101110", "00010001100101010010111110001000010", "11111100001111000001000011000101110",
        "00110010001000011110100011000101110", "11111000010001000100010000100001000", "01110100011000101110100011000101110",
        "01110100011000101111000010001001100",
    )

    /** 35 characters, row by row, or null for a character that is no digit. */
    fun fiveBySeven(ch: Char): String? = if (ch in '0'..'9') FIVE_BY_SEVEN[ch - '0'] else null

    /** Bit 0 top, 1 upper right, 2 lower right, 3 bottom, 4 lower left, 5 upper left, 6 middle. */
    private val SEVEN = intArrayOf(0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f)
    fun sevenSegments(ch: Char): Int = if (ch in '0'..'9') SEVEN[ch - '0'] else 0
}

/** The word clock: a grid of letters with the time lit in words, to the five minutes. English, as on Tessera's screens. */
object WordClock {
    class Lit(val row: Int, val from: Int, val to: Int)

    val ROWS = arrayOf("ITLISASAMPM", "ACQUARTERDC", "TWENTYFIVEX", "HALFSTENFTO", "PASTERUNINE", "ONESIXTHREE", "FOURFIVETWO", "EIGHTELEVEN", "SEVENTWELVE", "TENSEOCLOCK")
    const val COLUMNS = 11

    // twelve, one, ... eleven
    private val HOURS = arrayOf(
        Lit(8, 5, 10), Lit(5, 0, 2), Lit(6, 8, 10), Lit(5, 6, 10), Lit(6, 0, 3), Lit(6, 4, 7),
        Lit(5, 3, 5), Lit(8, 0, 4), Lit(7, 0, 4), Lit(4, 7, 10), Lit(9, 0, 2), Lit(7, 5, 10),
    )
    private val HOUR_WORDS = arrayOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven")
    private val LEAD = arrayOf(
        "", "five past", "ten past", "quarter past", "twenty past", "twenty-five past", "half past",
        "twenty-five to", "twenty to", "quarter to", "ten to", "five to",
    )

    /** The words lit for a time (rounded down to five minutes) and the time as it is said. */
    fun lit(hour: Int, minute: Int): Pair<List<Lit>, String> {
        val five = minute / 5
        val on = mutableListOf(Lit(0, 0, 1), Lit(0, 3, 4)) // IT IS
        val next = (hour + (if (five >= 7) 1 else 0)) % 12
        val past = five in 1..6
        when (five) {
            1, 11 -> on += Lit(2, 6, 9)                          // FIVE
            2, 10 -> on += Lit(3, 5, 7)                          // TEN
            3, 9 -> { on += Lit(1, 0, 0); on += Lit(1, 2, 8) }   // A QUARTER
            4, 8 -> on += Lit(2, 0, 5)                           // TWENTY
            5, 7 -> { on += Lit(2, 0, 5); on += Lit(2, 6, 9) }   // TWENTY FIVE
            6 -> on += Lit(3, 0, 3)                              // HALF
            else -> on += Lit(9, 5, 10)                          // O'CLOCK
        }
        if (five != 0) on += if (past) Lit(4, 0, 3) else Lit(3, 9, 10) // PAST or TO
        on += HOURS[next]
        val spoken = LEAD[five] + (if (five != 0) " " else "") + HOUR_WORDS[next] + (if (five != 0) "" else " o'clock")
        return on to spoken
    }
}
