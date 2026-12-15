package dev.tesserapp.net

import android.util.Log
import dev.tesserapp.api.proto.ExecuteServiceArgument
import dev.tesserapp.api.proto.ServiceArgType
import dev.tesserapp.device.DeviceState
import org.json.JSONObject

class ServiceDefinition(
    val name: String,
    val args: List<Pair<String, ServiceArgType>>,
    val supportsResponse: Boolean = false,
)

/** Extension point: user services advertised to Home Assistant and what a call does. */
interface DisplayProtocolHandler {
    val services: List<ServiceDefinition>

    /** @return JSON text answered to callers that ask for a response, or null. */
    fun onServiceCall(name: String, args: List<ExecuteServiceArgument>): String?
}

/** Tessera's screen firmware API: one action, `screen_message(message: string)`, with response. */
class TesseraProtocol(private val screen: ScreenProtocol = ScreenProtocol()) : DisplayProtocolHandler {
    override val services = listOf(
        ServiceDefinition(
            "screen_message", listOf("message" to ServiceArgType.SERVICE_ARG_TYPE_STRING), supportsResponse = true,
        ),
    )

    override fun onServiceCall(name: String, args: List<ExecuteServiceArgument>): String? {
        DeviceState.lastServiceCall.value = name
        if (name != "screen_message") {
            Log.w(TAG, "unknown service $name")
            return null
        }
        val message = args.firstOrNull()?.stringArg ?: ""
        val answer = screen.handle(message)
        val op = OP.find(message)?.groupValues?.get(1) ?: "?"
        val status = runCatching { JSONObject(answer).optString("status") }.getOrDefault("?")
        Log.i(TAG, "screen_message op=$op (${message.length} bytes) -> $status")
        // Debug aid while the renderer is young: what exactly Tessera sent (tiles, begin, page). Not for hello.
        if (op != "hello") message.chunked(LOG_CHUNK).forEachIndexed { i, part -> Log.i(TAG, "  payload${if (i == 0) "" else " (cont. $i)"}: $part") }
        return answer
    }

    private companion object {
        const val TAG = "TesseraProtocol"
        /** One log line holds about 4000 bytes; a longer message is logged in several lines. */
        const val LOG_CHUNK = 3000
        val OP = Regex("\"op\"\\s*:\\s*\"(\\w+)\"")
    }
}
