package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LobbyMembersTest {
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
}
