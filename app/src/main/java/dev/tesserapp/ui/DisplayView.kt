package dev.tesserapp.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextClock
import android.widget.TextView
import dev.tesserapp.device.LayoutSnapshot
import dev.tesserapp.net.HaActions
import kotlin.math.abs
import kotlin.math.max

/**
 * The display: a title line, the tiles of one page in a grid, and page dots floating over the tiles (they
 * show on a touch and fade after five seconds). Swipe or fling to change page. [show] re-renders from the latest committed layout; tiles are rebuilt each time, which is fine
 * for the few dozen tiles a Tessera layout holds.
 */
class DisplayView(context: Context, private val iconFont: Typeface?) : FrameLayout(context) {
    private var layout: LayoutSnapshot? = null
    private var dark = false
    private var page = 0
    private var shownRev: String? = null

    /** The weather tile whose card is open (index in the layout), and the view the user chose in it. */
    private var cardTile: Int? = null
    private var cardHourly: Boolean? = null

    /** The light whose card (a long press) is open, kept across renders so a slider is not rebuilt under a finger. */
    private var lightTile: Int? = null
    private var lightCard: LightCardView? = null

    /** Called when the user swipes right on the first page, which has no left neighbour. */
    var onBeforeFirstPage: (() -> Unit)? = null
    private val density = resources.displayMetrics.density

    /** The page dots: a translucent pill over the tiles, so no room is kept for it. */
    private val indicator = TextView(context).apply {
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(0xF2FFFFFF.toInt())
        setPadding((14 * density).toInt(), (5 * density).toInt(), (14 * density).toInt(), (5 * density).toInt())
        background = GradientDrawable().apply {
            setColor(0x66000000)
            cornerRadius = 20 * density
        }
    }
    private val hideIndicator = Runnable { indicator.animate().alpha(0f).setDuration(500).start() }

    private fun showIndicator() {
        removeCallbacks(hideIndicator)
        indicator.animate().cancel()
        indicator.alpha = 1f
        postDelayed(hideIndicator, INDICATOR_MILLIS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideIndicator)
        super.onDetachedFromWindow()
    }

    private val flings = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vx) < 600 || abs(vx) < abs(vy)) return false
            goTo(page + if (vx < 0) 1 else -1)
            return true
        }
    })

    fun show(snapshot: LayoutSnapshot, dark: Boolean) {
        if (snapshot.rev != shownRev) { // a new layout opens on its home page; a state update keeps the page
            page = snapshot.home
            shownRev = snapshot.rev
            showIndicator() // a new layout: show where we are, then let the dots fade
        }
        layout = snapshot
        this.dark = dark
        render()
    }

    private fun goTo(target: Int) {
        val count = layout?.pages?.size ?: return
        if (target < 0) {
            onBeforeFirstPage?.invoke()
            return
        }
        val next = target.coerceIn(0, count - 1)
        if (next != page) {
            page = next
            render()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        render()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (cardTile == null && lightTile == null) {
            flings.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_UP) showIndicator()
        }
        super.dispatchTouchEvent(ev) // tiles still get their taps
        // Claim the gesture even where no tile took it: on the bare background nothing consumes the first
        // touch, and Android then stops sending the rest of the gesture, so a swipe would never complete.
        return true
    }

    private fun render() {
        removeAllViews()
        val l = layout ?: return
        if (width == 0 || height == 0) return
        setBackgroundColor(Palette.screen(dark))

        val gap = (6 * density).toInt()
        val header = (44 * density).toInt()
        val cellW = (width - gap) / l.columns
        val cellH = (height - header - gap) / l.rows

        val title = l.pages.getOrNull(page)?.optString("title").orEmpty().ifEmpty { l.title }
        // The home key at the left of the bar (a page's `home_control`): Tessera's mark, which takes you to the home page.
        var titleLeft = gap * 2
        if (l.pages.getOrNull(page)?.optBoolean("home_control", true) != false) {
            val size = (header * 0.62f).toInt()
            val mark = HomeMark(context)
            mark.setOnClickListener { goToHomePage() }
            addView(mark, LayoutParams(size, size).apply {
                leftMargin = gap * 2
                topMargin = (header - size) / 2
            })
            titleLeft += size + gap * 2
        }
        addView(label(title, 18f, Palette.text(dark), Gravity.CENTER_VERTICAL or Gravity.START),
            LayoutParams(width - titleLeft, header).apply { leftMargin = titleLeft })

        // The page's top bar items (page message `items`): a clock and a date, drawn at the right of the title line.
        val items = l.pages.getOrNull(page)?.optJSONArray("items")
        var right = gap * 2
        for (i in 0 until (items?.length() ?: 0)) {
            val format = when (items?.optJSONObject(i)?.optString("k")) {
                "clock" -> if (dev.tesserapp.device.DeviceState.clock24h.value) "HH:mm" else "h:mm a"
                "date" -> "EEE d. MMM"
                else -> continue // "analog" in the top bar is not drawn yet
            }
            val view = TextClock(context).apply {
                format24Hour = format
                format12Hour = format
                textSize = 18f
                this.gravity = Gravity.CENTER_VERTICAL // within its own box, which is the height of the title line
                setTextColor(Palette.text(dark))
            }
            addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, header, Gravity.END or Gravity.TOP).apply {
                rightMargin = right
            })
            right += ((if (format == "EEE d. MMM") 120 else 72) * density).toInt()
        }

        for ((index, json) in l.tiles) {
            val tile = Tile.from(index, json) ?: continue
            val p = tile.placement(l.columns, l.rows)
            if (p.page != page) continue
            val view = TileView(context, tile, dark, iconFont)
            view.setOnClickListener { tapped(tile) }
            if (tile.domain == "light") view.setOnLongClickListener { held(tile); true }
            addView(view, LayoutParams(p.columns * cellW - gap, p.rows * cellH - gap).apply {
                leftMargin = gap + p.column * cellW
                topMargin = header + gap + p.row * cellH
            })
        }

        if (l.pages.size > 1) {
            indicator.text = (0 until l.pages.size).joinToString("  ") { if (it == page) "●" else "○" }
            addView(indicator, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = gap * 3
            })
        }

        // The weather card goes on top of everything, rebuilt with each render so it shows the latest values.
        val openIndex = cardTile
        if (openIndex != null) {
            val open = l.tiles[openIndex]?.let { Tile.from(openIndex, it) }
            if (open == null) {
                cardTile = null
            } else {
                addView(
                    WeatherCardView(context, open, dark, iconFont, cardHourly, { cardHourly = it }, { closeCard() }),
                    LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
                )
            }
        }

        // The light's card: the same view each time, told the light's latest state.
        val lightIndex = lightTile
        if (lightIndex != null) {
            val light = l.tiles[lightIndex]?.let { Tile.from(lightIndex, it) }
            if (light == null) {
                lightTile = null
                lightCard = null
            } else {
                val card = lightCard ?: LightCardView(context, light, dark, iconFont) { closeCard() }.also { lightCard = it }
                card.update(light)
                addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
        }
    }

    private fun label(text: String, size: Float, color: Int, gravity: Int) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        this.gravity = gravity
    }

    /** Closes the open card, weather or light. @return false when none was open. */
    fun closeCard(): Boolean {
        if (cardTile == null && lightTile == null) return false
        cardTile = null
        lightTile = null
        lightCard = null
        render()
        return true
    }

    /** The home key of the bar: the layout's home page, any card closed. */
    private fun goToHomePage() {
        val l = layout ?: return
        cardTile = null
        lightTile = null
        lightCard = null
        page = l.home.coerceIn(0, max(0, l.pages.size - 1))
        render()
    }

    /** Back to the first page, any card closed (Tessera's "Back to page 1"). */
    fun goHome() {
        val hadCard = cardTile != null || lightTile != null
        cardTile = null
        lightTile = null
        lightCard = null
        if (page != 0 || hadCard) {
            page = 0
            render()
        }
    }

    /** A long press: a light opens its card. */
    private fun held(tile: Tile) {
        if (tile.options.optString("tap", "auto") == "none") return
        lightTile = tile.index
        lightCard = null
        render()
    }

    private fun tapped(tile: Tile) {
        val target = Regex("screen\\.page_(\\d)").matchEntire(tile.entity)?.groupValues?.get(1)?.toInt()
        if (target != null) {
            goTo(target - 1)
        } else if (tile.domain == "weather" && tile.options.optString("tap", "auto") != "none") {
            cardTile = tile.index
            cardHourly = null // the card starts on the view the tile shows
            render()
        } else {
            val call = TapRoute.of(tile)
            if (call == null) Log.i("DisplayView", "tap on ${tile.entity}: nothing to do (yet)")
            else if (!HaActions.call(call)) Log.w("DisplayView", "tap on ${tile.entity}: Home Assistant is not connected")
        }
    }

    private companion object {
        const val INDICATOR_MILLIS = 5_000L
    }
}
