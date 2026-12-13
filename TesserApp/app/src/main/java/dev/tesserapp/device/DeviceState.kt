package dev.tesserapp.device

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Grid the screen reports to Tessera ("Screen layout" sensor): canvas in px, cells of a page, dpi. */
data class ScreenShape(val width: Int, val height: Int, val columns: Int, val rows: Int, val dpi: Int) {
    /** Matches core.SHAPE_TEXT in the add-on: `1280x800 4x4 160dpi`. */
    fun text() = "${width}x$height ${columns}x$rows ${dpi}dpi"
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
}
