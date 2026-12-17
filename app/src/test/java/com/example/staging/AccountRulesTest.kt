package com.example.staging

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountRulesTest {
    private fun claim(status: String, created: String, until: String = "", reason: String = "") = JSONObject()
        .put("status", status).put("created_at", created).put("paid_until", until).put("reject_reason", reason)

    @Test fun feeStateMatchesTheWebsite() {
        assertEquals("due", feeState(emptyList(), "2026-12-13").key)
        assertEquals("pending", feeState(listOf(claim("pending", "2026-12-01")), "2026-12-13").key)
        val paid = feeState(listOf(claim("approved", "2026-06-01", "2027-05-31"), claim("pending", "2026-12-01")), "2026-12-13")
        assertEquals("paid", paid.key)
        assertTrue(paid.renewalPending)
        assertEquals("Paid until 31 May 2027", feeLabel(paid))
        val expired = feeState(listOf(claim("approved", "2025-01-01", "2025-12-31")), "2026-12-13")
        assertEquals("due", expired.key)
        val rejected = feeState(listOf(claim("approved", "2025-01-01", "2025-12-31"), claim("rejected", "2026-12-02", reason = "Wrong UTR")), "2026-12-13")
        assertEquals("Rejected: Wrong UTR", feeLabel(rejected))
    }

    @Test fun rupeesUseIndianGrouping() {
        assertEquals("₹500", rupees(500.0))
        assertEquals("₹12,000", rupees(12000.0))
        assertEquals("₹1,20,000", rupees(120000.0))
        assertEquals("₹10,00,000", rupees(1000000.0))
        assertEquals("—", rupees(Double.NaN))
    }

    @Test fun parsesPostgresTimes() {
        assertEquals(1797157800000L, parseMoment("2026-12-13T10:30:00+00:00"))
        assertEquals(1797157800000L, parseMoment("2026-12-13 16:00:00.123456+05:30"))
        assertEquals(1797157800000L, parseMoment("2026-12-13T10:30:00Z"))
        assertNull(parseMoment(""))
        assertNull(parseMoment("soon"))
    }

    @Test fun classStatesFollowTheClock() {
        val start = parseMoment("2026-12-13T10:30:00Z")!!
        fun cls(status: String = "scheduled") = JSONObject().put("status", status)
            .put("scheduled_start_time", "2026-12-13T10:30:00Z").put("duration_minutes", 45)
        assertEquals("upcoming", classState(cls(), start - 60 * 60_000L))
        assertEquals("soon", classState(cls(), start - 10 * 60_000L))
        assertEquals("starting", classState(cls(), start + 60_000L))
        assertEquals("live", classState(cls("live"), start - 60 * 60_000L))
        assertEquals("past", classState(cls(), start + 46 * 60_000L))
        assertEquals("past", classState(cls("ended"), start))
        assertEquals("upcoming", classState(JSONObject().put("status", "scheduled"), start))
        assertTrue(canJoin("soon"))
        assertFalse(canJoin("upcoming"))
        assertEquals("in 2 h 5 min", countdown(start + 125 * 60_000L, start))
        assertEquals("in 20 min", countdown(start + 20 * 60_000L, start))
        assertEquals("tomorrow", countdown(start + 30 * 60 * 60_000L, start))
    }

    @Test fun accessRowsSummariseEachArea() {
        val settings = JSONObject()
            .put("basics", JSONObject().put("all", true))
            .put("flash", JSONObject().put("allowed", false))
            .put("elements", JSONObject().put("drills", JSONArray().put("a").put("b")))
            .put("memoriad", JSONObject().put("modules", JSONArray().put("m1")))
        val rows = accessRows(settings)
        assertEquals(listOf("Basics", "Flash Anzan", "Elements", "Memoriad", "Jr.MCWC"), rows.map { it.name })
        assertEquals(listOf("full", "none", "some", "some", "none"), rows.map { it.state })
        assertEquals("2 drills", rows[2].text)
        assertEquals("1 of 4 modules", rows[3].text)
    }

    @Test fun siteRoomStaysOnItsOwnPage() {
        val base = Backend.api
        assertTrue(permittedSitePage(Uri.parse("$base/pages/live-room.html?classId=1"), "/pages/live-room.html?classId=1"))
        assertFalse(permittedSitePage(Uri.parse("$base/pages/student.html"), "/pages/live-room.html?classId=1"))
        assertFalse(permittedSitePage(Uri.parse("https://example.com/pages/live-room.html"), "/pages/live-room.html"))
        assertTrue(permittedSitePage(Uri.parse("$base/pages/arena.html#classes"), "/pages/arena.html#classes"))
        assertTrue(permittedSitePage(Uri.parse("$base/pages/resources.html"), "/pages/progress.html", alsoAllowed("/pages/progress.html")))
        assertTrue(asksBeforeLeaving("/pages/oral-rounds.html"))
        assertFalse(asksBeforeLeaving("/pages/progress.html"))
    }
}

class AbacusRulesTest {
    @Test fun sumsStayAtOrAboveZero() {
        val random = kotlin.random.Random(7)
        repeat(500) {
            for (ka in 1..3) {
                val sum = abacusSum(ka, random)
                var total = 0
                sum.rows.forEach { total += it; assertTrue(total >= 0) }
                assertEquals(total, sum.answer)
                assertTrue(sum.rows.size in 2..4)
                if (ka < 3) assertTrue(sum.rows.all { kotlin.math.abs(it) in 1..9 })
            }
        }
    }

    @Test fun levelsAndFade() {
        assertEquals(2, kaLevel("KA 2"))
        assertEquals(3, kaLevel("ka-3"))
        assertEquals(1, kaLevel("Level 4"))
        assertEquals("3 + 4 − 2", sumText(listOf(3, 4, -2)))
        assertEquals(1f, anzanOpacity(0), 0f)
        assertEquals(0.5f, anzanOpacity(3), 0.001f)
        assertEquals(0f, anzanOpacity(6), 0f)
        val random = kotlin.random.Random(3)
        repeat(200) { assertTrue(targetNumber(1, true, random) in 0..99) }
    }
}

@RunWith(RobolectricTestRunner::class)
class SiteGamesTest {
    private fun access(settings: JSONObject) = JSONObject().put("ok", true).put("settings", settings)

    @Test fun followsTheWebsiteMenuRule() {
        assertEquals(listOf(SiteGame.Calling, SiteGame.Simple), siteGames(access(JSONObject()), true))
        assertEquals(listOf(SiteGame.Simple), siteGames(access(JSONObject()), false))
        val closed = JSONObject().put("oral_rounds", JSONObject().put("allowed", false))
            .put("simple_practice", JSONObject().put("activities", JSONArray()))
        assertEquals(emptyList<SiteGame>(), siteGames(access(closed), true))
        val noDigits = JSONObject().put("oral_rounds", JSONObject().put("digits", JSONArray()))
        assertEquals(listOf(SiteGame.Simple), siteGames(access(noDigits), true))
    }
}

class FriendlyErrorTest {
    @Test fun hidesJargon() {
        assertEquals(OFFLINE_MESSAGE, friendlyError(java.net.SocketTimeoutException("timeout")))
        assertEquals(OFFLINE_MESSAGE, friendlyError(java.io.IOException("Failed to connect to /127.0.0.1:3107")))
        assertEquals(OFFLINE_MESSAGE, friendlyError(java.io.IOException("Request failed (HTTP 500)")))
        assertEquals(OFFLINE_MESSAGE, friendlyError(java.io.IOException("Could not find the function public.fee_public_settings")))
        assertEquals("You already have a duel open.", friendlyError(IllegalStateException("You already have a duel open.")))
    }
}
