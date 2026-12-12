package com.example.staging

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.screens.NumericKeypad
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
    if (confirm && result == null) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave Rush?") }, text = { Text("You’ll lose this sprint’s unsaved answers.") },
        confirmButton = { TextButton(model::leaveRush, enabled = !model.busy) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep playing") } })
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
    FxOnIncrease(if (result?.optBoolean("personal_best") == true) 1 else 0, Fx.LevelUp, feel)
    Text(if (run.survival) "Rush · Survival" else "Rush · Classic", style = MaterialTheme.typography.headlineSmall)
    Text("${mixLabels[run.session.optString("mix", "add_sub")]} · ${run.duration / 60} min")
    if (run.survival) Text(if (run.struckOut) "Three strikes · Round over" else "${3 - run.wrong} lives left · Skips are free")
    when {
        result != null -> {
            Text("${result.getInt("score")} correct", style = MaterialTheme.typography.headlineLarge)
            Text("${result.optInt("wrong")} wrong · ${result.optInt("skipped")} skipped")
            if (result.optBoolean("personal_best")) Text("🏆 New personal best!", style = MaterialTheme.typography.titleLarge)
            if (run.bestCombo >= 3) Text("Best combo: 🔥 ×${run.bestCombo}")
            Button(model::leaveRush) { Text("Back to Home") }
        }
        run.ended -> if (model.busy) Text("Saving score…") else {
            Button(model::finishRush) { Text("Retry save") }
            TextButton({ confirm = true }) { Text("Leave") }
        }
        now < run.start -> {
            Text("Get ready · ${(run.start - now + 999) / 1000}", style = MaterialTheme.typography.headlineLarge)
            Text("Correct answers advance automatically. You can skip a question.")
        }
        !run.struckOut && now < run.end && run.index < run.questions.length() -> {
            Text("${(run.end - now + 999) / 1000}s left  ·  ${run.score} correct")
            ComboMeter(run.combo)
            LinearProgressIndicator(progress = { (run.end - now) / (run.duration * 1000f) }, modifier = Modifier.fillMaxWidth())
            Text(run.questions.getJSONObject(run.index).getString("text"), style = MaterialTheme.typography.displayMedium)
            Text(run.input.ifBlank { "Your answer" }, style = MaterialTheme.typography.headlineMedium)
            NumericKeypad(run.input.toIntOrNull() != null, false, 48.dp,
                { run.enter(run.input + it, SystemClock.elapsedRealtime()) },
                { run.enter(run.input.dropLast(1), SystemClock.elapsedRealtime()) },
                { run.advance(false, SystemClock.elapsedRealtime()) })
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton({ run.enter(if (run.input.startsWith("-")) run.input.drop(1) else "-" + run.input,
                    SystemClock.elapsedRealtime()) }) { Text("Change sign") }
                TextButton({ run.advance(true, SystemClock.elapsedRealtime()) }) { Text("Skip") }
            }
        }
    }
}
