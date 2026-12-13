package dev.tesserapp.device

import android.content.Context
import java.security.SecureRandom

/** Stable identity the app presents to Home Assistant (name + pseudo MAC), generated once. */
class DeviceIdentity(val deviceName: String, private val mac: ByteArray) {
    val macColon: String get() = mac.joinToString(":") { "%02X".format(it) }
    val macPlain: String get() = mac.joinToString("") { "%02x".format(it) }

    companion object {
        private const val PREFS = "identity"

        fun load(context: Context): DeviceIdentity {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var name = prefs.getString("name", null)
            var macHex = prefs.getString("mac", null)
            if (name == null || macHex == null) {
                val mac = ByteArray(6).also { SecureRandom().nextBytes(it) }
                // locally administered, unicast
                mac[0] = ((mac[0].toInt() and 0xFC) or 0x02).toByte()
                macHex = mac.joinToString("") { "%02x".format(it) }
                name = "tesserapp-" + macHex.takeLast(6)
                prefs.edit().putString("name", name).putString("mac", macHex).apply()
            }
            val bytes = ByteArray(6) { i -> macHex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            return DeviceIdentity(name, bytes)
        }
    }
}
