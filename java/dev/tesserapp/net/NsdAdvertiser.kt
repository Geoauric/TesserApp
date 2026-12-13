package dev.tesserapp.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import dev.tesserapp.device.DeviceIdentity

/** Announces the app as an ESPHome device (_esphomelib._tcp) so Home Assistant discovers it. */
class NsdAdvertiser(context: Context, private val identity: DeviceIdentity) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var listener: NsdManager.RegistrationListener? = null

    fun start(port: Int = EspHomeServer.DEFAULT_PORT) {
        val info = NsdServiceInfo().apply {
            serviceName = identity.deviceName
            serviceType = "_esphomelib._tcp"
            this.port = port
            setAttribute("mac", identity.macPlain)
            setAttribute("version", ApiConnection.REPORTED_ESPHOME_VERSION)
            setAttribute("platform", "ANDROID")
            setAttribute("board", "android")
            setAttribute("network", "wifi")
            setAttribute("friendly_name", "TesserApp")
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {
                Log.i(TAG, "mDNS registered: ${i.serviceName}")
            }

            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {
                Log.e(TAG, "mDNS registration failed: $code")
            }

            override fun onServiceUnregistered(i: NsdServiceInfo) {
                Log.i(TAG, "mDNS unregistered")
            }

            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {
                Log.e(TAG, "mDNS unregistration failed: $code")
            }
        }
        listener = l
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
    }

    fun stop() {
        listener?.let { runCatching { nsd.unregisterService(it) } }
        listener = null
    }

    private companion object { const val TAG = "NsdAdvertiser" }
}
