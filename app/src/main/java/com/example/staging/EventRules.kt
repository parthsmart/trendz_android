package com.example.staging

import org.json.JSONObject

/** The website's live events, each behind its own school switch. */
internal enum class LiveEvent(val flag: String, val label: String) {
    Ghost("ghost_race", "Ghost race"),
    Tournaments("tournaments", "Tournaments"),
    Royale("battle_royale", "Royale"),
}

internal fun ordinal(n: Int): String {
    val tail = n % 100
    val end = if (tail in 11..13) "th" else when (tail % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$n$end"
}

/** "45s" under 90 seconds, else "26:43". */
internal fun waitText(seconds: Long) = if (seconds < 90) "${seconds.coerceAtLeast(0)}s" else clockText(seconds)

/** A server time in milliseconds, or null when it is missing. */
internal fun timeOf(row: JSONObject, key: String): Long? =
    row.field(key).takeIf { it.isNotBlank() }?.let { runCatching { serverTime(it.replace(Regex("Z$"), "+00:00")) }.getOrNull() }

private fun secondsUntil(at: Long, now: Long) = ((at - now + 999) / 1000).coerceAtLeast(0)

internal enum class RoyalePhase { Waiting, Countdown, Round, Break, Settling, Done }

internal fun royalePhase(state: JSONObject, now: Long): Pair<RoyalePhase, Long> {
    if (state.field("status") == "done") return RoyalePhase.Done to 0L
    if (state.field("status") == "waiting") return RoyalePhase.Waiting to secondsUntil(timeOf(state, "start_at") ?: now, now)
    val start = timeOf(state, "round_start_at") ?: now
    if (now < start) return (if (state.optInt("round") <= 1) RoyalePhase.Countdown else RoyalePhase.Break) to secondsUntil(start, now)
    val end = timeOf(state, "round_end_at") ?: now
    return if (now < end) RoyalePhase.Round to secondsUntil(end, now) else RoyalePhase.Settling to 0L
}

/** 'soon', 'open', 'closed' (waiting for the start), 'running', 'done' or 'cancelled'. */
internal fun tournamentPhase(t: JSONObject, now: Long): String {
    val status = t.field("status")
    if (status in setOf("done", "cancelled", "running")) return status
    if (now < (timeOf(t, "signup_opens_at") ?: 0L)) return "soon"
    return if (now < (timeOf(t, "signup_closes_at") ?: 0L)) "open" else "closed"
}

internal fun roundName(round: Int, rounds: Int): String = when (rounds - round) {
    0 -> "Final"
    1 -> "Semi-finals"
    2 -> "Quarter-finals"
    else -> "Round of ${1 shl (rounds - round + 1).coerceIn(1, 16)}"
}

internal enum class Spot { Match, Champion, Out, Bye, Waiting, Entered }

internal data class MySpot(val kind: Spot, val me: JSONObject, val match: JSONObject? = null)

/** The match I am in (or my bye or exit), for the card at the top of a tournament. */
internal fun tournamentSpot(state: JSONObject): MySpot? {
    val me = state.optJSONArray("entries")?.records()?.firstOrNull { it.optBoolean("me") } ?: return null
    val id = me.field("id")
    val mine = state.optJSONArray("matches")?.records().orEmpty().filter { it.field("a_id") == id || it.field("b_id") == id }
    mine.firstOrNull { it.field("status") == "ready" || it.field("status") == "live" }?.let { return MySpot(Spot.Match, me, it) }
    if (me.field("finish") == "champion") return MySpot(Spot.Champion, me)
    if (me.optInt("out_round") > 0) return MySpot(Spot.Out, me)
    val last = mine.filter { it.field("status") == "done" }.maxByOrNull { it.optInt("round") }
    if (last != null && last.field("how") == "bye") return MySpot(Spot.Bye, me, last)
    return MySpot(if (state.field("status") == "running") Spot.Waiting else Spot.Entered, me)
}

/** The website writes x and / in question text; students read × and ÷. */
internal fun tidySum(text: String) = text.replace(Regex("\\s[x*]\\s", RegexOption.IGNORE_CASE), " × ").replace(Regex("\\s/\\s"), " ÷ ")
