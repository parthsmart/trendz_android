package com.example.staging

import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

internal val islands = linkedMapOf(
    "KA-1" to "Pebble Isle",
    "KA-2" to "Bead Bay",
    "KA-3" to "Counting Cove",
    "Level 1" to "Abacus Atoll",
    "Level 2" to "Carry Key",
    "Level 3" to "Flash Falls",
    "Level 4" to "Rod Ridge",
    "Level 5" to "Mental Mesa",
    "Level 6" to "Lightning Lagoon",
    "Graduate" to "Scholar Summit",
    "Master" to "Master Mountain",
    "Grandmaster" to "Grandmaster Peak"
)
private val companions = linkedMapOf("owl" to "🦉", "bot" to "🤖", "dragon" to "🐉")
internal fun JSONObject.clearedStage() = optInt("done") >= optInt("rounds_needed", 1).coerceAtLeast(1)
internal fun List<JSONObject>.bossReady() = isNotEmpty() && count { it.clearedStage() } >= minOf(5, size)

internal class JourneyRun(val paper: JSONObject) {
    val questions = paper.getJSONArray("questions").records().also { require(it.isNotEmpty()) }
    val answers = MutableList(questions.size) { "" }.toMutableStateList()
    var index by mutableIntStateOf(0)
    val end = SystemClock.elapsedRealtime() + paper.getInt("minutes") * 60000L
    var flashStart by mutableLongStateOf(-1L)
    fun submission() = JSONObject().put("action", "journey_submit")
        .put("session_id", paper.getString("session_id")).put("answers", JSONArray(answers.toList()))
}

@Composable
internal fun JourneyScreen(model: StagingModel) {
    val run = model.expedition
    val result = model.journeyResult
    var confirm by remember { mutableStateOf(false) }
    fun leave() {
        if (!model.busy) {
            if (run != null) confirm = true else model.leaveJourney()
        }
    }
    BackHandler { leave() }
    TextButton({ leave() }, enabled = !model.busy) { Text(if (run == null) "← Home" else "Leave round") }
    if (confirm && run != null) {
        AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Leave this round?") },
            text = { Text("Your answers will be lost. A boss attempt still counts.") },
            confirmButton = { TextButton({ model.leaveJourney() }) { Text("Leave") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Keep playing") } })
    }
    if (run != null) {
        JourneyQuestions(model, run)
        return
    }
    if (result != null) {
        Text(if (result.optBoolean("passed")) "🎉 Round cleared!" else "Keep practising", style = MaterialTheme.typography.headlineMedium)
        Text("${result.field("correct")} of ${result.field("total")} correct · ${result.field("percent")}%")
        if (result.field("kind") == "boss" && result.optBoolean("passed")) Text("Your teacher reviews level changes.")
        Button({ model.journey() }, enabled = !model.busy) { Text("Return to island") }
        result.optJSONArray("review")?.records()?.filterNot { it.optBoolean("correct") }?.forEach {
            Text("Q${it.field("n")} · Your answer ${it.field("given").ifBlank { "—" }} · Correct ${it.field("answer")}")
        }
        return
    }
    val world = model.island ?: return
    val level = world.field("level")
    val stages = world.optJSONArray("stages")?.records().orEmpty()
    val mascot = world.optJSONObject("mascot")?.field("kind")
    val bounce by rememberInfiniteTransition(label = "Island").animateFloat(0f, -6f,
        infiniteRepeatable(tween(1250), RepeatMode.Reverse), label = "Companion")
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(islands[level] ?: "My island", style = MaterialTheme.typography.headlineSmall)
                Text("$level · ${stages.count { it.clearedStage() }} of ${stages.size} cleared")
            }
            Text(companions[mascot] ?: "🏝️", Modifier.offset(y = bounce.dp), fontSize = 44.sp)
        }
    }
    Text("Choose your companion", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        companions.forEach { (kind, icon) ->
            FilterChip(kind == mascot, { model.journey(kind) }, { Text("$icon ${kind.replaceFirstChar { it.uppercase() }}") }, enabled = !model.busy)
        }
    }
    if (stages.isEmpty()) {
        Text("There’s no island for this level yet.")
        return
    }
    val left = (3 - world.optInt("boss_attempts_today")).coerceAtLeast(0)
    val ready = stages.bossReady()
    Button({ model.startJourney("boss") }, Modifier.fillMaxWidth(), enabled = ready && left > 0 && !model.busy) {
        Text(when {
            !ready -> "🔒 Boss · Clear ${minOf(5, stages.size)} stages"
            left == 0 -> "Try again tomorrow"
            else -> "Start boss round · $left left today"
        })
    }
    world.optJSONObject("boss_best")?.let { Text("Best boss score · ${it.field("percent")}%") }
    world.optJSONObject("flag")?.let { Text("Level review · ${it.field("status")}") }
    OutlinedButton({ model.startJourney("oral") }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Start oral set") }
    OutlinedButton({ model.leaveJourney(); model.openArena() }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Practice Arena →") }
    stages.forEach { stage ->
        val goal = stage.optInt("rounds_needed").coerceAtLeast(1)
        val done = stage.optInt("done").coerceIn(0, goal)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text((if (done == goal) "✅ " else "📍 ") + stage.field("title"), style = MaterialTheme.typography.titleMedium)
                Text("$done / $goal rounds · ${stage.field("min_accuracy")}% accuracy or higher")
                LinearProgressIndicator(progress = { done.toFloat() / goal }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun JourneyQuestions(model: StagingModel, run: JourneyRun) {
    val i = run.index
    val q = run.questions[i]
    val p = q.getJSONObject("prompt")
    var seconds by remember(run) { mutableIntStateOf(Int.MAX_VALUE) }
    LaunchedEffect(run) {
        while (true) {
            seconds = ((run.end - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            if (seconds == 0) {
                if (!model.busy) model.finishJourney(run)
                break
            }
            delay(250)
        }
    }
    Text("Question ${i+1} / ${run.questions.size} · ${run.paper.field("pass_percent")}% to pass")
    if (seconds != Int.MAX_VALUE) Text("${seconds/60}m ${seconds%60}s left")
    LinearProgressIndicator(progress = { (i+1f)/run.questions.size }, modifier = Modifier.fillMaxWidth())
    key(i) {
        when (q.field("type")) {
            "oral" -> SpokenQuestion("${p.field("a")} ${if (p.field("op") == "x") "times" else "plus"} ${p.field("b")}")
            "flash" -> {
                val numbers = p.getJSONArray("nums")
                var display by remember { mutableStateOf("") }
                LaunchedEffect(run.flashStart) {
                    val ms = p.optLong("ms", 1000).coerceAtLeast(1)
                    while (run.flashStart >= 0) {
                        val elapsed = SystemClock.elapsedRealtime() - run.flashStart
                        val n = (elapsed / ms).toInt()
                        if (n >= numbers.length()) { display = "Your total?"; break }
                        display = numbers.getString(n)
                        delay(ms - elapsed % ms)
                    }
                }
                if (run.flashStart < 0) Button({ run.flashStart = SystemClock.elapsedRealtime() }) { Text("Show numbers") }
                else Text(display, style = MaterialTheme.typography.displayMedium)
            }
            "add" -> Text(p.getJSONArray("nums").let { a -> (0 until a.length()).joinToString(" + ") { a.getString(it) }.replace("+ -", "− ") }, style = MaterialTheme.typography.headlineMedium)
            else -> Text("${p.field("a")} ${if (q.field("type") == "mul") "×" else "÷"} ${p.field("b")}", style = MaterialTheme.typography.displaySmall)
        }
    }
    OutlinedTextField(run.answers[i], { if (it.length <= 16 && it.all(Char::isDigit)) run.answers[i] = it },
        label = { Text("Answer") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        enabled = !model.busy && seconds > 0)
    Button({
        if (seconds == 0 || i == run.questions.lastIndex) model.finishJourney(run)
        else { run.flashStart = -1L; run.index++ }
    }, enabled = !model.busy && (seconds == 0 || run.answers[i].isNotBlank())) {
        Text(if (seconds == 0 || i == run.questions.lastIndex) "Hand in" else "Next")
    }
}

@Composable
private fun SpokenQuestion(words: String) {
    val context = LocalContext.current
    var voice by remember { mutableStateOf<TextToSpeech?>(null) }
    var fallback by remember { mutableStateOf(false) }
    DisposableEffect(words) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) voice = engine else fallback = true
        }
        onDispose { engine?.shutdown() }
    }
    Button({ if (voice?.speak(words, TextToSpeech.QUEUE_FLUSH, null, "oral") != TextToSpeech.SUCCESS) fallback = true },
        enabled = voice != null) { Text("Hear question") }
    if (fallback) Text(words) else TextButton({ fallback = true }) { Text("Show question") }
}
