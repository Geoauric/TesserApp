package dev.tesserapp.net

import android.util.Log
import dev.tesserapp.device.DeviceIdentity
import dev.tesserapp.device.DeviceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket

/** TCP server on the ESPHome API port (default 6053). */
class EspHomeServer(
    private val identity: DeviceIdentity,
    private val protocol: DisplayProtocolHandler,
    private val scope: CoroutineScope,
    private val port: Int = DEFAULT_PORT,
) {
    @Volatile private var serverSocket: ServerSocket? = null

    fun start() {
        scope.launch {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                serverSocket = ss
                DeviceState.status.value = "listening on :$port"
                while (isActive) {
                    val client = ss.accept().apply { tcpNoDelay = true; keepAlive = true }
                    launch {
                        DeviceState.clients.value += 1
                        try {
                            ApiConnection(client, identity, protocol, this@EspHomeServer.scope).run()
                        } finally {
                            DeviceState.clients.value -= 1
                        }
                    }
                }
            } catch (e: IOException) {
                if (isActive) {
                    Log.e(TAG, "Server stopped: ${e.message}")
                    DeviceState.status.value = "error: ${e.message}"
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
    }

    companion object {
        const val DEFAULT_PORT = 6053
        private const val TAG = "EspHomeServer"
    }
}
