package dev.tesserapp.device

/** Whether a time of day falls in the night, which may run past midnight (22:00 to 07:00). */
object NightWindow {
    /** All three in minutes since midnight. A start equal to the end is no night at all. */
    fun active(now: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> now in start until end
        else -> now >= start || now < end
    }
}

/** What the screen's brightness should be, from Tessera's settings. */
object Brightness {
    /**
     * The percent for the window, or null to leave the brightness to the system. Night brightness replaces the normal
     * one; standby only dims, never brightens, so it takes the lower of the two. A system brightness stands in for the
     * normal one when standby needs a number to compare with.
     */
    fun target(normal: Int, system: Int, night: Boolean, nightPercent: Int, standby: Boolean, standbyPercent: Int): Int? {
        val base: Int? = if (night) nightPercent else if (normal >= 0) normal else null
        return if (standby) minOf(base ?: system, standbyPercent) else base
    }
}

/** Whether the screen has been left alone long enough. */
object Idle {
    fun reached(enabled: Boolean, idleMillis: Long, seconds: Int): Boolean = enabled && idleMillis >= seconds * 1000L
}
