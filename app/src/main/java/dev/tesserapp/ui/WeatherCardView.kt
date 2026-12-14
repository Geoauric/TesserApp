package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Paint.Align
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The card a tap on a weather tile opens: the weather now, its facts, a key "Daily | Hourly" and under it the days
 * (rows with the range as a bar) or the next hours (the temperature as a line). Switching is local, as in Tessera's
 * firmware: nothing is sent to Home Assistant. A tap outside the card or on the cross closes it.
 */
class WeatherCardView(
    context: Context,
    private val tile: Tile,
    private val dark: Boolean,
    private val iconFont: Typeface?,
    startHourly: Boolean?,
    private val onMode: (Boolean) -> Unit,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    private val d = resources.displayMetrics.density
    private val german = Locale.getDefault().language == "de"
    private val days = Weather.days(tile.extras)
    private val hours = Weather.hours(tile.extras)
    private val canDays = days.size >= 2
    private val canHours = hours.size >= 2
    private var hourly = startHourly ?: (tile.display == "hourly")
    private val dailyKey = key(false)
    private val hourlyKey = key(true)
    private val body = ForecastBodyView(context, dark, iconFont, days, hours)

    init {
        if (hourly && !canHours) hourly = false
        if (!hourly && !canDays && canHours) hourly = true
        setBackgroundColor(0xB3000000.toInt())
        setOnClickListener { onClose() }

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true // a tap on the card itself must not close it
            background = GradientDrawable().apply {
                setColor(Palette.card("auto", dark) ?: 0xFFFFFFFF.toInt())
                cornerRadius = 20 * d
            }
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
        }
        val margin = (14 * d).toInt()
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { setMargins(margin, margin, margin, margin) })

        // Title and close.
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(text(tile.name, 18f, Palette.text(dark), bold = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(text("✕", 22f, Palette.subtle(dark)).apply {
            setPadding((14 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            setOnClickListener { onClose() }
        })
        panel.addView(header)

        // The weather now.
        val now = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        now.addView(TextView(context).apply {
            typeface = iconFont
            text = String(Character.toChars(tile.iconCodepoint ?: Weather.iconOf(tile.state)))
            textSize = 46f
            setTextColor(Weather.colorOf(tile.state))
            setPadding(0, 0, (14 * d).toInt(), 0)
        })
        val temperature = tile.attrs.optDouble("temperature", Double.NaN)
        val heat = if (temperature.isNaN()) "–" else (if (temperature == Math.rint(temperature)) temperature.toInt().toString() else "%.1f".format(temperature)) + "°"
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(text(heat, 34f, Palette.text(dark), bold = true))
        column.addView(text(Weather.word(tile.state, german), 15f, Palette.subtle(dark)))
        now.addView(column)
        panel.addView(now)
        val facts = Weather.facts(tile.attrs, german)
        if (facts.isNotEmpty()) panel.addView(text(facts, 13f, Palette.subtle(dark)).apply { setPadding(0, (6 * d).toInt(), 0, 0) })

        // The key.
        if (canDays && canHours) {
            val keys = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            keys.addView(dailyKey)
            keys.addView(hourlyKey)
            panel.addView(keys, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * d).toInt(); bottomMargin = (6 * d).toInt() })
        }
        panel.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun key(forHours: Boolean) = TextView(context).apply {
        text = Weather.keyWord(forHours, german)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding((18 * d).toInt(), (7 * d).toInt(), (18 * d).toInt(), (7 * d).toInt())
        setOnClickListener {
            if (hourly != forHours) {
                hourly = forHours
                onMode(hourly)
                refresh()
            }
        }
    }

    /** Shows the chosen view and paints the key. */
    private fun refresh() {
        body.hourly = hourly
        for ((view, selected) in listOf(dailyKey to !hourly, hourlyKey to hourly)) {
            view.setTextColor(if (selected) 0xFFFFFFFF.toInt() else Palette.subtle(dark))
            view.background = GradientDrawable().apply {
                cornerRadius = 18 * d
                if (selected) setColor(ACCENT) else setStroke((1 * d).toInt().coerceAtLeast(1), Palette.subtle(dark))
            }
        }
    }

    /** The days as rows, or the next hours as a line. */
    private class ForecastBodyView(
        context: Context,
        private val dark: Boolean,
        iconFont: Typeface?,
        private val days: List<ForecastColumn>,
        private val hours: List<ForecastColumn>,
    ) : View(context) {
        var hourly = false
            set(value) {
                field = value
                invalidate()
            }
        private val d = resources.displayMetrics.density
        private val text = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = iconFont; textAlign = Align.CENTER }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = ACCENT
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val hasGlyphs = iconFont != null

        override fun onDraw(canvas: Canvas) {
            if (hourly) drawHours(canvas) else drawDays(canvas)
        }

        private fun write(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, align: Align, bold: Boolean = false) {
            text.textSize = size * d
            text.color = color
            text.textAlign = align
            text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(value, x, y, text)
        }

        private fun drawGlyph(canvas: Canvas, condition: String, cx: Float, baseline: Float, size: Float) {
            if (!hasGlyphs) return
            glyph.textSize = size * d
            glyph.color = Weather.colorOf(condition)
            canvas.drawText(String(Character.toChars(Weather.iconOf(condition))), cx, baseline, glyph)
        }

        private fun drawDays(canvas: Canvas) {
            val rows = days.take(7)
            val highs = rows.mapNotNull { it.high }
            if (rows.isEmpty() || highs.isEmpty()) return
            val lowest = rows.mapNotNull { it.low ?: it.high }.min()
            val highest = highs.max()
            val span = max(highest - lowest, 1.0)
            val rowH = min(height / rows.size.toFloat(), 60 * d)
            val ink = Palette.text(dark)
            val subtle = Palette.subtle(dark)
            val w = width.toFloat()
            val barLeft = 52 * d + 40 * d + 46 * d
            val barRight = w - 46 * d - 50 * d
            for ((i, c) in rows.withIndex()) {
                val cy = i * rowH + rowH / 2
                write(canvas, c.label, 0f, cy + 6 * d, 16f, ink, Align.LEFT, bold = true)
                drawGlyph(canvas, c.condition, 52 * d + 18 * d, cy + 9 * d, 26f)
                val low = c.low ?: c.high
                low?.let { write(canvas, "%.0f°".format(it), barLeft - 8 * d, cy + 5 * d, 15f, subtle, Align.RIGHT) }
                // The range on one scale for all rows, so a cold day stands left of a warm one.
                fill.color = if (dark) 0x33FFFFFF else 0x1F000000
                rect.set(barLeft, cy - 3.5f * d, barRight, cy + 3.5f * d)
                canvas.drawRoundRect(rect, 4 * d, 4 * d, fill)
                if (low != null && c.high != null) {
                    val x1 = barLeft + ((low - lowest) / span).toFloat() * (barRight - barLeft)
                    val x2 = barLeft + ((c.high - lowest) / span).toFloat() * (barRight - barLeft)
                    fill.color = ACCENT
                    rect.set(x1, cy - 3.5f * d, max(x2, x1 + 7 * d), cy + 3.5f * d)
                    canvas.drawRoundRect(rect, 4 * d, 4 * d, fill)
                }
                c.high?.let { write(canvas, "%.0f°".format(it), barRight + 8 * d, cy + 6 * d, 16f, ink, Align.LEFT, bold = true) }
                c.chance?.takeIf { it >= 30 }?.let { write(canvas, "%.0f%%".format(it), w, cy + 5 * d, 13f, Weather.colorOf("rainy"), Align.RIGHT) }
            }
        }

        private fun drawHours(canvas: Canvas) {
            val points = Sparkline.normalize(hours.map { it.high })
            if (points.size < 2 || points.all { it == null }) return
            val left = 18 * d
            val right = 18 * d
            val top = 36 * d
            val bottom = 64 * d
            val plotW = width - left - right
            val plotH = height - top - bottom
            if (plotW <= 0 || plotH <= 0) return
            val step = plotW / (hours.size - 1)
            val every = max(1, ceil(46 * d / step).toInt()) // a label on every n-th point, so they never touch
            val ink = Palette.text(dark)
            val subtle = Palette.subtle(dark)

            val path = Path()
            var open = false
            val xy = points.map { p -> p?.let { (left + it.first * plotW) to (top + it.second * plotH) } }
            for (p in xy) {
                if (p == null) { open = false; continue }
                if (open) path.lineTo(p.first, p.second) else path.moveTo(p.first, p.second)
                open = true
            }
            canvas.drawPath(path, line)

            for ((i, p) in xy.withIndex()) {
                if (p == null) continue
                fill.color = ACCENT
                canvas.drawCircle(p.first, p.second, 3.5f * d, fill)
                if (i % every != 0) continue
                hours[i].high?.let { write(canvas, "%.0f°".format(it), p.first, p.second - 11 * d, 14f, ink, Align.CENTER, bold = true) }
                drawGlyph(canvas, hours[i].condition, p.first, height - 30 * d, 22f)
                write(canvas, hours[i].label, p.first, height - 6 * d, 12f, subtle, Align.CENTER)
            }
        }
    }

    private companion object {
        val ACCENT = 0xFF2196F3.toInt()
    }
}
