package com.example.staging

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComingUpTest {
    // 14 December 2026, 10:00 in India.
    private val now = parseMoment("2026-12-14T04:30:00Z")!!

    private fun cls(start: String, status: String = "scheduled") =
        JSONObject().put("id", "c").put("title", "Speed class").put("status", status).put("scheduled_start_time", start).put("duration_minutes", 60)

    private fun test(state: String, date: String) =
        JSONObject().put("title", "Week 50").put("state", state).put("test_date", date).put("type", "online")

    private fun homework(due: String, status: String? = null) = Assignment(
        JSONObject().put("id", "h").put("title", "Page 14").put("activity_type", "paper").put("due_date", due), true,
        status?.let { JSONObject().put("status", it) })

    @Test fun theDayTurnsOverAtMidnightInIndia() {
        assertEquals("2026-12-14", indiaDay(parseMoment("2026-12-13T18:30:00Z")!!))
        assertEquals("2026-12-13", indiaDay(parseMoment("2026-12-13T18:29:00Z")!!))
        assertEquals(1, daysUntil("2027-01-01", "2026-12-31"))
        assertEquals(null, daysUntil("", "2026-12-14"))
    }

    @Test fun aJoinableClassComesBeforeTodaysTestAndHomework() {
        val items = comingUp(listOf(cls("2026-12-14T04:35:00Z")), listOf(test("today", "2026-12-14")),
            listOf(homework("2026-12-14")), emptyList(), now)
        assertEquals(listOf(Due.CLASS, Due.TEST, Due.HOMEWORK), items.map { it.kind })
        assertTrue(items.first().join)
    }

    @Test fun aLaterClassWaitsItsTurn() {
        val items = comingUp(listOf(cls("2026-12-14T13:00:00Z")), listOf(test("open", "2026-12-14")), emptyList(), emptyList(), now)
        assertEquals(listOf(Due.TEST, Due.CLASS), items.map { it.kind })
        assertFalse(items.last().join)
        assertEquals("Today", items.last().tag)
    }

    @Test fun finishedCancelledAndPastThingsAreLeftOut() {
        val done = test("open", "2026-12-14").put("sections", JSONArray().put(JSONObject().put("attempt", "submitted")))
        val items = comingUp(listOf(cls("2026-12-14T06:00:00Z", "cancelled"), cls("2026-12-13T04:00:00Z", "ended")),
            listOf(done, test("closed", "2026-12-07")),
            listOf(homework("2026-12-13"), homework("2026-12-15", "completed"), homework("2026-12-15", "pending_review")),
            listOf(JSONObject("""{"ref":"msg:1","kind":"private_message","title":"Hi"}"""),
                JSONObject("""{"ref":"a","title":"Old","event_date":"2026-12-01"}""")), now)
        assertEquals(emptyList<ComingItem>(), items)
    }

    @Test fun laterThingsSortByDate() {
        val items = comingUp(emptyList(), listOf(test("upcoming", "2026-12-20")), listOf(homework("2026-12-16")),
            listOf(JSONObject("""{"ref":"a","title":"Centre closed","event_date":"2026-12-15"}""")), now)
        assertEquals(listOf("In 2 days", "In 6 days", "Tomorrow"), items.map { it.tag })
    }

    @Test fun classNewsReadsLikeTheWebsite() {
        assertEquals("Meera reached Level 2!", feedLine(JSONObject("""{"name":"Meera","kind":"level_up","payload":{"level":"Level 2"}}""")))
        assertEquals("A classmate set a new personal best in Flash!",
            feedLine(JSONObject("""{"kind":"personal_best","payload":{"label":"Flash"}}""")))
        assertEquals("2 h ago", timeAgo("2026-12-14T02:30:00Z", now))
        assertEquals("yesterday", timeAgo("2026-12-13T04:30:00Z", now))
    }

    @Test fun theScoreSheetFollowsTheSeriesAndAddsUpEachRound() {
        val data = JSONObject("""{"series":[{"id":"s1","sort_order":1},{"id":"s2","sort_order":2,"is_current":true}],
            "category_series":[{"series_id":"s1","category_id":"c1","sort_order":1}],
            "categories":[{"id":"c1","name":"Addition"}],
            "rounds":[{"id":"r2","series_id":"s1","round_number":2,"round_date":"2026-12-02"},{"id":"r1","series_id":"s1","round_number":1,"round_date":"2026-12-01"}],
            "results":[{"student_round_id":"r2","category_id":"c1","correct":9,"total":10}]}""")
        // The current series has no rounds, so the one that does is opened.
        assertEquals("s1", sheetSeries(data).second)
        val rounds = scoreSheet(data, "s1")
        assertEquals(listOf(2, 1), rounds.map { it.number })
        assertEquals(9, rounds[0].correct)
        assertEquals(listOf("Addition" to "9/10"), rounds[0].lines)
        assertTrue(rounds[1].lines.isEmpty())
    }

    @Test fun theParentNoteSaysWhatHappenedThisWeek() {
        val note = parentSummary(JSONObject("""{"profile":{"full_name":"Meera Iyer","level":"Level 1"},"week_xp":120,"season_xp":300,
            "week":{"from":"2026-12-14","to":"2026-12-20","rounds":6,"practice_days":3,"correct":45,"total":50}}"""))
        assertTrue(note.contains("weekly summary for Meera"))
        assertTrue(note.contains("Practised on 3 days (6 rounds)"))
        assertTrue(note.contains("45 of 50 correctly (90%)"))
        assertEquals("November 2026", seasonName("2026-11-01"))
    }

    @Test fun aPrizeCanBeAskedForOnlyWhenItIsAffordableAndInStock() {
        val coins = JSONObject("""{"cost":50,"currency":"coins","stock":null}""")
        assertEquals("Get it" to true, prizeButton(coins, coins = 60, xp = 0))
        assertEquals("10 coins to go" to false, prizeButton(coins, coins = 40, xp = 900))
        assertEquals("Out of stock" to false, prizeButton(JSONObject("""{"cost":5,"currency":"xp","stock":0}"""), 100, 100))
        assertEquals("Not given (XP returned)", prizeStatus("rejected", "xp"))
    }

    @Test fun aDroppedConnectionNeverShowsTechnicalText() {
        assertEquals(OFFLINE_MESSAGE, friendlyError(java.io.IOException("unexpected end of stream on com.android.okhttp.Address@64dfd518")))
        assertEquals("This reward is out of stock.", friendlyError(java.io.IOException("This reward is out of stock.")))
    }

    @Test fun myClassShowsWhenEitherHalfIsOn() {
        val friends = """{"ok":true,"enabled":{"friends":true},"requests":[{"direction":"in","status":"pending_student"},{"direction":"out","status":"pending_student"}]}"""
        assertTrue(myClassOn(null, friends))
        assertTrue(myClassOn("""{"ok":true,"enabled":true}""", null))
        assertFalse(myClassOn("""{"ok":true,"enabled":false}""", """{"ok":true,"enabled":{"friends":false}}"""))
        assertEquals(1, friendRequests(friends))
        assertEquals(0, friendRequests(null))
    }
}
