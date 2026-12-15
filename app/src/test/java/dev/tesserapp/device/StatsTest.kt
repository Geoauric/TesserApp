package dev.tesserapp.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    @Test
    fun cpuBusyShareBetweenTwoReadings() {
        val before = Stats.parseCpu("cpu  100 0 100 800 0 0 0 0 0 0\ncpu0 50 0 50 400 0 0 0 0 0 0")!!
        val now = Stats.parseCpu("cpu  200 0 200 1000 0 0 0 0 0 0")!!
        // 400 ticks passed, 200 of them idle: half busy
        assertEquals(50f, Stats.cpuPercent(before, now)!!, 0.01f)
        assertNull(Stats.cpuPercent(now, now))
    }

    @Test
    fun cpuLineNeedsFourFields() {
        assertNull(Stats.parseCpu("cpu  1 2 3"))
        assertNull(Stats.parseCpu("intr 1 2 3 4"))
    }

    @Test
    fun loadAverageAsShareOfTheCores() {
        assertEquals(1.5f, Stats.parseLoadAverage("1.50 1.20 0.90 2/512 12345")!!, 1e-6f)
        assertEquals(25f, Stats.loadPercent(1f, 4), 1e-6f)
        assertEquals(100f, Stats.loadPercent(9f, 4), 1e-6f) // never above 100
    }

    @Test
    fun thermalReadings() {
        assertEquals(45f, Stats.celsius(45000)!!, 1e-6f) // millidegrees
        assertEquals(38f, Stats.celsius(38)!!, 1e-6f)    // whole degrees
        assertNull(Stats.celsius(0))
        assertNull(Stats.celsius(-5000))
        assertNull(Stats.celsius(250000))                // 250 °C is no CPU
    }

    @Test
    fun theCpuZoneByName() {
        val zones = listOf("battery" to 30f, "cpu-thermal" to 41f, "soc" to 40f)
        assertEquals(1, Stats.chooseZone(zones))
        assertEquals(0, Stats.chooseZone(listOf("pa-therm" to 35f, "xo" to 30f))) // no name fits: the first
        assertNull(Stats.chooseZone(emptyList()))
    }

    @Test
    fun batteryStatusNames() {
        assertEquals("Charging", Stats.batteryStatusName(2))
        assertEquals("Full", Stats.batteryStatusName(5))
        assertEquals("Unknown", Stats.batteryStatusName(1))
    }
}
