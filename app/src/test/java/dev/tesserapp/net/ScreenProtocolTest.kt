package dev.tesserapp.net

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenProtocolTest {
    private val proto = ScreenProtocol()

    private fun send(json: String) = JSONObject(proto.handle(json))

    @Test
    fun helloGrantsSession() {
        val a = send("""{"v":2,"op":"hello","request":"00000000000000aa","features":["pictures"]}""")
        assertTrue(a.getString("status").startsWith("Session:"))
        assertEquals(16, a.getString("session").length)
        assertEquals("00000000000000aa", a.getString("request"))
    }

    @Test
    fun layoutTransferCommits() {
        val session = send("""{"v":2,"op":"hello","request":"1"}""").getString("session")
        fun msg(seq: Int, body: String) =
            """{"v":2,"session":"$session","rev":"abc","seq":$seq,$body}"""

        val begin = send(msg(1, """"op":"begin","tiles":1,"pages":1,"home":0,"title":"T","keepalive":120"""))
        assertEquals("Loading tiles", begin.getString("status"))
        // the add-on rejects an answer that does not echo its packet
        assertEquals(session, begin.getString("session"))
        assertEquals(1, begin.getInt("seq"))
        assertEquals("abc", begin.getString("rev"))
        assertEquals(2, begin.getInt("protocol"))
        assertEquals("Loading tiles", send(msg(2, """"op":"page","p":0,"id":"1","title":"","home_control":false,"excluded":false,"items":[]""")).getString("status"))
        assertEquals("Loading tiles", send(msg(3, """"op":"tile","i":0,"entity":"light.x","state":"on"""")).getString("status"))
        assertEquals("Synced", send(msg(4, """"op":"commit"""")).getString("status"))
        assertEquals("Synced", send(msg(5, """"op":"ping"""")).getString("status"))
    }

    @Test
    fun incompleteCommitIsRefused() {
        val session = send("""{"v":2,"op":"hello","request":"1"}""").getString("session")
        send("""{"v":2,"session":"$session","rev":"abc","seq":1,"op":"begin","tiles":2,"pages":1,"home":0,"title":"T","keepalive":120}""")
        val a = send("""{"v":2,"session":"$session","rev":"abc","seq":2,"op":"commit"}""")
        assertEquals("Error: incomplete layout", a.getString("status"))
    }

    @Test
    fun wrongSessionIsObsolete() {
        send("""{"v":2,"op":"hello","request":"1"}""")
        val a = send("""{"v":2,"session":"ffffffffffffffff","rev":"abc","seq":1,"op":"ping"}""")
        assertEquals("Error: obsolete message", a.getString("status"))
    }

    @Test
    fun committedLayoutSurvivesANewHelloAndIsResumed() {
        fun session(request: String) = send("""{"v":2,"op":"hello","request":"$request"}""").getString("session")
        val first = session("1")
        fun msg(session: String, seq: Int, body: String) = """{"v":2,"session":"$session","rev":"abc","seq":$seq,$body}"""
        val begin = """"op":"begin","tiles":1,"pages":1,"home":0,"title":"T","keepalive":120"""
        assertEquals(false, send(msg(first, 1, begin)).getBoolean("applied"))
        send(msg(first, 2, """"op":"page","p":0,"id":"1","title":"","home_control":false,"excluded":false,"items":[]"""))
        send(msg(first, 3, """"op":"tile","i":0,"entity":"light.x","state":"on""""))
        val commit = send(msg(first, 4, """"op":"commit""""))
        assertEquals("Synced", commit.getString("status"))
        assertEquals(true, commit.getBoolean("applied"))

        // the add-on probes with a fresh hello; the layout stays, and a begin of the same revision is "resumed"
        val second = session("2")
        val hello = send("""{"v":2,"op":"hello","request":"2"}""")
        assertEquals(true, hello.getBoolean("applied"))
        val resumed = send(msg(hello.getString("session"), 1, begin))
        assertEquals("Synced", resumed.getString("status"))
        assertEquals(true, resumed.getBoolean("applied"))
        // a session has only one begin
        assertEquals("Error: invalid message", send(msg(hello.getString("session"), 2, begin)).getString("status"))
        assertEquals(second.length, 16)
    }

    @Test
    fun stateKeepsTheTilesOptionsAndPlace() {
        val session = send("""{"v":2,"op":"hello","request":"1"}""").getString("session")
        fun msg(seq: Int, body: String) = """{"v":2,"session":"$session","rev":"abc","seq":$seq,$body}"""
        send(msg(1, """"op":"begin","tiles":1,"pages":1,"home":0,"title":"T","keepalive":120"""))
        send(msg(2, """"op":"page","p":0,"id":"1","title":"","home_control":true,"excluded":false,"items":[{"k":"clock"}]"""))
        send(msg(3, """"op":"tile","i":0,"entity":"screen.clock","name":"Clock","state":"ok","a":{},"o":{"display":"analog","size":"wide"},"slot":0"""))
        send(msg(4, """"op":"commit""""))
        // as sent by the add-on right after the commit: no options, an empty icon
        val stateBody = "\"op\":\"state\",\"i\":0,\"entity\":\"screen.clock\",\"name\":\"Clock\",\"state\":\"ok\",\"a\":{},\"icon\":\"\""
        assertEquals("Synced", send(msg(5, stateBody)).getString("status"))

        val tile = dev.tesserapp.device.DeviceState.layout.value!!.tiles.getValue(0)
        assertEquals("analog", tile.getJSONObject("o").getString("display"))
        assertEquals("wide", tile.getJSONObject("o").getString("size"))
        assertEquals(0, tile.getInt("slot"))
    }

    @Test
    fun helloSaysWhatTheScreenDraws() {
        val features = send("""{"v":2,"op":"hello","request":"1"}""").getJSONArray("features")
        val names = (0 until features.length()).map { features.getString(it) }
        // without this the add-on turns a weather tile's "hourly" into "forecast"
        assertTrue(names.contains("weather_hours"))
    }
}

