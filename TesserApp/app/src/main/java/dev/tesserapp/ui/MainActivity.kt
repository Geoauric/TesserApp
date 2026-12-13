package dev.tesserapp.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.tesserapp.device.DeviceIdentity
import dev.tesserapp.device.DeviceState
import dev.tesserapp.net.EspHomeServer
import dev.tesserapp.service.DisplayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Fullscreen, always-on display surface: a status page until Tessera has committed a layout,
 * then the [DisplayView] with its pages and tiles.
 */
class MainActivity : Activity() {
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ContextCompat.startForegroundService(this, Intent(this, DisplayService::class.java))

        val identity = DeviceIdentity.load(this)
        val text = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        val iconFont = runCatching { Typeface.createFromAsset(assets, "fonts/materialdesignicons-webfont.ttf") }.getOrNull()
        val display = DisplayView(this, iconFont)
        setContentView(FrameLayout(this).apply {
            addView(text, FrameLayout.LayoutParams(-1, -1))
            addView(display, FrameLayout.LayoutParams(-1, -1))
        })

        uiScope.launch {
            combine(
                DeviceState.darkMode, DeviceState.clients, DeviceState.status, DeviceState.inboxStatus, DeviceState.layout,
            ) { dark, clients, status, inbox, layout ->
                display.visibility = if (layout == null) View.GONE else View.VISIBLE
                if (layout != null) display.show(layout, dark)
                text.setBackgroundColor(if (dark) Color.BLACK else Color.WHITE)
                text.setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                "TesserApp ${packageManager.getPackageInfo(packageName, 0).versionName}\n\n${identity.deviceName}\n${ipAddress()}:${EspHomeServer.DEFAULT_PORT}\n\n" +
                    "$status\nclients: $clients\ninbox: $inbox\n\n" +
                    (layout?.let { "${it.title}: ${it.pages.size} pages, ${it.tiles.size} tiles (rev ${it.rev})" } ?: "no layout yet")
            }.collect { text.text = it }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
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
