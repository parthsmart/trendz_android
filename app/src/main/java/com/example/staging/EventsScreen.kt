package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun whenText(row: JSONObject, key: String) =
    timeOf(row, key)?.let { SimpleDateFormat("EEE d MMM, h:mm a", Locale.US).format(Date(it)) }.orEmpty()

private fun clockOf(millis: Long) = SimpleDateFormat("h:mm a", Locale.US).format(Date(millis))

/** Ghost races, tournaments and battle royale: the website's live events. */
@Composable
internal fun EventsScreen(model: StagingModel) {
    model.royale?.let { RoyaleStage(model, it); return }
    val open = model.openTournament
    val back = { if (open != null) model.openTournament = null else model.playerPage(null) }
    BackHandler(onBack = back)
    val shown = model.liveEvents
    val tab = model.eventTab?.takeIf { it in shown } ?: shown.firstOrNull()
    GameTitleBar("Live events", back)
    if (tab == null) {
        GameEmpty("No live events", "Your school has not switched these on.")
        return
    }
    if (open == null && shown.size > 1) GameChoices(shown.map { it to it.label }, tab, tone = Tone.Bead) { model.eventTab = it }
    when (tab) {
        LiveEvent.Ghost -> GhostRaces(model)
        LiveEvent.Tournaments -> if (open == null) TournamentList(model) else TournamentDetail(model, open)
        LiveEvent.Royale -> RoyaleHome(model)
    }
}

/** Loads one thing for a page, with a retry when it fails. */
@Composable
private fun LoadEvent(model: StagingModel, key: Any, load: DuelService.() -> JSONObject, content: @Composable (JSONObject, () -> Unit) -> Unit) {
    var version by remember(key) { mutableIntStateOf(0) }
    var data by remember(key) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(key) { mutableStateOf("") }
    LaunchedEffect(key, version) {
        failed = ""
        try { data = model.call(load) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = friendlyError(e) }
    }
    val current = data
    when {
        failed.isNotEmpty() -> GameEmpty("This page didn’t load", failed) { GameButton({ version++ }, tone = Tone.Leaf) { Text("Try again") } }
        current == null -> GameLoading()
        else -> content(current) { version++ }
    }
}

@Composable
private fun GhostRaces(model: StagingModel) {
    LoadEvent(model, "ghost", { ghostOptions() }) { data, _ ->
        val best = data.optJSONObject("best")
        val top = data.optJSONObject("topper")
        GamePanel(tone = Tone.Night) {
            Text("Beat my best", style = MaterialTheme.typography.headlineSmall)
            if (best == null) Text("Play a live duel first (5 or more answers) to set your best.")
            else {
                Text("Your best at this level: ${best.optInt("correct")} correct of ${best.optInt("attempted")}")
                GameButton({ model.raceGhost("best") }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Race my best") }
            }
        }
        GamePanel {
            Text("Race a topper", style = MaterialTheme.typography.headlineSmall)
            if (top == null) Text("Nobody at your level has a race this week yet. Be the first!")
            else {
                Text("This week’s top run: ${top.field("name")} · ${top.optInt("correct")} correct")
                GameButton({ model.raceGhost("topper") }, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Leaf) { Text("Race the topper") }
            }
        }
        Text("Same questions as the run you race. Ghost races are not rated and give a small XP bonus (up to 10 a day).",
            color = Play.Quiet, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TournamentList(model: StagingModel) {
    val scope = rememberCoroutineScope()
    var changing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    LoadEvent(model, "tournaments", { JSONObject(eventCall("my_tournaments")) }) { data, reload ->
        val list = data.optJSONArray("tournaments")?.records().orEmpty()
        val now = System.currentTimeMillis()
        // Like the website: a running tournament I am in opens by itself, once.
        val running = list.firstOrNull { it.optBoolean("joined") && it.field("status") == "running" }
        LaunchedEffect(running?.field("id")) {
            val id = running?.field("id") ?: return@LaunchedEffect
            if (model.autoOpened != id) {
                model.autoOpened = id
                model.openTournament = id
            }
        }
        fun change(name: String, id: String) {
            if (changing) return
            changing = true
            problem = ""
            scope.launch {
                try {
                    model.call { eventCall(name, JSONObject().put("p_tournament", id)) }
                    reload()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { problem = friendlyError(e) }
                finally { changing = false }
            }
        }
        val titles = data.optInt("titles")
        Text("Knockout: win 60-second live duels round by round. Champion 500, finalist 250, semi-finalists 100 store balance, plus a badge." +
            if (titles > 0) " You have $titles ${if (titles == 1) "title" else "titles"}." else "", color = Play.Quiet)
        if (problem.isNotEmpty()) GamePanel(tone = Tone.Sand) { Text(problem) }
        if (list.isEmpty()) GameEmpty("No tournaments yet", "Your centre will announce the next one.")
        list.forEach { item ->
            val id = item.field("id")
            val phase = tournamentPhase(item, now)
            val count = item.optInt("count")
            val joined = item.optBoolean("joined")
            val match = item.optJSONObject("my_match")
            GamePanel(tone = if (match != null) Tone.Gold else Tone.Paper) {
                Text(item.field("name"), style = MaterialTheme.typography.titleLarge)
                Text(listOf(item.field("level"), item.field("centre_name").ifBlank { "All centres" }).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
                Text(when (phase) {
                    "soon" -> "Sign-up opens ${whenText(item, "signup_opens_at")}"
                    "open" -> "$count of ${item.optInt("max_players")} signed up · closes ${whenText(item, "signup_closes_at")}"
                    "closed" -> "$count signed up · starts ${whenText(item, "start_at")}"
                    "running" -> "Live now · $count players"
                    "done" -> item.field("champion").let { if (it.isBlank()) "Finished" else "Champion: $it" }
                    else -> item.field("note").ifBlank { "Cancelled" }
                })
                if (match != null) Text("Your match is ready", style = MaterialTheme.typography.titleMedium)
                if (phase == "open" && !joined) GameButton({ change("tournament_join", id) }, Modifier.fillMaxWidth(), enabled = !changing, tone = Tone.Leaf) { Text("Sign up") }
                if (joined && phase in setOf("soon", "open", "closed")) {
                    Text("You’re in. Starts ${whenText(item, "start_at")}.", style = MaterialTheme.typography.titleSmall)
                    GameLink("Leave tournament", { change("tournament_leave", id) }, enabled = !changing)
                }
                if (phase == "running" || phase == "done")
                    GameButton({ model.openTournament = id }, Modifier.fillMaxWidth(), tone = if (joined && phase == "running") Tone.Bead else Tone.Sand) { Text("View bracket") }
            }
        }
    }
}

@Composable
private fun TournamentDetail(model: StagingModel, id: String) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var state by remember(id) { mutableStateOf<JSONObject?>(null) }
    var gone by remember(id) { mutableStateOf(false) }
    var problem by remember(id) { mutableStateOf("") }
    var offset by remember(id) { mutableLongStateOf(0L) }
    var now by remember(id) { mutableLongStateOf(System.currentTimeMillis()) }
    var checking by remember(id) { mutableStateOf(false) }
    var autoCheck by remember(id) { mutableLongStateOf(-8000L) }

    suspend fun checkIn(match: String, quiet: Boolean) {
        if (checking) return
        checking = true
        try {
            val duel = model.call { tournamentCheckIn(match) }.field("duel_id")
            if (duel.isNotBlank()) model.enterTournamentDuel(duel)
            if (!quiet) problem = ""
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (!quiet) problem = friendlyError(e) }
        finally { checking = false }
    }

    LaunchedEffect(owner, id) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                while (true) {
                    now = System.currentTimeMillis() + offset
                    delay(1000)
                }
            }
            while (true) {
                try {
                    val raw = model.call { eventCall("tournament_state", JSONObject().put("p_tournament", id)) }.trim()
                    if (raw == "null") { gone = true; return@repeatOnLifecycle }
                    val next = JSONObject(raw)
                    timeOf(next, "server_now")?.let { offset = it - System.currentTimeMillis() }
                    now = System.currentTimeMillis() + offset
                    state = next
                    val spot = tournamentSpot(next)
                    val match = spot?.match?.takeIf { spot.kind == Spot.Match }
                    if (match != null) {
                        val duel = match.field("duel_id")
                        if (match.field("status") == "live" && duel.isNotBlank() && duel !in model.enteredDuels) model.enterTournamentDuel(duel)
                        // Both are in but the duel was never made: whoever asks next starts it.
                        else if (match.field("status") == "ready" && match.optBoolean("a_in") && match.optBoolean("b_in") &&
                            android.os.SystemClock.elapsedRealtime() - autoCheck > 8000) {
                            autoCheck = android.os.SystemClock.elapsedRealtime()
                            checkIn(match.field("id"), true)
                        }
                    }
                    if (next.field("status") in setOf("done", "cancelled")) return@repeatOnLifecycle
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { if (state == null) problem = friendlyError(e) }
                delay(3000)
            }
        }
    }

    if (problem.isNotEmpty()) GamePanel(tone = Tone.Sand) { Text(problem) }
    val data = state
    if (gone) { GameEmpty("Tournament not found"); return }
    if (data == null) { GameLoading(); return }
    val entries = data.optJSONArray("entries")?.records().orEmpty()
    val rounds = data.optInt("rounds")
    fun nameOf(player: String) = entries.firstOrNull { it.field("id") == player }?.let { if (it.optBoolean("me")) "You" else it.field("name") } ?: "To be decided"
    Text(data.field("name"), style = MaterialTheme.typography.headlineMedium)

    val spot = tournamentSpot(data)
    if (spot != null && data.field("status") != "cancelled") GamePanel(tone = if (spot.kind == Spot.Match) Tone.Gold else Tone.Night) {
        when (spot.kind) {
            Spot.Champion -> Text("You won the tournament! +500 store balance and the champion badge.", style = MaterialTheme.typography.titleLarge)
            Spot.Out -> {
                Text("You’re out in the ${roundName(spot.me.optInt("out_round"), rounds).lowercase(Locale.US)}", style = MaterialTheme.typography.titleLarge)
                Text(when (spot.me.field("finish")) {
                    "finalist" -> "Finalist: +250 store balance and a badge."
                    "semi" -> "Semi-finalist: +100 store balance and a badge."
                    else -> "Well played! Watch the bracket to see who wins."
                })
            }
            Spot.Bye -> {
                Text("Bye: you’re through to the ${roundName(spot.match!!.optInt("round") + 1, rounds).lowercase(Locale.US)}", style = MaterialTheme.typography.titleLarge)
                Text("Top seeds skip round 1.")
            }
            Spot.Waiting -> Text("Through! Waiting for your next opponent.", style = MaterialTheme.typography.titleLarge)
            Spot.Entered -> Text("You’re signed up. The bracket is drawn at ${timeOf(data, "start_at")?.let(::clockOf).orEmpty()}.", style = MaterialTheme.typography.titleMedium)
            Spot.Match -> {
                val match = spot.match!!
                val mineIsA = match.field("a_id") == spot.me.field("id")
                val rival = nameOf(match.field(if (mineIsA) "b_id" else "a_id"))
                Text("${roundName(match.optInt("round"), rounds)} vs $rival", style = MaterialTheme.typography.titleLarge)
                val ready = timeOf(match, "ready_at")
                val left = waitText((((timeOf(match, "checkin_until") ?: now) - now) / 1000).coerceAtLeast(0))
                val meIn = match.optBoolean(if (mineIsA) "a_in" else "b_in")
                val rivalIn = match.optBoolean(if (mineIsA) "b_in" else "a_in")
                when {
                    match.field("status") == "live" -> {
                        Text("Your duel is on!")
                        GameButton({ model.enterTournamentDuel(match.field("duel_id")) }, Modifier.fillMaxWidth(), big = true) { Text("Go to the duel") }
                    }
                    ready != null && now < ready -> Text("Check-in opens at ${clockOf(ready)} (in ${waitText((ready - now) / 1000)}).")
                    meIn -> Text(if (rivalIn) "Both in. Starting your duel…" else "Checked in. Waiting for $rival: if they don’t come in $left, you win.")
                    else -> {
                        Text("Check in within $left or you forfeit." + if (rivalIn) " $rival is already in." else "")
                        GameButton({ scope.launch { checkIn(match.field("id"), false) } }, Modifier.fillMaxWidth(), enabled = !checking, big = true) {
                            Text(if (checking) "Checking in…" else "Check in")
                        }
                    }
                }
            }
        }
    }

    if (rounds == 0) {
        Text("The bracket is drawn at the start time, seeded by duel rating.", color = Play.Quiet)
        if (entries.isEmpty()) GameEmpty("Nobody has signed up yet")
        else GamePanel(spacing = 8.dp) { entries.forEach { PlayerLine(it, "") } }
        return
    }
    val matches = data.optJSONArray("matches")?.records().orEmpty()
    (1..rounds).forEach { round ->
        GameHeading(roundName(round, rounds))
        matches.filter { it.optInt("round") == round }.forEach { match ->
            GamePanel(spacing = 6.dp) {
                listOf("a", "b").forEach { side ->
                    val player = match.field("${side}_id")
                    val entry = entries.firstOrNull { it.field("id") == player }
                    val score = if (match.isNull("${side}_correct")) "" else "${match.optInt("${side}_correct")}"
                    val note = if (player.isNotBlank() && match.field("winner_id") == player) "Won" else ""
                    if (entry != null) PlayerLine(entry, listOf(note, score).filter { it.isNotBlank() }.joinToString(" · "))
                    else Text(if (match.field("how") == "bye") "Bye" else "To be decided", color = Play.InkSoft)
                }
                val how = when (match.field("how")) {
                    "forfeit" -> "Won by forfeit"
                    "no_show" -> "No-show: higher seed through"
                    "seed" -> "Higher seed through"
                    else -> if (match.field("status") == "live") "Playing now" else ""
                }
                if (how.isNotEmpty()) Text(how, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            }
        }
    }
}

@Composable
private fun PlayerLine(entry: JSONObject, trailing: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayerFace(entry.field("name"), 32.dp, avatar = entry.field("avatar").ifBlank { null })
        Text(if (entry.optBoolean("me")) "You" else entry.field("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun RoyaleHome(model: StagingModel) {
    LoadEvent(model, "royale", { JSONObject(eventCall("my_royale")) }) { data, reload ->
        val active = data.field("active")
        // Like the website: a game I am already in opens by itself, unless I left it.
        LaunchedEffect(active) {
            if (active.isNotBlank() && active !in model.leftRoyales) model.openRoyale(active)
        }
        val waiting = data.optJSONObject("waiting")
        val count = waiting?.optInt("count") ?: 0
        val start = waiting?.let { timeOf(it, "start_at") } ?: timeOf(data, "next_slot")
        GamePanel(tone = Tone.Night) {
            Text("Last one standing wins", style = MaterialTheme.typography.headlineSmall)
            Text("Everyone at your level gets the same questions. After each 30-second round the bottom quarter is out.")
            Text(if (count >= 4) "$count waiting · starts any second"
                else if (count > 0) "$count waiting · starts at ${start?.let(::clockOf).orEmpty()}"
                else "Next game at ${start?.let(::clockOf).orEmpty()}, or as soon as 4 join", style = MaterialTheme.typography.titleMedium)
            if (active.isNotBlank() && active in model.leftRoyales)
                GameButton({ model.openRoyale(active) }, Modifier.fillMaxWidth(), big = true) { Text("Back to the game") }
            else GameButton({ model.joinRoyale() }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Join battle royale") }
            GameLink("Refresh", reload)
        }
        val wins = data.optInt("wins")
        GameHeading("Your recent places", trailing = if (wins > 0) "$wins won" else null)
        val recent = data.optJSONArray("recent")?.records().orEmpty()
        if (recent.isEmpty()) GameEmpty("No battle royales yet", "Your places will show here.")
        recent.forEach { game ->
            val place = game.optInt("place")
            val size = game.optInt("size")
            val text = rankText(place, size, model.dashboard?.level).let { if (it.startsWith("#")) "${ordinal(place)} of $size" else it }
            GamePanel(spacing = 2.dp) {
                Text(text, style = MaterialTheme.typography.titleMedium)
                Text("${game.field("category_name")} · +${game.optInt("xp")} XP", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("XP for every correct answer plus a place bonus. Not rated.", color = Play.Quiet, style = MaterialTheme.typography.bodySmall)
    }
}
