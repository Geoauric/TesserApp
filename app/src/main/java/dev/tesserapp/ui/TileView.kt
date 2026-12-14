package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import android.graphics.Paint.Align

/** Draws one tile as a card: icon, value, history line and name; clock tiles as a dial with hands. */
class TileView(
    context: Context,
    val tile: Tile,
    private val dark: Boolean,
    private val iconFont: Typeface?,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val card = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = iconFont; textSize = 30 * density }
    private val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * density }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clock = tile.entity == "screen.clock"
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val rect = RectF()
    private val history = Sparkline.normalize(tile.history)
    private val centered = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Align.CENTER }
    private val german = Locale.getDefault().language == "de"

    /** The columns of a weather tile set to "forecast" (days) or "hourly" (hours); empty for any other tile. */
    private val columns: List<ForecastColumn> = run {
        if (tile.domain != "weather") return@run emptyList()
        val hours = Weather.hours(tile.extras)
        when {
            tile.display == "hourly" && hours.size >= 2 -> hours
            tile.display == "hourly" || tile.display == "forecast" -> Weather.days(tile.extras)
            else -> emptyList()
        }
    }

    init {
        isClickable = true
    }

    override fun dispatchSetPressed(pressed: Boolean) {
        super.dispatchSetPressed(pressed)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 12 * density
        val round = clock && ClockFace.hasHands(tile.display)

        Palette.card(tile.background, dark)?.let {
            card.color = it
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, 16 * density, 16 * density, card)
        }

        if (columns.size >= 2 && drawForecast(canvas, w, h, pad)) {
            drawPress(canvas, w, h)
            return
        }

        if (round) {
            drawClock(canvas, w, h, pad)
            postInvalidateDelayed(15_000)
            drawPress(canvas, w, h)
            return
        }

        val on = tile.state == "on"
        icon.color = if (on) 0xFFE0A100.toInt() else Palette.subtle(dark)
        val hasIcon = tile.iconCodepoint != null && iconFont != null
        if (hasIcon) {
            canvas.drawText(String(Character.toChars(tile.iconCodepoint!!)), pad, pad + icon.textSize * 0.85f, icon)
        }

        val text = if (clock) clockFormat.format(Date()) else TileText.state(tile)
        val valueSize = (if (clock) 34f else 24f) * density
        val valueBaseline = h - pad - label.textSize * 1.4f
        if (text.isNotEmpty()) {
            value.color = Palette.text(dark)
            value.textSize = valueSize
            val shown = TextUtils.ellipsize(text, TextPaint(value), w - 2 * pad, TextUtils.TruncateAt.END)
            canvas.drawText(shown.toString(), pad, valueBaseline, value)
        }

        if (history.any { it != null }) {
            // Room between the icon row and the value; on a small card the line sits beside the icon instead.
            val iconRow = pad + icon.textSize
            val top = iconRow + 6 * density
            val bottom = valueBaseline - valueSize - 6 * density
            if (bottom - top >= 28 * density) {
                drawSparkline(canvas, pad, top, w - pad, bottom)
            } else {
                val left = if (hasIcon) pad + icon.textSize + 10 * density else pad
                drawSparkline(canvas, left, pad, w - pad, pad + icon.textSize)
            }
        }

        label.color = Palette.subtle(dark)
        val name = TextUtils.ellipsize(tile.name, TextPaint(label), w - 2 * pad, TextUtils.TruncateAt.END)
        canvas.drawText(name.toString(), pad, h - pad, label)

        if (clock) postInvalidateDelayed(15_000)
        drawPress(canvas, w, h)
    }

    /**
     * The weather now (glyph, temperature, words) and a column for each of the next hours or days: its time or name,
     * the condition's glyph, the temperature (the high) and under it the low or, for hours, the chance of rain.
     * A wide card sets the weather at the left, any other on top. @return false when too little room is left for two columns.
     */
    private fun drawForecast(canvas: Canvas, w: Float, h: Float, pad: Float): Boolean {
        val d = density
        val side = ForecastLayout.side(w, h)
        val nowW = if (side) (w * 0.36f).coerceIn(100 * d, 170 * d) else w
        val areaX = if (side) pad + nowW else pad
        val areaW = w - areaX - pad
        val n = ForecastLayout.columnCount(areaW, 54 * d, columns.size)
        if (n < 2) return false

        val ink = Palette.text(dark)
        val subtle = Palette.subtle(dark)

        // The weather now.
        val temperature = tile.attrs.optDouble("temperature", Double.NaN)
        val glyph = tile.iconCodepoint ?: Weather.iconOf(tile.state)
        val heat = if (temperature.isNaN()) "–" else (if (temperature == Math.rint(temperature)) temperature.toInt().toString() else "%.1f".format(temperature)) + "°"
        val words = Weather.word(tile.state, german)
        val groupH = (if (side) 34 + 6 + 30 + 6 + 14 else 40) * d
        val top = if (side) (h - groupH) / 2 else pad
        if (iconFont != null) {
            icon.color = Weather.colorOf(tile.state)
            icon.textSize = (if (side) 34 else 40) * d
            canvas.drawText(String(Character.toChars(glyph)), pad, top + icon.textSize * 0.85f, icon)
        }
        value.color = ink
        value.textSize = (if (side) 30 else 32) * d
        label.color = subtle
        label.textSize = 13 * d
        val nowRight = pad + nowW - pad
        if (side) {
            canvas.drawText(TextUtils.ellipsize(heat, TextPaint(value), nowRight - pad, TextUtils.TruncateAt.END).toString(), pad, top + 40 * d + value.textSize * 0.8f, value)
            canvas.drawText(TextUtils.ellipsize(words, TextPaint(label), nowRight - pad, TextUtils.TruncateAt.END).toString(), pad, top + groupH, label)
        } else {
            val x = pad + 52 * d
            canvas.drawText(heat, x, top + 24 * d, value)
            canvas.drawText(TextUtils.ellipsize(words, TextPaint(label), w - x - pad, TextUtils.TruncateAt.END).toString(), x, top + 42 * d, label)
        }

        // The columns, centred in the room that is left.
        val areaTop = if (side) 0f else pad + 50 * d
        val areaH = h - areaTop - (if (side) 0f else pad)
        val colW = areaW / n
        val contentH = 78 * d
        val y0 = areaTop + (areaH - contentH) / 2
        for (i in 0 until n) {
            val c = columns[i]
            val cx = areaX + (i + 0.5f) * colW
            centered.color = subtle
            centered.textSize = 12 * d
            centered.typeface = Typeface.DEFAULT
            canvas.drawText(c.label, cx, y0 + 12 * d * 0.85f, centered)
            if (iconFont != null) {
                icon.color = Weather.colorOf(c.condition)
                icon.textSize = 24 * d
                centered.textSize = 24 * d
                centered.typeface = iconFont
                centered.color = icon.color
                canvas.drawText(String(Character.toChars(Weather.iconOf(c.condition))), cx, y0 + (12 + 6 + 24 * 0.85f) * d, centered)
                centered.typeface = Typeface.DEFAULT
            }
            centered.color = ink
            centered.textSize = 16 * d
            centered.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(c.high?.let { "%.0f°".format(it) } ?: "–", cx, y0 + (12 + 6 + 24 + 6 + 16 * 0.85f) * d, centered)
            centered.typeface = Typeface.DEFAULT
            centered.textSize = 12 * d
            val extra = when {
                c.low != null -> "%.0f°".format(c.low) to subtle
                c.chance != null && c.chance >= 30 -> "%.0f%%".format(c.chance) to Weather.colorOf("rainy")
                else -> null
            }
            extra?.let {
                centered.color = it.second
                canvas.drawText(it.first, cx, y0 + (12 + 6 + 24 + 6 + 16 + 5 + 12 * 0.85f) * d, centered)
            }
        }
        return true
    }

    private fun drawPress(canvas: Canvas, w: Float, h: Float) {
        if (!isPressed) return
        fill.color = if (dark) 0x33FFFFFF else 0x22000000
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 16 * density, 16 * density, fill)
    }

    /** The history as a line with a dot on its latest value; gaps in the data break the line. */
    private fun drawSparkline(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        if (right - left < 20 * density || bottom - top < 10 * density) return
        stroke.color = ACCENT
        stroke.strokeWidth = 2 * density
        val path = Path()
        var open = false
        var last: Pair<Float, Float>? = null
        for (point in history) {
            if (point == null) {
                open = false
                continue
            }
            val x = left + point.first * (right - left)
            val y = top + point.second * (bottom - top)
            if (open) path.lineTo(x, y) else path.moveTo(x, y)
            open = true
            last = x to y
        }
        canvas.drawPath(path, stroke)
        last?.let {
            fill.color = ACCENT
            canvas.drawCircle(it.first, it.second, 3 * density, fill)
        }
    }

    /**
     * A screen without Tessera's clock library draws the clock faces it always drew, and the editor shows
     * those for TesserApp: "analog" is the classic round clock (thin outline, four marks, black hands),
     * "dial" the dark round dial with a blue minute hand. The newer Rim face (ticks along the card's
     * outline) belongs to screens that announce `clock_library`; see ClockFace.reachToEdge.
     */
    private fun drawClock(canvas: Canvas, w: Float, h: Float, pad: Float) {
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val cx = w / 2
        val cy = h / 2
        val radius = minOf(w, h) / 2 - pad
        val classic = tile.display == "analog"
        val ink = if (classic) Palette.text(dark) else 0xFFFFFFFF.toInt()

        if (classic) {
            stroke.color = Palette.subtle(dark)
            stroke.strokeWidth = 1.2f * density
            canvas.drawCircle(cx, cy, radius, stroke)
        } else {
            fill.color = 0xFF1E1F22.toInt()
            canvas.drawCircle(cx, cy, radius, fill)
        }

        // Marks: the four quarter hours long and thick; the other hours short (a dot on the dark dial).
        for (m in 0 until 60 step 5) {
            val quarter = m % 15 == 0
            if (classic && !quarter) continue
            val (dx, dy) = ClockFace.direction(ClockFace.minuteAngle(m))
            val edge = radius - (if (classic) 3 * density else 8 * density)
            if (!classic && !quarter) {
                fill.color = 0xFF8E9096.toInt()
                canvas.drawCircle(cx + dx.toFloat() * (edge - 2 * density), cy + dy.toFloat() * (edge - 2 * density), 2.2f * density, fill)
                continue
            }
            val length = (if (classic) 9f else 12f) * density
            stroke.color = ink
            stroke.strokeWidth = (if (classic) 2f else 3.5f) * density
            canvas.drawLine(
                cx + dx.toFloat() * edge, cy + dy.toFloat() * edge,
                cx + dx.toFloat() * (edge - length), cy + dy.toFloat() * (edge - length), stroke,
            )
        }

        fun hand(angle: Double, share: Float, color: Int, width: Float) {
            val (dx, dy) = ClockFace.direction(angle)
            stroke.color = color
            stroke.strokeWidth = width * density
            canvas.drawLine(cx, cy, cx + dx.toFloat() * radius * share, cy + dy.toFloat() * radius * share, stroke)
        }
        hand(ClockFace.hourAngle(hour, minute), 0.5f, ink, 4.5f)
        hand(ClockFace.minuteAngle(minute), 0.78f, if (classic) ink else ACCENT, 3.2f)
        fill.color = if (classic) ink else ACCENT
        canvas.drawCircle(cx, cy, (if (classic) 3.5f else 5f) * density, fill)
    }

    private companion object {
        val ACCENT = 0xFF2196F3.toInt()
    }
}
