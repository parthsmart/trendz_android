package com.example.staging

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun LiveBanner(enabled: Boolean, play: () -> Unit) {
    GamePanel(tone = Tone.Night, onClick = play, enabled = enabled) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Live race", style = MaterialTheme.typography.headlineSmall)
                Text("Same questions, same time. First to the finish!")
            }
            FlagArt(Modifier.size(64.dp))
        }
        GameButton(play, Modifier.fillMaxWidth(), enabled = enabled, tone = Tone.Gold) { Text("Find a rival") }
    }
}

@Composable
private fun Lane(name: String, score: Int, leader: Int, color: Color, runner: String = "", pet: String = "") {
    val progress by animateFloatAsState(score.toFloat() / leader, label = "Race progress")
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemIcon(pet)?.let { Icon(it, null, Modifier.size(20.dp), tint = color) }
            Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(score.toString(), color = color, style = MaterialTheme.typography.titleLarge)
        }
        RunnerTrack(progress, runner, color)
    }
}

@Composable
internal fun LiveRaceScreen(race: LiveRace, exit: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(owner, race, race.finished) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (race.finished) {
                val result = requireNotNull(race.state)
                if (!result.getJSONObject("other").optBoolean("ghost") && result.optString("kind") != "tournament") {
                    race.watchRematch()
                }
                return@repeatOnLifecycle
            }
            launch { race.run() }
            while (!race.finished) {
                now = SystemClock.elapsedRealtime()
                delay(100)
            }
        }
    }
    var confirm by remember { mutableStateOf(false) }
    val back = { if (race.id == null || race.finished) exit() else confirm = true }
    BackHandler { back() }
    if (confirm) GameConfirm("Leave this race?", "The clock will keep running.", "Leave", "Keep racing", exit, { confirm = false })
    val data = race.state
    if (data == null) {
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            val stuck = race.notice.isNotBlank()
            BeadRod(Modifier.size(200.dp, 50.dp), moving = !stuck)
            SceneText(if (stuck) "No race this time" else if (race.id != null) "Joining race…" else "Finding a rival…", style = MaterialTheme.typography.headlineLarge, align = TextAlign.Center)
            if (stuck) SceneText(race.notice, align = TextAlign.Center)
            else if (race.id == null) SceneText("Nobody there? You’ll race a ghost in ${race.ghostIn.coerceAtLeast(0)}s.", align = TextAlign.Center)
            GameButton(exit, tone = Tone.Sand) { Text("Back to duels") }
        }
        return
    }
    val me = data.getJSONObject("me")
    val other = data.getJSONObject("other")
    val mine = me.getInt("correct")
    val timeline = other.optJSONArray("timeline")
    val theirs = if (timeline != null && !race.finished) {
        (0 until timeline.length()).count {
            val point = timeline.getJSONArray(it)
            point.getLong(0) <= now - race.start && point.getInt(1) == 1
        }
    } else other.getInt("correct")
    val leader = maxOf(mine, theirs, 1)
    val won = race.finished && data.field("result") == "won"
    val entering = !race.finished && now < race.start
    val style = race.style
    RaceAudio(race, mine, won, entering)
    val lanes = @Composable {
        GamePanel(Modifier.widthIn(max = 560.dp), Tone.Night, padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), spacing = 4.dp) {
            Lane("You", mine, leader, Play.Gold, style.runner, style.pet)
            Lane(other.getString("name"), theirs, leader, Color(0xFFE0C58A))
        }
    }
    if (race.finished) {
        val tournament = data.optString("kind") == "tournament"
        val waiting = me.optBoolean("rematch") && !other.optBoolean("rematch") &&
            data.isNull("rematch_id") && race.rematchNotice.isBlank()
        ResultStage(when (data.field("result")) {
            "won" -> "You won the race!"
            "lost" -> "${other.getString("name")} won this one"
            "draw" -> "It’s a draw!"
            else -> data.outcomeLabel()
        }, "$mine – $theirs", null, listOf("Attempted" to "${me.optInt("attempted")}", "XP earned" to "${me.optInt("xp")}"), won, race.id.orEmpty(), race.notice, more = {
            lanes()
            if (won) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { key(race.id) { EffectIcon(style.victory) } }
        }) {
            if (race.rematchNotice.isNotBlank()) GamePanel(tone = Tone.Sand) { Text(race.rematchNotice) }
            if (!tournament) GameButton({ scope.launch { race.rematch() } }, Modifier.fillMaxWidth(), enabled = !race.asking && !waiting, big = true) {
                Text(when {
                    race.asking -> "Asking for a rematch…"
                    race.rematchNotice.isNotBlank() -> "Retry rematch"
                    waiting -> "Waiting for your rival"
                    me.optBoolean("rematch") && other.optBoolean("rematch") -> "Retry rematch"
                    other.optBoolean("rematch") -> "Accept rematch"
                    other.optBoolean("ghost") -> "Race again"
                    else -> "Rematch"
                })
            }
            GameButton(exit, Modifier.fillMaxWidth(), tone = if (tournament) Tone.Bead else Tone.Sand) { Text("Back to duels") }
        }
        return
    }
    val index = race.index
    val questions = data.optJSONArray("questions")
    val question = questions?.optJSONObject(index)
    val playing = now in race.start until race.end
    val length = (race.end - race.start).coerceAtLeast(1)
    PlayField(top = {
        PlayTop(back, (if (entering) length / 1000 else (race.end - now + 999) / 1000).toInt().coerceAtLeast(0), if (entering) 1f else (race.end - now).toFloat() / length,
            "${index + if (playing) 1 else 0}", "question")
        lanes()
        if (race.notice.isNotBlank()) SceneText(race.notice, style = MaterialTheme.typography.titleSmall, align = TextAlign.Center)
    }, keys = {
        if (playing && question != null) GameKeypad(!race.sending && race.input.toLongOrNull() != null && now - race.start >= (index + 1) * 250L + 30,
            { if (!race.sending && race.input.length < 16) race.input += it }, { if (!race.sending) race.input = race.input.dropLast(1) },
            { val value = race.input; scope.launch { race.answer(index, value) } },
            onSign = { if (!race.sending) race.input = if (race.input.startsWith("-")) race.input.drop(1) else "-" + race.input })
    }) {
        when {
            entering -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                key(race.id) { EffectIcon(style.entrance) }
                Countdown((race.start - now + 999) / 1000, data.getString("category_name"))
            }
            !playing -> SceneText("Checking scores…", style = MaterialTheme.typography.headlineMedium)
            question == null -> SceneText(if (questions == null) "Loading questions…" else "All questions answered!", style = MaterialTheme.typography.headlineMedium, align = TextAlign.Center)
            else -> PopStage(index, modifier = Modifier.fillMaxSize()) {
                val rows = question.optJSONArray("rows")
                QuestionBoard(if (rows == null) question.getString("text") else null, rows?.let { r -> List(r.length()) { r.getInt(it).toString() } },
                    race.input, Modifier.fillMaxWidth())
            }
        }
    }
}
