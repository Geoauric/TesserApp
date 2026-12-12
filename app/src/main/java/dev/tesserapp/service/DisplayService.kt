package dev.tesserapp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.tesserapp.device.DeviceIdentity
import dev.tesserapp.device.DeviceState
import dev.tesserapp.device.ScreenShape
import dev.tesserapp.net.EspHomeServer
import dev.tesserapp.net.NsdAdvertiser
import dev.tesserapp.net.TesseraProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Foreground service that keeps the ESPHome API server and mDNS announcement alive. */
class DisplayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EspHomeServer? = null
    private var advertiser: NsdAdvertiser? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())

        val identity = DeviceIdentity.load(this)
        Log.i("DisplayService", "TesserApp ${packageManager.getPackageInfo(packageName, 0).versionName} started as ${identity.deviceName}")
        publishScreenFacts()
        multicastLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createMulticastLock("tesserapp:mdns").apply { setReferenceCounted(false); acquire() }
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tesserapp:server").apply { acquire() }

        server = EspHomeServer(identity, TesseraProtocol(), scope).also { it.start() }
        advertiser = NsdAdvertiser(this, identity).also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        advertiser?.stop()
        server?.stop()
        scope.cancel()
        multicastLock?.let { if (it.isHeld) it.release() }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** What the "IP address" and "Screen layout" sensors report. The grid is a rough guess from the size in dp. */
    @Suppress("DEPRECATION")
    private fun publishScreenFacts() {
        val m = resources.displayMetrics
        val widthDp = m.widthPixels / m.density
        val heightDp = m.heightPixels / m.density
        val columns = (widthDp / 240).toInt().coerceIn(2, 5)
        val rows = (heightDp / 200).toInt().coerceIn(2, 5)
        DeviceState.shape.value = ScreenShape(m.widthPixels, m.heightPixels, columns, rows, m.densityDpi)
        val ip = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo.ipAddress
        DeviceState.ipAddress.value = "%d.%d.%d.%d".format(ip and 0xFF, ip shr 8 and 0xFF, ip shr 16 and 0xFF, ip shr 24 and 0xFF)
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "TesserApp", NotificationManager.IMPORTANCE_LOW),
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("TesserApp")
            .setContentText("Visible to Home Assistant as an ESPHome device")
            .setOngoing(true)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "service"
        const val NOTIFICATION_ID = 1
    }
}
