package dev.tesserapp.net

import com.google.protobuf.MessageLite
import dev.tesserapp.api.proto.EntityCategory
import dev.tesserapp.api.proto.ListEntitiesNumberResponse
import dev.tesserapp.api.proto.ListEntitiesSelectResponse
import dev.tesserapp.api.proto.ListEntitiesSensorResponse
import dev.tesserapp.api.proto.ListEntitiesSwitchResponse
import dev.tesserapp.api.proto.ListEntitiesTimeResponse
import dev.tesserapp.api.proto.SwitchCommandRequest
import dev.tesserapp.api.proto.SwitchStateResponse
import dev.tesserapp.api.proto.TimeCommandRequest
import dev.tesserapp.api.proto.TimeStateResponse
import dev.tesserapp.api.proto.ListEntitiesTextSensorResponse
import dev.tesserapp.api.proto.NumberCommandRequest
import dev.tesserapp.api.proto.NumberMode
import dev.tesserapp.api.proto.NumberStateResponse
import dev.tesserapp.api.proto.SelectCommandRequest
import dev.tesserapp.api.proto.SelectStateResponse
import dev.tesserapp.api.proto.SensorStateClass
import dev.tesserapp.api.proto.SensorStateResponse
import dev.tesserapp.api.proto.TextSensorStateResponse
import dev.tesserapp.device.DeviceSettings
import dev.tesserapp.device.DeviceState
import dev.tesserapp.device.Rotations
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/** A message of the API: its type id and the message itself. */
typealias ApiMessage = Pair<Int, MessageLite>

/**
 * An entity the device offers to Home Assistant: how it is listed, the flow of its states, and the command that sets
 * it. The key is derived from the object id, as ESPHome does.
 */
abstract class Entity(val objectId: String, val name: String) {
    val key: Int = Fnv.hash(objectId)
    abstract fun listing(): ApiMessage
    abstract fun states(): Flow<ApiMessage>

    /** @return true when [type] and [payload] were a command for this entity. */
    open fun command(type: Int, payload: ByteArray): Boolean = false
}

class SensorEntity(
    objectId: String,
    name: String,
    private val unit: String,
    private val decimals: Int,
    private val deviceClass: String,
    private val value: Flow<Float?>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_NONE,
    private val disabledByDefault: Boolean = false,
    private val icon: String = "",
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_SENSOR_RESPONSE to
        ListEntitiesSensorResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .setUnitOfMeasurement(unit).setAccuracyDecimals(decimals).setDeviceClass(deviceClass)
            .setStateClass(SensorStateClass.STATE_CLASS_MEASUREMENT)
            .setDisabledByDefault(disabledByDefault).setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = value.map {
        MessageType.SENSOR_STATE_RESPONSE to
            SensorStateResponse.newBuilder().setKey(key).setState(it ?: 0f).setMissingState(it == null).build()
    }
}

class TextSensorEntity(
    objectId: String,
    name: String,
    private val value: Flow<String>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_NONE,
    private val icon: String = "",
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_TEXT_SENSOR_RESPONSE to
        ListEntitiesTextSensorResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = value.map {
        MessageType.TEXT_SENSOR_STATE_RESPONSE to TextSensorStateResponse.newBuilder().setKey(key).setState(it).build()
    }
}

class NumberEntity(
    objectId: String,
    name: String,
    private val min: Float,
    private val max: Float,
    private val step: Float,
    private val unit: String,
    private val value: Flow<Float>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_CONFIG,
    private val icon: String = "",
    private val mode: NumberMode = NumberMode.NUMBER_MODE_SLIDER,
    private val onSet: (Float) -> Unit,
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_NUMBER_RESPONSE to
        ListEntitiesNumberResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .setMinValue(min).setMaxValue(max).setStep(step).setUnitOfMeasurement(unit).setMode(mode)
            .setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = value.map {
        MessageType.NUMBER_STATE_RESPONSE to NumberStateResponse.newBuilder().setKey(key).setState(it).build()
    }

    override fun command(type: Int, payload: ByteArray): Boolean {
        if (type != MessageType.NUMBER_COMMAND_REQUEST) return false
        val c = NumberCommandRequest.parseFrom(payload)
        if (c.key != key) return false
        onSet(c.state)
        return true
    }
}

class SwitchEntity(
    objectId: String,
    name: String,
    private val value: Flow<Boolean>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_CONFIG,
    private val icon: String = "",
    private val onSet: (Boolean) -> Unit,
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_SWITCH_RESPONSE to
        ListEntitiesSwitchResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = value.map {
        MessageType.SWITCH_STATE_RESPONSE to SwitchStateResponse.newBuilder().setKey(key).setState(it).build()
    }

    override fun command(type: Int, payload: ByteArray): Boolean {
        if (type != MessageType.SWITCH_COMMAND_REQUEST) return false
        val c = SwitchCommandRequest.parseFrom(payload)
        if (c.key != key) return false
        onSet(c.state)
        return true
    }
}

/** A time of day, kept as minutes since midnight. */
class TimeEntity(
    objectId: String,
    name: String,
    private val minutes: Flow<Int>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_CONFIG,
    private val icon: String = "",
    private val onSet: (Int) -> Unit,
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_TIME_RESPONSE to
        ListEntitiesTimeResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = minutes.map {
        MessageType.TIME_STATE_RESPONSE to
            TimeStateResponse.newBuilder().setKey(key).setHour(it / 60).setMinute(it % 60).setSecond(0).build()
    }

    override fun command(type: Int, payload: ByteArray): Boolean {
        if (type != MessageType.TIME_COMMAND_REQUEST) return false
        val c = TimeCommandRequest.parseFrom(payload)
        if (c.key != key) return false
        onSet(c.hour * 60 + c.minute)
        return true
    }
}

class SelectEntity(
    objectId: String,
    name: String,
    private val options: List<String>,
    private val value: Flow<String>,
    private val category: EntityCategory = EntityCategory.ENTITY_CATEGORY_CONFIG,
    private val icon: String = "",
    private val onSet: (String) -> Unit,
) : Entity(objectId, name) {
    override fun listing(): ApiMessage = MessageType.LIST_ENTITIES_SELECT_RESPONSE to
        ListEntitiesSelectResponse.newBuilder().setObjectId(objectId).setKey(key).setName(name).setIcon(icon)
            .addAllOptions(options).setEntityCategory(category).build()

    override fun states(): Flow<ApiMessage> = value.map {
        MessageType.SELECT_STATE_RESPONSE to SelectStateResponse.newBuilder().setKey(key).setState(it).build()
    }

    override fun command(type: Int, payload: ByteArray): Boolean {
        if (type != MessageType.SELECT_COMMAND_REQUEST) return false
        val c = SelectCommandRequest.parseFrom(payload)
        if (c.key != key) return false
        onSet(c.state)
        return true
    }
}

/**
 * What the device offers beyond the Tessera entities: brightness and orientation to set, and the readings of its
 * sensors and system. An entity is offered only where the device has what it reads (a light sensor, a battery, ...);
 * ask after the hardware was probed (SensorHub.start, SystemStats.probe).
 */
object DeviceEntities {
    val all: List<Entity> by lazy { build() }

    /** Hands a command to the entity it is for. @return false when none took it. */
    fun command(type: Int, payload: ByteArray): Boolean = all.any { it.command(type, payload) }

    private fun build(): List<Entity> = buildList {
        val config = EntityCategory.ENTITY_CATEGORY_CONFIG
        val diagnostic = EntityCategory.ENTITY_CATEGORY_DIAGNOSTIC

        // Settings. The names are Tessera's own where it has them (Normal brightness), so its settings and these agree.
        add(
            NumberEntity(
                "normal_brightness", "Normal brightness", 1f, 100f, 1f, "%",
                combine(DeviceState.brightnessSetting, DeviceState.systemBrightness) { set, system -> (if (set >= 0) set else system).toFloat() },
                icon = "mdi:brightness-6",
            ) { DeviceSettings.setBrightness(it.roundToInt()) },
        )
        add(
            SelectEntity(
                "screen_orientation", "Screen orientation", Rotations.NAMES,
                DeviceState.orientationSetting.map { Rotations.NAMES[it.coerceIn(0, Rotations.NAMES.size - 1)] },
                category = config, icon = "mdi:screen-rotation",
            ) { name -> Rotations.modeOf(name)?.let { DeviceSettings.setOrientation(it) } },
        )
        // Standby, night and "back to page 1": Tessera's setting entities (docs/SETTINGS.md). Any of "Night mode", "Night
        // starts", "Night ends", "Back to page 1" tells the add-on that this screen owns its settings and that these
        // entities, not the layout message, hold them.
        // The look: "Dark mode" is Tessera's own switch (in ApiConnection); this one hands it to the night window.
        add(SwitchEntity("auto_dark_mode", "Auto dark mode", DeviceState.autoDark, icon = "mdi:theme-light-dark") { DeviceSettings.setAutoDark(it) })
        add(SwitchEntity("auto_standby", "Auto standby", DeviceState.autoStandby, icon = "mdi:sleep") { DeviceSettings.setAutoStandby(it) })
        add(
            NumberEntity("standby_after", "Standby after", 60f, 86400f, 1f, "s", DeviceState.standbySeconds.map { it.toFloat() }, icon = "mdi:timer-sand", mode = NumberMode.NUMBER_MODE_BOX) {
                DeviceSettings.setStandbySeconds(it.roundToInt())
            },
        )
        add(
            NumberEntity("standby_brightness", "Standby brightness", 0f, 100f, 1f, "%", DeviceState.standbyBrightness.map { it.toFloat() }, icon = "mdi:brightness-5") {
                DeviceSettings.setStandbyBrightness(it.roundToInt())
            },
        )
        add(SwitchEntity("night_mode", "Night mode", DeviceState.nightMode, icon = "mdi:weather-night") { DeviceSettings.setNightMode(it) })
        add(TimeEntity("night_starts", "Night starts", DeviceState.nightStart, icon = "mdi:weather-sunset-down") { DeviceSettings.setNightStart(it) })
        add(TimeEntity("night_ends", "Night ends", DeviceState.nightEnd, icon = "mdi:weather-sunset-up") { DeviceSettings.setNightEnd(it) })
        add(
            NumberEntity("night_brightness", "Night brightness", 0f, 100f, 1f, "%", DeviceState.nightBrightness.map { it.toFloat() }, icon = "mdi:brightness-4") {
                DeviceSettings.setNightBrightness(it.roundToInt())
            },
        )
        add(SwitchEntity("back_to_page_1", "Back to page 1", DeviceState.autoHome, icon = "mdi:home-import-outline") { DeviceSettings.setAutoHome(it) })
        add(
            NumberEntity("back_to_page_1_after", "Back to page 1 after", 30f, 3600f, 1f, "s", DeviceState.autoHomeSeconds.map { it.toFloat() }, icon = "mdi:timer-outline", mode = NumberMode.NUMBER_MODE_BOX) {
                DeviceSettings.setAutoHomeSeconds(it.roundToInt())
            },
        )
        add(SwitchEntity("back_to_page_1_on_standby", "Back to page 1 on standby", DeviceState.homeOnStandby, icon = "mdi:home-clock-outline") { DeviceSettings.setHomeOnStandby(it) })
        add(TextSensorEntity("screen_rotation", "Screen rotation", DeviceState.rotationNow.map { "$it°" }, diagnostic, "mdi:rotate-right"))

        // Environment and position.
        if (DeviceState.hasLightSensor) {
            add(SensorEntity("ambient_light", "Ambient light", "lx", 0, "illuminance", DeviceState.ambientLux))
        }
        if (DeviceState.hasAccelerometer) {
            add(TextSensorEntity("device_position", "Device position", DeviceState.position, icon = "mdi:axis-arrow"))
            // Raw acceleration: off in Home Assistant until someone wants it, so the recorder stays quiet.
            for ((axis, pick) in listOf<Pair<String, (Triple<Float, Float, Float>) -> Float>>(
                "X" to { it.first }, "Y" to { it.second }, "Z" to { it.third },
            )) {
                add(
                    SensorEntity(
                        "acceleration_${axis.lowercase()}", "Acceleration $axis", "m/s²", 1, "",
                        DeviceState.acceleration.map { it?.let(pick) }, diagnostic, disabledByDefault = true, icon = "mdi:axis-${axis.lowercase()}-arrow",
                    ),
                )
            }
        }

        // The device itself.
        if (DeviceState.hasCpuLoad) add(SensorEntity("cpu_load", "CPU load", "%", 1, "", DeviceState.cpuLoad, diagnostic, icon = "mdi:cpu-64-bit"))
        if (DeviceState.hasCpuTemperature) add(SensorEntity("cpu_temperature", "CPU temperature", "°C", 1, "temperature", DeviceState.cpuTemperature, diagnostic))
        if (DeviceState.hasBattery) {
            add(SensorEntity("battery_level", "Battery level", "%", 0, "battery", DeviceState.batteryLevel))
            add(SensorEntity("battery_temperature", "Battery temperature", "°C", 1, "temperature", DeviceState.batteryTemperature, diagnostic))
            add(TextSensorEntity("battery_status", "Battery status", DeviceState.batteryStatus, diagnostic, "mdi:battery-charging"))
        }
        add(SensorEntity("memory_free", "Memory free", "MB", 0, "data_size", DeviceState.memoryFreeMb, diagnostic, icon = "mdi:memory"))
        add(SensorEntity("storage_free", "Storage free", "GB", 1, "data_size", DeviceState.storageFreeGb, diagnostic, icon = "mdi:harddisk"))
    }
}
