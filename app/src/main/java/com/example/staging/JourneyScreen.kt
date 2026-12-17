package com.example.staging

import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.sin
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
private val companions = listOf("owl", "bot", "dragon")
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
    if (confirm && run != null) GameConfirm("Leave this round?", "Your answers will be lost. A boss attempt still counts.", "Leave", "Keep playing",
        { confirm = false; model.leaveJourney() }, { confirm = false })
    if (run != null) {
        JourneyQuestions(model, run) { leave() }
        return
    }
    if (result != null) {
        val passed = result.optBoolean("passed")
        val boss = result.field("kind") == "boss"
        val near = result.has("pass_percent") && result.optInt("percent") >= result.optInt("pass_percent") - 10
        val missed = result.optJSONArray("review")?.records()?.filterNot { it.optBoolean("correct") }.orEmpty()
        ResultStage(if (!passed) (if (near) "So close!" else "Not this time") else if (boss) "Boss beaten!" else "Round cleared!", "${result.field("correct")} of ${result.field("total")}",
            starsFor(result.optInt("correct"), result.optInt("total")), listOf("Score" to "${result.field("percent")}%"), passed, result,
            if (passed && boss) "Your teacher reviews level changes." else if (!passed) "Look at the ones you missed, then try again." else "", gain = model.gain, more = {
                if (missed.isNotEmpty()) GamePanel {
                    Text("Questions to look at", style = MaterialTheme.typography.titleLarge)
                    missed.forEach { Text("Question ${it.field("n")}: you wrote ${it.field("given").ifBlank { "nothing" }}, the answer is ${it.field("answer")}") }
                }
            }) {
            GameButton({ model.journey() }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Back to the map") }
        }
        return
    }
    val world = model.island ?: return GameLoading("Opening your map…")
    val level = world.field("level")
    val stages = world.optJSONArray("stages")?.records().orEmpty()
    val mascot = world.optJSONObject("mascot")?.field("kind")
    val cleared = stages.count { it.clearedStage() }
    GamePanel(tone = Tone.Night) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(islands[level] ?: "My journey", style = MaterialTheme.typography.headlineSmall)
                Text(listOf(level, "$cleared of ${stages.size} stages cleared").filter { it.isNotBlank() }.joinToString(" · "))
                if (stages.isNotEmpty()) GameBar(cleared.toFloat() / stages.size, color = Play.Gold, track = Color(0x40FFFFFF))
            }
            Icon(itemIcon(mascot.orEmpty()) ?: Icons.Rounded.Map, null, Modifier.padding(start = 12.dp).size(44.dp), tint = Play.Gold)
        }
    }
    if (stages.isEmpty()) {
        GameEmpty("No map here yet", "Your level doesn’t have a map yet. Every game still earns XP.")
        return
    }
    // What to do next comes first. Tapping a stop opens the same panel over the map.
    val here = stages.indexOfFirst { !it.clearedStage() }.let { if (it < 0) stages.size else it }
    var open by remember(stages.size, here) { mutableStateOf<Int?>(null) }
    StagePanel(model, world, stages, here)
    StageMap(stages, here, open ?: here, itemIcon(mascot.orEmpty()) ?: Icons.Rounded.Place) { open = it }
    open?.let { i -> Dialog({ open = null }) { StagePanel(model, world, stages, i) } }
    GamePanel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Listening round", style = MaterialTheme.typography.titleLarge)
                Text("Hear each question, then type the answer.", color = Play.InkSoft)
            }
            GameButton({ model.startJourney("oral") }, enabled = !model.busy, tone = Tone.Sea) { Text("Start") }
        }
    }
    GameHeading("Travel with")
    GameChoices(companions.map { kind -> kind to kind.replaceFirstChar { it.uppercase() } }, mascot, !model.busy, Tone.Brass) {
        if (it != mascot) model.journey(it)
    }
}

/** The level as a path: one stop per stage, the companion waiting at the next one, the boss at the end. */
@Composable
private fun StageMap(stages: List<JSONObject>, here: Int, chosen: Int, companion: ImageVector, pick: (Int) -> Unit) {
    val step = 112.dp
    fun side(i: Int) = .5f + .3f * sin(i * 1.15f)
    val bounce by rememberInfiniteTransition(label = "Island").animateFloat(0f, -7f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "Companion")
    BoxWithConstraints(Modifier.fillMaxWidth().height(step * (stages.size + 1) + 24.dp)) {
        val width = maxWidth
        Spacer(Modifier.matchParentSize().drawBehind {
            fun at(i: Int) = Offset(size.width * side(i), step.toPx() * (i + .5f))
            fun road(last: Int) = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (i in 1..last) { val a = at(i - 1); val b = at(i); cubicTo(a.x, a.y + step.toPx() * .5f, b.x, b.y - step.toPx() * .5f, b.x, b.y) }
            }
            drawPath(road(stages.size), BeadPaint.Slate.bottom, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
            if (here > 0) drawPath(road(here), Play.Brass, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
        })
        stages.forEachIndexed { i, stage ->
            val done = stage.clearedStage()
            MapStop(width * side(i), step * i, side(i) > .5f, if (done) Tone.Leaf else if (i == here) Tone.Gold else Tone.Paper, stageTitle(stage),
                if (done) "Cleared" else "${stage.optInt("done")} of ${stage.optInt("rounds_needed").coerceAtLeast(1)} rounds", chosen == i, { pick(i) }) {
                if (done) CheckArt(Modifier.size(38.dp)) else Text("${i + 1}", style = MaterialTheme.typography.headlineMedium, color = Play.Ink)
            }
        }
        val ready = stages.bossReady()
        MapStop(width * side(stages.size), step * stages.size, side(stages.size) > .5f, if (ready) Tone.Bead else Tone.Off, "Boss",
            if (ready) "Ready to fight" else "Locked", chosen == stages.size, { pick(stages.size) }) {
            if (ready) SwordsArt(Modifier.size(44.dp)) else LockArt(Modifier.size(34.dp))
        }
        Icon(companion, "You are here", Modifier.offset(width * side(here) - 16.dp, step * here - 18.dp).size(32.dp).graphicsLayer { translationY = bounce * density }, tint = Play.Coral)
    }
}

/** One stop on the map: how far along it is and the button that plays it. */
@Composable
private fun StagePanel(model: StagingModel, world: JSONObject, stages: List<JSONObject>, index: Int) {
    if (index < stages.size) {
        val stage = stages[index]
        val goal = stage.optInt("rounds_needed").coerceAtLeast(1)
        GamePanel {
            Text(stageTitle(stage), style = MaterialTheme.typography.titleLarge)
            GameBar(stage.optInt("done").coerceIn(0, goal).toFloat() / goal)
            Text(if (stage.clearedStage()) "Cleared! You can still play it for XP." else
                "Play ${(goal - stage.optInt("done")).coerceAtLeast(1)} more with ${stage.field("min_accuracy")}% or higher.")
            if (!stage.clearedStage() || stage.field("kind") != "oral")
                GameButton({ model.playStage(stage.field("kind")) }, Modifier.fillMaxWidth(), enabled = !model.busy) {
                    Text(if (stage.field("kind") == "oral") "Start the listening round" else "Play ${stageTitle(stage)}")
                }
        }
    } else {
        val ready = stages.bossReady()
        val left = (3 - world.optInt("boss_attempts_today")).coerceAtLeast(0)
        GamePanel(tone = Tone.Night) {
            Text("The boss", style = MaterialTheme.typography.titleLarge)
            Text(when {
                !ready -> "Clear ${minOf(5, stages.size)} stages to unlock the boss."
                left == 0 -> "You’ve used today’s tries. Come back tomorrow."
                else -> "$left ${if (left == 1) "try" else "tries"} left today."
            })
            world.optJSONObject("boss_best")?.let { Text("Your best: ${it.field("percent")}%", color = Play.Gold, style = MaterialTheme.typography.titleMedium) }
            world.optJSONObject("flag")?.let { Text("Level review: ${it.field("status")}") }
            GameButton({ model.startJourney("boss") }, Modifier.fillMaxWidth(), enabled = ready && left > 0 && !model.busy, big = true) { Text("Fight the boss") }
        }
    }
}

@Composable
private fun MapStop(x: androidx.compose.ui.unit.Dp, y: androidx.compose.ui.unit.Dp, labelLeft: Boolean, tone: Tone, title: String, detail: String, chosen: Boolean,
    pick: () -> Unit, face: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().offset(y = y).height(112.dp)) {
    val size = 74.dp
    val feel = rememberGameFeel()
    val label = @Composable { modifier: Modifier ->
        Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (chosen) Play.Paper else Play.Sand).padding(horizontal = 9.dp, vertical = 5.dp)) {
            Text(title, color = Play.Ink, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, color = Play.InkSoft, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (labelLeft) Box(Modifier.align(Alignment.CenterStart).width(x - size / 2 - 8.dp), contentAlignment = Alignment.CenterEnd) { label(Modifier) }
    else Box(Modifier.align(Alignment.CenterStart).padding(start = x + size / 2 + 8.dp), contentAlignment = Alignment.CenterStart) { label(Modifier) }
    Box(Modifier.offset(x - size / 2, 19.dp).size(size).clip(CircleShape).clickable(onClickLabel = title) { feel.play(Fx.Tap); pick() }
        .chunky(if (chosen) Color.White else tone.lip, tone.lip, 37.dp, 0.dp).padding(4.dp).chunky(tone.face, tone.lip, 33.dp, 6.dp).padding(bottom = 6.dp),
        contentAlignment = Alignment.Center) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tone.ink) { face() }
    }
}

@Composable
private fun JourneyQuestions(model: StagingModel, run: JourneyRun, leave: () -> Unit) {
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
    val input = run.answers[i]
    val last = i == run.questions.lastIndex
    val total = run.paper.getInt("minutes") * 60
    val type = q.field("type")
    PlayField(top = {
        PlayTop(leave, if (seconds == Int.MAX_VALUE) total else seconds, seconds.coerceAtMost(total).toFloat() / total.coerceAtLeast(1),
            "${i + 1}/${run.questions.size}", "question", !model.busy)
        Text("Get ${run.paper.field("pass_percent")}% right to pass", style = MaterialTheme.typography.titleSmall)
    }, keys = {
        if (seconds > 0) GameKeypad(!model.busy && input.isNotBlank(), { if (input.length < 16) run.answers[i] = input + it }, { run.answers[i] = input.dropLast(1) }, {
            if (last) model.finishJourney(run) else { run.flashStart = -1L; run.index++ }
        }, enabled = !model.busy, submitLabel = if (last) "Hand in" else "Next")
        else GameButton({ model.finishJourney(run) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Hand in") }
    }) {
        key(i) {
            if (type == "oral" || type == "flash") Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    if (type == "oral") {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(84.dp), tint = Play.Gold)
                        SpokenQuestion("${p.field("a")} ${if (p.field("op") == "x") "times" else "plus"} ${p.field("b")}")
                    } else {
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
                        if (run.flashStart < 0) GameButton({ run.flashStart = SystemClock.elapsedRealtime() }, tone = Tone.Gold, big = true) { Text("Show numbers") }
                        else SceneText(display, style = MaterialTheme.typography.displayLarge, align = TextAlign.Center)
                    }
                }
                AnswerSlot(input)
            } else PopStage(i, modifier = Modifier.fillMaxSize()) {
                val nums = p.optJSONArray("nums")?.takeIf { type == "add" }
                QuestionBoard(if (nums != null) null else "${p.field("a")} ${if (type == "mul") "×" else "÷"} ${p.field("b")}",
                    nums?.let { a -> List(a.length()) { a.getString(it) } }, input, Modifier.fillMaxWidth())
            }
        }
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
    GameButton({ if (voice?.speak(words, TextToSpeech.QUEUE_FLUSH, null, "oral") != TextToSpeech.SUCCESS) fallback = true },
        enabled = voice != null, tone = Tone.Sea, big = true, fx = null) { Text("Hear question") }
    if (fallback) SceneText(words, style = MaterialTheme.typography.displaySmall, align = TextAlign.Center)
    else GameLink("Show question", { fallback = true })
}

/** Child-friendly stage names; the server's titles are written for staff. */
internal fun stageTitle(stage: org.json.JSONObject): String = when (stage.field("kind")) {
    "rounds" -> "Abacus rounds"
    "basics" -> "Basics"
    "flash" -> "Flash Anzan"
    "excel" -> "Jr.MCWC paper"
    "memoriad" -> "Memoriad"
    "oral" -> "Listening round"
    else -> stage.field("title")
}
