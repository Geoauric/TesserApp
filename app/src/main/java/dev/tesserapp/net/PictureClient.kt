package dev.tesserapp.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.tesserapp.device.DeviceState
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pictures for the screensaver (docs/PICTURES.md): the screen asks Home Assistant's bus a question (the event
 * `esphome.screen_camera`), the add-on answers through `screen_message` with a link to a picture it has painted, and the
 * screen fetches that link.
 */
object PictureClient {
    private val counter = AtomicInteger(0)
    private val waiting = ConcurrentHashMap<Int, (String) -> Unit>()

    /** Asks for a picture; [onAnswer] gets the link ("" for none) when the add-on answers. @return false when it cannot ask now. */
    fun ask(question: JSONObject, onAnswer: (String) -> Unit): Boolean {
        if (DeviceState.sessionKey.isEmpty()) return false
        val n = counter.incrementAndGet() and 0x7FFFFFFF
        waiting[n] = onAnswer
        val sent = HaActions.call(
            HaCall(
                "esphome.screen_camera",
                listOf(
                    "inbox" to DeviceState.inbox, "session" to DeviceState.sessionKey, "rev" to DeviceState.revKey,
                    "n" to n.toString(), "q" to question.toString(),
                ),
                isEvent = true,
            ),
        )
        if (!sent) waiting.remove(n)
        return sent
    }

    /** The add-on's answer to question [n]. */
    fun answer(n: Int, link: String) {
        waiting.remove(n)?.invoke(link)
    }

    /** Fetches a picture (JPEG or BMP) from its link; call from a worker thread. */
    fun fetch(link: String): Bitmap? = runCatching {
        val connection = URL(link).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        try {
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
