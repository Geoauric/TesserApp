package dev.tesserapp.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Paint.Align
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.format.DateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The room a face draws in: a clock card's size, padding and corner radius (px). */
class Room(val w: Float, val h: Float, val pad: Float, val radius: Float)

/** The colours a face draws in. */
class Tones(
    val ground: Int, val ink: Int, val soft: Int, val tick: Int, val minor: Int,
    val hand: Int, val accent: Int, val track: Int, val dark: Boolean,
) {
    companion object {
        fun of(dark: Boolean, ground: Int) = if (dark) {
            Tones(ground, 0xFFECEDEF.toInt(), 0xFF9A9DA5.toInt(), 0xFFECEDEF.toInt(), 0xFF6B6E75.toInt(), 0xFFECEDEF.toInt(), 0xFF4DA3FF.toInt(), 0xFF3A3D42.toInt(), true)
        } else {
            Tones(ground, 0xFF1B1C1F.toInt(), 0xFF5F6368.toInt(), 0xFF1B1C1F.toInt(), 0xFF9AA0A6.toInt(), 0xFF1B1C1F.toInt(), 0xFF2196F3.toInt(), 0xFFE5E7EB.toInt(), false)
        }
    }
}

/** What a screensaver face adds to the plain face: the numerals (0, 4 or 12), the seconds hand and the minute hand. */
class FaceOptions(val numerals: Int = 4, val seconds: Boolean = false, val minuteHand: Boolean = true)

/** Sunrise and sunset of today as "HH:MM", for the sun face. */
class SunTimes(val rise: String?, val set: String?)

/**
 * The clock library of Tessera (docs/CLOCK_FACES.md): thirteen faces, each drawn whole into the card of a clock tile
 * and following its shape. Written after module_clock_faces.cpp; sizes follow the room, text is the largest that fits.
 */
object ClockFaces {
    /** The tile displays this library draws. */
    val KEYS = setOf("analog", "dial", "digital", "stack", "corner", "ring", "fan", "sun", "words", "lcd", "wander", "onedot", "pride")

    /** The faces only the screensaver has (docs/SCREENSAVER.md), besides the library's. */
    val SAVER_ONLY = setOf("glass", "classic", "bauhaus")

    fun draw(
        canvas: Canvas, key: String, room: Room, tones: Tones, now: Calendar, h24: Boolean, sun: SunTimes?, density: Float, dpi: Int,
        options: FaceOptions = FaceOptions(),
    ) {
        val drawer = Drawer(canvas, room, tones, now, h24, sun, density, dpi)
        canvas.save()
        val clip = Path().apply { addRoundRect(RectF(0f, 0f, room.w, room.h), room.radius, room.radius, Path.Direction.CW) }
        canvas.clipPath(clip)
        when (key) {
            "analog" -> drawer.rim()
            "dial" -> drawer.round()
            "glass" -> drawer.rim(options.numerals, options.seconds, options.minuteHand)
            "classic" -> drawer.round(true, options.seconds, options.minuteHand)
            "bauhaus" -> drawer.bauhaus(options.seconds, options.minuteHand)
            "digital" -> drawer.dots()
            "stack" -> drawer.stack()
            "corner" -> drawer.corner()
            "ring" -> drawer.ring()
            "fan" -> drawer.fan()
            "sun" -> drawer.sun()
            "words" -> drawer.words()
            "lcd" -> drawer.lcd()
            "wander" -> drawer.wander()
            "onedot" -> drawer.oneDot()
            "pride" -> drawer.pride()
        }
        canvas.restore()
    }

    private class Drawer(
        private val canvas: Canvas,
        private val room: Room,
        private val k: Tones,
        private val now: Calendar,
        private val h24: Boolean,
        private val sunTimes: SunTimes?,
        private val d: Float,
        private val dpi: Int,
    ) {
        private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bounds = Rect()
        private val locale = Locale.getDefault()
        private val hour = now.get(Calendar.HOUR_OF_DAY)
        private val minute = now.get(Calendar.MINUTE)
        private val cx = room.w / 2
        private val cy = room.h / 2
        private val s = min(room.w, room.h)

        // ---- text and time -------------------------------------------------------------------------------------

        private fun mm(v: Float) = v * dpi / 25.4f
        private fun hoursOf() = if (h24) "%02d".format(hour) else (if (hour % 12 == 0) 12 else hour % 12).toString()
        private fun minutesOf() = "%02d".format(minute)
        private fun timeOf() = hoursOf() + ":" + minutesOf()
        private fun fmt(skeleton: String) = java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(now.time)
        private fun weekday() = fmt("EEEE")
        private fun weekdayShort() = fmt("EEE")
        private fun dayLine() = fmt("EEEEdMMMM")
        private fun dayMonth() = fmt("dMMMM")
        private fun dayShort() = weekdayShort() + " " + now.get(Calendar.DAY_OF_MONTH)
        private fun clockText(hhmm: String?): String {
            val m = ClockGeometry.dayMinutes(hhmm)
            if (m < 0) return hhmm ?: ""
            val h = m / 60
            val mi = "%02d".format(m % 60)
            return if (h24) "%02d:%s".format(h, mi) else "${if (h % 12 == 0) 12 else h % 12}:$mi ${if (h < 12) "AM" else "PM"}"
        }

        private fun setText(size: Float, bold: Boolean) {
            textP.textSize = size
            textP.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        private fun measure(text: String, size: Float, bold: Boolean = false): Float {
            setText(size, bold)
            return textP.measureText(text)
        }

        /** The height of a digit at a size. */
        private fun digitH(size: Float, bold: Boolean = true): Float {
            setText(size, bold)
            textP.getTextBounds("0", 0, 1, bounds)
            return bounds.height().toFloat()
        }

        private fun lineH(size: Float): Float {
            setText(size, false)
            val fm = textP.fontMetrics
            return fm.descent - fm.ascent
        }

        /** The largest size for which [fits] holds (it grows with the size). */
        private fun bestSize(maxSize: Float, fits: (Float) -> Boolean): Float {
            var lo = 6 * d
            var hi = max(maxSize, lo + 1)
            repeat(16) {
                val mid = (lo + hi) / 2
                if (fits(mid)) lo = mid else hi = mid
            }
            return lo
        }

        /** The largest digit size whose [text] fits a width and whose digits fit a height. */
        private fun fit(text: String, maxW: Float, maxH: Float, bold: Boolean = true): Float =
            bestSize(maxH * 1.6f + 8f) { measure(text, it, bold) <= maxW && digitH(it, bold) <= maxH }

        /** Words (a label) with their line box's top at [top]. */
        private fun words(text: String, x: Float, top: Float, w: Float, size: Float, color: Int, align: Align = Align.LEFT, bold: Boolean = false) {
            setText(size, bold)
            textP.color = color
            textP.textAlign = align
            val fm = textP.fontMetrics
            val px = when (align) { Align.CENTER -> x + w / 2; Align.RIGHT -> x + w; else -> x }
            canvas.drawText(text, px, top - fm.ascent, textP)
        }

        /** Digits with the top of their glyphs at [top]. */
        private fun digits(text: String, x: Float, top: Float, w: Float, size: Float, color: Int, align: Align = Align.LEFT, bold: Boolean = true) {
            setText(size, bold)
            textP.color = color
            textP.textAlign = align
            textP.getTextBounds("0", 0, 1, bounds)
            val px = when (align) { Align.CENTER -> x + w / 2; Align.RIGHT -> x + w; else -> x }
            canvas.drawText(text, px, top - bounds.top, textP)
        }

        /** Digits centred on a point. */
        private fun digitsMid(text: String, px: Float, py: Float, size: Float, color: Int, bold: Boolean = true) {
            digits(text, px - measure(text, size, bold) / 2, py - digitH(size, bold) / 2, measure(text, size, bold), size, color, Align.LEFT, bold)
        }

        // ---- drawing ---------------------------------------------------------------------------------------------

        private fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int, round: Boolean = true) {
            strokeP.color = color
            strokeP.strokeWidth = max(1f, w)
            strokeP.strokeCap = if (round) Paint.Cap.ROUND else Paint.Cap.BUTT
            canvas.drawLine(x1, y1, x2, y2, strokeP)
        }

        private fun dot(x: Float, y: Float, r: Float, color: Int) {
            fillP.color = color
            canvas.drawCircle(x, y, r, fillP)
        }

        private fun box(x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float = 0f) {
            fillP.color = color
            canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, fillP)
        }

        private fun tri(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, color: Int) {
            fillP.color = color
            val p = Path()
            p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.close()
            canvas.drawPath(p, fillP)
        }

        private fun hands(px: Float, py: Float, hourLen: Float, minuteLen: Float, blade: Float, minuteHand: Boolean = true) {
            val stem = max(2f, blade / 3)
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            for ((a, len, w) in listOf(Triple(ah, hourLen, blade), Triple(am, minuteLen, blade * 0.75f)).take(if (minuteHand) 2 else 1)) {
                val dx = sin(a)
                val dy = -cos(a)
                val from = max(5 * d, len * 0.18f)
                line(px, py, px + dx * from, py + dy * from, stem, k.hand)
                line(px + dx * from, py + dy * from, px + dx * len, py + dy * len, w, k.hand)
            }
            dot(px, py, blade * 0.7f, k.hand)
            dot(px, py, max(1f, blade * 0.22f), k.accent)
        }

        /** A track along the outline `inset` in from the edge, `done` (0..1) of it in `on`, the rest in `off`. */
        private fun track(inset: Float, width: Float, done: Float, on: Int, off: Int) {
            val hx = cx - inset - width / 2
            val hy = cy - inset - width / 2
            val r = max(width, room.radius - inset - width / 2)
            if (hx <= r || hy <= r) return
            val total = 4 * (hx - r) + 4 * (hy - r) + 2 * PI.toFloat() * r
            val n = max(60, (total / max(2f, 3 * d)).toInt())
            var prev = ClockGeometry.outlineAt(0f, hx, hy, r)
            for (i in 1..n) {
                val u = i / n.toFloat()
                val p = ClockGeometry.outlineAt(u, hx, hy, r)
                line(cx + prev.first, cy + prev.second, cx + p.first, cy + p.second, width, if (u <= done + 0.0001f) on else off)
                prev = p
            }
        }

        private fun angle(i: Int, of: Int) = (i * 2 * PI / of).toFloat()

        // ---- the faces -------------------------------------------------------------------------------------------

        /** The orange seconds hand of the glass and classic faces: a long thin hand with a short tail. */
        private fun secondsHand(px: Float, py: Float, length: Float) {
            val a = (now.get(Calendar.SECOND) * 2 * PI / 60).toFloat()
            val dx = sin(a); val dy = -cos(a)
            val orange = 0xFFFF6D00.toInt()
            line(px - dx * length * 0.15f, py - dy * length * 0.15f, px + dx * length, py + dy * length, max(1.5f, s * 0.008f), orange)
            dot(px, py, max(3f, s * 0.016f), orange)
        }

        /**
         * Rim (analog), and the screensaver's glass: the room is the dial; ticks follow its rounded outline, the numbers
         * stand inside them (none, 3 6 9 12, or all twelve), and the hands reach the ticks.
         */
        fun rim(numberStyle: Int = 4, seconds: Boolean = false, minuteHand: Boolean = true) {
            val m = max(5 * d, room.pad * 0.55f)
            val hx = cx - m
            val hy = cy - m
            val r = max(0f, room.radius - m * 0.8f)
            val small = s < mm(22f)
            val major = max(6 * d, s * 0.085f)
            val minorLen = max(3 * d, s * 0.035f)
            val numberHours: List<Int> = if (small) emptyList() else when (numberStyle) { 0 -> emptyList(); 12 -> (1..12).toList(); else -> listOf(3, 6, 9, 12) }
            val numeralSize = s * (if (numberStyle == 12) 0.085f else 0.11f) / 0.72f
            for (i in 0 until 60) {
                val hourMark = i % 5 == 0
                if ((small && !hourMark) || (hourMark && ((i / 5).let { if (it == 0) 12 else it }) in numberHours)) continue
                val a = angle(i, 60)
                val dx = sin(a); val dy = -cos(a)
                val e = ClockGeometry.ringEdge(a, hx, hy, r)
                val len = if (hourMark) major else minorLen
                line(cx + dx * e, cy + dy * e, cx + dx * (e - len), cy + dy * (e - len), if (hourMark) max(2f, s * 0.016f) else max(1f, s * 0.006f), if (hourMark) k.tick else k.minor, false)
            }
            for (n in numberHours) {
                val a = angle(n, 12)
                val dx = sin(a); val dy = -cos(a)
                val e = ClockGeometry.ringEdge(a, hx, hy, r)
                val t = n.toString()
                val dist = e - minorLen * 0.6f - (abs(dx) * measure(t, numeralSize, true) / 2 + abs(dy) * digitH(numeralSize) / 2) - 2 * d
                digitsMid(t, cx + dx * dist, cy + dy * dist, numeralSize, k.ink)
            }
            val inner = min(hx, hy)
            if (!small && numberStyle != 12) {
                val text = dayShort()
                val size = 13 * d
                val pw = measure(text, size) + 14 * d
                val ph = lineH(size) + 4 * d
                val y = cy + inner * 0.42f
                if (y + ph < cy + inner - major) {
                    box(cx - pw / 2, y, pw, ph, k.track, ph / 2)
                    words(text, cx - pw / 2, y + 2 * d, pw, size, k.soft, Align.CENTER)
                }
            }
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            hands(
                cx, cy, min(inner * 0.75f, (ClockGeometry.ringEdge(ah, hx, hy, r) - major) * 0.58f),
                ClockGeometry.ringEdge(am, hx, hy, r) - major * (if (numberHours.isNotEmpty()) 1.6f else 1.15f), max(4 * d, s * 0.038f), minuteHand,
            )
            if (seconds && minuteHand) secondsHand(cx, cy, ClockGeometry.ringEdge((now.get(Calendar.SECOND) * 2 * PI / 60).toFloat(), hx, hy, r) - major * 1.15f)
        }

        /** Round dial: a calm round dial, the day beside it on a wide room and under it on a tall one. */
        fun round(allNumerals: Boolean = false, seconds: Boolean = false, minuteHand: Boolean = true) {
            val w = room.w - 2 * room.pad
            val h = room.h - 2 * room.pad
            val x0 = room.pad
            val y0 = room.pad
            val side = w >= h * 1.35f
            val under = h >= w * 1.35f
            var dia = min(w, h)
            var px = x0 + w / 2
            var py = y0 + h / 2
            val labelSize = 14 * d
            val controlSize = 13 * d
            if (side) {
                val number = now.get(Calendar.DAY_OF_MONTH).toString()
                val weekday = weekday()
                val month = fmt("MMMM")
                val bigSize = fit(number, w - dia - 12 * d, h * 0.45f)
                if (w - dia - 12 * d >= measure(weekday, labelSize)) {
                    val col = max(max(measure(weekday, labelSize), measure(number, bigSize, true)), measure(month, controlSize))
                    val gx = max(0f, min(24 * d, (w - dia - col) / 2))
                    val left = x0 + (w - (dia + gx + col)) / 2
                    px = left + dia / 2
                    val total = lineH(labelSize) + digitH(bigSize) + 12 * d + lineH(controlSize)
                    val y = y0 + (h - total) / 2
                    val x = left + dia + gx
                    words(weekday, x, y, col + 2, labelSize, k.accent)
                    digits(number, x, y + lineH(labelSize) + 4 * d, col + 2, bigSize, k.ink)
                    words(month, x, y + lineH(labelSize) + digitH(bigSize) + 10 * d, col + 2, controlSize, k.soft)
                }
            } else if (under) {
                val dh = lineH(controlSize) + 12 * d
                dia = min(w, h - dh)
                py = y0 + (h - dh) / 2
                words(dayLine(), x0, py + dia / 2 + 10 * d, w, controlSize, k.soft, Align.CENTER)
            }
            val rr = dia / 2 - 1
            dot(px, py, rr, k.track)
            val small = rr < mm(10f)
            val numeralSize = rr * 0.2f / 0.72f
            for (i in 0 until 60) {
                val hourMark = i % 5 == 0
                if ((!hourMark && small) || (hourMark && !small && (allNumerals || (i / 5) % 3 == 0))) continue
                val a = angle(i, 60)
                val dx = sin(a); val dy = -cos(a)
                val ro = rr * 0.92f
                val len = if (hourMark) rr * 0.12f else rr * 0.05f
                line(px + dx * ro, py + dy * ro, px + dx * (ro - len), py + dy * (ro - len), if (hourMark) max(2f, rr * 0.035f) else max(1f, rr * 0.012f), if (hourMark) k.tick else k.minor, false)
            }
            if (!small) for (n in (if (allNumerals) (1..12).toList() else listOf(3, 6, 9, 12))) {
                val a = angle(n, 12)
                val dx = sin(a); val dy = -cos(a)
                val t = n.toString()
                val size = if (allNumerals) numeralSize * 0.85f else numeralSize
                val dist = rr * 0.92f - rr * 0.12f - 3 * d - (abs(dx) * measure(t, size, true) / 2 + abs(dy) * digitH(size) / 2)
                digitsMid(t, px + dx * dist, py + dy * dist, size, k.ink)
            }
            if (allNumerals && !side && !under && !small) { // square glass: the date in a small window at 3, as on a watch
                val t = now.get(Calendar.DAY_OF_MONTH).toString()
                val size = rr * 0.12f / 0.72f
                val bw = measure(t, size, true) + 8 * d
                val bh = digitH(size) + 8 * d
                box(px + rr * 0.5f - bw / 2, py - bh / 2, bw, bh, k.ground, 3 * d)
                digitsMid(t, px + rr * 0.5f, py, size, k.ink)
            }
            hands(px, py, rr * 0.5f, rr * 0.76f, max(4 * d, rr * 0.075f), minuteHand)
            if (seconds && minuteHand) secondsHand(px, py, rr * 0.86f)
        }

        /** Bauhaus: the whole room a grid of squares, each a circle, a half or quarter circle, a half square or stripes. */
        fun bauhaus(seconds: Boolean, minuteHand: Boolean) {
            val palette = intArrayOf(0xFFD32F2F.toInt(), 0xFFF9A825.toInt(), 0xFF1565C0.toInt(), 0xFF111111.toInt(), 0xFFEFEBE0.toInt())
            val cell = max(24 * d, s / 6f)
            val cols = max(2, (room.w / cell).toInt())
            val rows = max(2, (room.h / cell).toInt())
            val cw = room.w / cols
            val ch = room.h / rows
            val seed = now.get(Calendar.DAY_OF_YEAR) * 31 + now.get(Calendar.YEAR)
            fun pick(x: Int, y: Int, salt: Int): Int = ((((x * 73856093) xor (y * 19349663) xor (seed * 83492791) xor (salt * 2654435)) ushr 3) and 0x7FFFFFFF)
            for (y in 0 until rows) for (x in 0 until cols) {
                val x0 = x * cw
                val y0 = y * ch
                val c1 = palette[pick(x, y, 1) % palette.size]
                val c2 = palette[pick(x, y, 2) % palette.size]
                box(x0, y0, cw, ch, if (c1 == c2) palette[4] else c2)
                val rr = min(cw, ch)
                when (pick(x, y, 3) % 5) {
                    0 -> dot(x0 + cw / 2, y0 + ch / 2, rr * 0.42f, c1)
                    1 -> canvas.drawArc(RectF(x0 + cw / 2 - rr * 0.8f, y0 + ch - rr * 0.8f, x0 + cw / 2 + rr * 0.8f, y0 + ch + rr * 0.8f), 180f, 180f, true, fillP.apply { color = c1 })
                    2 -> canvas.drawArc(RectF(x0 - rr, y0 - rr, x0 + rr, y0 + rr), 0f, 90f, true, fillP.apply { color = c1 })
                    3 -> box(x0, y0, cw / 2, ch, c1)
                    else -> for (i in 0 until 3) box(x0, y0 + ch * (i * 2 + 1) / 6f - ch / 12f, cw, ch / 6f, c1)
                }
            }
            val rr = s / 2 - room.pad
            // Hands on top: white with a dark rim so they read on any square.
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            val blade = max(5 * d, s * 0.05f)
            for ((color, extra) in listOf(0xFF111111.toInt() to 4 * d, 0xFFFFFFFF.toInt() to 0f)) {
                line(cx, cy, cx + sin(ah) * rr * 0.5f, cy - cos(ah) * rr * 0.5f, blade + extra, color)
                if (minuteHand) line(cx, cy, cx + sin(am) * rr * 0.8f, cy - cos(am) * rr * 0.8f, blade * 0.75f + extra, color)
            }
            dot(cx, cy, blade * 0.8f, 0xFFFFFFFF.toInt())
            if (seconds && minuteHand) secondsHand(cx, cy, rr * 0.86f)
        }

        /** Dots: the time in a grid of dots over the whole room, the unlit dots faintly there, so the room is a display. */
        fun dots() {
            val w = room.w - 2 * room.pad
            val h = room.h - 2 * room.pad
            val hh = "%02d".format(if (h24) hour else (if (hour % 12 == 0) 12 else hour % 12))
            val mm = minutesOf()
            val c1 = min(w / 28f, h / 9f)
            val c2 = min(w / 13f, h / 17f)
            val stacked = c2 > c1 * 1.15f
            val cell = if (stacked) c2 else c1
            if (cell <= 0f) return
            val gc = max(1, (w / cell).toInt())
            val gr = max(1, (h / cell).toInt())
            val ox = room.pad + (w - gc * cell) / 2
            val oy = room.pad + (h - gr * cell) / 2
            val rad = cell * 0.36f
            val lit = BooleanArray(gc * gr)
            fun put(ch: Char, x0: Int, y0: Int) {
                val g = Glyphs.fiveBySeven(ch)
                val gw = if (ch == ':') 1 else 5
                for (y in 0 until 7) for (x in 0 until gw) {
                    val on = if (ch == ':') (y == 2 || y == 4) else (g != null && g[y * 5 + x] == '1')
                    val gx = x0 + x
                    val gy = y0 + y
                    if (on && gx in 0 until gc && gy in 0 until gr) lit[gy * gc + gx] = true
                }
            }
            val gw = if (stacked) 11 else 25
            val gh = if (stacked) 15 else 7
            val x0 = (gc - gw) / 2
            val y0 = (gr - gh) / 2
            if (stacked) {
                put(hh[0], x0, y0); put(hh[1], x0 + 6, y0); put(mm[0], x0, y0 + 8); put(mm[1], x0 + 6, y0 + 8)
            } else {
                put(hh[0], x0, y0); put(hh[1], x0 + 6, y0); put(':', x0 + 12, y0); put(mm[0], x0 + 14, y0); put(mm[1], x0 + 20, y0)
            }
            val off = ClockGeometry.mix(k.ink, k.ground, if (k.dark) 28 else 18)
            for (y in 0 until gr) for (x in 0 until gc) {
                val on = lit[y * gc + x]
                dot(ox + x * cell + cell / 2, oy + y * cell + cell / 2, if (on) rad * 1.15f else rad * 0.55f, if (on) k.ink else off)
            }
        }

        /**
         * Stack: the time as large as the room allows, centred, the date in its long form under it; the hours over the
         * minutes on a room about as tall as wide.
         */
        fun stack() {
            val w = room.w - 2 * room.pad
            val h = room.h - 2 * room.pad
            val x0 = room.pad
            val y0 = room.pad
            val hh = hoursOf()
            val mm = minutesOf()
            val line = timeOf()
            val dfSize = 14 * d
            val dl = lineH(dfSize) + 6 * d
            fun one(top: Float) = bestSize(h * 1.6f + 8f) { measure(line, it, true) <= w && digitH(it) <= h - top }
            fun two(top: Float) = bestSize(h * 1.6f + 8f) { measure("00", it, true) <= w && 2 * digitH(it) + max(2 * d, digitH(it) / 7) <= h - top }
            val sizeOne = one(0f)
            val sizeTwo = two(0f)
            val stacked = digitH(sizeTwo) > digitH(sizeOne) * 1.25f
            val withDate = if (stacked) two(dl) else one(dl)
            // The date goes under the time when the time loses at most a tenth of its size by making room for it.
            val date = withDate >= (if (stacked) sizeTwo else sizeOne) * 0.9f
            val font = if (date) withDate else if (stacked) sizeTwo else sizeOne
            val dh = digitH(font)
            val gap = if (stacked) max(2 * d, dh / 7) else 0f
            val block = if (stacked) 2 * dh + gap else dh
            val group = block + (if (date) dl else 0f)
            val y = y0 + (h - group) / 2
            if (stacked) {
                digits(hh, x0, y, w, font, k.ink, Align.CENTER)
                digits(mm, x0, y + dh + gap, w, font, k.ink, Align.CENTER)
            } else {
                digits(line, x0, y, w, font, k.ink, Align.CENTER)
            }
            if (date) {
                var text = dayLine()
                if (measure(text, dfSize) > w) text = dayShort()
                words(text, x0, y + block + 6 * d, w, dfSize, k.soft, Align.CENTER)
            }
        }

        /** Corner: a card like every other, the day where a card has its name, the time where it has its value. */
        fun corner() {
            val w = room.w - 2 * room.pad
            val h = room.h - 2 * room.pad
            val x0 = room.pad
            val y0 = room.pad
            val t = timeOf()
            val huge = h >= mm(55f)
            val big = h >= mm(32f)
            val nameSize = if (huge) 26 * d else 16 * d
            val subSize = if (huge) 20 * d else if (big) 14 * d else 12 * d
            val two = h >= lineH(nameSize) + lineH(subSize) + 16 * d + digitH(18 * d)
            val head = lineH(nameSize) + (if (two) lineH(subSize) else 0f)
            val font = fit(t, w, h - head - 8 * d)
            words(if (measure(weekday(), nameSize) <= w) weekday() else weekdayShort(), x0, y0, w, nameSize, k.accent)
            if (two) words(dayMonth(), x0, y0 + lineH(nameSize), w, subSize, k.soft)
            digits(t, x0, y0 + h - digitH(font), w, font, k.ink)
        }

        /** Ring: the hour so far as a track along the room's outline, the time and the day in its middle. */
        fun ring() {
            val tw = max(4 * d, s * 0.03f)
            val inset = max(4 * d, room.pad * 0.45f)
            val done = (minute + now.get(Calendar.SECOND) / 60f) / 60f
            track(inset, tw, done, k.accent, k.track)
            val hx = cx - inset - tw / 2
            val hy = cy - inset - tw / 2
            val r = max(tw, room.radius - inset - tw / 2)
            if (hx > r && hy > r) {
                val e = ClockGeometry.outlineAt(done, hx, hy, r)
                dot(cx + e.first, cy + e.second, tw * 0.9f, k.accent)
                dot(cx + e.first, cy + e.second, tw * 0.35f, k.ground)
            }
            val edge = max(inset + tw + 6 * d, room.pad)
            val iw = room.w - 2 * edge
            val ih = room.h - 2 * edge
            val t = timeOf()
            val dfSize = if (room.h >= mm(40f)) 18 * d else 13 * d
            val font = fit(t, iw, ih - lineH(dfSize) - 4 * d)
            val dh = digitH(font)
            val gap = 6 * d
            val total = dh + gap + lineH(dfSize)
            val y = (room.h - total) / 2
            digits(t, edge, y, iw, font, k.ink, Align.CENTER)
            var text = dayLine()
            if (measure(text, dfSize) > iw) text = dayShort()
            words(text, edge, y + dh + gap, iw, dfSize, k.soft, Align.CENTER)
        }

        /** Fan: the hour so far as a soft field that sweeps from 12 to the minute hand, into the corners. */
        fun fan() {
            val m = max(5 * d, room.pad * 0.55f)
            val hx = cx - m
            val hy = cy - m
            val r = max(0f, room.radius - m * 0.8f)
            val reach = hypot(cx, cy) + 2
            if (minute > 0) {
                val end = ClockFace.minuteAngle(minute).toFloat()
                val p = Path()
                p.moveTo(cx, cy)
                var a = 0f
                while (a < end) {
                    p.lineTo(cx + sin(a) * reach, cy - cos(a) * reach)
                    a += (PI / 90).toFloat()
                }
                p.lineTo(cx + sin(end) * reach, cy - cos(end) * reach)
                p.close()
                fillP.color = ClockGeometry.mix(k.accent, k.ground, if (k.dark) 70 else 48)
                canvas.drawPath(p, fillP)
            }
            for (i in 0 until 12) {
                val a = angle(i, 12)
                val e = ClockGeometry.ringEdge(a, hx, hy, r)
                val len = max(5 * d, s * 0.05f)
                line(cx + sin(a) * e, cy - cos(a) * e, cx + sin(a) * (e - len), cy - cos(a) * (e - len), max(2f, s * 0.014f), if (i % 3 != 0) k.minor else k.tick, false)
            }
            val inner = min(hx, hy)
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            hands(cx, cy, min(inner * 0.7f, ClockGeometry.ringEdge(ah, hx, hy, r) * 0.55f), ClockGeometry.ringEdge(am, hx, hy, r) - 4 * d, max(4 * d, s * 0.04f))
        }

        /** Sun: the outline is the whole day, noon at the top; its light part is the daylight, a sun stands at the hour. */
        fun sun() {
            val tw = max(5 * d, s * 0.045f)
            val inset = max(4 * d, room.pad * 0.45f)
            val hx = cx - inset - tw / 2
            val hy = cy - inset - tw / 2
            val r = max(tw, room.radius - inset - tw / 2)
            val rise = ClockGeometry.dayMinutes(sunTimes?.rise)
            val set = ClockGeometry.dayMinutes(sunTimes?.set)
            val sunColor = 0xFFFFB300.toInt()
            val light = ClockGeometry.mix(sunColor, k.ground, 120)
            if (hx > r && hy > r) {
                val total = 4 * (hx - r) + 4 * (hy - r) + 2 * PI.toFloat() * r
                val n = max(90, (total / max(2f, 3 * d)).toInt())
                val ur = if (rise >= 0) ClockGeometry.sunPosition(rise) else 0f
                val us = if (set >= 0) ClockGeometry.sunPosition(set) else 0f
                var prev = ClockGeometry.outlineAt(0f, hx, hy, r)
                for (i in 1..n) {
                    val u = i / n.toFloat()
                    val p = ClockGeometry.outlineAt(u, hx, hy, r)
                    val lit = rise >= 0 && set >= 0 && (u >= ur || u <= us)
                    line(cx + prev.first, cy + prev.second, cx + p.first, cy + p.second, if (lit) tw else max(2f, tw * 0.45f), if (lit) light else k.track)
                    prev = p
                }
                val at = ClockGeometry.outlineAt(ClockGeometry.sunPosition(hour * 60 + minute), hx, hy, r)
                dot(cx + at.first, cy + at.second, tw * 1.05f, k.ground)
                dot(cx + at.first, cy + at.second, tw * 0.8f, sunColor)
            }
            val edge = max(inset + tw + 8 * d, room.pad)
            val iw = room.w - 2 * edge
            val ih = room.h - 2 * edge
            val t = timeOf()
            val dfSize = if (room.h >= mm(40f)) 18 * d else 13 * d
            val setLine = if (set >= 0) (if (locale.language == "de") "Sonnenuntergang " else "Sunset ") + clockText(sunTimes?.set) else ""
            val font = fit(t, iw, ih - (if (setLine.isEmpty()) 0f else lineH(dfSize) + 4 * d))
            val dh = digitH(font)
            val gap = 6 * d
            val total = dh + (if (setLine.isEmpty()) 0f else gap + lineH(dfSize))
            val y = (room.h - total) / 2
            digits(t, edge, y, iw, font, k.ink, Align.CENTER)
            if (setLine.isNotEmpty()) words(if (measure(setLine, dfSize) <= iw) setLine else clockText(sunTimes?.set), edge, y + dh + gap, iw, dfSize, k.soft, Align.CENTER)
        }

        /** Words: a word clock; a grid of letters with the time lit in words, to the five minutes, and nothing else. */
        fun words() {
            val w = room.w - 2 * room.pad
            val h = room.h - 2 * room.pad
            val x0 = room.pad
            val y0 = room.pad
            val rows = WordClock.ROWS.size
            val cols = WordClock.COLUMNS
            val (on, spoken) = WordClock.lit(hour, minute)
            var cw = w / cols
            var ch = h / rows
            cw = min(cw, ch * 4 / 3f)
            ch = min(ch, cw * 4 / 3f)
            val off = ClockGeometry.mix(k.ink, k.ground, if (k.dark) 45 else 32)
            val letterSize = bestSize(ch * 2) { measure("W", it, true) <= cw * 0.92f && digitH(it) <= ch * 0.8f }
            if (letterSize < 7 * d) {
                // Too small for the grid: the words alone, on two lines.
                val cut = spoken.lastIndexOf(' ')
                val a = if (cut < 0) spoken else spoken.substring(0, cut)
                val b = if (cut < 0) "" else spoken.substring(cut + 1)
                val size = bestSize(h) { measure(a, it) <= w && 2 * lineH(it) <= h }
                val y = y0 + (h - 2 * lineH(size)) / 2
                words(a, x0, y, w, size, k.soft)
                words(b, x0, y + lineH(size), w, size, k.ink)
                return
            }
            val gx = x0 + (w - cols * cw) / 2
            val gy = y0 + (h - rows * ch) / 2
            for (r in 0 until rows) for (i in 0 until cols) {
                val lit = on.any { it.row == r && i in it.from..it.to }
                val letter = WordClock.ROWS[r][i].toString()
                setText(letterSize, true)
                textP.color = if (lit) k.ink else off
                textP.textAlign = Align.CENTER
                textP.getTextBounds("W", 0, 1, bounds)
                canvas.drawText(letter, gx + i * cw + cw / 2, gy + r * ch + ch / 2 - (bounds.top + bounds.bottom) / 2f, textP)
            }
        }

        /** LCD: grey-green seven segment digits with their unlit segments, and the day above them. */
        fun lcd() {
            box(0f, 0f, room.w, room.h, 0xFF9FA892.toInt())
            val on = 0xFF1E2418.toInt()
            val off = 0xFF929B85.toInt()
            val t = timeOf()
            val digitsText = (if (t.length == 4) " " else "") + t
            val pad = max(room.pad, s * 0.08f)
            val labelSize = 14 * d
            val top = room.h >= mm(16f)
            val head = if (top) lineH(labelSize) + 4 * d else 0f
            val unit = (room.w - 2 * pad) / (4 * 1.18f + 0.5f)
            val dh = min(unit * 1.75f, room.h - 2 * pad - head)
            val dw = dh / 1.75f
            val th = max(2f, dw * 0.16f)
            var x = (room.w - (4 * 1.18f * dw + 0.5f * dw)) / 2
            val y = pad + head + (room.h - 2 * pad - head - dh) / 2
            for (ch in digitsText) {
                if (ch == ':') {
                    dot(x + dw * 0.2f, y + dh * 0.3f, th * 0.55f, on)
                    dot(x + dw * 0.2f, y + dh * 0.7f, th * 0.55f, on)
                    x += dw * 0.5f
                    continue
                }
                seven(ch, x, y, dw, dh, th, on, off)
                x += dw * 1.18f
            }
            if (top) {
                val date = "%02d-%02d".format(now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.MONTH) + 1)
                words(weekdayShort(), pad, pad * 0.7f, measure(weekdayShort(), labelSize) + 2, labelSize, on)
                words(date, room.w - pad - measure(date, labelSize) - 2, pad * 0.7f, measure(date, labelSize) + 2, labelSize, on)
            }
        }

        private fun seven(ch: Char, x: Float, y: Float, w: Float, h: Float, t: Float, on: Int, off: Int) {
            val m = Glyphs.sevenSegments(ch)
            val g = t * 0.25f
            val hh = h / 2
            val seg = arrayOf(
                floatArrayOf(x + t / 2 + g, y + t / 2, x + w - t / 2 - g, y + t / 2), floatArrayOf(x + w - t / 2, y + t / 2 + g, x + w - t / 2, y + hh - g),
                floatArrayOf(x + w - t / 2, y + hh + g, x + w - t / 2, y + h - t / 2 - g), floatArrayOf(x + t / 2 + g, y + h - t / 2, x + w - t / 2 - g, y + h - t / 2),
                floatArrayOf(x + t / 2, y + hh + g, x + t / 2, y + h - t / 2 - g), floatArrayOf(x + t / 2, y + t / 2 + g, x + t / 2, y + hh - g),
                floatArrayOf(x + t / 2 + g, y + hh, x + w - t / 2 - g, y + hh),
            )
            for (i in 0 until 7) line(seg[i][0], seg[i][1], seg[i][2], seg[i][3], t, if ((m shr i) and 1 == 1) on else off, false)
        }

        /** Wandering hour: the hour itself travels along a scale of the minutes; where it stands is the minute. */
        fun wander() {
            val w = room.w
            val h = room.h
            val tall = h > w * 0.9f
            val pad = max(room.pad + 4 * d, min(w, h) * 0.08f)
            val hourText = hoursOf()
            val frac = minute / 60f
            val sf = 13 * d
            val scaleY = h - pad - lineH(sf) - 6 * d
            val roomAbove = scaleY - 14 * d - room.pad
            val numSize = fit("23", w * 0.35f, if (tall) h * 0.3f else min(h * 0.5f, roomAbove))
            if (!tall) {
                val x0 = pad
                val x1 = w - pad
                line(x0, scaleY, x1, scaleY, max(2f, 2 * d), k.tick)
                for (m in 0..60 step 5) {
                    val x = x0 + (x1 - x0) * m / 60f
                    line(x, scaleY, x, scaleY - (if (m % 15 == 0) 10 * d else 5 * d), max(1f, 2 * d), k.tick, false)
                    if (m % 15 == 0) {
                        val t = m.toString()
                        words(t, x - measure(t, sf) / 2, scaleY + 6 * d, measure(t, sf) + 2, sf, k.soft)
                    }
                }
                val x = x0 + (x1 - x0) * frac
                line(x0, scaleY, x, scaleY, max(3f, 4 * d), k.accent)
                tri(x, scaleY - 4 * d, x - 6 * d, scaleY - 12 * d, x + 6 * d, scaleY - 12 * d, k.accent)
                val tw = measure(hourText, numSize, true)
                val hx = max(room.pad, min(w - room.pad - tw, x - tw / 2))
                digits(hourText, hx, scaleY - 14 * d - digitH(numSize), tw + 2, numSize, k.ink, Align.CENTER)
                return
            }
            // Standing: an arc of 120 degrees, the hour riding it, the minutes under it.
            val ax = w / 2
            val ay = h * 0.72f
            val rr = min(w / 2 - pad, h * 0.6f)
            for (i in 0..60) {
                val a = ((-60 + i * 2) * PI / 180).toFloat()
                val dx = sin(a); val dy = -cos(a)
                val inner = if (i % 15 == 0) 0.9f else 0.95f
                line(ax + dx * rr, ay + dy * rr, ax + dx * rr * inner, ay + dy * rr * inner, if (i % 15 == 0) max(2f, 2 * d) else 1f, if (i <= minute) k.accent else k.tick, false)
            }
            val a = ((-60 + frac * 120) * PI / 180).toFloat()
            val tw = measure(hourText, numSize, true)
            digits(hourText, ax + sin(a) * rr * 0.62f - tw / 2, ay - cos(a) * rr * 0.62f - digitH(numSize) / 2, tw + 2, numSize, k.ink, Align.CENTER)
            words(":" + minutesOf(), 0f, ay + 4 * d, w, 22 * d, k.soft, Align.CENTER)
        }

        /** One dot: an empty room with one gold dot at 12 and two slim hands. */
        fun oneDot() {
            val rr = s / 2 - room.pad
            dot(cx, cy - rr * 0.82f, rr * 0.11f, 0xFFB8913A.toInt())
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            line(cx, cy, cx + sin(ah) * rr * 0.5f, cy - cos(ah) * rr * 0.5f, max(2f, rr * 0.035f), k.ink)
            line(cx, cy, cx + sin(am) * rr * 0.8f, cy - cos(am) * rr * 0.8f, max(2f, rr * 0.025f), k.ink)
            dot(cx, cy, max(2f, rr * 0.04f), k.ink)
        }

        /** Pride: the Progress Pride flag over the whole room, its stripes and its chevron, with white hands. */
        fun pride() {
            val w = room.w
            val h = room.h
            val stripes = intArrayOf(0xFFE40303.toInt(), 0xFFFF8C00.toInt(), 0xFFFFED00.toInt(), 0xFF008026.toInt(), 0xFF004DFF.toInt(), 0xFF750787.toInt())
            for (i in 0 until 6) {
                val y0 = Math.round(h * i / 6f).toFloat()
                val y1 = Math.round(h * (i + 1) / 6f).toFloat()
                box(0f, y0, w, y1 - y0 + (if (i < 5) 1 else 0), stripes[i])
            }
            // The chevron's bands, the outer first: a wedge from the hoist with its tip on the middle line.
            val wedges = arrayOf(
                Triple(0xFF000000.toInt(), -0.2521f, 0.7517f), Triple(0xFF613915.toInt(), -0.126f, 0.6257f), Triple(0xFF74D7EE.toInt(), 0f, 0.5018f),
                Triple(0xFFFFAFC8.toInt(), 0.126f, 0.3727f), Triple(0xFFFFFFFF.toInt(), 0.252f, 0.2496f),
            )
            for ((color, top, tip) in wedges) tri(0f, h * top, h * tip, cy, 0f, h * (1 - top), color)
            val white = 0xFFFFFFFF.toInt()
            val dark = 0xFF000000.toInt()
            val rr = s / 2 - room.pad
            val off = max(1f, s * 0.008f)
            val blade = max(4 * d, s * 0.045f)
            val stem = max(2f, blade / 3)
            val ah = ClockFace.hourAngle(hour, minute).toFloat()
            val am = ClockFace.minuteAngle(minute).toFloat()
            fun hand(a: Float, len: Float, w: Float, shadow: Boolean) {
                val dx = sin(a); val dy = -cos(a)
                val from = max(5 * d, len * 0.18f)
                if (shadow) {
                    line(cx + dx * from + off, cy + dy * from + off * 1.5f, cx + dx * len + off, cy + dy * len + off * 1.5f, w + 2, 0x4D000000)
                    return
                }
                line(cx, cy, cx + dx * from, cy + dy * from, stem, white)
                line(cx + dx * from, cy + dy * from, cx + dx * len, cy + dy * len, w, white)
            }
            hand(ah, rr * 0.52f, blade, true)
            hand(am, rr * 0.84f, blade * 0.75f, true)
            hand(ah, rr * 0.52f, blade, false)
            hand(am, rr * 0.84f, blade * 0.75f, false)
            dot(cx, cy, blade * 0.7f, white)
            dot(cx, cy, max(1f, blade * 0.22f), dark)
        }
    }
}
