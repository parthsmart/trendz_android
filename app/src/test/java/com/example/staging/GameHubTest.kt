package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameHubTest {
    @Test fun homeShowsPlayTab() {
        assertEquals(GameTab.Play, currentGameTab(HubState(signedIn = true)))
    }

    @Test fun signedOutHasNoTabs() {
        assertNull(currentGameTab(HubState(signedIn = false)))
    }

    @Test fun gamesAndDetailScreensTakeTheWholeScreen() {
        assertNull(currentGameTab(HubState(signedIn = true, inGame = true)))
        assertNull(currentGameTab(HubState(signedIn = true, otherScreen = true)))
        assertNull(currentGameTab(HubState(signedIn = true, arenaOpen = true, arenaDetail = true)))
        assertNull(currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Weekly)))
        assertNull(currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Store)))
        assertNull(currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Rewards, revealing = true)))
        assertNull(currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Journey, journeyBusy = true)))
    }

    @Test fun topLevelPagesPickTheirTab() {
        assertEquals(GameTab.Arena, currentGameTab(HubState(signedIn = true, arenaOpen = true)))
        assertEquals(GameTab.Journey, currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Journey)))
        assertEquals(GameTab.Rewards, currentGameTab(HubState(signedIn = true, playerTab = PlayerTab.Rewards)))
        for (tab in listOf(PlayerTab.Ranks, PlayerTab.League, PlayerTab.Badges, PlayerTab.Profile))
            assertEquals(GameTab.Me, currentGameTab(HubState(signedIn = true, playerTab = tab)))
    }

    @Test fun levelBadgeIsShort() {
        assertEquals("KA1", levelBadge(" ka1 "))
        assertEquals("–", levelBadge(null))
        assertEquals("–", levelBadge(""))
        assertEquals("L1", levelBadge("Level 1"))
        assertEquals("L12", levelBadge("level12"))
        assertEquals("JR2", levelBadge("Jr 2"))
    }
}
