package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameHomeTest {
    @Test fun repeatedDigitsAdvanceOnlyAfterTheWholeAnswer() {
        val run = RushSprint(JSONObject("""{"seconds":60,"prep_seconds":3,"questions":[{"answer":22}]}"""), 0)
        run.enter("2", 56000)
        assertEquals(0, run.index)
        run.enter(run.input + "2", 56100)
        assertEquals(1, run.index)
        assertEquals(1, run.score)
        assertEquals("22", run.answers.getJSONObject(0).getString("a"))
    }

    @Test fun xpProgressUsesTheCurrentTierRange() {
        assertEquals(0.5f, tierFraction(450, 300, 600))
        assertEquals(1f, tierFraction(900, 800, 0))
        assertEquals(0f, tierFraction(10, 300, 600))
    }

    @Test fun rushHonoursCountdownAndDeadlineAndRecordsAnswersInOrder() {
        val run = RushSprint(JSONObject("""{"seconds":60,"prep_seconds":3,"questions":[{"answer":12},{"answer":7},{"answer":1}]}"""), 0)
        run.enter("12", 2999)
        assertEquals(0, run.index)
        run.enter("1", 3100)
        run.enter("12", 3500)
        run.advance(true, 4600)
        run.enter("1", 63000)
        assertEquals(1, run.score)
        assertEquals(2, run.index)
        assertEquals("12", run.answers.getJSONObject(0).getString("a"))
        assertEquals(true, run.answers.getJSONObject(1).getBoolean("skip"))
    }
}
