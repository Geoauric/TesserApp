package dev.tesserapp.device

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

/** The settings Home Assistant can change (brightness, rotation), kept across restarts. */
object DeviceSettings {
    private const val PREFS = "settings"
    private lateinit var prefs: SharedPreferences
    private var ready = false

    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        DeviceState.brightnessSetting.value = prefs.getInt("brightness", -1)
        DeviceState.orientationSetting.value = prefs.getInt("orientation", Rotations.AUTO_MODE).coerceIn(0, 2)
        refreshSystemBrightness(context)
        ready = true
    }

    /** The brightness the system itself has set, in percent: what the entity shows until Home Assistant sets one. */
    fun refreshSystemBrightness(context: Context) {
        val raw = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
        DeviceState.systemBrightness.value = (raw * 100 / 255).coerceIn(1, 100)
    }

    fun setBrightness(percent: Int) {
        val p = percent.coerceIn(1, 100)
        if (ready) prefs.edit().putInt("brightness", p).apply()
        DeviceState.brightnessSetting.value = p
    }

    /** Auto, Portrait or Landscape (see [Rotations]). */
    fun setOrientation(mode: Int) {
        if (mode !in 0..2) return
        if (ready) prefs.edit().putInt("orientation", mode).apply()
        DeviceState.orientationSetting.value = mode
    }
}
