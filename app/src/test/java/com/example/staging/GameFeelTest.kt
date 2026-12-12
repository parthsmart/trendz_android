package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameFeelTest {
    private fun home(tier: String, floor: Int, streak: Int) = StudentHome(
        JSONObject().put("tier", JSONObject().put("name", tier).put("floor", floor)), null, null, null,
        streak = JSONObject().put("current_streak", streak))

    @Test fun firstLoadNeverCelebrates() {
        assertNull(celebrationFor(null, home("Bronze", 0, 4)))
    }

    @Test fun reachingANewTierIsALevelUp() {
        val moment = celebrationFor(home("Bronze", 0, 2), home("Silver", 500, 2))
        assertEquals(Fx.LevelUp, moment?.fx)
        assertEquals("Level up!", moment?.title)
    }

    @Test fun newSeasonResetIsNotALevelUp() {
        assertNull(celebrationFor(home("Gold", 1500, 2), home("Bronze", 0, 2)))
    }

    @Test fun streakGrowthAndMilestones() {
        assertEquals("Streak +1", celebrationFor(home("Bronze", 0, 1), home("Bronze", 0, 2))?.title)
        assertEquals("7-day streak!", celebrationFor(home("Bronze", 0, 6), home("Bronze", 0, 7))?.title)
        assertNull(celebrationFor(home("Bronze", 0, 5), home("Bronze", 0, 5)))
        assertNull(celebrationFor(home("Bronze", 0, 5), home("Bronze", 0, 0)))
    }

    @Test fun rushComboCountsAndResets() {
        val session = JSONObject().put("seconds", 60).put("prep_seconds", 0).put("questions",
            org.json.JSONArray(List(6) { JSONObject().put("text", "1+$it").put("answer", 1 + it) }))
        val run = RushSprint(session, 0L)
        run.enter("1", 10); run.enter("2", 20); run.enter("3", 30)
        assertEquals(3, run.combo)
        run.enter("9", 40); run.advance(false, 50)
        assertEquals(0, run.combo)
        assertEquals(3, run.bestCombo)
        run.enter("5", 60); run.advance(true, 70)
        assertEquals(0, run.combo)
    }

    @Test fun comboLabels() {
        assertEquals("🔥 ×3", comboLabel(3))
        assertEquals("🔥 ×10  ON FIRE", comboLabel(10))
    }
}
