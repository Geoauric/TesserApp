package dev.tesserapp.device

import kotlin.math.abs
import kotlin.math.max

/** Where the device lies, from its accelerometer (m/s², the reading points up): face up, which edge is up or down. */
object Position {
    private const val AXIS = 6.5f

    fun of(x: Float, y: Float, z: Float): String = when {
        z > AXIS -> "Face up"
        z < -AXIS -> "Face down"
        y > AXIS -> "Top edge up"
        y < -AXIS -> "Top edge down"
        x > AXIS -> "Left edge down"
        x < -AXIS -> "Right edge down"
        else -> "Tilted"
    }
}

/** The screen orientation setting (Auto, Portrait, Landscape) and Android's orientation modes. */
object Rotations {
    // ActivityInfo.SCREEN_ORIENTATION_*, spelled out so this stays free of Android.
    const val UNSPECIFIED = -1
    const val LANDSCAPE = 0
    const val PORTRAIT = 1

    const val AUTO_MODE = 0
    const val PORTRAIT_MODE = 1
    const val LANDSCAPE_MODE = 2
    val NAMES = listOf("Auto", "Portrait", "Landscape")

    /** The orientation to request for a setting: Auto leaves it to the sensor and the system's rotation lock. */
    fun requested(mode: Int): Int = when (mode) {
        PORTRAIT_MODE -> PORTRAIT
        LANDSCAPE_MODE -> LANDSCAPE
        else -> UNSPECIFIED
    }

    fun modeOf(name: String): Int? = NAMES.indexOf(name).takeIf { it >= 0 }

    /** Android's Surface.ROTATION_* (0..3) as degrees. */
    fun degrees(surfaceRotation: Int): Int = (surfaceRotation and 3) * 90
}

/**
 * Lets a reading through when enough time has passed and it differs enough from the last one let through, so a sensor
 * that reports many times a second does not flood Home Assistant.
 */
class Throttle<T>(private val minMillis: Long, private val differs: (old: T, new: T) -> Boolean) {
    private var last: T? = null
    private var at = 0L

    fun accept(value: T, now: Long): Boolean {
        val old = last
        if (old != null && (now - at < minMillis || !differs(old, value))) return false
        last = value
        at = now
        return true
    }

    companion object {
        /** Illuminance: a change of a tenth, and at least 2 lx. */
        fun lux() = Throttle<Float>(3_000) { old, new -> abs(new - old) >= max(2f, old * 0.1f) }

        /** Acceleration: 0.4 m/s² on any axis. */
        fun acceleration() = Throttle<Triple<Float, Float, Float>>(2_000) { o, n ->
            abs(n.first - o.first) >= 0.4f || abs(n.second - o.second) >= 0.4f || abs(n.third - o.third) >= 0.4f
        }
    }
}
