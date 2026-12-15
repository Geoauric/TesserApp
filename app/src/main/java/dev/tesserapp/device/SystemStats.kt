package dev.tesserapp.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.io.File

/** The pure parts of reading the device's figures; kept free of Android so they can be tested. */
object Stats {
    class CpuTimes(val idle: Long, val total: Long)

    /** The first line of /proc/stat: user, nice, system, idle, iowait, ... in clock ticks. */
    fun parseCpu(stat: String): CpuTimes? {
        val line = stat.lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
        val v = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        return CpuTimes(v[3] + (v.getOrNull(4) ?: 0), v.take(8).sum())
    }

    /** The share of the time between two readings that the CPU was busy, in percent. */
    fun cpuPercent(before: CpuTimes, now: CpuTimes): Float? {
        val total = now.total - before.total
        if (total <= 0) return null
        return ((total - (now.idle - before.idle)).toFloat() / total * 100f).coerceIn(0f, 100f)
    }

    /** The one-minute load average from /proc/loadavg. */
    fun parseLoadAverage(text: String): Float? = text.trim().split(" ").firstOrNull()?.toFloatOrNull()

    /** A load average as a share of the cores: 1.0 on four cores is a quarter busy. */
    fun loadPercent(load: Float, cores: Int): Float = (load / cores.coerceAtLeast(1) * 100f).coerceIn(0f, 100f)

    /** A thermal zone's reading in °C: most kernels give millidegrees, some whole degrees; anything else is no reading. */
    fun celsius(raw: Long): Float? = when {
        raw >= 1000 -> (raw / 1000f).takeIf { it < 150f }
        raw in 1..150 -> raw.toFloat()
        else -> null
    }

    /** The zone to report as the CPU: by name (cpu, soc, ...), else the first with a plausible reading. */
    fun chooseZone(zones: List<Pair<String, Float>>): Int? {
        for (word in listOf("cpu", "soc", "tsens", "cluster", "core")) {
            val i = zones.indexOfFirst { it.first.contains(word, ignoreCase = true) }
            if (i >= 0) return i
        }
        return zones.indices.firstOrNull()
    }

    fun batteryStatusName(status: Int): String = when (status) {
        BATTERY_CHARGING -> "Charging"
        BATTERY_DISCHARGING -> "Discharging"
        BATTERY_NOT_CHARGING -> "Not charging"
        BATTERY_FULL -> "Full"
        else -> "Unknown"
    }

    // BatteryManager.BATTERY_STATUS_*
    private const val BATTERY_CHARGING = 2
    private const val BATTERY_DISCHARGING = 3
    private const val BATTERY_NOT_CHARGING = 4
    private const val BATTERY_FULL = 5
}

/**
 * Reads what the device says about itself into [DeviceState]: CPU load and temperature, battery, memory, storage.
 * What an app may read varies by Android version and device; a figure it cannot read is not offered to Home Assistant.
 */
class SystemStats(private val context: Context) {
    private val cores = Runtime.getRuntime().availableProcessors()
    private var previousCpu: Stats.CpuTimes? = null
    private var statReadable = true
    private var zonePath: File? = null

    /** Decides what this device offers; call before the entities are listed. */
    fun probe() {
        DeviceState.hasCpuLoad = readCpuTimes() != null || readLoadAverage() != null
        zonePath = findZone()
        DeviceState.hasCpuTemperature = zonePath != null
        DeviceState.hasBattery = battery()?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false) == true
        sample()
    }

    /** One reading of everything. */
    fun sample() {
        if (DeviceState.hasCpuLoad) DeviceState.cpuLoad.value = cpuLoad()?.let { round(it) }
        zonePath?.let { path -> DeviceState.cpuTemperature.value = readZone(path)?.let { round(it) } }
        battery()?.let { b ->
            if (DeviceState.hasBattery) {
                val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (level >= 0 && scale > 0) DeviceState.batteryLevel.value = round(level * 100f / scale)
                val tenths = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                if (tenths != Int.MIN_VALUE) DeviceState.batteryTemperature.value = round(tenths / 10f)
                DeviceState.batteryStatus.value = Stats.batteryStatusName(b.getIntExtra(BatteryManager.EXTRA_STATUS, 1))
            }
        }
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        DeviceState.memoryFreeMb.value = round(info.availMem / 1048576f)
        runCatching { StatFs(Environment.getDataDirectory().path).availableBytes / 1073741824f }
            .getOrNull()?.let { DeviceState.storageFreeGb.value = round(it) }
    }

    private fun round(v: Float) = Math.round(v * 10f) / 10f

    private fun battery(): Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    private fun readCpuTimes(): Stats.CpuTimes? {
        if (!statReadable) return null
        return runCatching { Stats.parseCpu(File("/proc/stat").readText()) }.getOrNull().also { if (it == null) statReadable = false }
    }

    private fun readLoadAverage(): Float? = runCatching { Stats.parseLoadAverage(File("/proc/loadavg").readText()) }.getOrNull()

    /** The CPU's busy share from /proc/stat; Android 8 and later often hides that file, then the load average stands in. */
    private fun cpuLoad(): Float? {
        readCpuTimes()?.let { now ->
            val before = previousCpu
            previousCpu = now
            if (before != null) return Stats.cpuPercent(before, now)
        }
        return readLoadAverage()?.let { Stats.loadPercent(it, cores) }
    }

    private fun readZone(zone: File): Float? =
        runCatching { File(zone, "temp").readText().trim().toLong() }.getOrNull()?.let { Stats.celsius(it) }

    private fun findZone(): File? {
        val dirs = File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }?.sortedBy { it.name } ?: return null
        val readable = dirs.mapNotNull { dir ->
            val temp = readZone(dir) ?: return@mapNotNull null
            val type = runCatching { File(dir, "type").readText().trim() }.getOrDefault("")
            Triple(dir, type, temp)
        }
        val i = Stats.chooseZone(readable.map { it.second to it.third }) ?: return null
        return readable[i].first
    }
}
