package dev.tesserapp.device

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock

/** Reads the light sensor and the accelerometer into [DeviceState], as far as the device has them. */
class SensorHub(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val light = manager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val luxThrottle = Throttle.lux()
    private val accelThrottle = Throttle.acceleration()
    private val positionThrottle = Throttle<String>(1_000) { old, new -> old != new }
    private var smooth: Triple<Float, Float, Float>? = null

    fun start() {
        DeviceState.hasLightSensor = light != null
        DeviceState.hasAccelerometer = accelerometer != null
        light?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        accelerometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        manager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        when (event.sensor.type) {
            Sensor.TYPE_LIGHT -> event.values.firstOrNull()?.let { lux ->
                if (luxThrottle.accept(lux, now)) DeviceState.ambientLux.value = lux
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val (x, y, z) = event.values.let { Triple(it[0], it[1], it[2]) }
                // A low-pass filter: the slow part is gravity, which says how the device lies; jolts fade out.
                val s = smooth?.let { Triple(it.first + ALPHA * (x - it.first), it.second + ALPHA * (y - it.second), it.third + ALPHA * (z - it.third)) }
                    ?: Triple(x, y, z)
                smooth = s
                if (accelThrottle.accept(s, now)) DeviceState.acceleration.value = s
                val position = Position.of(s.first, s.second, s.third)
                if (positionThrottle.accept(position, now)) DeviceState.position.value = position
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private companion object {
        const val ALPHA = 0.15f
    }
}
