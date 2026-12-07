package com.example.staging

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.components.AnimatedSorobanRail
import com.example.ui.screens.NumericKeypad
import com.example.ui.screens.OperandDrillStage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val gold = Color(0xFFFFCE60)

@Composable
private fun RacePanel(content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxWidth().background(
            Brush.linearGradient(listOf(Color(0xFF121D49), Color(0xFF3445AD))),
            RoundedCornerShape(24.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content)
    }
}

@Composable
internal fun LiveBanner(enabled: Boolean, play: () -> Unit) {
    RacePanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LIVE DUEL   /   1v1", color = gold, letterSpacing = 2.sp,
                    style = MaterialTheme.typography.labelLarge)
                Text("Race a rival", style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black)
                Text("Same questions. Real time.", color = Color(0xFFDAE3FF),
                    style = MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.size(78.dp).background(Color.White.copy(alpha = .1f), CircleShape),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(60.dp).rotate(-10f).background(gold, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center) {
                    Text("VS", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color(0xFF121D49))
                }
            }
        }
        AnimatedSorobanRail(Modifier.fillMaxWidth().height(32.dp))
        Button(play, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF121D49))) {
            Text("Play now", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Lane(name: String, score: Int, leader: Int, color: Color, runner: String = "") {
    val progress by animateFloatAsState(score.toFloat() / leader, label = "Race progress")
    Row {
        Text(name, Modifier.weight(1f), maxLines = 1)
        Text(score.toString(), color = color, style = MaterialTheme.typography.titleMedium)
    }
    RunnerTrack(progress, runner, color)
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
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave this race?") }, text = { Text("The clock will keep running.") },
        confirmButton = { TextButton(exit) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep playing") } })
    if (race.notice.isNotBlank()) Text(race.notice, color = MaterialTheme.colorScheme.error)
    val data = race.state
    if (data == null) {
        RacePanel {
            Text(if (race.notice.isNotBlank()) "Match unavailable" else "Finding a rival", style = MaterialTheme.typography.headlineMedium)
            if (race.notice.isBlank()) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = gold)
                Text(if (race.id != null) "Joining race…" else "Ghost race in ${race.ghostIn.coerceAtLeast(0)}s if nobody joins")
            }
        }
        TextButton(exit) { Text("Back to Duels") }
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
    RacePanel {
        val heading = when {
            race.finished -> data.outcomeLabel()
            now < race.start -> "Get ready · ${(race.start - now + 999) / 1000}"
            now >= race.end -> "Checking scores…"
            else -> "${data.getString("category_name")}  ·  ${(race.end - now + 999) / 1000}s"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            key(race.id, entering, won) {
                EffectIcon(if (won) style.victory else if (entering) style.entrance else "")
            }
        }
        Lane(listOf(style.pet, "You").filter { it.isNotEmpty() }.joinToString("  "), mine, leader, gold, style.runner)
        Lane(other.getString("name"), theirs, leader, Color(0xFF87E7FF))
        if (race.finished) Text("${me.optInt("attempted")} attempted  ·  ${me.optInt("xp")} XP")
    }
    if (!race.finished && now in race.start until race.end) {
        val index = race.index
        val questions = data.optJSONArray("questions")
        val question = questions?.optJSONObject(index)
        if (question == null) {
            Text(if (questions == null) "Loading questions…" else "All questions answered")
        } else {
            Text("Question ${index + 1}")
            val rows = question.optJSONArray("rows")
            if (rows != null) OperandDrillStage(List(rows.length()) { rows.getInt(it) }, race.input, 28.sp, 26.sp, true)
            else {
                Text(question.getString("text"), style = MaterialTheme.typography.headlineMedium)
                Text(race.input.ifBlank { "Your answer" }, style = MaterialTheme.typography.titleLarge)
            }
            NumericKeypad(!race.sending && race.input.toLongOrNull() != null &&
                now - race.start >= (index + 1) * 250L + 30, false, 44.dp,
                { if (!race.sending && race.input.length < 16) race.input += it },
                { if (!race.sending) race.input = race.input.dropLast(1) },
                { val value = race.input; scope.launch { race.answer(index, value) } })
            TextButton({ race.input = if (race.input.startsWith("-")) race.input.drop(1) else "-" + race.input },
                enabled = !race.sending) { Text("Change sign (±)") }
        }
    }
    if (race.finished && data.optString("kind") != "tournament") {
        val waiting = me.optBoolean("rematch") && !other.optBoolean("rematch") &&
            data.isNull("rematch_id") && race.rematchNotice.isBlank()
        if (race.rematchNotice.isNotBlank()) Text(race.rematchNotice, color = MaterialTheme.colorScheme.error)
        Button({ scope.launch { race.rematch() } }, Modifier.fillMaxWidth(), enabled = !race.asking && !waiting) {
            Text(when {
                race.asking -> "Requesting rematch…"
                race.rematchNotice.isNotBlank() -> "Retry rematch"
                waiting -> "Waiting for your opponent"
                me.optBoolean("rematch") && other.optBoolean("rematch") -> "Retry rematch"
                other.optBoolean("rematch") -> "Accept rematch"
                other.optBoolean("ghost") -> "Race again"
                else -> "Rematch"
            })
        }
    }
    TextButton(back) { Text(if (race.finished) "Back to Duels" else "Leave race") }
}
