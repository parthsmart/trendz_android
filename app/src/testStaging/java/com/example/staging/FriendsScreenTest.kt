package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FriendsScreenTest {
    @Test fun requestActionsFollowApprovalStage() {
        val request = JSONObject().put("direction", "in").put("status", "pending_student")
        assertEquals(listOf(FriendAction.ACCEPT, FriendAction.DECLINE), request.friendActions())
        request.put("status", "pending_staff")
        assertEquals(emptyList<FriendAction>(), request.friendActions())
        request.put("direction", "out")
        assertEquals(listOf(FriendAction.CANCEL), request.friendActions())
    }

    @Test fun searchUsesOnlyTheSelectedList() {
        val home = JSONObject("""{"friends":[{"name":"Anya"},{"name":"Riya"}],"requests":[{"name":"Anya"}]}""")
        assertEquals("Anya", home.people("friends", " ANY ").single().getString("name"))
        assertEquals(0, home.people("requests", "Riya").size)
        assertEquals(0, home.people("classmates").size)
    }
}
