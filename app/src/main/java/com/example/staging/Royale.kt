package com.example.staging

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import kotlin.math.abs

/** One battle royale game. The server moves it on and marks every answer. */
internal class RoyaleGame(val id: String, private val model: StagingModel) {
    var state by mutableStateOf<JSONObject?>(null)
        private set
    var input by mutableStateOf("")
    var notice by mutableStateOf("")
        private set
    var mark by mutableStateOf("")
        private set

    /** The question on screen. It moves on as soon as an answer is typed; the server catches up behind it. */
    var index by mutableIntStateOf(0)
        private set
    var gone by mutableStateOf(false)
        private set
    private var round = 0
    private var offset = 0L
    private var synced = false

    /** Answers go up one at a time, in order. */
    private val sending = Mutex()

    fun serverNow() = SystemClock.elapsedRealtime() + offset

    private suspend fun fetch() {
        val sent = SystemClock.elapsedRealtime()
        val raw = model.call { eventCall("royale_state", JSONObject().put("p_game", id)) }.trim()
        if (raw == "null") {
            gone = true
            return
        }
        val data = JSONObject(raw)
        val received = SystemClock.elapsedRealtime()
        val next = serverTime(data.getString("server_now")) + (received - sent) / 2 - received
        if (!synced || abs(next - offset) > 400) offset = next
        synced = true
        val number = data.optInt("round")
        if (number != round) {
            round = number
            index = data.optJSONObject("me")?.optInt("round_attempted") ?: 0
            input = ""
            mark = ""
        }
        state = data
    }

    suspend fun run() {
        while (!gone && state?.optString("status") != "done") {
            try {
                fetch()
                notice = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = friendlyError(e)
            }
            delay(1000)
        }
    }

    /** Takes the typed answer off the screen and returns what must be sent. */
    fun take(): Pair<Int, String>? {
        val value = input
        val count = state?.optJSONArray("questions")?.length() ?: return null
        if (value.toLongOrNull() == null || index >= count) return null
        val at = index
        index++
        input = ""
        return at to value
    }

    suspend fun send(at: Int, value: String) = sending.withLock {
        val started = state?.let { timeOf(it, "round_start_at") } ?: return@withLock
        val number = round
        // The server refuses answers that arrive faster than a person can type them.
        val wait = started + (at + 1) * 250L + 30 - serverNow()
        if (wait > 0) delay(wait)
        if (number != round) return@withLock
        try {
            val reply = JSONObject(model.call {
                eventCall("royale_answer", JSONObject().put("p_game", id).put("p_index", at).put("p_answer", value))
            })
            if (number != round) return@withLock
            if (reply.optBoolean("ok")) {
                val data = requireNotNull(state)
                val me = JSONObject(data.getJSONObject("me").toString())
                    .put("round_correct", reply.getInt("round_correct")).put("round_attempted", reply.getInt("round_attempted"))
                state = JSONObject(data.toString()).put("me", me)
                mark = if (reply.optBoolean("correct")) "Correct" else "Not that one"
            } else if (reply.field("code") == "OUT_OF_ORDER") {
                index = reply.optInt("attempted")
            } else index = at
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            index = at
            notice = "That answer didn’t send. " + friendlyError(e)
        }
    }

    suspend fun leave() {
        model.call { eventCall("royale_leave", JSONObject().put("p_game", id)) }
    }
}

@Composable
internal fun RoyaleStage(model: StagingModel, game: RoyaleGame) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var now by remember(game) { mutableLongStateOf(game.serverNow()) }
    var asking by remember(game) { mutableStateOf(false) }
    var leaving by remember(game) { mutableStateOf(false) }
    LaunchedEffect(owner, game) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch { game.run() }
            while (true) {
                now = game.serverNow()
                delay(200)
            }
        }
    }
    val data = game.state
    val status = data?.optString("status").orEmpty()
    val alive = data?.optJSONObject("me")?.optBoolean("alive") == true
    val back = {
        when {
            status == "waiting" && !leaving -> {
                leaving = true
                scope.launch {
                    try { game.leave() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { }
                    model.closeRoyale()
                }
                Unit
            }
            status == "live" && alive -> asking = true
            else -> model.closeRoyale()
        }
    }
    BackHandler(onBack = back)
    if (asking) GameConfirm("Leave this game?", "The game carries on without you. Rounds you miss count as no answers.",
        "Leave", "Keep playing", { asking = false; model.closeRoyale() }, { asking = false })

    if (data == null) {
        GameTitleBar("Battle royale", back)
        if (game.gone) GameEmpty("That game has ended", "Join the next one from Royale.") else GameLoading("Finding your game")
        if (game.notice.isNotBlank()) GamePanel(tone = Tone.Sand) { Text(game.notice) }
        return
    }
    val (phase, seconds) = royalePhase(data, now)
    val me = data.getJSONObject("me")
    val players = data.optJSONArray("players")?.records().orEmpty()
    val round = data.optInt("round")
    val level = model.dashboard?.level
    val place = if (me.isNull("place")) 0 else me.optInt("place")

    if (phase == RoyalePhase.Done) {
        val won = place == 1
        ResultStage(if (won) "You won the battle royale!" else "You finished ${rankText(place, players.size, level).let { if (it.startsWith("#")) ordinal(place) else it }}",
            "${me.optInt("total_correct")} correct", null,
            listOf("Winner" to data.field("winner").ifBlank { "—" }, "XP earned" to "${me.optInt("xp")}"), won, game.id) {
            GameButton({ model.joinRoyale(again = true) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Play again") }
            GameButton({ model.closeRoyale() }, Modifier.fillMaxWidth(), tone = Tone.Sand) { Text("Back to events") }
        }
        return
    }

    val questions = data.optJSONArray("questions")
    val question = questions?.optJSONObject(game.index)
    val playing = phase == RoyalePhase.Round && alive
    val length = data.optInt("round_seconds", 30).coerceAtLeast(1)
    val heading = when (phase) {
        RoyalePhase.Waiting -> "Lobby"
        RoyalePhase.Countdown -> "Get ready"
        else -> "Round $round"
    }
    PlayField(top = {
        PlayTop(back, seconds.toInt().takeIf { phase == RoyalePhase.Round }, if (phase == RoyalePhase.Round) seconds.toFloat() / length else 1f,
            "${me.optInt("round_correct")}", "correct")
        SceneText(listOf(heading, data.field("category_name"), "${players.count { it.optBoolean("alive") }} of ${players.size} left")
            .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall, align = TextAlign.Center)
        PlayerStrip(players, level)
        if (game.notice.isNotBlank()) SceneText(game.notice, style = MaterialTheme.typography.titleSmall, align = TextAlign.Center)
    }, keys = {
        if (playing && question != null) {
            if (game.mark.isNotEmpty()) SceneText(game.mark, style = MaterialTheme.typography.titleMedium)
            GameKeypad(game.input.toLongOrNull() != null, { if (game.input.length < 16) game.input += it }, { game.input = game.input.dropLast(1) },
                { game.take()?.let { (at, value) -> scope.launch { game.send(at, value) } } },
                onSign = { game.input = if (game.input.startsWith("-")) game.input.drop(1) else "-" + game.input })
        }
    }) {
        when {
            phase == RoyalePhase.Waiting -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SceneText(waitText(seconds), style = MaterialTheme.typography.displayLarge, color = Play.Gold)
                SceneText("${players.size} in the lobby. It starts early once 4 have joined.", align = TextAlign.Center)
                GameButton(back, tone = Tone.Sand, enabled = !leaving) { Text("Leave lobby") }
            }
            !alive -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SceneText("You’re out", style = MaterialTheme.typography.displaySmall, color = Play.Gold)
                SceneText("You finished ${rankText(place, players.size, level).let { if (it.startsWith("#")) ordinal(place) else it }}. Watch who wins, or head back.", align = TextAlign.Center)
                GameButton({ model.closeRoyale() }, tone = Tone.Sand) { Text("Back to events") }
            }
            phase == RoyalePhase.Countdown -> Countdown(seconds, data.field("category_name"))
            phase == RoyalePhase.Break -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SceneText("You’re through!", style = MaterialTheme.typography.displaySmall, color = Play.Gold)
                SceneText("${me.optInt("last_round_correct")} correct. Round $round in ${seconds}s.", align = TextAlign.Center)
            }
            phase == RoyalePhase.Settling -> SceneText("Time! Ranking the round…", style = MaterialTheme.typography.headlineMedium, align = TextAlign.Center)
            question == null -> SceneText(if (questions == null) "Loading questions…" else "All questions answered!",
                style = MaterialTheme.typography.headlineMedium, align = TextAlign.Center)
            else -> PopStage(game.index, modifier = Modifier.fillMaxSize()) {
                val rows = question.optJSONArray("rows")
                QuestionBoard(if (rows == null) tidySum(question.getString("text")) else null,
                    rows?.let { r -> List(r.length()) { r.getInt(it).toString() } }, game.input, Modifier.fillMaxWidth().testTag("royale_question"))
            }
        }
    }
}

/** Everyone in the game, with the ones still in first. */
@Composable
private fun PlayerStrip(players: List<JSONObject>, level: String?) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        players.forEach { player ->
            val name = if (player.optBoolean("me")) "You" else player.field("name")
            val alive = player.optBoolean("alive")
            Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PlayerFace(player.field("name"), 36.dp, avatar = player.field("avatar").ifBlank { null })
                Text(name, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!alive) Text(rankText(player.optInt("place"), players.size, level), color = Play.Gold, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
