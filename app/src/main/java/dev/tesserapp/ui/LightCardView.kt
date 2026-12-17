package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.tesserapp.net.HaActions
import dev.tesserapp.net.HaCall
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The card a long press opens on a light: its power key, the brightness as a slider and, for a light with a colour
 * temperature, a second slider for that. Every move of a slider goes to Home Assistant (at most four a second while
 * the finger is down, and a last one when it lifts); the card does not take Home Assistant's answers for a moment
 * after a touch, so the slider does not jump back under the finger. A tap outside the card, or the cross, closes it.
 */
class LightCardView(
    context: Context,
    private var tile: Tile,
    private val dark: Boolean,
    private val iconFont: Typeface?,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    private val d = resources.displayMetrics.density
    private val german = Locale.getDefault().language == "de"
    private var holdUntil = 0L
    private var lastSent = 0L

    private val title = label(tile.name, 18f, Palette.text(dark), bold = true)
    private val power = TextView(context).apply {
        typeface = iconFont
        text = String(Character.toChars(0xF0425))
        textSize = 26f
        gravity = Gravity.CENTER
        setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
        setOnClickListener {
            val on = Lights.of(tile).on
            HaActions.call(HaCall(if (on) "light.turn_off" else "light.turn_on", listOf("entity_id" to tile.entity)))
        }
    }
    private val value = label("", 46f, Palette.text(dark), bold = true).apply { gravity = Gravity.CENTER }
    private val brightnessLabel = label(if (german) "Helligkeit" else "Brightness", 14f, Palette.subtle(dark))
    private val brightness = SliderView(context, dark, 0, 100) { v, last -> sendBrightness(v, last) }
    private val temperatureLabel = label("", 14f, Palette.subtle(dark))
    private var temperature: SliderView? = null

    init {
        setBackgroundColor(0xB3000000.toInt())
        setOnClickListener { onClose() }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true // a tap on the card itself must not close it
            background = GradientDrawable().apply {
                setColor(Palette.card("auto", dark) ?: 0xFFFFFFFF.toInt())
                cornerRadius = 20 * d
            }
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (20 * d).toInt())
        }
        val margin = (14 * d).toInt()
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { setMargins(margin, margin, margin, margin) })

        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(power)
        header.addView(label("✕", 22f, Palette.subtle(dark)).apply {
            setPadding((14 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            setOnClickListener { onClose() }
        })
        panel.addView(header)
        panel.addView(value, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })

        val info = Lights.of(tile)
        if (info.dimmable) {
            panel.addView(brightnessLabel, space(top = 12))
            panel.addView(brightness, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * d).toInt()).apply { topMargin = (6 * d).toInt() })
        }
        info.kelvinRange?.let { range ->
            temperature = SliderView(context, dark, range.first, range.last) { v, last -> sendTemperature(v, last) }
            panel.addView(temperatureLabel, space(top = 16))
            panel.addView(temperature, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * d).toInt()).apply { topMargin = (6 * d).toInt() })
        }
        refresh()
    }

    /** A new state of the light from Home Assistant. */
    fun update(newTile: Tile) {
        tile = newTile
        if (System.nanoTime() / 1_000_000 >= holdUntil) refresh()
    }

    private fun refresh() {
        val info = Lights.of(tile)
        title.text = tile.name
        power.setTextColor(if (info.on) ACCENT else Palette.subtle(dark))
        value.text = when {
            !info.on -> if (german) "Aus" else "Off"
            info.dimmable -> "${info.percent} %"
            else -> if (german) "An" else "On"
        }
        if (!brightness.dragging) brightness.value = info.percent
        temperature?.let { slider ->
            info.kelvin?.let { if (!slider.dragging) slider.value = it }
            temperatureLabel.text = (if (german) "Farbtemperatur" else "Color temperature") + (info.kelvin?.let { "  ·  $it K" } ?: "")
        }
    }

    private fun sendBrightness(percent: Int, last: Boolean) {
        holdUntil = nowMillis() + HOLD_MILLIS
        value.text = "$percent %"
        if (!last && nowMillis() - lastSent < 250) return
        lastSent = nowMillis()
        val call = if (last && percent == 0) HaCall("light.turn_off", listOf("entity_id" to tile.entity))
        else HaCall("light.turn_on", listOf("entity_id" to tile.entity, "brightness_pct" to percent.toString()))
        HaActions.call(call)
    }

    private fun sendTemperature(kelvin: Int, last: Boolean) {
        holdUntil = nowMillis() + HOLD_MILLIS
        temperatureLabel.text = (if (german) "Farbtemperatur" else "Color temperature") + "  ·  $kelvin K"
        if (!last && nowMillis() - lastSent < 250) return
        lastSent = nowMillis()
        HaActions.call(HaCall("light.turn_on", listOf("entity_id" to tile.entity, "color_temp_kelvin" to kelvin.toString())))
    }

    private fun nowMillis() = System.nanoTime() / 1_000_000

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun space(top: Int) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (top * d).toInt() }

    private companion object {
        val ACCENT = 0xFF2196F3.toInt()
        const val HOLD_MILLIS = 2_000L
    }
}

/** A horizontal slider drawn as a filled bar; it reports every move with whether the finger has lifted. */
class SliderView(
    context: Context,
    private val dark: Boolean,
    private val min: Int,
    private val max: Int,
    private val onChange: (value: Int, last: Boolean) -> Unit,
) : View(context) {
    var value: Int = min
        set(v) {
            field = v.coerceIn(min, max)
            invalidate()
        }
    var dragging = false
        private set
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2196F3.toInt() }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = 14 * d
        track.color = if (dark) 0x33FFFFFF else 0x1F000000
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, track)
        val x = if (max > min) w * (value - min) / (max - min) else 0f
        if (x > 0f) {
            canvas.save()
            canvas.clipRect(0f, 0f, x, h)
            canvas.drawRoundRect(rect, r, r, fill) // clipped, so the bar keeps its round left end and a straight right edge
            canvas.restore()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                move(event.x, false)
            }
            MotionEvent.ACTION_MOVE -> move(event.x, false)
            MotionEvent.ACTION_UP -> {
                move(event.x, true)
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun move(x: Float, last: Boolean) {
        if (width <= 0) return
        value = (min + (x.coerceIn(0f, width.toFloat()) / width * (max - min)).roundToInt())
        onChange(value, last)
    }
}
