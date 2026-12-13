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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

internal class RushSprint(val session: JSONObject, created: Long) {
    val duration = session.getInt("seconds")
    val survival = session.optString("variant") == "survival"
    var wrong by mutableIntStateOf(0)
        private set
    val struckOut get() = survival && wrong >= 3
    var usedSeconds = duration.toDouble()
        private set
    val start = created + session.getInt("prep_seconds") * 1000L
    val end = start + duration * 1000L
    val answers = JSONArray()
    val questions = session.getJSONArray("questions")
    var index by mutableIntStateOf(0)
        private set
    var input by mutableStateOf("")
        private set
    var score by mutableIntStateOf(0)
        private set
    /** Correct answers in a row; a wrong answer or a skip resets it. */
    var combo by mutableIntStateOf(0)
        private set
    var bestCombo by mutableIntStateOf(0)
        private set
    var result by mutableStateOf<JSONObject?>(null)
    var ended by mutableStateOf(false)

    fun enter(value: String, now: Long) {
        if (ended || struckOut || now !in start until end || index >= questions.length() || value.length > 12) return
        input = value
        if (value.toIntOrNull() == questions.getJSONObject(index).getInt("answer")) {
            score++
            combo++
            if (combo > bestCombo) bestCombo = combo
            advance(false, now)
        }
    }

    fun advance(skip: Boolean, now: Long) {
        if (ended || struckOut || now !in start until end || index >= questions.length()) return
        val entry = JSONObject().put("i", index)
        if (skip) { entry.put("skip", true); combo = 0 }
        else if (input.toIntOrNull() != null) entry.put("a", input)
        else return
        if (!skip && input.toInt() != questions.getJSONObject(index).getInt("answer")) {
            wrong++
            combo = 0
            if (struckOut) usedSeconds = ((now - start) / 1000.0).coerceIn(0.1, duration.toDouble())
        }
        answers.put(entry)
        index++
        input = ""
    }
}

@Composable
internal fun RushScreen(model: StagingModel, run: RushSprint) {
    var now by remember(run) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var confirm by remember { mutableStateOf(false) }
    val result = run.result
    BackHandler { if (result != null) model.leaveRush() else confirm = true }
    if (confirm && result == null) GameConfirm("Leave Rush?", "The answers from this round won’t be saved.", "Leave", "Keep playing",
        model::leaveRush, { confirm = false }, !model.busy)
    LaunchedEffect(run) {
        while (!run.ended) {
            now = SystemClock.elapsedRealtime()
            if (run.struckOut || now >= run.end || run.index == run.questions.length()) {
                model.finishRush()
                break
            }
            delay(100)
        }
    }
    val feel = rememberGameFeel()
    FxOnIncrease(run.score, Fx.Correct, feel)
    FxOnIncrease(run.wrong, Fx.Wrong, feel)
    if (result != null) {
        val best = result.optBoolean("personal_best")
        ResultStage(if (best) "New personal best!" else if (run.struckOut) "Three strikes!" else "Time’s up!", "${result.getInt("score")} correct", null, buildList {
            add("Wrong" to "${result.optInt("wrong")}")
            add("Skipped" to "${result.optInt("skipped")}")
            add("Best combo" to "×${run.bestCombo}")
        }, best, run, "${if (run.survival) "Survival" else "Classic"} · ${mixLabels[run.session.optString("mix", "add_sub")]} · ${run.duration / 60} min", gain = model.gain) {
            GameButton(model::leaveRush, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Done") }
        }
        return
    }
    val waiting = now < run.start
    val playing = !waiting && !run.ended && !run.struckOut && now < run.end && run.index < run.questions.length()
    PlayField(top = {
        PlayTop({ confirm = true }, if (waiting) run.duration else ((run.end - now + 999) / 1000).toInt().coerceAtLeast(0),
            if (waiting) 1f else (run.end - now) / (run.duration * 1000f), "${run.score}", "correct", !model.busy)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ComboMeter(run.combo)
            Spacer(Modifier.weight(1f))
            if (run.survival) Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${(3 - run.wrong).coerceAtLeast(0)} lives left" }) {
                repeat(3) { HeartArt(Modifier.size(32.dp), it < 3 - run.wrong) }
            }
        }
    }, keys = {
        if (playing) GameKeypad(run.input.toIntOrNull() != null, { run.enter(run.input + it, SystemClock.elapsedRealtime()) },
            { run.enter(run.input.dropLast(1), SystemClock.elapsedRealtime()) }, { run.advance(false, SystemClock.elapsedRealtime()) },
            onSign = { run.enter(if (run.input.startsWith("-")) run.input.drop(1) else "-" + run.input, SystemClock.elapsedRealtime()) },
            onSkip = { run.advance(true, SystemClock.elapsedRealtime()) })
    }) {
        when {
            run.ended -> Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GamePanel { Text(if (model.busy) "Saving your score…" else "Your score hasn’t been saved yet.", style = MaterialTheme.typography.titleLarge) }
                if (!model.busy) GameButton(model::finishRush, Modifier.fillMaxWidth(), big = true) { Text("Retry save") }
            }
            waiting -> Countdown((run.start - now + 999) / 1000, "Right answers move on by themselves. Stuck? Skip it.")
            playing -> PopStage(run.index, run.wrong, Modifier.fillMaxSize()) {
                QuestionBoard(run.questions.getJSONObject(run.index).getString("text"), input = run.input, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
