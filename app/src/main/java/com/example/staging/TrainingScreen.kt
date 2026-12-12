package com.example.staging

import android.os.SystemClock.elapsedRealtime
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.NumericKeypad
import com.example.ui.screens.OperandDrillStage
import kotlinx.coroutines.delay

@Composable
private fun Presets(label: String, values: List<Int>, current: Int, change: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            FilterChip(current == value, { change(value) }, { Text(value.toString()) })
        }
    }
}

@Composable
internal fun TrainingScreen(model: StagingModel, options: TrainingOptions) {
    val run = model.trainingRun
    val flash = options.mode == PracticeMode.Flash
    val memory = options.mode == PracticeMode.Memory
    val elements = options.mode == PracticeMode.Elements
    var confirm by remember(run) { mutableStateOf(false) }
    fun leave() {
        if (run != null && run.result == null) confirm = true else model.backTraining()
    }
    BackHandler { leave() }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave this round?") }, text = { Text("Unsaved answers will be lost.") },
        confirmButton = { TextButton(model::backTraining, enabled = !model.busy) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Stay") } })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(options.mode.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
        TextButton({ leave() }, enabled = !model.busy) { Text(if (run == null) "← Arena" else "Exit") }
    }
    if (run != null) {
        TrainingPlayer(model, run)
        return
    }
    var choice by rememberSaveable { mutableStateOf(options.choices.keys.firstOrNull().orEmpty()) }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    var digits by rememberSaveable { mutableIntStateOf(1) }
    var count by rememberSaveable { mutableIntStateOf(10) }
    var speed by rememberSaveable { mutableIntStateOf(1000) }
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth(), enabled = options.choices.isNotEmpty()) {
            Text(options.choices[choice] ?: "No available drills", Modifier.weight(1f))
            Text("▼")
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.choices.forEach { (id, label) ->
                DropdownMenuItem({ Text(label) }, { choice = id; expanded = false })
            }
        }
    }
    if (memory) {
        Text(when (choice.substringBefore(':')) {
            "calendar" -> "Choose the weekday for each date. Your selection advances to the next date."
            "square_roots" -> "Enter the root to five decimal places. The decimal point is fixed."
            "additions" -> "Add the ten numbers and enter their total."
            "division" -> "Enter the exact quotient."
            else -> "Enter the full product."
        })
        Text("3-second countdown · Skip and revisit questions before submitting.")
    } else if (elements) {
        elementCatalogue[choice]?.let { drill ->
            Text(drill.group, style = MaterialTheme.typography.labelLarge)
            Text("${drill.count} questions · ${drill.seconds}s", style = MaterialTheme.typography.titleLarge)
            Text(drill.hint)
            Text("Skip and return to any question before time runs out.")
        }
    } else if (flash) {
        Presets("Digits", (1..5).toList(), digits) { digits = it }
        Presets("Numbers", listOf(5, 10, 20, 50), count) { count = it }
        Presets("Milliseconds per number", listOf(200, 300, 500, 1000), speed) { speed = it }
        Text("Watch the sequence, then enter the total.")
    } else {
        Presets("Seconds", listOf(30, 60, 120, 300), seconds) { seconds = it }
        Text("Tap Next to lock in each answer before time runs out.")
    }
    Button({ model.startTraining(TrainingConfig(flash, choice, seconds, digits, count, speed, elements, memory)) },
        Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled = !model.busy && choice in options.choices) {
        Text("Start round")
    }
    TextButton({ model.practice(options.mode) }, enabled = !model.busy) { Text("Records & more settings") }
}

@Composable
internal fun TrainingPlayer(model: StagingModel, run: TrainingRun) {
    val flash = run.config.flash
    var now by remember(run) { mutableLongStateOf(elapsedRealtime()) }
    val complete = !flash && (now >= run.end || (!run.config.worksheet && run.answers.size == run.items.length()))
    LaunchedEffect(run, run.frozen, complete) {
        if (run.frozen) return@LaunchedEffect
        if (complete) {
            if (run.answers.any { it.isNotBlank() } || model.playerTab == PlayerTab.Weekly) model.finishTraining()
            return@LaunchedEffect
        }
        while (now < run.end) {
            now = elapsedRealtime()
            delay(if (flash) 16L else 100L)
        }
    }
    val result = run.result
    val feel = rememberGameFeel()
    LaunchedEffect(result) {
        if (result == null) return@LaunchedEffect
        val good = if (flash) result.optBoolean("correct") || result.optInt("correct") == 1
            else result.optInt("attempted") > 0 && result.optInt("correct") * 10 >= result.optInt("attempted") * 8
        feel.play(if (good) Fx.Correct else Fx.Tap)
    }
    when {
        result != null -> {
            Text(if (flash) {
                if (result.optBoolean("correct") || result.optInt("correct") == 1) "Correct!" else "Try again"
            } else "${result.optInt("correct")} of ${result.optInt("attempted")} correct",
                style = MaterialTheme.typography.headlineLarge)
            if (flash) Text("Your answer  ${run.input}    ·    Total  ${result.optString("expected")}")
            if (run.config.worksheet) Text("${run.answers.count { it.isBlank() }} unanswered")
            if (!result.isNull("official_points")) Text("Official points · ${result.opt("official_points")}")
            Text(when {
                result.optBoolean("under_review") -> "Submitted for review"
                result.opt("saved") == false -> result.optString("message", "Score not saved")
                else -> "Round saved"
            })
            if (run.config.assignment?.homework == true && result.opt("saved") != false) {
                if (run.credited) Text("Homework credited")
                else if (!model.busy) Button(model::retryCredit) { Text("Retry homework credit") }
            }
            Button(model::backTraining, enabled = !model.busy) { Text(if (run.config.assignment != null) "Back to Home" else "Play again") }
        }
        run.frozen -> if (model.busy) Text("Saving…") else Button(model::finishTraining) { Text("Retry save") }
        complete -> if (run.answers.none { it.isNotBlank() }) {
            Text("Time’s up. No answers were submitted.")
            if (model.playerTab != PlayerTab.Weekly) Button(model::backTraining) { Text("Try again") }
        }
        now < run.start -> Text("Get ready · ${(run.start - now + 999) / 1000}", style = MaterialTheme.typography.headlineLarge)
        run.config.worksheet -> ElementPlayer(run, now, model)
        flash && now < run.end -> {
            val index = ((now - run.start) / run.speed).toInt()
            LinearProgressIndicator(progress = { (index + 1f) / run.items.length() }, modifier = Modifier.fillMaxWidth())
            Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                if ((now - run.start) % run.speed < run.speed - 40)
                    Text(run.items.getInt(index).toString(), fontSize = 72.sp, fontWeight = FontWeight.Black)
            }
        }
        else -> {
            val q = if (flash) null else run.items.optJSONObject(run.answers.size)
            val rows = q?.optJSONArray("rows")
            if (!flash) Text("${(run.end - now + 999) / 1000}s left   ·   ${run.answers.size} answered")
            if (rows != null) OperandDrillStage(List(rows.length()) { rows.getInt(it) }, run.input, 30.sp, 28.sp, true)
            else {
                Text(q?.optString("text") ?: "What’s the total?", style = MaterialTheme.typography.headlineMedium)
                Text(run.input.ifEmpty { "Your answer" }, style = MaterialTheme.typography.titleLarge)
            }
            NumericKeypad(!model.busy && run.input.toLongOrNull() != null, flash, 46.dp,
                { run.edit(run.input + it, elapsedRealtime()) }, { run.edit(run.input.dropLast(1), elapsedRealtime()) },
                { if (flash) model.finishTraining() else run.next(elapsedRealtime()) })
            Row {
                TextButton({ run.edit(if (run.input.startsWith("-")) run.input.drop(1) else "-" + run.input, elapsedRealtime()) }) { Text("Change sign") }
                if (!flash && run.answers.isNotEmpty()) TextButton(model::finishTraining,
                    enabled = !model.busy && run.input.isEmpty()) { Text("Finish & save") }
            }
        }
    }
}
