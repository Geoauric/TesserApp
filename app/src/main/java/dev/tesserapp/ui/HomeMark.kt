package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Tessera's mark: four small squares in their own colours, as the home key of the top bar. */
class HomeMark(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val colors = intArrayOf(0xFFFFA726.toInt(), 0xFF29B6F6.toInt(), 0xFF8E6BD1.toInt(), 0xFF66BB6A.toInt())

    init {
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        val gap = s * 0.1f
        val cell = (s - gap) / 2
        val radius = cell * 0.3f
        for (i in 0 until 4) {
            val x = (width - s) / 2 + (i % 2) * (cell + gap)
            val y = (height - s) / 2 + (i / 2) * (cell + gap)
            paint.color = colors[i]
            rect.set(x, y, x + cell, y + cell)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
