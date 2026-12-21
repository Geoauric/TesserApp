package dev.tesserapp.device

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Grid the screen reports to Tessera ("Screen layout" sensor): canvas in px, cells of a page, dpi. */
data class ScreenShape(val width: Int, val height: Int, val columns: Int, val rows: Int, val dpi: Int) {
    /** Matches core.SHAPE_TEXT in the add-on: `1280x800 4x4 160dpi`. */
    fun text() = "${width}x$height ${columns}x$rows ${dpi}dpi"

    companion object {
        /** The grid is a rough guess from the size in dp: a cell about 240 x 200 dp, two to five each way. */
        fun of(widthPx: Int, heightPx: Int, density: Float, dpi: Int): ScreenShape {
            val columns = (widthPx / density / 240).toInt().coerceIn(2, 5)
            val rows = (heightPx / density / 200).toInt().coerceIn(2, 5)
            return ScreenShape(widthPx, heightPx, columns, rows, dpi)
        }
    }
}

/** The layout Tessera delivered and committed (protocol 2). Rendering reads this. */
class LayoutSnapshot(
    val rev: String,
    val title: String,
    val home: Int,
    val columns: Int,
    val rows: Int,
    val pages: List<JSONObject>,
    val tiles: Map<Int, JSONObject>,
)

/**
 * What Tessera asks the screensaver to show (op "saver", docs/SCREENSAVER.md): the kind `clock`, `media`, `camera` or
 * `photos`, the entity and its words, and for the clock the face (`cf`: f face, n numerals, s seconds, m minute marks,
 * l look, sr and ss sunrise and sunset) and the temperature (`w`).
 */
class SaverMessage(
    val kind: String,
    val entity: String,
    val name: String,
    val title: String,
    val extras: JSONObject?,
    val face: JSONObject?,
    val temperature: String,
    val items: JSONArray?,
)

/** Process-wide state shared by the network service and the UI. */
object DeviceState {
    val darkMode = MutableStateFlow(false)
    val clients = MutableStateFlow(0)
    val status = MutableStateFlow("starting")
    val lastServiceCall = MutableStateFlow<String?>(null)

    /** Text of the "Tile settings" entity: the status of the last screen_message ("Synced", ...). */
    val inboxStatus = MutableStateFlow("Waiting for Tessera")
    val ipAddress = MutableStateFlow("0.0.0.0")
    val shape = MutableStateFlow(ScreenShape(800, 480, 3, 3, 160))
    val layout = MutableStateFlow<LayoutSnapshot?>(null)
    /** The clock's 24 hour setting, which Tessera sends with every layout (`clock_24h`). */
    val clock24h = MutableStateFlow(true)

    /** The screensaver Tessera asks for now, or null for none (op "saver" with no kind). */
    val saver = MutableStateFlow<SaverMessage?>(null)

    // The session's identity, which a picture question carries (docs/PICTURES.md): the inbox, the session and the layout.
    @Volatile var inbox = ""
    @Volatile var sessionKey = ""
    @Volatile var revKey = "0000000000000000"

    /** Whether the look follows the night window (true) or the "Dark mode" switch (false). */
    val autoDark = MutableStateFlow(true)
    /** What the "Dark mode" switch says, used when the look does not follow the night. */
    val darkManual = MutableStateFlow(false)
    /** Whether the clock is inside the night window (Night starts to Night ends), whatever "Night mode" says. */
    val nightWindow = MutableStateFlow(false)

    // What Home Assistant can read and set about the device (see net/Entities.kt).
    /** Brightness in percent set through Home Assistant; -1 leaves it to the system. */
    val brightnessSetting = MutableStateFlow(-1)
    val systemBrightness = MutableStateFlow(50)
    /** 0 Auto, 1 Portrait, 2 Landscape (see [Rotations]). */
    val orientationSetting = MutableStateFlow(0)
    /** The rotation the screen has now, in degrees. */
    val rotationNow = MutableStateFlow(0)
    @Volatile var hasLightSensor = false
    @Volatile var hasAccelerometer = false
    val ambientLux = MutableStateFlow<Float?>(null)
    val acceleration = MutableStateFlow<Triple<Float, Float, Float>?>(null)
    val position = MutableStateFlow("Unknown")

    // Tessera's screen settings (docs/SETTINGS.md), offered as entities and kept across restarts; the defaults are Tessera's.
    val autoStandby = MutableStateFlow(true)
    val standbySeconds = MutableStateFlow(600)
    val standbyBrightness = MutableStateFlow(20)
    val nightMode = MutableStateFlow(true)
    /** Minutes since midnight. */
    val nightStart = MutableStateFlow(22 * 60)
    val nightEnd = MutableStateFlow(7 * 60)
    val nightBrightness = MutableStateFlow(10)
    val autoHome = MutableStateFlow(true)
    val autoHomeSeconds = MutableStateFlow(120)
    val homeOnStandby = MutableStateFlow(false)
    /** What the clock and the touches have made of them: dimmed for standby, in the night window. */
    val standbyActive = MutableStateFlow(false)
    val nightActive = MutableStateFlow(false)
    @Volatile var lastTouch = nowMillis()

    fun nowMillis(): Long = System.nanoTime() / 1_000_000

    /** A touch: the screen is awake again at once. */
    fun touch() {
        lastTouch = nowMillis()
        standbyActive.value = false
    }

    // The device's own figures, read every few seconds (see SystemStats).
    @Volatile var hasCpuLoad = false
    @Volatile var hasCpuTemperature = false
    @Volatile var hasBattery = false
    val cpuLoad = MutableStateFlow<Float?>(null)
    val cpuTemperature = MutableStateFlow<Float?>(null)
    val batteryLevel = MutableStateFlow<Float?>(null)
    val batteryTemperature = MutableStateFlow<Float?>(null)
    val batteryStatus = MutableStateFlow("Unknown")
    val memoryFreeMb = MutableStateFlow<Float?>(null)
    val storageFreeGb = MutableStateFlow<Float?>(null)
}
