package dev.tesserapp.net

import android.util.Log
import dev.tesserapp.api.proto.ExecuteServiceArgument
import dev.tesserapp.api.proto.ServiceArgType
import dev.tesserapp.device.DeviceState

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
        return screen.handle(args.firstOrNull()?.stringArg ?: "")
    }

    private companion object { const val TAG = "TesseraProtocol" }
}
