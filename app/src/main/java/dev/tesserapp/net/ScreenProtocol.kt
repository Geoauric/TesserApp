package dev.tesserapp.net

import dev.tesserapp.device.DeviceState
import dev.tesserapp.device.LayoutSnapshot
import dev.tesserapp.device.SaverMessage
import dev.tesserapp.device.ScreenShape
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Receiver side of Tessera's "protocol 2" (add-on: screen_manager/app/page_delivery.py,
 * firmware: components/smart_display/page_receiver.cpp). Messages arrive as JSON text in the
 * `message` argument of the ESPHome action `screen_message`; the return value is the JSON
 * answer (`status`, `rev`, capability flags).
 *
 * Implemented: hello (session lease), sequencing, begin, page, tile, value, commit, ping.
 * Everything else is acknowledged without effect. Tile contents are stored raw; drawing them
 * is the renderer's job.
 */
class ScreenProtocol(
    private val shapeProvider: () -> ScreenShape = { DeviceState.shape.value },
    private val random: SecureRandom = SecureRandom(),
) {
    private var lease: String? = null
    private var helloId: String? = null
    private var lastSeq = 0
    private var lastHash = 0
    /** `rev` of the last accepted packet, echoed in every answer (the add-on rejects answers that do not match). */
    private var answerRev = "0000000000000000"

    private var committedRev: String? = null
    private var committed = false
    private var begun = false
    private var transferRev: String? = null
    private var title = ""
    private var home = 0
    private var expectedPages = 0
    private var expectedTiles = 0
    private var gridColumns = 0
    private var gridRows = 0
    private val pages = HashMap<Int, JSONObject>()
    private val tiles = HashMap<Int, JSONObject>()

    @Synchronized
    fun handle(payload: String): String {
        val answer = process(payload)
        DeviceState.inboxStatus.value = answer.first
        return answer.second
    }

    private fun process(payload: String): Pair<String, String> {
        if (payload.length > MAX_MESSAGE) return reply("Error: message too large")
        val root = try { JSONObject(payload) } catch (e: JSONException) { return reply("Error: invalid message") }
        val version = root.optInt("v", -1)
        if (version != PROTOCOL) {
            return reply(if (version == 1) "Configuration problem. Update add-on." else "Error: protocol version")
        }
        val op = root.optString("op")
        if (op == "hello") return hello(root)

        val session = root.optString("session")
        val rev = root.optString("rev")
        if (!isKey(session) || !isKey(rev) || !root.has("seq")) return reply("Error: invalid message")
        val seq = root.optInt("seq", 0)
        val hash = payload.hashCode()
        if (session != lease || seq == 0 || seq < lastSeq) return reply("Error: obsolete message")
        if (seq == lastSeq) {
            if (hash != lastHash) return reply("Error: obsolete message")
            return reply(if (committed) "Synced" else "Loading tiles")
        }
        lastSeq = seq
        lastHash = hash
        answerRev = rev
        DeviceState.sessionKey = session
        DeviceState.revKey = rev

        return when (op) {
            "begin" -> begin(root, rev)
            "page" -> page(root)
            "tile" -> tile(root)
            "state" -> state(root)
            "saver" -> saver(root)
            "camera" -> camera(root)
            "value" -> value(root)
            "commit" -> commit()
            "ping" -> reply(if (committed) "Synced" else "Resend needed")
            // appearance, bar, bar_value, sums, saver, call, ... : not handled yet.
            else -> reply(if (committed) "Synced" else "Resend needed")
        }
    }

    private fun hello(root: JSONObject): Pair<String, String> {
        val request = root.optString("request")
        if (!isKey(request)) return reply("Error: invalid message")
        if (lease == null || request != helloId) {
            lease = randomKey()
            helloId = request
            lastSeq = 0
            lastHash = 0
            begun = false // a session has one begin; the layout already committed stays (firmware: page_protocol grant)
        }
        val answer = base("Session:$lease")
        answer.put("session", lease)
        answer.put("request", request)
        return "Session:$lease" to answer.toString()
    }

    private fun begin(root: JSONObject, rev: String): Pair<String, String> {
        val pageCount = root.optInt("pages", 0)
        val tileCount = root.optInt("tiles", -1)
        val homePage = root.optInt("home", -1)
        val keepalive = root.optInt("keepalive", 0)
        val title = root.optString("title", "\u0000")
        val shape = shapeProvider()
        var columns = shape.columns
        var rows = shape.rows
        if (root.has("grid")) {
            val cells = root.optJSONArray("grid")
            if (cells == null || cells.length() != 2) return reply("Error: grid")
            columns = cells.optInt(0, 0)
            rows = cells.optInt(1, 0)
        }
        if (columns !in 1..6 || rows !in 1..6 || columns * rows > MAX_TILES) return reply("Error: grid")
        if (pageCount < 1 || pageCount > MAX_PAGES || tileCount < 0 || tileCount > MAX_TILES ||
            homePage < 0 || homePage >= pageCount || keepalive !in 5..3600 || title == "\u0000" || title.length > 96
        ) return reply("Error: invalid message")

        DeviceState.clock24h.value = root.optBoolean("clock_24h", true)
        DeviceState.inbox = root.optString("inbox")
        if (begun) return reply("Error: invalid message")
        begun = true
        // Same revision and size as the layout on the screen: nothing to send, the add-on resumes (applied = true).
        if (committed && rev == committedRev && pageCount == expectedPages && tileCount == expectedTiles) return reply("Synced")
        committed = false
        gridColumns = columns
        gridRows = rows
        transferRev = rev
        this.title = title
        home = homePage
        expectedPages = pageCount
        expectedTiles = tileCount
        pages.clear()
        tiles.clear()
        return reply("Loading tiles")
    }

    private fun page(root: JSONObject): Pair<String, String> {
        val index = root.optInt("p", -1)
        if (committed || index < 0 || index >= expectedPages || pages.containsKey(index)) return reply("Error: invalid message")
        pages[index] = root
        return reply("Loading tiles")
    }

    private fun tile(root: JSONObject): Pair<String, String> {
        val index = root.optInt("i", -1)
        if (index < 0 || index >= MAX_TILES) return reply("Error: invalid message")
        tiles[index] = root
        if (committed) publish()
        return reply(if (committed) "Synced" else "Loading tiles")
    }

    private fun value(root: JSONObject): Pair<String, String> {
        val index = root.optInt("i", -1)
        val old = tiles[index] ?: return reply("Resend needed")
        old.put("state", root.opt("state"))
        if (root.has("icon")) (old.optJSONObject("o") ?: JSONObject().also { old.put("o", it) }).put("icon", root.opt("icon"))
        if (committed) publish()
        return reply("Synced")
    }

    /**
     * A tile's new state (op "state", after the first `tile`). It carries what changed (state, attributes,
     * extras, icon) but not the options: the tile keeps its `o` (display, size, ...) and its place unless the
     * message brings its own.
     */
    private fun state(root: JSONObject): Pair<String, String> {
        val index = root.optInt("i", -1)
        if (index < 0 || index >= MAX_TILES) return reply("Error: invalid message")
        val old = tiles[index] ?: return reply("Resend needed")
        val merged = JSONObject(old.toString())
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in ENVELOPE || key == "icon") continue
            merged.put(key, root.get(key))
        }
        merged.put("op", "tile")
        val icon = root.optString("icon")
        if (icon.isNotEmpty()) (merged.optJSONObject("o") ?: JSONObject().also { merged.put("o", it) }).put("icon", icon)
        tiles[index] = merged
        if (committed) publish()
        return reply(if (committed) "Synced" else "Loading tiles")
    }

    private fun snapshot() = LayoutSnapshot(
        rev = committedRev ?: "", title = title, home = home, columns = gridColumns, rows = gridRows,
        pages = (0 until expectedPages).map { JSONObject(pages.getValue(it).toString()) },
        // copies: the UI thread reads the snapshot while later messages keep changing the stored tiles
        tiles = tiles.mapValues { JSONObject(it.value.toString()) },
    )

    private fun publish() {
        DeviceState.layout.value = snapshot()
    }

    private fun commit(): Pair<String, String> {
        if (committed) return reply("Synced")
        if (pages.size != expectedPages || tiles.size != expectedTiles) return reply("Error: incomplete layout")
        committed = true
        committedRev = transferRev
        publish()
        return reply("Synced")
    }

    /** What the screensaver shows now (docs/SCREENSAVER.md); no kind means none. */
    private fun saver(root: JSONObject): Pair<String, String> {
        val kind = root.optString("k")
        DeviceState.saver.value = if (kind.isEmpty()) null else SaverMessage(
            kind, root.optString("e"), root.optString("n"), root.optString("t"), root.optJSONObject("x"), root.optJSONObject("cf"),
            if (root.isNull("w")) "" else root.optString("w"), root.optJSONArray("wi"),
        )
        return reply(if (committed) "Synced" else "Resend needed")
    }

    /** An answer to a picture question (docs/PICTURES.md): its number and the link to the picture. */
    private fun camera(root: JSONObject): Pair<String, String> {
        if (root.optString("t") == "q") PictureClient.answer(root.optInt("n", -1), root.optString("u"))
        return reply(if (committed) "Synced" else "Resend needed")
    }

    private fun reply(status: String): Pair<String, String> = status to base(status).toString()

    /** The answer every call gets: status plus what this "firmware" can do (see core.yaml `screen_message`). */
    private fun base(status: String): JSONObject {
        val o = JSONObject()
        o.put("status", status)
        // The add-on checks that every answer echoes its packet: request, session, seq and rev.
        o.put("request", helloId ?: "")
        o.put("session", lease ?: "")
        o.put("seq", lastSeq)
        // The add-on reads this after begin and commit: true once the layout is on the screen.
        o.put("applied", committed)
        o.put("rev", answerRev)
        o.put("protocol", PROTOCOL)
        o.put("tile_sizes", org.json.JSONArray(listOf("single", "wide", "full")))
        o.put("bar_values", 1)
        o.put("appearance_updates", 1)
        o.put("group_lamps", 1)
        o.put("tile_keys", 1)
        o.put("tile_repeats", 1)
        o.put("free_pages", 1)
        o.put("max_tiles", MAX_TILES)
        o.put("max_pages", MAX_PAGES)
        o.put("max_bar_items", 8)
        o.put("grids", grids())
        // What this screen draws beyond the basics; the add-on sends a display only to a screen that says it can.
        // weather_hours: a weather tile set to "hourly" draws the next hours; without it the add-on sends "forecast".
        o.put("features", org.json.JSONArray(FEATURES))
        return o
    }

    // TODO: ranges are placeholders; Tessera's editor limits grids by them.
    private fun grids(): JSONObject {
        val shape = shapeProvider()
        fun way(columns: Int, rows: Int) = JSONObject()
            .put("columns", columns).put("rows", rows)
            .put("min", org.json.JSONArray(listOf(1, 1)))
            .put("max", org.json.JSONArray(listOf(6, 6)))
        return JSONObject()
            .put("upright", shape.height > shape.width)
            .put("landscape", way(shape.columns, shape.rows))
            .put("portrait", way(shape.rows, shape.columns))
    }

    private fun randomKey(): String = "%016x".format(random.nextLong())

    private fun isKey(text: String) = text.isNotEmpty() && text.length <= 16 && text.all { it in "0123456789abcdef" }

    companion object {
        const val PROTOCOL = 2
        const val MAX_MESSAGE = 4096
        const val MAX_TILES = 64
        const val MAX_PAGES = 8
        // weather_hours: a weather tile may be "hourly". clock_library: a clock tile may be any of the library's faces
        // (analog = Rim, dial, digital = Dots, stack, corner, ring, fan, sun, words, lcd, wander, onedot, pride).
        // clock_faces, screensaver, pictures, saver_photos: the screensaver (clock, music cover, camera, photos) and the
        // pictures it asks for.
        val FEATURES = listOf("weather_hours", "clock_library", "clock_faces", "screensaver", "pictures", "saver_photos")
        private val ENVELOPE = setOf("op", "v", "session", "seq", "rev")
    }
}
