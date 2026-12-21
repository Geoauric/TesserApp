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
        DeviceState.autoStandby.value = prefs.getBoolean("auto_standby", true)
        DeviceState.standbySeconds.value = prefs.getInt("standby_seconds", 600)
        DeviceState.standbyBrightness.value = prefs.getInt("standby_brightness", 20)
        DeviceState.nightMode.value = prefs.getBoolean("night_mode", true)
        DeviceState.nightStart.value = prefs.getInt("night_start", 22 * 60)
        DeviceState.nightEnd.value = prefs.getInt("night_end", 7 * 60)
        DeviceState.nightBrightness.value = prefs.getInt("night_brightness", 10)
        DeviceState.autoHome.value = prefs.getBoolean("auto_home", true)
        DeviceState.autoDark.value = prefs.getBoolean("auto_dark", true)
        DeviceState.darkManual.value = prefs.getBoolean("dark_manual", false)
        DeviceState.autoHomeSeconds.value = prefs.getInt("auto_home_seconds", 120)
        DeviceState.homeOnStandby.value = prefs.getBoolean("home_on_standby", false)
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

    private fun save(key: String, value: Int) { if (ready) prefs.edit().putInt(key, value).apply() }
    private fun save(key: String, value: Boolean) { if (ready) prefs.edit().putBoolean(key, value).apply() }

    fun setAutoStandby(on: Boolean) { save("auto_standby", on); DeviceState.autoStandby.value = on }
    fun setStandbySeconds(seconds: Int) = seconds.coerceIn(60, 86400).let { save("standby_seconds", it); DeviceState.standbySeconds.value = it }
    fun setStandbyBrightness(percent: Int) = percent.coerceIn(0, 100).let { save("standby_brightness", it); DeviceState.standbyBrightness.value = it }
    fun setNightMode(on: Boolean) { save("night_mode", on); DeviceState.nightMode.value = on }
    fun setNightStart(minutes: Int) = minutes.coerceIn(0, 1439).let { save("night_start", it); DeviceState.nightStart.value = it }
    fun setNightEnd(minutes: Int) = minutes.coerceIn(0, 1439).let { save("night_end", it); DeviceState.nightEnd.value = it }
    fun setNightBrightness(percent: Int) = percent.coerceIn(0, 100).let { save("night_brightness", it); DeviceState.nightBrightness.value = it }
    fun setAutoHome(on: Boolean) { save("auto_home", on); DeviceState.autoHome.value = on }
    fun setAutoHomeSeconds(seconds: Int) = seconds.coerceIn(30, 3600).let { save("auto_home_seconds", it); DeviceState.autoHomeSeconds.value = it }
    fun setHomeOnStandby(on: Boolean) { save("home_on_standby", on); DeviceState.homeOnStandby.value = on }

    /** The "Auto dark mode" switch: on, the look follows the night window; off, it is the "Dark mode" switch's. */
    fun setAutoDark(on: Boolean) { save("auto_dark", on); DeviceState.autoDark.value = on }

    /** The "Dark mode" switch: choosing a look by hand takes the look off automatic, so the choice stays. */
    fun setDarkManual(dark: Boolean) {
        save("dark_manual", dark); DeviceState.darkManual.value = dark
        save("auto_dark", false); DeviceState.autoDark.value = false
    }
}
