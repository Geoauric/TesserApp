package dev.tesserapp.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.tesserapp.device.Brightness
import dev.tesserapp.device.DeviceIdentity
import dev.tesserapp.device.DeviceSettings
import dev.tesserapp.device.DeviceState
import dev.tesserapp.device.Idle
import dev.tesserapp.device.NightWindow
import dev.tesserapp.device.Rotations
import dev.tesserapp.device.ScreenShape
import dev.tesserapp.net.EspHomeServer
import dev.tesserapp.service.DisplayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Fullscreen, always-on display surface: a status page until Tessera has committed a layout,
 * then the [DisplayView] with its pages and tiles.
 */
class MainActivity : Activity() {
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** The status page sits left of the first page: a swipe right there opens it, a swipe left or a tap leaves it. */
    private var statusShown = false
    private lateinit var displayView: DisplayView
    private lateinit var saverView: SaverView

    private fun applyVisibility() {
        val onStatus = statusShown || DeviceState.layout.value == null
        displayView.visibility = if (onStatus) View.GONE else View.VISIBLE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ContextCompat.startForegroundService(this, Intent(this, DisplayService::class.java))

        DeviceSettings.init(this)
        noteRotation()

        val identity = DeviceIdentity.load(this)
        val text = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        val iconFont = runCatching { Typeface.createFromAsset(assets, "fonts/materialdesignicons-webfont.ttf") }.getOrNull()
        displayView = DisplayView(this, iconFont)
        saverView = SaverView(this)
        displayView.onBeforeFirstPage = {
            statusShown = true
            applyVisibility()
        }
        val leaveStatus = {
            if (DeviceState.layout.value != null) {
                statusShown = false
                applyVisibility()
            }
        }
        val statusGestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean { leaveStatus(); return true }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vx < -600 && -vx > Math.abs(vy)) { leaveStatus(); return true }
                return false
            }
        })
        text.setOnTouchListener { _, event -> statusGestures.onTouchEvent(event) }
        setContentView(FrameLayout(this).apply {
            addView(text, FrameLayout.LayoutParams(-1, -1))
            addView(displayView, FrameLayout.LayoutParams(-1, -1))
            addView(saverView, FrameLayout.LayoutParams(-1, -1))
        })

        // The screensaver, while the screen is in standby and Tessera asks for one; a touch (standby ends) takes it away.
        uiScope.launch {
            combine(DeviceState.standbyActive, DeviceState.saver) { standby, message -> if (standby) message else null }
                .collect { saverView.show(it) }
        }
        // Brightness: the normal one set through Home Assistant, the night's, and standby's, whichever applies.
        uiScope.launch {
            merge(
                DeviceState.brightnessSetting.map { }, DeviceState.systemBrightness.map { },
                DeviceState.nightActive.map { }, DeviceState.nightBrightness.map { },
                DeviceState.standbyActive.map { }, DeviceState.standbyBrightness.map { },
            ).collect { applyBrightness() }
        }
        // Standby, night and "back to page 1" follow the clock and the touches; once a second is fine.
        uiScope.launch {
            var homeDone = false
            while (isActive) {
                val idle = DeviceState.nowMillis() - DeviceState.lastTouch
                val standby = Idle.reached(DeviceState.autoStandby.value, idle, DeviceState.standbySeconds.value)
                if (standby != DeviceState.standbyActive.value) {
                    DeviceState.standbyActive.value = standby
                    if (standby && DeviceState.homeOnStandby.value) displayView.goHome()
                }
                val now = Calendar.getInstance()
                val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                DeviceState.nightWindow.value = NightWindow.active(minutes, DeviceState.nightStart.value, DeviceState.nightEnd.value)
                // The look: the night window's when automatic, else the "Dark mode" switch's.
                DeviceState.darkMode.value = if (DeviceState.autoDark.value) DeviceState.nightWindow.value else DeviceState.darkManual.value
                DeviceState.nightActive.value = DeviceState.nightMode.value &&
                    NightWindow.active(now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), DeviceState.nightStart.value, DeviceState.nightEnd.value)
                val home = Idle.reached(DeviceState.autoHome.value, idle, DeviceState.autoHomeSeconds.value)
                if (home && !homeDone) {
                    displayView.goHome()
                    homeDone = true
                } else if (!home) {
                    homeDone = false
                }
                delay(1000)
            }
        }
        uiScope.launch {
            DeviceState.orientationSetting.collect { requestedOrientation = Rotations.requested(it) }
        }

        uiScope.launch {
            combine(
                DeviceState.darkMode, DeviceState.clients, DeviceState.status, DeviceState.inboxStatus, DeviceState.layout,
            ) { dark, clients, status, inbox, layout ->
                if (layout != null) displayView.show(layout, dark)
                applyVisibility()
                text.setBackgroundColor(if (dark) Color.BLACK else Color.WHITE)
                text.setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                val shape = DeviceState.shape.value
                "TesserApp ${packageManager.getPackageInfo(packageName, 0).versionName}\n\n${identity.deviceName}\n${ipAddress()}:${EspHomeServer.DEFAULT_PORT}\n\n" +
                    "$status\nclients: $clients\ninbox: $inbox\n\n" +
                    (layout?.let { "${it.title}: ${it.pages.size} pages, ${it.tiles.size} tiles\ngrid ${it.columns}x${it.rows}, rev ${it.rev}" } ?: "no layout yet") +
                    "\nscreen ${shape.width}x${shape.height} px, ${shape.dpi} dpi" +
                    (if (layout != null) "\n\nSwipe left or tap to return to the display" else "")
            }.collect { text.text = it }
        }
    }

    /** A touch wakes the screen; the one that wakes it from standby does nothing else, so no tile is hit in the dark. */
    private var wakeOnly = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) wakeOnly = DeviceState.standbyActive.value
        DeviceState.touch()
        if (wakeOnly) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) wakeOnly = false
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyBrightness() {
        val percent = Brightness.target(
            DeviceState.brightnessSetting.value, DeviceState.systemBrightness.value,
            DeviceState.nightActive.value, DeviceState.nightBrightness.value,
            DeviceState.standbyActive.value, DeviceState.standbyBrightness.value,
        )
        val attributes = window.attributes
        // 0 can switch a backlight off on some devices; a dim 1 % stays readable.
        attributes.screenBrightness = if (percent != null) (percent / 100f).coerceAtLeast(0.01f) else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = attributes
    }

    /** The screen turned: tell Home Assistant its new rotation and size (the grid follows from the size). */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        noteRotation()
    }

    @Suppress("DEPRECATION")
    private fun noteRotation() {
        DeviceState.rotationNow.value = Rotations.degrees(windowManager.defaultDisplay.rotation)
        val m = resources.displayMetrics
        DeviceState.shape.value = ScreenShape.of(m.widthPixels, m.heightPixels, m.density, m.densityDpi)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!displayView.closeCard()) super.onBackPressed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // No LAYOUT_STABLE: it keeps the space of the (hidden) navigation bar and leaves a dark strip.
            // The LAYOUT_* flags let the content extend under the bars, so it fills the whole screen.
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    override fun onDestroy() {
        uiScope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun ipAddress(): String {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ip = wm.connectionInfo.ipAddress
        return "%d.%d.%d.%d".format(ip and 0xFF, ip shr 8 and 0xFF, ip shr 16 and 0xFF, ip shr 24 and 0xFF)
    }
}
