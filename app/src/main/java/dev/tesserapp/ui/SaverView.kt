package dev.tesserapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.tesserapp.device.DeviceState
import dev.tesserapp.device.SaverMessage
import dev.tesserapp.net.PictureClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.sqrt

/**
 * The screensaver (docs/SCREENSAVER.md): over everything while the screen is in standby, it shows what Tessera asks
 * for: the clock (digital or one of the faces), the cover of the music playing, a camera or the photos. A touch ends it;
 * the one that wakes the screen does nothing else (MainActivity).
 */
class SaverView(context: Context) : FrameLayout(context) {
    private val ui = Handler(Looper.getMainLooper())
    private val clock = SaverClockView(context)
    private val picture = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setBackgroundColor(Color.BLACK)
    }
    private val title = TextView(context).apply { setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setShadowLayer(6f, 0f, 2f, Color.BLACK) }
    private val sub = TextView(context).apply { setTextColor(0xFFDDDDDD.toInt()); textSize = 14f; setShadowLayer(6f, 0f, 2f, Color.BLACK) }
    private val words = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val d = resources.displayMetrics.density
        setPadding((16 * d).toInt(), 0, (16 * d).toInt(), (20 * d).toInt())
        addView(title)
        addView(sub)
    }
    private var current: SaverMessage? = null
    private var shownMark: String? = null

    /** A camera's picture goes stale: ask again every so often while it shows. */
    private val refresh = object : Runnable {
        override fun run() {
            current?.takeIf { it.kind == "camera" }?.let { askPicture(it) }
            ui.postDelayed(this, CAMERA_MILLIS)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(clock, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(picture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        visibility = GONE
        isClickable = true // the screensaver takes the touch that ends it
    }

    /** Shows what the screensaver should show now, or nothing. */
    fun show(message: SaverMessage?) {
        ui.removeCallbacks(refresh)
        val before = current
        current = message
        if (message == null) {
            visibility = GONE
            return
        }
        visibility = VISIBLE
        when (message.kind) {
            "clock" -> {
                clock.visibility = VISIBLE
                picture.visibility = GONE
                words.visibility = GONE
                clock.message = message
                clock.invalidate()
            }
            "media", "camera", "photos" -> {
                clock.visibility = GONE
                picture.visibility = VISIBLE
                words.visibility = VISIBLE
                title.text = if (message.kind == "media") message.title else message.name
                sub.text = if (message.kind == "media") message.extras?.optString("artist").orEmpty() else ""
                sub.visibility = if (sub.text.isEmpty()) GONE else VISIBLE
                val mark = message.extras?.optString("pic").orEmpty()
                when {
                    message.kind == "camera" -> {
                        if (before?.kind != "camera" || before.entity != message.entity) askPicture(message)
                        ui.postDelayed(refresh, CAMERA_MILLIS)
                    }
                    mark != shownMark || picture.drawable == null || before?.kind != message.kind -> {
                        shownMark = mark
                        askPicture(message)
                    }
                }
            }
            else -> visibility = GONE
        }
    }

    override fun onDetachedFromWindow() {
        ui.removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    /** The question of docs/PICTURES.md for the whole glass: where from (cover, camera or photos), how large, what formats. */
    private fun askPicture(m: SaverMessage) {
        if (width == 0 || height == 0) {
            post { current?.let { askPicture(it) } }
            return
        }
        // The add-on paints within 1024 on a side and 1310720 bytes (2 per pixel); the picture is scaled up to the glass.
        var w = width.toDouble()
        var h = height.toDouble()
        val scale = minOf(1.0, 1024.0 / maxOf(w, h), sqrt(1_310_720.0 / (2 * w * h)))
        w = (w * scale).toInt().coerceAtLeast(16).toDouble()
        h = (h * scale).toInt().coerceAtLeast(16).toDouble()
        val source = when (m.kind) {
            "media" -> "cover:${m.entity}"
            "camera" -> "camera:${m.entity}"
            else -> "photos:"
        }
        val box = JSONArray().put(w.toInt()).put(h.toInt())
        val question = JSONObject()
            .put("o", "saver")
            .put("src", JSONArray().put(source))
            .put("box", box)
            .put("at", JSONArray().put(JSONArray().put(0).put(0).put(w.toInt()).put(h.toInt()).put(0).put(0)))
            .put("fit", JSONArray().put("saver"))
            .put("bg", JSONArray().put("000000"))
            .put("look", "d")
            .put("fmt", JSONArray().put("jpeg").put("bmp24").put("bmp8"))
        if (m.kind != "photos") question.put("for", m.entity)
        PictureClient.ask(question) { link ->
            if (link.isNotEmpty()) {
                Thread {
                    val bitmap = PictureClient.fetch(link)
                    if (bitmap != null) ui.post { if (current != null) picture.setImageBitmap(bitmap) }
                }.start()
            }
        }
    }

    private companion object {
        const val CAMERA_MILLIS = 15_000L
    }
}

/** The clock step of the screensaver: the digital clock, or the chosen face over the whole glass. */
class SaverClockView(context: Context) : View(context) {
    var message: SaverMessage? = null
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val m = message ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val face = m.face
        val key = face?.optString("f").orEmpty().ifEmpty { "digital" }
        val look = face?.optString("l") ?: "dark"
        val dark = when (look) {
            "light" -> false
            "auto" -> DeviceState.darkMode.value
            else -> true
        }
        val ground = if (dark) Color.BLACK else Color.WHITE
        canvas.drawColor(ground)
        val tones = Tones.of(dark, ground)
        val now = Calendar.getInstance()
        val seconds = face?.optInt("s", 0) == 1
        if (key == "digital") {
            drawDigital(canvas, w, h, tones, now, m)
        } else {
            val tile = if (key == "dots") "digital" else key
            val sun = face?.let { f -> SunTimes(f.optString("sr").ifEmpty { null }, f.optString("ss").ifEmpty { null }) }
            ClockFaces.draw(
                canvas, tile, Room(w, h, 16 * d, 0f), tones, now, DeviceState.clock24h.value, sun, d, resources.displayMetrics.densityDpi,
                FaceOptions(face?.optInt("n", 4) ?: 4, seconds, face?.optInt("m", 1) != 0),
            )
        }
        postInvalidateDelayed(if (seconds) 1_000L else 15_000L)
    }

    /** The time in large digits, the date under it, the temperature small at the bottom, white on black. */
    private fun drawDigital(canvas: Canvas, w: Float, h: Float, k: Tones, now: Calendar, m: SaverMessage) {
        val h24 = DeviceState.clock24h.value
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val time = (if (h24) "%02d".format(hour) else (if (hour % 12 == 0) 12 else hour % 12).toString()) + ":" + "%02d".format(now.get(Calendar.MINUTE))
        val locale = Locale.getDefault()
        val date = java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now.time)
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        var lo = 10 * d
        var hi = h
        repeat(14) {
            val mid = (lo + hi) / 2
            paint.textSize = mid
            if (paint.measureText(time) <= w * 0.9f && mid * 0.72f <= h * 0.36f) lo = mid else hi = mid
        }
        val size = lo
        paint.textSize = size
        paint.color = k.ink
        val timeWidth = paint.measureText(time)
        val base = h * 0.46f + size * 0.36f
        canvas.drawText(time, w / 2, base, paint)
        if (!h24) {
            paint.textSize = size * 0.2f
            paint.color = k.soft
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(if (hour < 12) "AM" else "PM", w / 2 + timeWidth / 2 + 8 * d, base - size * 0.5f, paint)
            paint.textAlign = Paint.Align.CENTER
        }
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 20 * d
        paint.color = k.soft
        canvas.drawText(date, w / 2, base + 36 * d, paint)
        if (m.temperature.isNotEmpty()) {
            paint.textSize = 16 * d
            canvas.drawText(m.temperature, w / 2, h - 32 * d, paint)
        }
    }
}
