package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DuelSectionTest {
    @Test fun opponentFinishingFirstKeepsMyTurn() {
        val row = JSONObject().put("status", "open").put("other_done", true)
        assertEquals(DuelSection.YOUR_TURN, row.duelSection())
    }

    @Test fun mySubmissionWaitsOnlyWhileOpen() {
        val row = JSONObject().put("status", "open").put("my_done", true)
        assertEquals(DuelSection.WAITING, row.duelSection())
        row.put("status", "expired")
        assertEquals(DuelSection.HISTORY, row.duelSection())
        assertEquals("Expired", row.outcomeLabel())
    }

    @Test fun completedScorecardsShowTheStudentOutcome() {
        val row = JSONObject().put("status", "completed").put("my_done", true).put("other_done", true)
        assertEquals(DuelSection.HISTORY, row.duelSection())
        for ((result, label) in mapOf("won" to "You won", "lost" to "Your opponent won", "draw" to "Draw")) {
            assertEquals(label, row.put("result", result).outcomeLabel())
        }
    }
}
