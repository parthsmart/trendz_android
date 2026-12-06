package com.example.staging

import android.os.SystemClock.elapsedRealtime
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun MainRoundScreen(model: StagingModel, menu: MainMenu) {
    val run = model.mainRun
    if (run != null) {
        MainPlayer(model, run)
        return
    }
    BackHandler { model.closeMain() }
    TextButton(model::closeMain) { Text("← Arena") }
    Text("Jr. MCWC", style = MaterialTheme.typography.headlineLarge)
    Text(when (val group = menu.data.optString("group_key")) {
        "junior1" -> "Junior 1"
        "junior2" -> "Junior 2"
        "senior" -> "Senior"
        else -> group
    })
    menu.pendingId?.let { id ->
        Button({ model.beginMain(null, id) }, enabled = !model.busy) { Text("Retry opening round") }
        TextButton(model::openMain, enabled = !model.busy) { Text("Refresh attempts") }
        return
    }
    if (!menu.ready || menu.choices.isEmpty()) Text(menu.data.optString("message").takeUnless {
        it.isBlank() || it == "null"
    } ?: "No assigned paper is available yet.")
    if (menu.canStartFull) Button({ model.beginMain(null) }, Modifier.fillMaxWidth(), enabled = !model.busy) {
        Text("Full paper · 2 hours")
    } else if (menu.full) Text("Finish an open paper before starting another.")
    menu.choices.firstOrNull()?.let { first ->
        var selected by remember(menu) { mutableStateOf(first) }
        var expanded by remember { mutableStateOf(false) }
        Text("Category practice", style = MaterialTheme.typography.titleLarge)
        Box {
            OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) { Text(menu.title(selected) + "  ▼") }
            DropdownMenu(expanded, { expanded = false }) {
                menu.choices.forEach { key ->
                    DropdownMenuItem({ Text(menu.title(key)) }, { selected = key; expanded = false })
                }
            }
        }
        Button({ model.beginMain(selected) }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Start category") }
    }
    if (menu.attempts.isNotEmpty()) Text("Continue a round", style = MaterialTheme.typography.titleMedium)
    menu.attempts.forEach { attempt ->
        val name = if (attempt.optString("mode") == "flat") "Full paper" else menu.title(attempt.optString("category_key"))
        OutlinedButton({ model.beginMain(null, attempt.getString("id")) }, Modifier.fillMaxWidth(), enabled = !model.busy) {
            Text("$name · ${attempt.optInt("answered_count")} answered · ${attempt.optString("created_at").take(10)}")
        }
    }
    TextButton({ model.practice(PracticeMode.Main) }, enabled = !model.busy) { Text("History & more options") }
}

@Composable
private fun MainPlayer(model: StagingModel, run: MainRun) {
    val owner = LocalLifecycleOwner.current
    var confirm by remember(run) { mutableStateOf(false) }
    var now by remember(run) { mutableLongStateOf(elapsedRealtime()) }
    fun pause() {
        if (!run.running || run.hidden) return
        run.hidden = true
        if (!run.sending) model.updateMain("pause")
    }
    BackHandler { if (run.running) pause() else model.openMain() }
    DisposableEffect(owner, run) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) pause() }
        owner.lifecycle.addObserver(observer)
        if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) pause()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val flat = run.row.optString("mode") == "flat"
    val active = run.row.optLong("active_ms") + (now - run.syncedAt).coerceAtLeast(0)
    val seconds = if (flat) ((7200000 - active + 999) / 1000).coerceAtLeast(0) else active / 1000
    LaunchedEffect(run, run.running, run.hidden) {
        while (run.running && !run.hidden) {
            now = elapsedRealtime()
            val since = now - run.syncedAt
            if (!run.sending) {
                if (flat && run.row.optLong("active_ms") + since >= 7200000) model.updateMain("submit")
                else if (run.dirty.isNotEmpty() && since >= 2000) model.updateMain("save")
                else if (since >= 10000) model.updateMain("heartbeat")
            }
            delay(250)
        }
    }
    if (!run.running) {
        val score = run.row.optJSONObject("score")
        Text(if (score == null) "Round paused" else "Round complete", style = MaterialTheme.typography.headlineLarge)
        if (score != null) {
            Text("${score.optString("marks")} / ${score.optString("max_marks")} marks")
            Text("${score.optInt("correct")} correct · ${score.optInt("partial")} partial · ${score.optInt("wrong")} wrong · ${score.optInt("skipped")} skipped")
        } else Button({ model.beginMain(null, run.row.getString("id")) }, enabled = !model.busy) { Text("Resume") }
        TextButton(model::openMain, enabled = !model.busy) { Text("Back to Main Round") }
        return
    }
    if (run.hidden) {
        val retry = run.failed
        if (retry == null) Text("Syncing round…") else {
            Button({ model.updateMain(retry) }, enabled = !run.sending) { Text("Retry sync") }
            TextButton(model::openMain, enabled = !run.sending && !model.busy) { Text("Discard unsynced changes and reload") }
        }
        return
    }
    val q = run.questions[run.index]
    val id = q.getString("id")
    val prompt = q.opt("prompt")
    val text = if (prompt is JSONObject) prompt.optString("text").ifBlank { prompt.optString("expression") }
        else q.optString("prompt")
    val done = run.answers.values.count { it.isNotBlank() }
    Text("Jr. MCWC · ${seconds / 60}:${(seconds % 60).toString().padStart(2,'0')} " + if (flat) "left" else "elapsed")
    LinearProgressIndicator(progress = { done.toFloat() / run.questions.size }, modifier = Modifier.fillMaxWidth())
    Text("Question ${run.index + 1} of ${run.questions.size} · $done answered")
    Text(text, style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(run.answers[id].orEmpty(), { run.edit(id, it) }, Modifier.fillMaxWidth(),
        label = { Text("Answer") }, singleLine = true, supportingText = { Text("Separate multiple answers with commas.") })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton({ run.index-- }, enabled = run.index > 0) { Text("Previous") }
        Button({ run.index++ }, enabled = run.index < run.questions.lastIndex) { Text("Next") }
    }
    Text(if (run.sending) "Syncing…" else if (run.dirty.isEmpty()) "Up to date" else "Changes pending")
    Row {
        TextButton({ pause() }) { Text("Pause") }
        TextButton({ confirm = true }, enabled = done > 0) { Text("Finish round") }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Submit round?") }, text = { Text("$done answered · ${run.questions.size - done} unanswered") },
        confirmButton = { Button({ confirm = false; model.updateMain("submit") }, enabled = !run.sending) { Text("Submit") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep playing") } })
}
