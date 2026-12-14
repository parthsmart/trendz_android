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
class EventRulesTest {
    private fun at(seconds: Int) = "2026-12-14T10:00:%02d+00:00".format(seconds)
    private val zero = serverTime(at(0))

    @Test fun royaleGoesFromLobbyToBreakToRoundToSettling() {
        val game = JSONObject().put("status", "live").put("round", 2).put("round_start_at", at(10)).put("round_end_at", at(40))
        assertEquals(RoyalePhase.Break to 5L, royalePhase(game, zero + 5_000))
        assertEquals(RoyalePhase.Round to 20L, royalePhase(game, zero + 20_000))
        assertEquals(RoyalePhase.Settling to 0L, royalePhase(game, zero + 41_000))
        assertEquals(RoyalePhase.Countdown, royalePhase(game.put("round", 1), zero).first)
        assertEquals(RoyalePhase.Waiting to 30L, royalePhase(JSONObject().put("status", "waiting").put("start_at", at(30)), zero))
    }

    @Test fun signUpOpensAndCloses() {
        val t = JSONObject().put("status", "signup").put("signup_opens_at", at(10)).put("signup_closes_at", at(20))
        assertEquals("soon", tournamentPhase(t, zero))
        assertEquals("open", tournamentPhase(t, zero + 15_000))
        assertEquals("closed", tournamentPhase(t, zero + 25_000))
    }

    @Test fun findsMyMatchOrExit() {
        val state = JSONObject("""{"status":"running","entries":[{"id":"me","me":true}],"matches":[{"id":"m","round":1,"a_id":"me","b_id":"x","status":"ready"}]}""")
        assertEquals("m", tournamentSpot(state)?.match?.getString("id"))
        state.getJSONArray("matches").getJSONObject(0).put("status", "done").put("how", "bye")
        assertEquals(Spot.Bye, tournamentSpot(state)?.kind)
        state.getJSONArray("entries").getJSONObject(0).put("out_round", 1)
        assertEquals(Spot.Out, tournamentSpot(state)?.kind)
        assertNull(tournamentSpot(JSONObject("""{"entries":[],"matches":[]}""")))
    }

    @Test fun namesRoundsAndPlaces() {
        assertEquals(listOf("Round of 16", "Quarter-finals", "Semi-finals", "Final"), (1..4).map { roundName(it, 4) })
        assertEquals(listOf("1st", "2nd", "3rd", "11th", "21st"), listOf(1, 2, 3, 11, 21).map(::ordinal))
    }
}
