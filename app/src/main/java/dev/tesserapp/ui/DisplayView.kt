package dev.tesserapp.ui

import android.content.Context
import android.graphics.Typeface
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

/**
 * The display: a title line, the tiles of one page in a grid, and page dots. Swipe or fling to change
 * page. [show] re-renders from the latest committed layout; tiles are rebuilt each time, which is fine
 * for the few dozen tiles a Tessera layout holds.
 */
class DisplayView(context: Context, private val iconFont: Typeface?) : FrameLayout(context) {
    private var layout: LayoutSnapshot? = null
    private var dark = false
    private var page = 0
    private var shownRev: String? = null

    /** Called when the user swipes right on the first page, which has no left neighbour. */
    var onBeforeFirstPage: (() -> Unit)? = null
    private val density = resources.displayMetrics.density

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
        flings.onTouchEvent(ev)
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
        val dots = (26 * density).toInt()
        val cellW = (width - gap) / l.columns
        val cellH = (height - header - dots - gap) / l.rows

        val title = l.pages.getOrNull(page)?.optString("title").orEmpty().ifEmpty { l.title }
        addView(label(title, 18f, Palette.text(dark), Gravity.CENTER_VERTICAL or Gravity.START),
            LayoutParams(width, header).apply { leftMargin = gap * 2 })

        // The page's top bar items (page message `items`): a clock and a date, drawn at the right of the title line.
        val items = l.pages.getOrNull(page)?.optJSONArray("items")
        var right = gap * 2
        for (i in 0 until (items?.length() ?: 0)) {
            val format = when (items?.optJSONObject(i)?.optString("k")) {
                "clock" -> "HH:mm"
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
            right += ((if (format == "HH:mm") 64 else 120) * density).toInt()
        }

        for ((index, json) in l.tiles) {
            val tile = Tile.from(index, json) ?: continue
            val p = tile.placement(l.columns, l.rows)
            if (p.page != page) continue
            val view = TileView(context, tile, dark, iconFont)
            view.setOnClickListener { tapped(tile) }
            addView(view, LayoutParams(p.columns * cellW - gap, p.rows * cellH - gap).apply {
                leftMargin = gap + p.column * cellW
                topMargin = header + gap + p.row * cellH
            })
        }

        if (l.pages.size > 1) {
            val marks = (0 until l.pages.size).joinToString("  ") { if (it == page) "●" else "○" }
            val bottomEdge = this.height - dots // read here: inside apply, `height` would be the LayoutParams' own
            addView(label(marks, 14f, Palette.subtle(dark), Gravity.CENTER),
                LayoutParams(width, dots).apply { topMargin = bottomEdge })
        }
    }

    private fun label(text: String, size: Float, color: Int, gravity: Int) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        this.gravity = gravity
    }

    private fun tapped(tile: Tile) {
        val target = Regex("screen\\.page_(\\d)").matchEntire(tile.entity)?.groupValues?.get(1)?.toInt()
        if (target != null) {
            goTo(target - 1)
        } else {
            val call = TapRoute.of(tile)
            if (call == null) Log.i("DisplayView", "tap on ${tile.entity}: nothing to do (yet)")
            else if (!HaActions.call(call)) Log.w("DisplayView", "tap on ${tile.entity}: Home Assistant is not connected")
        }
    }
}
