package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Draws one tile as a card: icon, value and name. Interaction is reported through the click listener. */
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
    private val clock = tile.entity == "screen.clock"
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val rect = RectF()

    init {
        isClickable = true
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

        val on = tile.state == "on"
        icon.color = if (on) 0xFFE0A100.toInt() else Palette.subtle(dark)
        tile.iconCodepoint?.let { cp ->
            if (iconFont != null) canvas.drawText(String(Character.toChars(cp)), pad, pad + icon.textSize * 0.85f, icon)
        }

        val text = if (clock) clockFormat.format(Date()) else TileText.state(tile)
        if (text.isNotEmpty()) {
            value.color = Palette.text(dark)
            value.textSize = (if (clock) 34f else 24f) * density
            val shown = TextUtils.ellipsize(text, android.text.TextPaint(value), w - 2 * pad, TextUtils.TruncateAt.END)
            canvas.drawText(shown.toString(), pad, h - pad - label.textSize * 1.4f, value)
        }

        label.color = Palette.subtle(dark)
        val name = TextUtils.ellipsize(tile.name, android.text.TextPaint(label), w - 2 * pad, TextUtils.TruncateAt.END)
        canvas.drawText(name.toString(), pad, h - pad, label)

        if (clock) postInvalidateDelayed(15_000)
    }
}
