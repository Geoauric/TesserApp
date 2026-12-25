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
import android.graphics.Rect
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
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
    private val clock24 = dev.tesserapp.device.DeviceState.clock24h.value
    private val clockFormat = SimpleDateFormat(if (clock24) "HH:mm" else "h:mm", Locale.getDefault())
    private val rect = RectF()
    private val history = Sparkline.normalize(tile.history)
    private val centered = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Align.CENTER }
    private val german = Locale.getDefault().language == "de"

    /** The columns of a weather tile set to "forecast" (days) or "hourly" (hours); empty for any other tile. */
    private val byHour = tile.domain == "weather" && tile.display == "hourly" && Weather.hours(tile.extras).size >= 2
    private val columns: List<ForecastColumn> = run {
        if (tile.domain != "weather") return@run emptyList()
        when {
            byHour -> Weather.hours(tile.extras)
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

        Palette.card(tile.background, dark)?.let {
            card.color = it
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, 16 * density, 16 * density, card)
        }

        if (columns.size >= 2 && drawForecast(canvas, w, h, pad)) {
            drawPress(canvas, w, h)
            return
        }

        // The faces of a sensor tile: "watch" (the value alone, large) and "meter" (ring, tape or bar).
        if (!clock && tile.domain != "weather" && tile.display == "watch") {
            drawWatch(canvas, w, h, pad)
            drawPress(canvas, w, h)
            return
        }
        if (!clock && tile.domain != "weather" && tile.display == "meter" && drawMeter(canvas, w, h, pad)) {
            drawPress(canvas, w, h)
            return
        }
        if (!clock && tile.domain in SENSOR_DOMAINS && tile.display != "meter") {
            drawSensor(canvas, w, h, pad)
            drawPress(canvas, w, h)
            return
        }

        if (clock && tile.display == "flip" && drawFlip(canvas, w, h, pad)) {
            postInvalidateDelayed(15_000)
            drawPress(canvas, w, h)
            return
        }

        if (clock && tile.display in ClockFaces.KEYS) {
            // The clock library: the face is drawn whole into the card (see ClockFaces).
            ClockFaces.draw(
                canvas, tile.display, Room(w, h, pad, 16 * density), Tones.of(dark, Palette.card(tile.background, dark) ?: Palette.screen(dark)),
                java.util.Calendar.getInstance(), clock24, tile.sun, density, resources.displayMetrics.densityDpi,
            )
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
     * The weather now (glyph, temperature, words) with its facts (humidity, pressure, wind) beside it where Home Assistant
     * gives them, and a column for each of the next hours or days: time or name, the condition's glyph, the temperature
     * (the high) and under it the low (days) and the chance of rain, or its amount where there is no chance. A wide card
     * sets the weather at the left, any other on top. @return false when too little room is left for two columns.
     */
    private fun drawForecast(canvas: Canvas, w: Float, h: Float, pad: Float): Boolean {
        val d = density
        val side = ForecastLayout.side(w, h)
        val ink = Palette.text(dark)
        val subtle = Palette.subtle(dark)
        val facts = Weather.factItems(tile.attrs)

        val temperature = tile.attrs.optDouble("temperature", Double.NaN)
        val glyph = tile.iconCodepoint ?: Weather.iconOf(tile.state)
        val heat = if (temperature.isNaN()) "–" else (if (temperature == Math.rint(temperature)) temperature.toInt().toString() else "%.1f".format(temperature)) + "°"
        val words = Weather.word(tile.state, german)
        value.textSize = (if (side) 30 else 32) * d
        label.textSize = 13 * d
        val mainW = minOf(maxOf(value.measureText(heat), label.measureText(words), 66 * d), 120 * d)
        val factsW = 76 * d

        // A wide card: the weather now at the left, with its facts beside it when two columns still fit.
        var showFacts = facts.isNotEmpty()
        var nowW = w
        var areaX = pad
        var areaW = w - 2 * pad
        var n = 0
        if (side) {
            for (attempt in 0..1) {
                nowW = if (showFacts) mainW + 10 * d + factsW else (w * 0.36f).coerceIn(100 * d, 170 * d)
                areaX = pad + nowW
                areaW = w - areaX - pad
                n = ForecastLayout.columnCount(areaW, 54 * d, columns.size)
                if (n >= 2 || !showFacts) break
                showFacts = false
            }
        } else {
            n = ForecastLayout.columnCount(areaW, 54 * d, columns.size)
            showFacts = showFacts && w - 2 * pad >= 52 * d + mainW + 12 * d + factsW
        }
        if (n < 2) return false

        // The weather now: its symbol in a circle tinted by the condition, the temperature and the words.
        val circleD = if (side) min(66 * d, max(40 * d, h - 2 * pad - 54 * d)) else 56 * d
        val groupH = if (side) circleD + 4 * d + 30 * d + 4 * d + 14 * d else circleD
        val top = if (side) (h - groupH) / 2 else pad
        val tint = Weather.colorOf(tile.state)
        fill.color = (tint and 0x00FFFFFF) or 0x2E000000
        canvas.drawCircle(pad + circleD / 2, top + circleD / 2, circleD / 2, fill)
        if (iconFont != null) {
            centered.typeface = iconFont
            centered.textSize = circleD * 0.64f
            centered.color = tint
            canvas.drawText(String(Character.toChars(glyph)), pad + circleD / 2, top + circleD / 2 + circleD * 0.64f * 0.34f, centered)
            centered.typeface = Typeface.DEFAULT
        }
        value.color = ink
        label.color = subtle
        if (side) {
            canvas.drawText(heat, pad, top + circleD + 4 * d + value.textSize * 0.8f, value)
            canvas.drawText(TextUtils.ellipsize(words, TextPaint(label), mainW, TextUtils.TruncateAt.END).toString(), pad, top + groupH, label)
            if (showFacts) drawFacts(canvas, facts, pad + mainW + 10 * d, 0f, h, factsW)
        } else {
            val x = pad + circleD + 12 * d
            canvas.drawText(heat, x, top + circleD / 2 + 2 * d, value)
            canvas.drawText(TextUtils.ellipsize(words, TextPaint(label), mainW, TextUtils.TruncateAt.END).toString(), x, top + circleD / 2 + 22 * d, label)
            if (showFacts) drawFacts(canvas, facts, w - pad - factsW, top - 4 * d, top + circleD, factsW)
        }

        // The columns, centred in the room that is left.
        val areaTop = if (side) 0f else pad + circleD + 6 * d
        val areaH = h - areaTop - (if (side) 0f else pad)
        val colW = areaW / n
        val shown = columns.take(n)
        val chances = shown.any { it.chance != null && (byHour || it.chance >= 30) }
        val amounts = !chances && shown.any { (it.rain ?: 0.0) >= 0.1 }
        fun rainOf(c: ForecastColumn): String? = when {
            chances -> c.chance?.let { if (byHour || it >= 30) "%.0f%%".format(it) else null }
            amounts -> c.rain?.let { if (it >= 0.1) "%.1f mm".format(it) else null }
            else -> null
        }
        var wantLow = !byHour && shown.any { it.low != null }
        var wantRain = chances || amounts
        fun need(low: Boolean, rain: Boolean) = (16 + 38 + 20 + (if (low) 15 else 0) + (if (rain) 15 else 0)) * d
        if (need(wantLow, wantRain) > areaH) wantRain = false // a short card gives up the rain first, then the low
        if (need(wantLow, wantRain) > areaH) wantLow = false
        var y = areaTop + (areaH - need(wantLow, wantRain)) / 2
        for ((i, c) in shown.withIndex()) {
            val cx = areaX + (i + 0.5f) * colW
            var line = y
            centered.color = subtle
            centered.textSize = 12 * d
            centered.typeface = Typeface.DEFAULT
            canvas.drawText(c.label, cx, line + 12 * d * 0.85f, centered)
            line += 16 * d
            if (iconFont != null) {
                centered.textSize = 34 * d
                centered.typeface = iconFont
                centered.color = Weather.colorOf(c.condition)
                canvas.drawText(String(Character.toChars(Weather.iconOf(c.condition))), cx, line + 34 * d * 0.85f, centered)
                centered.typeface = Typeface.DEFAULT
            }
            line += 38 * d
            centered.color = ink
            centered.textSize = 16 * d
            centered.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(c.high?.let { "%.0f°".format(it) } ?: "–", cx, line + 16 * d * 0.85f, centered)
            centered.typeface = Typeface.DEFAULT
            line += 20 * d
            centered.textSize = 12 * d
            if (wantLow) {
                centered.color = subtle
                c.low?.let { canvas.drawText("%.0f°".format(it), cx, line + 12 * d * 0.85f, centered) }
                line += 15 * d
            }
            if (wantRain) {
                centered.color = Weather.colorOf("rainy")
                rainOf(c)?.let { canvas.drawText(it, cx, line + 12 * d * 0.85f, centered) }
            }
        }
        return true
    }

    /** One line per fact, a small glyph and its text, centred vertically between [top] and [bottom]. */
    private fun drawFacts(canvas: Canvas, facts: List<Pair<Int, String>>, x: Float, top: Float, bottom: Float, width: Float) {
        val d = density
        val lineH = 22 * d
        var y = top + ((bottom - top) - lineH * facts.size) / 2
        label.textSize = 12 * d
        label.color = Palette.text(dark)
        for ((codepoint, text) in facts) {
            if (iconFont != null) {
                icon.color = Palette.subtle(dark)
                icon.textSize = 16 * d
                canvas.drawText(String(Character.toChars(codepoint)), x, y + 16 * d * 0.85f, icon)
            }
            val shown = TextUtils.ellipsize(text, TextPaint(label), width - 20 * d, TextUtils.TruncateAt.END)
            canvas.drawText(shown.toString(), x + 20 * d, y + 14 * d, label)
            y += lineH
        }
    }

    /**
     * A flip clock: the hours and the minutes on two dark blocks with a seam through the middle, and under them one line
     * with the weekday and the date. The blocks take the shape of the card, side by side or stacked, and the largest
     * digits that fit. @return false when the card is too small for blocks.
     */
    private fun drawFlip(canvas: Canvas, w: Float, h: Float, pad: Float): Boolean {
        val d = density
        val now = java.util.Calendar.getInstance()
        val gap = 6 * d
        var lineH = 22 * d
        var blocks = FlipLayout.blocks(w, h, pad, gap, lineH)
        if (blocks.height < 36 * d) { // too little room for a date: blocks only
            lineH = 0f
            blocks = FlipLayout.blocks(w, h, pad, gap, lineH)
        }
        if (blocks.height < 24 * d || blocks.width < 24 * d) return false

        val hour = now.get(java.util.Calendar.HOUR_OF_DAY)
        val shownHour = if (clock24) "%02d".format(hour) else (if (hour % 12 == 0) 12 else hour % 12).toString()
        val minute = "%02d".format(now.get(java.util.Calendar.MINUTE))
        val ampm = if (clock24) "" else DateFormatSymbols.getInstance().amPmStrings[if (hour < 12) 0 else 1]

        val total = (if (blocks.stacked) 2 * blocks.height + gap else blocks.height) + (if (lineH > 0f) gap + lineH else 0f)
        val groupW = if (blocks.stacked) blocks.width else 2 * blocks.width + gap
        val x0 = (w - groupW) / 2
        val y0 = (h - total) / 2
        val dark = this.dark
        val cardColor = Palette.card(tile.background, dark) ?: Palette.screen(dark)
        val blockColor = if (dark) 0xFF3A3D42.toInt() else 0xFF2B2D31.toInt()
        val digitSize = FlipLayout.digitSize(blocks.width, blocks.height)
        val bounds = Rect()

        for (b in 0..1) {
            val x = if (blocks.stacked) x0 else x0 + b * (blocks.width + gap)
            val y = if (blocks.stacked) y0 + b * (blocks.height + gap) else y0
            fill.color = blockColor
            rect.set(x, y, x + blocks.width, y + blocks.height)
            canvas.drawRoundRect(rect, blocks.height / 9, blocks.height / 9, fill)
            // The digits are centred by the box their glyphs fill, not by the font's line, which sits too low.
            val text = if (b == 0) shownHour else minute
            centered.typeface = Typeface.DEFAULT_BOLD
            centered.textSize = digitSize
            centered.color = 0xFFF5F5F5.toInt()
            centered.getTextBounds(text, 0, text.length, bounds)
            val baseline = y + blocks.height / 2 - (bounds.top + bounds.bottom) / 2f
            canvas.drawText(text, x + blocks.width / 2, baseline, centered)
            if (b == 1 && ampm.isNotEmpty()) { // AM or PM in the corner of the minutes block
                centered.typeface = Typeface.DEFAULT
                centered.textSize = maxOf(10 * d, blocks.height / 8)
                centered.color = 0xFFBDBDBD.toInt()
                centered.textAlign = Align.RIGHT
                canvas.drawText(ampm, x + blocks.width - 8 * d, y + blocks.height - 8 * d, centered)
                centered.textAlign = Align.CENTER
            }
            // The seam: the card's own colour, so the block looks cut in two.
            fill.color = cardColor
            val seam = maxOf(1f, blocks.height / 45)
            canvas.drawRect(x, y + blocks.height / 2 - seam / 2, x + blocks.width, y + blocks.height / 2 + seam / 2, fill)
        }
        if (lineH > 0f) {
            // Long form when it fits ("Monday, 15 December"), else short ("Mon 15 Dec").
            val long = SimpleDateFormat("EEEE, d. MMMM", Locale.getDefault()).format(now.time)
            val short = SimpleDateFormat("EEE d. MMM", Locale.getDefault()).format(now.time)
            centered.typeface = Typeface.DEFAULT
            centered.textSize = 15 * d
            centered.color = Palette.subtle(dark)
            val line = if (centered.measureText(long) <= w - 2 * pad) long else short
            centered.getTextBounds(line, 0, line.length, bounds)
            val lineTop = y0 + total - lineH
            canvas.drawText(line, w / 2, lineTop + lineH / 2 - (bounds.top + bounds.bottom) / 2f, centered)
        }
        return true
    }

    /** The unit of a sensor ("%", "°C"), or empty. */
    private fun unitOf(): String = tile.attrs.optString("unit_of_measurement")

    /** The largest bold size at which a number and its smaller unit fit a width and the number's digits a height. */
    private fun fitNumber(number: String, unit: String, maxW: Float, maxH: Float): Float {
        var lo = 10 * density
        var hi = maxH * 1.6f + 1
        repeat(14) {
            val mid = (lo + hi) / 2
            value.textSize = mid
            val nw = value.measureText(number)
            label.textSize = mid * 0.4f
            val uw = if (unit.isEmpty()) 0f else label.measureText(unit) + 4 * density
            if (nw + uw <= maxW && mid * 0.72f <= maxH) lo = mid else hi = mid
        }
        return lo
    }

    /** A tile's icon in a circle tinted by what the sensor measures, centred on a point. */
    private fun drawIconCircle(canvas: Canvas, cx: Float, cy: Float, diameter: Float) {
        val codepoint = tile.iconCodepoint ?: return
        if (iconFont == null) return
        val tint = Palette.iconColor(tile.attrs.optString("device_class"), dark)
        fill.color = (tint and 0x00FFFFFF) or 0x2E000000
        canvas.drawCircle(cx, cy, diameter / 2, fill)
        centered.typeface = iconFont
        centered.textSize = diameter * 0.6f
        centered.color = tint
        canvas.drawText(String(Character.toChars(codepoint)), cx, cy + diameter * 0.6f * 0.34f, centered)
        centered.typeface = Typeface.DEFAULT
    }

    /** The header row of a sensor tile: the icon in its circle and the name beside it. @return the circle's height. */
    private fun drawTileHeader(canvas: Canvas, w: Float, pad: Float, circle: Float): Float {
        val d = density
        var x = pad
        if (iconFont != null && tile.iconCodepoint != null) {
            drawIconCircle(canvas, pad + circle / 2, pad + circle / 2, circle)
            x += circle + 8 * d
        }
        label.typeface = Typeface.DEFAULT_BOLD
        label.textSize = max(14 * d, circle * 0.38f)
        label.color = Palette.text(dark)
        val name = TextUtils.ellipsize(tile.name, TextPaint(label), w - x - pad, TextUtils.TruncateAt.END)
        canvas.drawText(name.toString(), x, pad + circle / 2 + label.textSize * 0.35f, label)
        label.typeface = Typeface.DEFAULT
        return circle
    }

    /**
     * The standard sensor tile, in Tessera's design: the icon in a tinted circle and the name beside it, the value under
     * them with its unit at the right; a wide tile puts the icon at the left, the name over the value beside it, and the
     * history (the graph face) in the other half. Without a history there is just the value.
     */
    private fun drawSensor(canvas: Canvas, w: Float, h: Float, pad: Float) {
        val d = density
        val number = if (tile.state == "unavailable" || tile.state == "unknown") "–" else tile.state
        val unit = unitOf()
        val hasHistory = history.any { it != null }
        if (w >= h * 1.8f) {
            val circle = minOf(h - 2 * pad, 56 * d)
            val cy = h / 2
            drawIconCircle(canvas, pad + circle / 2, cy, circle)
            val x = if (tile.iconCodepoint != null && iconFont != null) pad + circle + 12 * d else pad
            val room = (if (hasHistory) w * 0.5f else w) - x - pad
            label.typeface = Typeface.DEFAULT_BOLD
            label.textSize = 15 * d
            label.color = Palette.text(dark)
            canvas.drawText(TextUtils.ellipsize(tile.name, TextPaint(label), room, TextUtils.TruncateAt.END).toString(), x, cy - 4 * d, label)
            label.typeface = Typeface.DEFAULT
            value.textSize = 22 * d
            value.color = Palette.text(dark)
            val text = if (unit.isEmpty()) number else "$number $unit"
            canvas.drawText(TextUtils.ellipsize(text, TextPaint(value), room, TextUtils.TruncateAt.END).toString(), x, cy + 24 * d, value)
            if (hasHistory) drawSparkline(canvas, w * 0.52f, pad + 4 * d, w - pad, h - pad - 4 * d)
            return
        }
        val head = drawTileHeader(canvas, w, pad, (h * 0.22f).coerceIn(28 * d, 44 * d))
        val top = pad + head + 6 * d
        val availH = h - top - pad
        val size = fitNumber(number, unit, w - 2 * pad, minOf(availH * (if (hasHistory) 0.45f else 0.8f), 40 * d))
        value.textSize = size
        value.color = Palette.text(dark)
        val baseline = if (hasHistory) h - pad - 2 * d else top + availH / 2 + size * 0.36f
        canvas.drawText(number, pad, baseline, value)
        if (unit.isNotEmpty()) {
            label.textSize = size * 0.4f
            label.color = Palette.subtle(dark)
            canvas.drawText(unit, w - pad - label.measureText(unit), baseline, label)
        }
        label.textSize = 14 * d
        if (hasHistory) {
            val chartBottom = baseline - size * 0.72f - 8 * d
            if (chartBottom - top >= 24 * d) drawSparkline(canvas, pad, top, w - pad, chartBottom)
        }
    }

    /** Watch: the icon and the name on top, under them the value as large as the tile allows, its unit small at the right. */
    private fun drawWatch(canvas: Canvas, w: Float, h: Float, pad: Float) {
        val d = density
        val number = if (tile.state == "unavailable" || tile.state == "unknown") "–" else tile.state
        val unit = unitOf()
        // Large icon even where the value gets smaller for it.
        val head = drawTileHeader(canvas, w, pad, (h * 0.32f).coerceIn(36 * d, 60 * d))
        val top = pad + head + 4 * d
        val availH = h - top - pad
        val size = fitNumber(number, unit, w - 2 * pad, availH * 0.9f)
        value.textSize = size
        value.color = Palette.text(dark)
        val baseline = top + availH / 2 + size * 0.36f
        canvas.drawText(number, pad, baseline, value)
        if (unit.isNotEmpty()) {
            label.textSize = size * 0.4f
            label.color = Palette.subtle(dark)
            canvas.drawText(unit, w - pad - label.measureText(unit), baseline, label)
        }
        label.textSize = 14 * d
    }

    /**
     * Meter (docs/METER.md): the value against a range, as a ring open at the bottom, a tape with a pointer or a bar of
     * cells, in the colour its thresholds give. @return false when the value is no number (the plain tile is drawn).
     */
    private fun drawMeter(canvas: Canvas, w: Float, h: Float, pad: Float): Boolean {
        val d = density
        val amount = tile.state.toDoubleOrNull() ?: return false
        val m = Meters.of(tile)
        val unit = unitOf()
        val color = Meters.colorAt(m, amount)
        val frac = Meters.fraction(m, amount)
        val track = if (dark) 0x33FFFFFF else 0x1F000000
        val ink = Palette.text(dark)
        val subtle = Palette.subtle(dark)
        val number = tile.state
        label.textSize = 13 * d
        label.color = subtle
        val name = TextUtils.ellipsize(tile.name, TextPaint(label), w - 2 * pad, TextUtils.TruncateAt.END).toString()
        when (m.look) {
            "tape" -> {
                val size = minOf(h * 0.3f, 40 * d)
                canvas.drawText(name.uppercase(), pad, pad + 12 * d, label)
                value.textSize = size
                value.color = ink
                canvas.drawText(number, pad, pad + 16 * d + size * 0.85f, value)
                label.textSize = size * 0.4f
                canvas.drawText(unit, pad + value.measureText(number) + 4 * d, pad + 16 * d + size * 0.85f, label)
                // The ruler: a hairline with marks every 2.5 %, longer every 10 %, a pointer at the value.
                val y = h - pad - 8 * d
                val x0 = pad
                val x1 = w - pad
                for (i in 0..40) {
                    val x = x0 + (x1 - x0) * i / 40f
                    val len = if (i % 4 == 0) 12 * d else 6 * d
                    stroke.color = if (i % 4 == 0) ink else subtle
                    stroke.strokeWidth = max(1f, d)
                    stroke.strokeCap = Paint.Cap.BUTT
                    canvas.drawLine(x, y, x, y - len, stroke)
                }
                val px = x0 + (x1 - x0) * frac
                fill.color = color
                val tri = Path()
                tri.moveTo(px, y - 14 * d)
                tri.lineTo(px - 6 * d, y - 26 * d)
                tri.lineTo(px + 6 * d, y - 26 * d)
                tri.close()
                canvas.drawPath(tri, fill)
                stroke.strokeCap = Paint.Cap.ROUND
            }
            "bar" -> {
                val size = minOf(h * 0.28f, 34 * d)
                value.textSize = size
                value.color = ink
                canvas.drawText(number, pad, pad + size * 0.85f, value)
                label.textSize = size * 0.4f
                canvas.drawText(unit, pad + value.measureText(number) + 4 * d, pad + size * 0.85f, label)
                label.textSize = 13 * d
                val nameWidth = label.measureText(name)
                canvas.drawText(name, w - pad - nameWidth, pad + size * 0.85f, label)
                // A row of narrow cells, lit up to the value; with segments, that many cells.
                val count = if (m.segments > 1) m.segments else max(6, ((w - 2 * pad) / (11 * d)).toInt())
                val gap = if (m.segments > 1) 4 * d else 3 * d
                val cellW = ((w - 2 * pad) - gap * (count - 1)) / count
                val cellH = minOf(h * 0.3f, 36 * d)
                val top = h - pad - cellH
                val lit = Meters.litCells(m, amount, count)
                for (i in 0 until count) {
                    fill.color = if (i < lit) Meters.cellColor(m, i, count) else track
                    val x = pad + i * (cellW + gap)
                    rect.set(x, top, x + cellW, top + cellH)
                    canvas.drawRoundRect(rect, cellW / 3, cellW / 3, fill)
                }
            }
            else -> {
                // Ring: three quarters of a circle, open at the bottom, the value in the opening, the icon in the middle.
                val nameSpace = 20 * d
                val rd = minOf(w - 2 * pad, h - 2 * pad - nameSpace) / 2
                val sw = max(6 * d, rd * 0.16f)
                val cx = w / 2
                val cy = pad + rd
                val arc = RectF(cx - rd + sw / 2, cy - rd + sw / 2, cx + rd - sw / 2, cy + rd - sw / 2)
                stroke.strokeWidth = sw
                stroke.color = track
                stroke.strokeCap = Paint.Cap.ROUND
                canvas.drawArc(arc, 135f, 270f, false, stroke)
                if (m.segments > 1) {
                    val cell = 270f / m.segments
                    val lit = Meters.litCells(m, amount, m.segments)
                    stroke.strokeCap = Paint.Cap.BUTT
                    for (i in 0 until lit) {
                        stroke.color = Meters.cellColor(m, i, m.segments)
                        canvas.drawArc(arc, 135f + i * cell + 1.5f, cell - 3f, false, stroke)
                    }
                    stroke.strokeCap = Paint.Cap.ROUND
                } else if (frac > 0f) {
                    stroke.color = color
                    canvas.drawArc(arc, 135f, 270f * frac, false, stroke)
                }
                tile.iconCodepoint?.let { cp ->
                    if (iconFont != null) {
                        fill.color = (color and 0x00FFFFFF) or 0x33000000
                        canvas.drawCircle(cx, cy - rd * 0.12f, rd * 0.36f, fill)
                        icon.color = color
                        icon.textSize = rd * 0.4f
                        centered.typeface = iconFont
                        centered.textSize = rd * 0.4f
                        centered.color = color
                        canvas.drawText(String(Character.toChars(cp)), cx, cy - rd * 0.12f + rd * 0.14f, centered)
                        centered.typeface = Typeface.DEFAULT
                    }
                }
                val size = rd * 0.36f
                value.textSize = size
                value.color = ink
                label.textSize = size * 0.45f
                val nw = value.measureText(number)
                val uw = if (unit.isEmpty()) 0f else label.measureText(unit) + 3 * d
                val vy = cy + rd * 0.72f
                canvas.drawText(number, cx - (nw + uw) / 2, vy, value)
                if (unit.isNotEmpty()) canvas.drawText(unit, cx - (nw + uw) / 2 + nw + 3 * d, vy, label)
                label.textSize = 13 * d
                canvas.drawText(name, (w - label.measureText(name)) / 2, h - pad, label)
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
        if (history.all { it != null }) { // no gaps: a soft area under the line
            val first = history.first()!!
            val firstX = left + first.first * (right - left)
            val area = Path(path)
            area.lineTo(last!!.first, bottom)
            area.lineTo(firstX, bottom)
            area.close()
            fill.color = (ACCENT and 0x00FFFFFF) or 0x30000000
            canvas.drawPath(area, fill)
        }
        canvas.drawPath(path, stroke)
        last?.let {
            fill.color = ACCENT
            canvas.drawCircle(it.first, it.second, 3 * density, fill)
        }
    }

    private companion object {
        val SENSOR_DOMAINS = setOf("sensor", "number", "input_number")
        val ACCENT = 0xFF2196F3.toInt()
    }
}
