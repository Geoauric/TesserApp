package dev.tesserapp.net

import android.util.Log
import dev.tesserapp.api.proto.HomeassistantActionRequest
import dev.tesserapp.api.proto.HomeassistantServiceMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** An action for Home Assistant: `service` is "domain.action", `data` and `templates` are its fields. */
class HaCall(
    val service: String,
    val data: List<Pair<String, String>> = emptyList(),
    val templates: List<Pair<String, String>> = emptyList(),
    /** An event for Home Assistant's bus (the service is the event's name) rather than an action. */
    val isEvent: Boolean = false,
)

/**
 * The way from the screen to Home Assistant: the connections that asked for actions (SubscribeHomeassistantServices)
 * take every call and send it as message 35. Calls come from the UI thread, so they are sent from a worker thread.
 */
object HaActions {
    private const val TAG = "HaActions"
    private val sinks = CopyOnWriteArrayList<(HomeassistantActionRequest) -> Unit>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ha-actions").apply { isDaemon = true } }

    fun subscribe(sink: (HomeassistantActionRequest) -> Unit) {
        sinks += sink
    }

    fun unsubscribe(sink: (HomeassistantActionRequest) -> Unit) {
        sinks -= sink
    }

    /** @return false when no Home Assistant is connected to take it. */
    fun call(call: HaCall): Boolean {
        if (sinks.isEmpty()) {
            Log.w(TAG, "no Home Assistant connected, dropped ${call.service}")
            return false
        }
        val request = HomeassistantActionRequest.newBuilder().setService(call.service)
            .addAllData(call.data.map { entry(it) })
            .addAllDataTemplate(call.templates.map { entry(it) })
            .setIsEvent(call.isEvent)
            .build()
        worker.execute {
            Log.i(TAG, "-> ${call.service} ${call.data.joinToString { "${it.first}=${it.second}" }}")
            for (sink in sinks) runCatching { sink(request) }.onFailure { Log.w(TAG, "send failed: ${it.message}") }
        }
        return true
    }

    private fun entry(pair: Pair<String, String>) =
        HomeassistantServiceMap.newBuilder().setKey(pair.first).setValue(pair.second).build()
}
