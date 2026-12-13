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
