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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
private fun Presets(label: String, values: List<Pair<Int, String>>, current: Int, change: (Int) -> Unit) {
    GameHeading(label)
    GameChoices(values, current, pick = change)
}

@Composable
internal fun TrainingScreen(model: StagingModel, options: TrainingOptions) {
    val run = model.trainingRun
    val flash = options.mode == PracticeMode.Flash
    val memory = options.mode == PracticeMode.Memory
    val elements = options.mode == PracticeMode.Elements
    var confirm by remember(run) { mutableStateOf(false) }
    fun leave() {
        // Nothing is lost when time ran out with no answers, so there is nothing to warn about.
        val empty = run != null && !run.frozen && !flash && run.answers.none { it.isNotBlank() } && elapsedRealtime() >= run.end
        if (run != null && run.result == null && !empty) confirm = true else model.backTraining()
    }
    BackHandler { leave() }
    if (confirm) GameConfirm("Leave this round?", if (run?.config?.challenge == true) "You get one try a day. Leaving now uses it up." else "Unsaved answers will be lost.", "Leave", "Keep playing", model::backTraining, { confirm = false }, !model.busy)
    if (run != null) {
        TrainingPlayer(model, run) { leave() }
        return
    }
    GameTitleBar(options.mode.title, { leave() }, !model.busy)
    var choice by rememberSaveable { mutableStateOf(options.choices.keys.firstOrNull().orEmpty()) }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    var digits by rememberSaveable { mutableIntStateOf(1) }
    var count by rememberSaveable { mutableIntStateOf(10) }
    var speed by rememberSaveable { mutableIntStateOf(1000) }
    if (options.choices.size in 1..6) GameChoices(options.choices.toList(), choice, !model.busy, Tone.Brass) { choice = it }
    else GamePicker(options.choices.toList(), choice, "No available drills", !model.busy) { choice = it }
    if (memory) GamePanel {
        Text(when (choice.substringBefore(':')) {
            "calendar" -> "Choose the weekday for each date. Your pick moves you to the next date."
            "square_roots" -> "Enter the root to five decimal places. The decimal point is already there."
            "additions" -> "Add the ten numbers and enter their total."
            "division" -> "Enter the exact quotient."
            else -> "Enter the full product."
        }, style = MaterialTheme.typography.titleMedium)
        Text("You get a 3-second countdown. Skip questions and come back to them before you hand in.", color = Play.InkSoft)
    } else if (elements) elementCatalogue[choice]?.let { drill ->
        GamePanel {
            GameTag(drill.group)
            Text("${drill.count} questions in ${clock(drill.seconds)}", style = MaterialTheme.typography.headlineSmall)
            Text(drill.hint)
            Text("Skip questions and come back to them before time runs out.", color = Play.InkSoft)
        }
    } else if (flash) {
        Presets("Digits", (1..5).map { it to "$it" }, digits) { digits = it }
        Presets("How many numbers?", listOf(5, 10, 20, 50).map { it to "$it" }, count) { count = it }
        Presets("Speed", listOf(1000 to "1 s", 500 to "0.5 s", 300 to "0.3 s", 200 to "0.2 s"), speed) { speed = it }
        Text("Watch the numbers flash, then enter the total.")
    } else {
        Presets("How long?", listOf(30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min"), seconds) { seconds = it }
        Text("Answer as many as you can before time runs out.")
    }
    GameButton({ model.startTraining(TrainingConfig(flash, choice, seconds, digits, count, speed, elements, memory)) },
        Modifier.fillMaxWidth(), enabled = !model.busy && choice in options.choices, big = true) { Text("Start round") }
    GameLink("Records and more settings", { model.practice(options.mode) }, enabled = !model.busy)
}

@Composable
internal fun TrainingPlayer(model: StagingModel, run: TrainingRun, leave: () -> Unit) {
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
        if (!good) feel.play(Fx.Tap)
    }
    val total = ((run.end - run.start) / 1000).toInt().coerceAtLeast(1)
    val left = ((run.end - now + 999) / 1000).toInt().coerceIn(0, total)
    when {
        result != null -> TrainingResult(model, run, result)
        run.frozen || complete -> Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            val empty = !run.frozen && run.answers.none { it.isNotBlank() }
            BeadRod(Modifier.size(200.dp, 50.dp))
            SceneText(when {
                empty -> "Time’s up! No answers this time."
                model.busy -> "Saving your round…"
                else -> "Your round hasn’t been saved yet."
            }, style = MaterialTheme.typography.headlineSmall, align = TextAlign.Center)
            if (empty) { if (model.playerTab != PlayerTab.Weekly && !run.config.challenge) GameButton(model::replayTraining, enabled = !model.busy, big = true) { Text("Try again") } }
            else if (!model.busy) GameButton(model::finishTraining, big = true) { Text("Retry save") }
            if (!model.busy) GameLink("Leave", leave)
        }
        now < run.start -> PlayField({ PlayTop(leave, if (flash) null else total, 1f, "${run.items.length()}", if (flash) "numbers" else "questions", !model.busy) }, {}) {
            Countdown((run.start - now + 999) / 1000, if (flash) "Keep your eyes here and add as you go." else "Deep breath. You’ve got this.")
        }
        run.config.worksheet -> ElementPlayer(run, now, model, leave)
        flash && now < run.end -> {
            val index = ((now - run.start) / run.speed).toInt()
            PlayField({ PlayTop(leave, null, (index + 1f) / run.items.length(), "${index + 1}/${run.items.length()}", "numbers", !model.busy) }, {}) {
                Box(Modifier.fillMaxWidth().heightIn(min = 240.dp).chunky(Play.Paper, Play.PaperLip, 28.dp, 7.dp).padding(16.dp), contentAlignment = Alignment.Center) {
                    val number = run.items.getInt(index).toString()
                    if ((now - run.start) % run.speed < run.speed - 40) Text(number, color = Play.Ink, softWrap = false,
                        style = numberStyle(if (number.length > 4) 84.sp else 116.sp))
                }
            }
        }
        else -> {
            val q = if (flash) null else run.items.optJSONObject(run.answers.size)
            val rows = q?.optJSONArray("rows")
            PlayField({
                if (flash) PlayTop(leave, null, 1f, "${run.items.length()}", "numbers", !model.busy)
                else PlayTop(leave, left, (run.end - now) / (total * 1000f), "${run.answers.size}", "answered", !model.busy)
            }, {
                GameKeypad(!model.busy && run.input.toLongOrNull() != null, { run.edit(run.input + it, elapsedRealtime()) },
                    { run.edit(run.input.dropLast(1), elapsedRealtime()) }, { if (flash) model.finishTraining() else run.next(elapsedRealtime()) },
                    enabled = !model.busy, onSign = { run.edit(if (run.input.startsWith("-")) run.input.drop(1) else "-" + run.input, elapsedRealtime()) })
                if (!flash) GameLink("Finish and save", model::finishTraining, enabled = !model.busy && run.input.isEmpty() && run.answers.isNotEmpty())
            }) {
                PopStage(run.answers.size, modifier = Modifier.fillMaxSize()) {
                    QuestionBoard(if (rows == null) q?.optString("text") ?: "What’s the total?" else null,
                        rows?.let { a -> List(a.length()) { a.getInt(it).toString() } }, run.input, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun TrainingResult(model: StagingModel, run: TrainingRun, result: JSONObject) {
    val flash = run.config.flash
    val right = result.optInt("correct")
    val attempted = result.optInt("attempted")
    val exact = result.optBoolean("correct") || right == 1
    val stars = if (flash) (if (exact) 3 else 0) else starsFor(right, attempted)
    ResultStage(
        title = when (stars) { 3 -> if (flash) "Correct!" else "Brilliant!"; 2 -> "Great round!"; 1 -> "Good going!"; else -> if (flash) "Not this time" else "Keep practising!" },
        score = if (flash) result.optString("expected") else "$right of $attempted",
        stars = stars,
        facts = buildList {
            if (flash) add("Your answer" to run.input)
            if (run.config.worksheet) add("Unanswered" to "${run.answers.count { it.isBlank() }}")
            if (!result.isNull("official_points")) add("Official points" to "${result.opt("official_points")}")
        },
        cheer = if (flash) exact else attempted > 0 && right * 10 >= attempted * 8, key = result,
        note = listOf(if (flash) "The total was ${result.optString("expected")}." else "correct answers", when {
            result.optBoolean("under_review") -> "Sent to your teacher for review."
            result.opt("saved") == false -> result.optString("message", "Score not saved")
            else -> "Round saved."
        }).joinToString("\n"), gain = model.gain) {
        if (run.config.assignment?.homework == true && result.opt("saved") != false) {
            if (run.credited) GamePanel(tone = Tone.Leaf) { Text("Homework credited", style = MaterialTheme.typography.titleMedium) }
            else if (!model.busy) GameButton(model::retryCredit, Modifier.fillMaxWidth(), tone = Tone.Gold) { Text("Retry homework credit") }
        }
        if (run.config.challenge) {
            GameButton(model::backTraining, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Back to Home") }
            return@ResultStage
        }
        val task = run.config.assignment
        val next = model.dashboard?.nextUp()?.takeIf { task != null && it.id != task.id }
        when {
            task == null -> GameButton(model::replayTraining, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Play again") }
            // The big button waits for the count, so it never changes under a thumb.
            model.counting -> GameButton({}, Modifier.fillMaxWidth(), enabled = false, big = true) { Text("Counting your beads…") }
            next != null -> GameButton({ model.startNext(next) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) {
                Text("Next: ${next.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            else -> GameButton(model::backTraining, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Back to Home") }
        }
        if (task == null || next != null || model.counting) GameLink(if (task == null) "Change settings" else "Back to Home", model::backTraining,
            Modifier.align(Alignment.CenterHorizontally), !model.busy, Color.White)
    }
}
