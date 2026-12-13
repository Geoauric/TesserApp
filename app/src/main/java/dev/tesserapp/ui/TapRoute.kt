package dev.tesserapp.ui

import dev.tesserapp.net.HaCall
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a short tap on a tile does, following the firmware's tile_controls::tap_route and
 * optimistic_lvgl.h: lights, switches, fans and automations are switched on or off by what the tile shows (never
 * `toggle`, so a quick second tap sends the opposite), scenes and scripts run, buttons press, timers start or pause.
 * Tiles that open a card on a tap (locks, covers, media, climate, ...) do nothing yet.
 */
object TapRoute {
    private val SWITCHED = setOf("light", "switch", "input_boolean", "fan", "automation", "remote")

    fun of(tile: Tile): HaCall? {
        val tap = tile.options.optString("tap", "auto")
        if (tap == "none") return null
        val entity = listOf("entity_id" to tile.entity)
        val d = tile.domain

        if (tap == "action") custom(tile)?.let { return it }
        if (tap == "toggle") return if (d in SWITCHED) switched(tile) else HaCall("$d.toggle", entity)
        if (tap == "detail") return null
        return when (d) {
            "light", "switch", "input_boolean", "fan", "automation" -> switched(tile)
            "scene", "script" -> HaCall("$d.turn_on", entity)
            "button", "input_button" -> HaCall("$d.press", entity)
            "timer" -> HaCall(if (tile.state == "active") "timer.pause" else "timer.start", entity)
            else -> null
        }
    }

    /** On or off by the state the tile shows. */
    private fun switched(tile: Tile): HaCall {
        val on = tile.state != "on"
        return HaCall("${tile.domain}.${if (on) "turn_on" else "turn_off"}", listOf("entity_id" to tile.entity))
    }

    /**
     * A tile's own action. The add-on sends it in the tile's extras as {"s": service, "d": [[key, text]],
     * "t": [[key, template]]}; the stored form {"action": service, "data": {...}} in the options is read too.
     */
    private fun custom(tile: Tile): HaCall? {
        val fromExtras = tile.extras?.optJSONObject("action")
        val data = mutableListOf("entity_id" to tile.entity)
        val templates = mutableListOf<Pair<String, String>>()
        if (fromExtras != null) {
            val service = fromExtras.optString("s")
            if (service.isEmpty()) return null
            pairs(fromExtras.optJSONArray("d")).forEach { if (it.first != "entity_id") data += it }
            templates += pairs(fromExtras.optJSONArray("t"))
            return HaCall(service, data, templates)
        }
        val stored = tile.options.optJSONObject("action") ?: return null
        val service = stored.optString("action")
        if (service.isEmpty()) return null
        stored.optJSONObject("data")?.let { fields ->
            for (key in fields.keys()) if (key != "entity_id") data += key to fields.opt(key).toString()
        }
        return HaCall(service, data, templates)
    }

    private fun pairs(array: JSONArray?): List<Pair<String, String>> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            array.optJSONArray(i)?.takeIf { it.length() == 2 }?.let { it.optString(0) to it.optString(1) }
        }
    }
}
