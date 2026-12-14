package com.example.staging

import android.os.SystemClock.elapsedRealtime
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    menu.custom?.let { CustomSetScreen(model, menu, it); return }
    BackHandler { model.closeMain() }
    GameTitleBar("Jr. MCWC", model::closeMain, !model.busy)
    val group = when (val key = menu.data.optString("group_key")) {
        "junior1" -> "Junior 1"
        "junior2" -> "Junior 2"
        "senior" -> "Senior"
        else -> key
    }
    if (group.isNotBlank()) GameTag(group)
    menu.pendingId?.let { id ->
        // While the round is still opening, say so; only offer the retry once that attempt has ended.
        if (model.busy) { GameLoading("Opening your round…"); return }
        GamePanel { Text("Your round was created but didn’t open.", style = MaterialTheme.typography.titleMedium) }
        GameButton({ model.beginMain(null, id) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Retry opening round") }
        GameLink("Refresh attempts", model::openMain, enabled = !model.busy)
        return
    }
    if (!menu.ready || menu.choices.isEmpty()) GameEmpty(menu.data.optString("message").takeUnless { it.isBlank() || it == "null" }
        ?: "No assigned paper is available yet.")
    if (menu.full) GamePanel(tone = Tone.Night) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TrophyArt(Modifier.size(64.dp))
            Column(Modifier.weight(1f)) {
                Text("Full paper", style = MaterialTheme.typography.headlineSmall)
                Text("2 hours, just like the competition. You can pause.")
            }
        }
        if (menu.canStartFull) GameButton({ model.beginMain(null) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Start full paper") }
        else Text("Finish an open paper before starting another.", color = Play.Gold)
    }
    menu.choices.firstOrNull()?.let { first ->
        var selected by remember(menu) { mutableStateOf(first) }
        GameHeading("Practise one category")
        GamePicker(menu.choices.map { it to menu.title(it) }, selected, "Category", !model.busy) { selected = it }
        GameButton({ model.beginMain(selected) }, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Leaf) { Text("Start category") }
    }
    if (menu.attempts.isNotEmpty()) GameHeading("Continue a round")
    menu.attempts.forEach { attempt ->
        GamePanel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(if (attempt.optString("mode") == "flat") "Full paper" else menu.title(attempt.optString("category_key")), style = MaterialTheme.typography.titleMedium)
                    Text("${attempt.optInt("answered_count")} answered · ${shortDay(attempt.optString("created_at"))}", color = Play.InkSoft)
                }
                GameButton({ model.beginMain(null, attempt.getString("id")) }, enabled = !model.busy, tone = Tone.Sea) { Text("Continue") }
            }
        }
    }
    if (menu.ready && menu.choices.isNotEmpty()) GameButton({ menu.custom = CustomSet() }, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Sand) {
        Text("Build a practice set")
    }
    GameLink("History and more options", { model.practice(PracticeMode.Main) }, enabled = !model.busy)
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
        GameTitleBar(if (score == null) "Round paused" else "Round complete", model::openMain, !model.busy)
        if (score != null) {
            GamePanel {
                Text("${score.optString("marks")} / ${score.optString("max_marks")} marks", style = MaterialTheme.typography.displaySmall)
                listOf("correct" to "Correct", "partial" to "Partly correct", "wrong" to "Wrong", "skipped" to "Skipped").forEach { (key, label) ->
                    Row { Text(label, Modifier.weight(1f)); Text("${score.optInt(key)}", style = MaterialTheme.typography.titleMedium) }
                }
            }
            GameButton(model::openMain, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Done") }
        } else {
            GamePanel { Text("Your answers are saved. The clock is stopped until you come back.", style = MaterialTheme.typography.titleMedium) }
            GameButton({ model.beginMain(null, run.row.getString("id")) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Resume") }
        }
        return
    }
    if (run.hidden) {
        val retry = run.failed
        if (retry == null) GameLoading("Saving your round…") else {
            GamePanel { Text("Your last answers haven’t reached the server yet.", style = MaterialTheme.typography.titleMedium) }
            GameButton({ model.updateMain(retry) }, Modifier.fillMaxWidth(), enabled = !run.sending, big = true) { Text("Try again") }
            GameLink("Discard unsaved answers and reload", model::openMain, enabled = !run.sending && !model.busy)
        }
        return
    }
    val q = run.questions[run.index]
    val id = q.getString("id")
    val prompt = q.opt("prompt")
    val text = if (prompt is JSONObject) prompt.optString("text").ifBlank { prompt.optString("expression") }
        else q.optString("prompt")
    val done = run.answers.values.count { it.isNotBlank() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GameButton({ pause() }, tone = Tone.Night) { Text("Pause") }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SceneText("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} " + if (flat) "left" else "so far")
            GameBar(done.toFloat() / run.questions.size, color = Play.Gold, track = Color(0x55000000))
        }
        SceneText("$done/${run.questions.size}", style = MaterialTheme.typography.titleLarge)
    }
    GamePanel(spacing = 14.dp) {
        Text("Question ${run.index + 1}", color = Play.InkSoft, style = MaterialTheme.typography.labelLarge)
        Text(text, style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(run.answers[id].orEmpty(), { run.edit(id, it) }, Modifier.fillMaxWidth(), label = { Text("Answer") }, singleLine = true,
            textStyle = MaterialTheme.typography.headlineSmall, shape = MaterialTheme.shapes.medium,
            supportingText = { Text("Separate multiple answers with commas.") })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GameButton({ run.index-- }, Modifier.weight(1f), enabled = run.index > 0, tone = Tone.Sand) { Text("Previous") }
        GameButton({ run.index++ }, Modifier.weight(1f), enabled = run.index < run.questions.lastIndex, tone = Tone.Leaf) { Text("Next") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (run.sending) "Saving…" else if (run.dirty.isEmpty()) "All answers saved" else "Saving soon", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        GameLink("Finish round", { confirm = true }, enabled = done > 0)
    }
    if (confirm) GameConfirm("Hand in this round?", "$done answered, ${run.questions.size - done} unanswered.", "Hand in", "Keep going",
        { confirm = false; model.updateMain("submit") }, { confirm = false }, !run.sending, Tone.Leaf)
}
