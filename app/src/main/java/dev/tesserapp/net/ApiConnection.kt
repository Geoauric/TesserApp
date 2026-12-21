package dev.tesserapp.net

import android.util.Log
import com.google.protobuf.ByteString
import com.google.protobuf.MessageLite
import dev.tesserapp.api.proto.*
import dev.tesserapp.device.DeviceIdentity
import dev.tesserapp.device.DeviceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.Socket

/** One Home Assistant (or other API client) connection. [run] blocks until it ends. */
class ApiConnection(
    private val socket: Socket,
    private val identity: DeviceIdentity,
    private val protocol: DisplayProtocolHandler,
    private val scope: CoroutineScope,
) {
    private val out = socket.getOutputStream().buffered()
    private val writeLock = Any()
    private val stateJobs = mutableListOf<Job>()
    private var actionSink: ((HomeassistantActionRequest) -> Unit)? = null

    fun run() {
        try {
            val input = socket.getInputStream().buffered()
            while (true) {
                val frame = FrameCodec.read(input) ?: break
                if (!handle(frame)) break
            }
        } catch (e: UnsupportedPreambleException) {
            Log.w(TAG, "Client requires encrypted API (not implemented yet): ${e.message}")
        } catch (e: IOException) {
            Log.d(TAG, "Connection ended: ${e.message}")
        } finally {
            stateJobs.forEach { it.cancel() }
            actionSink?.let { HaActions.unsubscribe(it) }
            runCatching { socket.close() }
        }
    }

    private fun send(type: Int, message: MessageLite) {
        synchronized(writeLock) { FrameCodec.write(out, type, message.toByteArray()) }
    }

    /** The text sensors Tessera's add-on reads to recognise and size a screen (core.discover_screens). */
    private fun diagnostics(): List<Pair<Pair<String, String>, String>> = listOf(
        ("screen_firmware" to "Screen firmware") to TESSERA_FIRMWARE,
        ("device_name" to "Device name") to identity.deviceName,
        ("ip_address" to "IP address") to DeviceState.ipAddress.value,
        ("screen_layout" to "Screen layout") to DeviceState.shape.value.text(),
        ("screen_language" to "Screen language") to "en",
        ("screen_board" to "Screen board") to BOARD,
    )

    /** @return false to close the connection. */
    private fun handle(frame: Frame): Boolean {
        when (frame.type) {
            MessageType.HELLO_REQUEST -> send(
                MessageType.HELLO_RESPONSE,
                HelloResponse.newBuilder()
                    .setApiVersionMajor(1).setApiVersionMinor(10)
                    .setServerInfo("TesserApp $APP_VERSION")
                    .setName(identity.deviceName).build(),
            )
            MessageType.CONNECT_REQUEST -> send(
                MessageType.CONNECT_RESPONSE,
                ConnectResponse.newBuilder().setInvalidPassword(false).build(),
            )
            MessageType.DEVICE_INFO_REQUEST -> send(
                MessageType.DEVICE_INFO_RESPONSE,
                DeviceInfoResponse.newBuilder()
                    .setName(identity.deviceName)
                    .setFriendlyName("TesserApp")
                    .setMacAddress(identity.macColon)
                    .setEsphomeVersion(REPORTED_ESPHOME_VERSION)
                    .setModel("Android")
                    .setManufacturer("TesserApp")
                    .setProjectName("tesserapp.display")
                    .setProjectVersion(APP_VERSION)
                    .setApiEncryptionSupported(false)
                    .build(),
            )
            MessageType.LIST_ENTITIES_REQUEST -> listEntities()
            MessageType.SUBSCRIBE_STATES_REQUEST -> subscribeStates()
            MessageType.SWITCH_COMMAND_REQUEST -> {
                if (!DeviceEntities.command(frame.type, frame.payload)) {
                    val cmd = SwitchCommandRequest.parseFrom(frame.payload)
                    if (cmd.key == Fnv.hash(DARK_MODE_ID)) dev.tesserapp.device.DeviceSettings.setDarkManual(cmd.state)
                }
            }
            MessageType.NUMBER_COMMAND_REQUEST, MessageType.SELECT_COMMAND_REQUEST, MessageType.TIME_COMMAND_REQUEST ->
                if (!DeviceEntities.command(frame.type, frame.payload)) Log.d(TAG, "command ${frame.type} for no entity")
            MessageType.TEXT_COMMAND_REQUEST -> Unit // "Tile settings" is written through screen_message, not directly
            MessageType.EXECUTE_SERVICE_REQUEST -> executeService(ExecuteServiceRequest.parseFrom(frame.payload))
            MessageType.SUBSCRIBE_HA_SERVICES_REQUEST -> {
                // Home Assistant is ready to run actions this device asks for (a tap on a tile).
                if (actionSink == null) {
                    val sink: (HomeassistantActionRequest) -> Unit = { send(MessageType.HA_ACTION_REQUEST, it) }
                    actionSink = sink
                    HaActions.subscribe(sink)
                }
            }
            MessageType.SUBSCRIBE_HA_STATES_REQUEST -> Unit // nothing to push (yet)
            MessageType.PING_REQUEST -> send(MessageType.PING_RESPONSE, PingResponse.getDefaultInstance())
            MessageType.DISCONNECT_REQUEST -> {
                send(MessageType.DISCONNECT_RESPONSE, DisconnectResponse.getDefaultInstance())
                return false
            }
            else -> Log.d(TAG, "Unhandled message type ${frame.type}")
        }
        return true
    }

    private fun listEntities() {
        // The inbox: Tessera finds a screen by this text entity ("Tile settings").
        send(
            MessageType.LIST_ENTITIES_TEXT_RESPONSE,
            ListEntitiesTextResponse.newBuilder()
                .setObjectId(INBOX_ID).setKey(Fnv.hash(INBOX_ID)).setName("Tile settings")
                .setMaxLength(255).setMode(TextMode.TEXT_MODE_TEXT).build(),
        )
        for ((names, _) in diagnostics()) {
            send(
                MessageType.LIST_ENTITIES_TEXT_SENSOR_RESPONSE,
                ListEntitiesTextSensorResponse.newBuilder()
                    .setObjectId(names.first).setKey(Fnv.hash(names.first)).setName(names.second)
                    .setEntityCategory(EntityCategory.ENTITY_CATEGORY_DIAGNOSTIC).build(),
            )
        }
        send(
            MessageType.LIST_ENTITIES_SWITCH_RESPONSE,
            ListEntitiesSwitchResponse.newBuilder()
                .setObjectId(DARK_MODE_ID).setKey(Fnv.hash(DARK_MODE_ID)).setName("Dark mode")
                .setIcon("mdi:theme-light-dark")
                .setEntityCategory(EntityCategory.ENTITY_CATEGORY_CONFIG).build(),
        )
        for (svc in protocol.services) {
            send(
                MessageType.LIST_ENTITIES_SERVICES_RESPONSE,
                ListEntitiesServicesResponse.newBuilder()
                    .setName(svc.name).setKey(Fnv.hash(svc.name))
                    .setSupportsResponse(
                        if (svc.supportsResponse) SupportsResponseType.SUPPORTS_RESPONSE_OPTIONAL
                        else SupportsResponseType.SUPPORTS_RESPONSE_NONE,
                    )
                    .addAllArgs(svc.args.map {
                        ListEntitiesServicesArgument.newBuilder().setName(it.first).setType(it.second).build()
                    }).build(),
            )
        }
        for (entity in DeviceEntities.all) {
            val (type, message) = entity.listing()
            send(type, message)
        }
        send(MessageType.LIST_ENTITIES_DONE_RESPONSE, ListEntitiesDoneResponse.getDefaultInstance())
    }

    private fun subscribeStates() {
        stateJobs.forEach { it.cancel() }
        stateJobs.clear()
        for ((names, value) in diagnostics()) {
            send(
                MessageType.TEXT_SENSOR_STATE_RESPONSE,
                TextSensorStateResponse.newBuilder().setKey(Fnv.hash(names.first)).setState(value).build(),
            )
        }
        // Each entity's states: the current value first, then every change. A flow that fails ends the connection.
        for (entity in DeviceEntities.all) {
            stateJobs += scope.launch {
                try {
                    entity.states().collect { (type, message) -> send(type, message) }
                } catch (e: IOException) {
                    runCatching { socket.close() }
                }
            }
        }
        // The layout of the screen and the address can change while connected (a turn, a new network).
        stateJobs += scope.launch {
            try {
                DeviceState.shape.collect {
                    send(MessageType.TEXT_SENSOR_STATE_RESPONSE, TextSensorStateResponse.newBuilder().setKey(Fnv.hash("screen_layout")).setState(it.text()).build())
                }
            } catch (e: IOException) {
                runCatching { socket.close() }
            }
        }
        stateJobs += scope.launch {
            try {
                DeviceState.ipAddress.collect {
                    send(MessageType.TEXT_SENSOR_STATE_RESPONSE, TextSensorStateResponse.newBuilder().setKey(Fnv.hash("ip_address")).setState(it).build())
                }
            } catch (e: IOException) {
                runCatching { socket.close() }
            }
        }
        // A StateFlow emits its current value first, then every change.
        stateJobs += scope.launch {
            try {
                DeviceState.inboxStatus.collect { text ->
                    send(
                        MessageType.TEXT_STATE_RESPONSE,
                        TextStateResponse.newBuilder().setKey(Fnv.hash(INBOX_ID)).setState(text).build(),
                    )
                }
            } catch (e: IOException) {
                runCatching { socket.close() }
            }
        }
        stateJobs += scope.launch {
            try {
                DeviceState.darkMode.collect { on ->
                    send(
                        MessageType.SWITCH_STATE_RESPONSE,
                        SwitchStateResponse.newBuilder().setKey(Fnv.hash(DARK_MODE_ID)).setState(on).build(),
                    )
                }
            } catch (e: IOException) {
                runCatching { socket.close() }
            }
        }
    }

    private fun executeService(req: ExecuteServiceRequest) {
        val svc = protocol.services.firstOrNull { Fnv.hash(it.name) == req.key }
        val response = svc?.let { protocol.onServiceCall(it.name, req.argsList) }
        if (req.returnResponse) {
            send(
                MessageType.EXECUTE_SERVICE_RESPONSE,
                ExecuteServiceResponse.newBuilder()
                    .setCallId(req.callId)
                    .setSuccess(svc != null)
                    .setErrorMessage(if (svc == null) "Unknown service" else "")
                    .setResponseData(ByteString.copyFromUtf8(response ?: ""))
                    .build(),
            )
        }
    }

    companion object {
        private const val TAG = "ApiConnection"
        const val APP_VERSION = "0.1.0"
        /** Tessera requires 2026.6.2+ for its own builds. */
        const val REPORTED_ESPHOME_VERSION = "2026.6.2"
        /** Reported as "Screen firmware"; the add-on gates features by it (SCREEN_FIRMWARE_VERSION in packages/core.yaml). */
        const val TESSERA_FIRMWARE = "0.75.0"
        const val DARK_MODE_ID = "dark_mode"
        /**
         * The board the add-on is told this screen is. It draws pictures only for boards it knows (boards.json: BOXES), and
         * TesserApp is none of them; so it stands in for one that draws pictures and has a screensaver, standby and dimming.
         * What the screen reports itself (its size, its grid, its features) still wins over the board.
         */
        const val BOARD = "tab5"
        const val INBOX_ID = "tile_settings"
    }
}
