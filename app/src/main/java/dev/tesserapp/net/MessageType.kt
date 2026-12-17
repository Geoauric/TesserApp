package dev.tesserapp.net

/** ESPHome native API message ids (see api.proto upstream). */
object MessageType {
    const val HELLO_REQUEST = 1
    const val HELLO_RESPONSE = 2
    const val CONNECT_REQUEST = 3
    const val CONNECT_RESPONSE = 4
    const val DISCONNECT_REQUEST = 5
    const val DISCONNECT_RESPONSE = 6
    const val PING_REQUEST = 7
    const val PING_RESPONSE = 8
    const val DEVICE_INFO_REQUEST = 9
    const val DEVICE_INFO_RESPONSE = 10
    const val LIST_ENTITIES_REQUEST = 11
    const val LIST_ENTITIES_SENSOR_RESPONSE = 16
    const val LIST_ENTITIES_SWITCH_RESPONSE = 17
    const val LIST_ENTITIES_TEXT_SENSOR_RESPONSE = 18
    const val LIST_ENTITIES_DONE_RESPONSE = 19
    const val SUBSCRIBE_STATES_REQUEST = 20
    const val SENSOR_STATE_RESPONSE = 25
    const val SWITCH_STATE_RESPONSE = 26
    const val TEXT_SENSOR_STATE_RESPONSE = 27
    const val SWITCH_COMMAND_REQUEST = 33
    const val SUBSCRIBE_HA_SERVICES_REQUEST = 34
    const val HA_ACTION_REQUEST = 35
    const val SUBSCRIBE_HA_STATES_REQUEST = 38
    const val LIST_ENTITIES_SERVICES_RESPONSE = 41
    const val EXECUTE_SERVICE_REQUEST = 42
    const val LIST_ENTITIES_NUMBER_RESPONSE = 49
    const val NUMBER_STATE_RESPONSE = 50
    const val NUMBER_COMMAND_REQUEST = 51
    const val LIST_ENTITIES_SELECT_RESPONSE = 52
    const val SELECT_STATE_RESPONSE = 53
    const val SELECT_COMMAND_REQUEST = 54
    const val LIST_ENTITIES_TEXT_RESPONSE = 97
    const val LIST_ENTITIES_TIME_RESPONSE = 103
    const val TIME_STATE_RESPONSE = 104
    const val TIME_COMMAND_REQUEST = 105
    const val TEXT_STATE_RESPONSE = 98
    const val TEXT_COMMAND_REQUEST = 99
    const val EXECUTE_SERVICE_RESPONSE = 131
}
