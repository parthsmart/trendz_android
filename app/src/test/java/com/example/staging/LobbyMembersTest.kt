package com.example.staging

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LobbyMembersTest {
    private fun player(id: String) = JSONObject().put("id", id).put("display_name", id).put("busy", false)
    private fun page(vararg ids: String, count: Int = ids.size, more: Boolean = false, open: Boolean = true) = JSONObject()
        .put("players", JSONArray(ids.map(::player))).put("count", count).put("more", more).put("open", open)
    private fun OnlinePlayers.names() = list().map { it.getString("id") }

    @Test fun leavingOneDeviceKeepsOtherDeviceOnlineAndExcludesSelf() {
        val members = LobbyMembers("me")
        val state = JSONObject("""{"me":{"metas":[{"phx_ref":"x"}]},"mate":{"metas":[{"phx_ref":"a"}]}}""")
        assertEquals(setOf("mate"), members.update("presence_state", state))
        val joined = JSONObject("""{"joins":{"mate":{"metas":[{"phx_ref":"b"}]}}}""")
        members.update("presence_diff", joined)
        val left = JSONObject("""{"leaves":{"mate":{"metas":[{"phx_ref":"a"}]}}}""")
        assertEquals(setOf("mate"), members.update("presence_diff", left))
        assertEquals(emptySet<String>(), members.update("presence_state", JSONObject()))
    }

    @Test fun onlyOlderAppsAreReadFromTheSharedChannel() {
        val state = JSONObject("""{"web":{"metas":[{"phx_ref":"a","v":2}]},"old":{"metas":[{"phx_ref":"b"}]},"both":{"metas":[{"phx_ref":"c","v":2},{"phx_ref":"d"}]}}""")
        assertEquals(setOf("old", "both"), LobbyMembers("me").update("presence_state", state))
    }

    @Test fun framesBecomeEvents() {
        val frames = LobbyFrames("me")
        fun frame(topic: String, event: String, payload: String) =
            frames.read(JSONObject().put("topic", topic).put("event", event).put("payload", JSONObject(payload)))
        val online = frame(ONLINE_TOPIC, "broadcast", """{"event":"online","payload":{"count":4}}""")
        assertEquals(4, (online as LobbyEvent.Online).message.getInt("count"))
        assertEquals(LobbyEvent.Challenge, frame("realtime:duel-user:me", "broadcast", """{"event":"invite","payload":{}}"""))
        assertEquals(LobbyEvent.OlderApps(setOf("old")), frame(OLDER_TOPIC, "presence_state", """{"old":{"metas":[{"phx_ref":"b"}]}}"""))
        assertNull(frame("phoenix", "phx_reply", "{}"))
    }

    @Test fun updatesAddAndRemovePlayers() {
        val list = OnlinePlayers("me")
        list.load(page("a", "b"))
        val fresh = list.update(JSONObject("""{"count":3,"on":["c","me","a"],"off":["b"],"busy":["a"],"free":[]}"""))
        assertEquals(setOf("c"), fresh)
        list.add(listOf(player("c")))
        assertEquals(listOf("a", "c"), list.names())
        assertTrue(list.list()[0].getBoolean("busy"))
        assertEquals(2, list.count())
        list.check(listOf("a", "c"), JSONObject("""{"online_ids":["a"],"busy_ids":[]}"""))
        assertEquals(listOf("a"), list.names())
        assertEquals(false, list.list()[0].getBoolean("busy"))
    }

    @Test fun nobodyIsCutOffAndAPinnedFriendDoesNotShiftThePages() {
        val list = OnlinePlayers("me")
        list.load(page("a", "b", count = 4, more = true))
        list.add(listOf(player("d")))
        assertEquals(2, list.shown)
        assertEquals(emptySet<String>(), list.update(JSONObject("""{"count":6,"on":["e"]}""")))
        list.load(page("c", "d", "e", count = 5), next = true)
        assertEquals(listOf("a", "b", "d", "c", "e"), list.names())
        assertEquals(5, list.shown)
        assertEquals(5, list.count())
    }

    @Test fun aRushOrClosedMatchmakingReadsTheListAgain() {
        val list = OnlinePlayers("me")
        list.load(page("a"))
        assertNull(list.update(JSONObject("""{"count":900,"again":true}""")))
        list.load(page("a", open = false))
        assertNull(list.update(JSONObject("""{"count":3,"on":["z"]}""")))
        assertEquals(emptySet<String>(), list.update(JSONObject("""{"count":3,"off":["a"]}""")))
        assertEquals(emptyList<String>(), list.names())
    }

    @Test fun studentsOnOlderAppsAreListedOnce() {
        val list = OnlinePlayers("me")
        list.load(page("a"))
        assertEquals(setOf("old"), list.missingOlder(setOf("old", "me")))
        list.older(setOf("a", "old"), listOf(player("a"), player("old")))
        assertEquals(listOf("a", "old"), list.names())
        assertEquals(2, list.count())
        list.older(emptySet(), emptyList())
        assertEquals(listOf("a"), list.names())
    }

    @Test fun labelsSayWhereAPlayerIsFrom() {
        assertEquals("Friend · Level 2", player("a").put("friend", true).put("level", "Level 2").onlineLabel())
        assertEquals("Your centre", player("a").put("classmate", true).onlineLabel())
        assertEquals("Kota · Level 1", player("a").put("centre_name", "Kota").put("level", "Level 1").onlineLabel())
        assertEquals("Another centre", player("a").onlineLabel())
    }
}
