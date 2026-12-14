package com.example.staging

import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

private const val ANSWER_DIGITS = 12

/* ------------------------------------------------------------ calling rounds */

/** The phone's own voice. [ready] stays false where there is none, and the numbers are shown instead. */
private class Caller(context: android.content.Context, private val finished: () -> Unit) {
    var ready = false
        private set
    private var voice: TextToSpeech? = null

    init {
        voice = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                val engine = voice
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    val spoken = listOf(Locale("en", "IN"), Locale.UK, Locale.US).any { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
                    engine.setSpeechRate(0.95f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { if (id == "last") finished() }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { finished() }
                    })
                    ready = spoken
                }
            }
        }.getOrNull()
    }

    fun say(question: CallingQuestion, pauseMs: Long): Boolean {
        val engine = voice?.takeIf { ready } ?: return false
        val started = engine.speak(question.intro, TextToSpeech.QUEUE_FLUSH, null, "intro") == TextToSpeech.SUCCESS
        if (!started) return false
        engine.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "gap")
        engine.speak("${question.a}", TextToSpeech.QUEUE_ADD, null, "first")
        engine.playSilentUtterance(pauseMs.coerceAtLeast(1), TextToSpeech.QUEUE_ADD, "wait")
        engine.speak("${question.b}", TextToSpeech.QUEUE_ADD, null, "last")
        return true
    }

    fun hush() { runCatching { voice?.stop() } }
    fun close() { hush(); runCatching { voice?.shutdown() }; voice = null }
}

private enum class Call { Setup, Speaking, Showing, Answer, Marked }

@Composable
internal fun CallingScreen(model: StagingModel) {
    val options = callingOptions(model.practiceRules?.optJSONObject("oral_rounds"))
    var opKey by rememberSaveable { mutableStateOf(options.operations.firstOrNull()?.key.orEmpty()) }
    var digitsA by rememberSaveable { mutableIntStateOf(if (2 in options.digits) 2 else options.digits.firstOrNull() ?: 0) }
    var digitsB by rememberSaveable { mutableIntStateOf(if (2 in options.digits) 2 else options.digits.firstOrNull() ?: 0) }
    var halves by rememberSaveable { mutableIntStateOf(4) } // the pause in half seconds
    var phase by remember { mutableStateOf(Call.Setup) }
    var question by remember { mutableStateOf<CallingQuestion?>(null) }
    var showing by remember { mutableStateOf("") }
    var spoken by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var turn by remember { mutableIntStateOf(0) }
    var asked by rememberSaveable { mutableIntStateOf(0) }
    var correct by rememberSaveable { mutableIntStateOf(0) }
    var streak by rememberSaveable { mutableIntStateOf(0) }
    var best by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val caller = remember { Caller(context) { spoken++ } }
    DisposableEffect(caller) { onDispose { caller.close(); model.drilling = false } }
    val op = options.operations.firstOrNull { it.key == opKey }
    val subtractionWrong = opKey == "sub" && digitsA < digitsB

    fun stop() { caller.hush(); phase = Call.Setup; model.drilling = false }
    fun ask(again: Boolean = false) {
        val chosen = op ?: return
        val next = if (again) question ?: return else callingQuestion(chosen, digitsA, digitsB, question)
        question = next
        input = ""
        model.drilling = true
        turn++
        phase = if (caller.say(next, halves * 500L)) Call.Speaking else Call.Showing
    }
    LaunchedEffect(spoken) { if (spoken > 0 && phase == Call.Speaking) phase = Call.Answer }
    LaunchedEffect(turn, phase == Call.Showing) {
        val current = question
        if (phase != Call.Showing || current == null) return@LaunchedEffect
        showing = current.intro
        delay(1200)
        showing = "${current.a}"
        delay(1200 + halves * 500L)
        showing = "${current.b}"
        delay(2000)
        phase = Call.Answer
    }
    BackHandler { if (phase == Call.Setup) model.playerPage(null) else stop() }
    GameTitleBar("Calling Rounds", { if (phase == Call.Setup) model.playerPage(null) else stop() })

    if (op == null || options.digits.isEmpty()) {
        GameEmpty("Not open yet", "Your teacher has not opened calling rounds for you.")
        return
    }
    if (asked > 0) Text("$correct / $asked correct · streak $streak · best $best", style = MaterialTheme.typography.titleMedium)
    when (phase) {
        Call.Setup -> {
            Text("Listen to two numbers and work them out on your abacus or in your head. Practice only; nothing is saved.", color = Play.Quiet)
            GameHeading("Operation")
            GameChoices(options.operations.map { it.key to it.label }, opKey) { opKey = it }
            GameHeading("First number")
            GameChoices(options.digits.map { it to "$it digit" }, digitsA) { digitsA = it }
            GameHeading("Second number")
            GameChoices(options.digits.map { it to "$it digit" }, digitsB) { digitsB = it }
            GameHeading("Pause between numbers", trailing = "${halves / 2.0} s")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GameButton({ halves-- }, Modifier.weight(1f), halves > 0, Tone.Paper) { Text("Shorter") }
                GameButton({ halves++ }, Modifier.weight(1f), halves < 30, Tone.Paper) { Text("Longer") }
            }
            if (subtractionWrong) Text("For subtraction, the first number needs at least as many digits as the second.", color = Play.Gold)
            GameButton({ ask() }, Modifier.fillMaxWidth(), !subtractionWrong, Tone.Leaf, big = true) { Text("Start calling") }
        }
        Call.Speaking, Call.Showing -> {
            GamePanel(tone = Tone.Night) {
                Text(if (phase == Call.Speaking) "Listen…" else showing, Modifier.fillMaxWidth().testTag("calling_show"),
                    style = MaterialTheme.typography.displayMedium, textAlign = TextAlign.Center)
                if (phase == Call.Showing) Text("This phone has no voice to call with, so read the numbers.", Modifier.fillMaxWidth(),
                    color = Play.Quiet, textAlign = TextAlign.Center)
            }
            GameButton({ caller.hush(); phase = Call.Answer }, Modifier.fillMaxWidth(), tone = Tone.Paper) { Text("Type my answer") }
        }
        Call.Answer -> {
            GamePanel { AnswerSlot(input) }
            GameKeypad(input.isNotEmpty(), { if (input.length < ANSWER_DIGITS) input += it }, { input = input.dropLast(1) }, {
                val right = input.toLongOrNull() == question?.answer
                asked++
                if (right) { correct++; streak++; best = maxOf(best, streak) } else streak = 0
                phase = Call.Marked
            })
            GameLink("Say it again", { ask(again = true) }, Modifier.fillMaxWidth())
        }
        Call.Marked -> {
            val current = question ?: return
            val right = input.toLongOrNull() == current.answer
            GamePanel(tone = if (right) Tone.Leaf else Tone.Night) {
                Text(if (right) "Correct!" else "Not this time", style = MaterialTheme.typography.headlineMedium)
                Text("${current.a} ${current.op.symbol} ${current.b} = ${current.answer}", style = numberStyle(MaterialTheme.typography.headlineSmall.fontSize))
                if (!right) Text("You typed $input")
            }
            GameButton({ ask() }, Modifier.fillMaxWidth(), tone = Tone.Leaf, big = true) { Text("Next question") }
            GameLink("Change the settings", { stop() }, Modifier.fillMaxWidth())
        }
    }
}

/* ------------------------------------------------------------ Simple practice */

private data class Attempt(val question: SimpleQuestion, val given: String?, val ms: Long) {
    val right = given != null && given.toLongOrNull() == question.answer
}

private val simpleTimes = listOf(30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min", 0 to "No limit")
private const val SIMPLE_MAX_TOTAL = 1000
private const val SIMPLE_MAX_SECONDS = 14400

private enum class Simple { Setup, Running, Done }

private fun simpleName(key: String) = simpleActivities.firstOrNull { it.key == key }?.label ?: key
private fun JSONObject.seconds(): Long? = if (isNull("time_seconds")) null else optLong("time_seconds")
private fun resultText(row: JSONObject) = "${row.optInt("correct")}/${row.optInt("total")}" +
    (row.seconds()?.let { " · " + clockText(it) } ?: "")

/** The best online round of each activity: most accurate, then most answered, then quickest. */
internal fun simpleBests(rows: List<JSONObject>): List<JSONObject> = rows.filter { it.field("source") == "online" && it.optInt("total") > 0 }
    .groupBy { it.field("activity_key") }.values.mapNotNull { list ->
        list.sortedWith(compareByDescending<JSONObject> { it.optInt("correct").toDouble() / it.optInt("total") }
            .thenByDescending { it.optInt("total") }.thenBy { it.seconds() ?: Long.MAX_VALUE }).firstOrNull()
    }.sortedBy { row -> simpleActivities.indexOfFirst { it.key == row.field("activity_key") } }

@Composable
internal fun SimpleScreen(model: StagingModel) {
    val allowed = allowedSimple(model.practiceRules?.optJSONObject("simple_practice"))
    var key by rememberSaveable { mutableStateOf(allowed.firstOrNull()?.key.orEmpty()) }
    var limit by rememberSaveable { mutableIntStateOf(60) }
    var missing by rememberSaveable { mutableStateOf(false) }
    var phase by remember { mutableStateOf(Simple.Setup) }
    var question by remember { mutableStateOf<SimpleQuestion?>(null) }
    var input by remember { mutableStateOf("") }
    var started by remember { mutableLongStateOf(0) }
    var askedAt by remember { mutableLongStateOf(0) }
    var elapsed by remember { mutableLongStateOf(0) }
    val attempts = remember { mutableStateListOf<Attempt>() }
    var saved by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<JSONObject>?>(null) }
    var loadFailed by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    var logging by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val activity = allowed.firstOrNull { it.key == key }
    DisposableEffect(Unit) { onDispose { model.drilling = false } }
    LaunchedEffect(version) {
        try { rows = model.call { simpleRows() }; loadFailed = "" } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadFailed = friendlyError(e) }
    }

    fun next() {
        question = simpleQuestion(activity ?: return, question, missing)
        input = ""
        askedAt = SystemClock.elapsedRealtime()
    }
    fun leave() { phase = Simple.Setup; model.drilling = false }
    fun finish() {
        if (phase != Simple.Running) return
        phase = Simple.Done
        model.drilling = false
        val done = attempts.toList()
        val chosen = activity ?: return
        val seconds = ((SystemClock.elapsedRealtime() - started + 500) / 1000).coerceAtMost((if (limit > 0) limit else SIMPLE_MAX_SECONDS).toLong()).toInt()
        elapsed = seconds.toLong()
        model.logSkills("simple", done.mapNotNull { a -> a.question.skill?.let { SkillAnswer(it, a.right, a.ms) } })
        if (done.isEmpty()) { saved = "Nothing to save."; return }
        saved = "Saving…"
        val day = indiaDay(System.currentTimeMillis())
        scope.launch {
            saved = try {
                model.call { simpleSave(chosen.key, "online", done.count { it.right }, done.size, seconds, day) }
                version++
                "Saved to your results."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { "Not saved. " + friendlyError(e) }
        }
    }
    fun answer(given: String?) {
        val current = question ?: return
        attempts += Attempt(current, given, SystemClock.elapsedRealtime() - askedAt)
        if (attempts.size >= SIMPLE_MAX_TOTAL) finish() else next()
    }
    LaunchedEffect(phase, started) {
        while (phase == Simple.Running) {
            elapsed = (SystemClock.elapsedRealtime() - started) / 1000
            if (elapsed >= (if (limit > 0) limit else SIMPLE_MAX_SECONDS)) finish()
            delay(200)
        }
    }
    BackHandler { if (phase == Simple.Setup) model.playerPage(null) else leave() }
    GameTitleBar("Simple practice", { if (phase == Simple.Setup) model.playerPage(null) else leave() })

    if (activity == null) {
        GameEmpty("Not open yet", "Your teacher has not opened Simple practice for you.")
        return
    }
    when (phase) {
        Simple.Setup -> {
            val groups = simpleGroups.filter { (group, _) -> allowed.any { it.group == group } }
            GameHeading("What to practise")
            if (groups.size > 1) GameChoices(groups, activity.group) { group -> key = allowed.first { it.group == group }.key }
            GameChoices(allowed.filter { it.group == activity.group }.map { it.key to it.label }, key, tone = Tone.Brass) { key = it }
            if (activity.group == "division") GameChoices(listOf(false to "18 ÷ 2 = _", true to "2 × _ = 18"), missing) { missing = it }
            GameHeading("Time")
            GameChoices(simpleTimes, limit) { limit = it }
            GameButton({
                attempts.clear()
                saved = ""
                question = null
                next()
                started = SystemClock.elapsedRealtime()
                elapsed = 0
                model.drilling = true
                phase = Simple.Running
            }, Modifier.fillMaxWidth(), tone = Tone.Leaf, big = true) { Text("Start") }
            SimpleHistory(rows, loadFailed, retry = { version++ }, delete = { id ->
                scope.launch {
                    try { model.call { simpleDelete(id) }; version++ } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { loadFailed = friendlyError(e) }
                }
            })
            if (logging) OfflineLog(model, allowed, key) { logging = false; version++ }
            else GameButton({ logging = true }, Modifier.fillMaxWidth(), tone = Tone.Paper) { Text("Add practice done on paper") }
        }
        Simple.Running -> {
            val current = question ?: return
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (limit > 0) clockText((limit - elapsed).coerceAtLeast(0)) else clockText(elapsed), Modifier.weight(1f),
                    style = numberStyle(MaterialTheme.typography.headlineMedium.fontSize))
                Text("${attempts.size} done", style = MaterialTheme.typography.titleMedium)
            }
            GamePanel {
                val shown = if (current.numbers.size > 2) current.numbers.mapIndexed { i, v -> (if (i > 0 && v < 0) "− " else "") + Math.abs(v) }.joinToString("\n")
                    else current.text
                Text(shown, Modifier.fillMaxWidth().testTag("simple_question"), style = numberStyle(MaterialTheme.typography.displaySmall.fontSize),
                    textAlign = TextAlign.Center)
                AnswerSlot(input)
            }
            GameKeypad(input.isNotEmpty(), { if (input.length < ANSWER_DIGITS) input += it }, { input = input.dropLast(1) }, { answer(input) },
                onSkip = { answer(null) })
            GameLink("Finish now", { finish() }, Modifier.fillMaxWidth())
        }
        Simple.Done -> {
            val right = attempts.count { it.right }
            GamePanel(tone = Tone.Night) {
                Text("$right / ${attempts.size} correct", style = MaterialTheme.typography.displaySmall)
                val accuracy = if (attempts.isEmpty()) "" else "${Math.round(right * 100.0 / attempts.size)}% · "
                Text(accuracy + clockText(elapsed) + " · " + activity.label, style = MaterialTheme.typography.titleMedium)
                if (saved.isNotEmpty()) Text(saved, color = Play.Quiet)
            }
            val wrong = attempts.filterNot { it.right }
            if (wrong.isNotEmpty()) {
                GameHeading("Look again")
                GamePanel(spacing = 4.dp) {
                    wrong.take(30).forEach { a ->
                        val solved = if ("_" in a.question.text) a.question.text.replace("_", "${a.question.answer}") else "${a.question.text} = ${a.question.answer}"
                        Text("$solved  (you: ${a.given ?: "skipped"})", style = numberStyle(MaterialTheme.typography.titleMedium.fontSize))
                    }
                    if (wrong.size > 30) Text("and ${wrong.size - 30} more", color = Play.InkSoft)
                }
            }
            GameButton({ leave() }, Modifier.fillMaxWidth(), tone = Tone.Leaf, big = true) { Text("Practise again") }
        }
    }
}

@Composable
private fun SimpleHistory(rows: List<JSONObject>?, failed: String, retry: () -> Unit, delete: (String) -> Unit) {
    var removing by remember { mutableStateOf<String?>(null) }
    var shown by rememberSaveable { mutableIntStateOf(8) }
    GameHeading("My results")
    if (failed.isNotEmpty()) {
        Text(failed, color = Play.Gold)
        GameLink("Try again", retry)
    }
    if (rows == null) { if (failed.isEmpty()) GameLoading(); return }
    if (rows.isEmpty()) { Text("Your finished rounds will show here.", color = Play.Quiet); return }
    val bests = simpleBests(rows)
    if (bests.isNotEmpty()) GamePanel(spacing = 4.dp) {
        Text("Best rounds", style = MaterialTheme.typography.titleLarge)
        bests.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(simpleName(row.field("activity_key")), Modifier.weight(1f))
                Text(resultText(row), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    val oldest = indiaDay(System.currentTimeMillis() - 7 * 86_400_000L)
    rows.take(shown).forEach { row ->
        GamePanel(spacing = 2.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(simpleName(row.field("activity_key")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(resultText(row), style = MaterialTheme.typography.titleMedium)
            }
            val offline = row.field("source") == "offline"
            Text(shortDay(row.field("practiced_on")) + if (offline) " · on paper" else "", style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            if (offline && row.field("practiced_on") >= oldest) GameLink("Remove", { removing = row.field("id") })
        }
    }
    if (rows.size > shown) GameLink("Show older results", { shown += 8 }, Modifier.fillMaxWidth())
    removing?.let { id -> GameConfirm("Remove this entry?", "It will leave your practice record.", "Remove", "Keep", { removing = null; delete(id) }, { removing = null }) }
}

@Composable
private fun OfflineLog(model: StagingModel, allowed: List<SimpleActivity>, first: String, done: () -> Unit) {
    var key by rememberSaveable { mutableStateOf(first) }
    var correct by rememberSaveable { mutableStateOf("") }
    var total by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("") }
    var ago by rememberSaveable { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val c = correct.toIntOrNull()
    val t = total.toIntOrNull()
    val parts = time.trim().split(":")
    val seconds = when {
        time.isBlank() -> null
        parts.size == 2 -> parts[0].toIntOrNull()?.let { m -> parts[1].toIntOrNull()?.takeIf { it in 0..59 }?.let { m * 60 + it } } ?: -1
        else -> parts.singleOrNull()?.toIntOrNull()?.let { it * 60 } ?: -1
    }
    val ready = c != null && t != null && t in 1..SIMPLE_MAX_TOTAL && c in 0..t && (seconds == null || seconds in 0..SIMPLE_MAX_SECONDS)
    GamePanel {
        Text("Practice done on paper", style = MaterialTheme.typography.titleLarge)
        GamePicker(allowed.map { it.key to it.label }, key, "Choose") { key = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(correct, { correct = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f).testTag("offline_correct"), label = { Text("Correct") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(total, { total = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f).testTag("offline_total"), label = { Text("Out of") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        OutlinedTextField(time, { time = it.take(6) }, Modifier.fillMaxWidth(), label = { Text("Time taken (minutes:seconds), if you know it") }, singleLine = true)
        val now = System.currentTimeMillis()
        GameChoices((0..7).map { it to if (it == 0) "Today" else shortDay(indiaDay(now - it * 86_400_000L)) }, ago) { ago = it }
        if (failed.isNotEmpty()) Text(failed, color = Tone.Bead.lip)
        GameButton({
            saving = true
            failed = ""
            val day = indiaDay(System.currentTimeMillis() - ago * 86_400_000L)
            scope.launch {
                try { model.call { simpleSave(key, "offline", c ?: 0, t ?: 0, seconds, day) }; done() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failed = friendlyError(e) }
                saving = false
            }
        }, Modifier.fillMaxWidth(), ready && !saving, Tone.Leaf) { Text(if (saving) "Saving…" else "Save") }
    }
}

/* ------------------------------------------------------------ weak spots */

internal data class SkillPlan(val today: String, val level: String, val stats: List<SkillStat>, val boxes: List<SkillBox>)

internal fun skillPlan(data: JSONObject, fallbackDay: String, fallbackLevel: String) = SkillPlan(
    data.field("today").ifBlank { fallbackDay },
    data.field("level").ifBlank { fallbackLevel },
    data.optJSONArray("skills")?.records().orEmpty().map {
        SkillStat(it.field("skill_key"), it.optInt("attempts"), it.optDouble("accuracy", 0.0), if (it.isNull("median_ms")) null else it.optLong("median_ms"))
    },
    data.optJSONArray("srs")?.records().orEmpty().map { SkillBox(it.field("skill_key"), it.optInt("box"), it.field("due_on"), it.optInt("reviews")) },
)

private enum class Drill { Ready, Running, Done }

@Composable
internal fun WeakSpotsScreen(model: StagingModel) {
    var phase by remember { mutableStateOf(Drill.Ready) }
    var queue by remember { mutableStateOf(emptyList<SkillQuestion>()) }
    var at by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var started by remember { mutableLongStateOf(0) }
    var askedAt by remember { mutableLongStateOf(0) }
    var left by remember { mutableIntStateOf(DRILL_SECONDS) }
    val answers = remember { mutableStateListOf<SkillAnswer>() }
    var moves by remember { mutableStateOf(emptyList<Pair<SkillOutcome, SkillBox>>()) }
    var saved by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<SkillPlan?>(null) }
    var failed by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { model.drilling = false } }
    LaunchedEffect(version) {
        plan = null
        failed = ""
        try { plan = skillPlan(model.call { skillStats() }, indiaDay(System.currentTimeMillis()), model.dashboard?.level.orEmpty()) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = friendlyError(e) }
    }
    val back = { if (phase == Drill.Running) { phase = Drill.Ready; model.drilling = false } else model.playerPage(PlayerTab.Profile) }

    fun finish() {
        if (phase != Drill.Running) return
        phase = Drill.Done
        model.drilling = false
        val done = answers.toList()
        val current = plan ?: return
        val before = current.boxes.associateBy { it.key }
        moves = drillOutcomes(done).map { it to nextReview(before[it.key], it, current.today, current.level) }
        model.logSkills("drill", done)
        if (done.isEmpty()) { saved = "Nothing to save."; return }
        saved = "Saving…"
        val boxes = org.json.JSONArray()
        moves.forEach { (_, box) -> boxes.put(JSONObject().put("k", box.key).put("box", box.box).put("due_on", box.dueOn)) }
        val seconds = minOf(DRILL_SECONDS.toLong(), (SystemClock.elapsedRealtime() - started + 500) / 1000).toInt()
        scope.launch {
            saved = try {
                val xp = model.call { skillFinish(boxes, done.count { it.correct }, done.size, seconds) }
                if (xp > 0) "Saved. +$xp XP" else "Saved. Today’s drill XP was already earned; reviews still count."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { "Not saved. " + friendlyError(e) }
        }
    }
    LaunchedEffect(phase, started) {
        while (phase == Drill.Running) {
            left = (DRILL_SECONDS - (SystemClock.elapsedRealtime() - started) / 1000).toInt().coerceAtLeast(0)
            if (left == 0) finish()
            delay(200)
        }
    }
    BackHandler(onBack = back)
    GameTitleBar("Fix my weak spots", back)

    val current = plan
    if (failed.isNotEmpty()) {
        GameEmpty("This page didn’t load", failed) { GameButton({ version++ }, tone = Tone.Leaf) { Text("Try again") } }
        return
    }
    if (current == null) { GameLoading(); return }
    val picked = pickDrillSkills(current.stats, current.boxes, current.today, current.level)
    when (phase) {
        Drill.Ready -> {
            Text("Three minutes on what you miss most. Get a skill right and quickly to move it up a box.", color = Play.Quiet)
            if (picked.isEmpty()) GameEmpty("All caught up", "Nothing needs a drill today. Come back tomorrow.")
            else {
                val boxes = current.boxes.associateBy { it.key }
                GamePanel(spacing = 6.dp) {
                    Text("In today’s drill", style = MaterialTheme.typography.titleLarge)
                    picked.forEach { skill ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(skillLabel(skill), Modifier.weight(1f))
                            Text("Box ${(boxes[skill]?.box ?: 0) + 1}", color = Play.InkSoft)
                        }
                    }
                }
                GameButton({
                    queue = buildDrillQueue(picked, 200)
                    if (queue.isNotEmpty()) {
                        answers.clear()
                        at = 0
                        input = ""
                        last = ""
                        saved = ""
                        started = SystemClock.elapsedRealtime()
                        askedAt = started
                        left = DRILL_SECONDS
                        model.drilling = true
                        phase = Drill.Running
                    }
                }, Modifier.fillMaxWidth(), tone = Tone.Leaf, big = true) { Text("Start the drill") }
            }
        }
        Drill.Running -> {
            val question = queue.getOrNull(at) ?: return
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(clockText(left.toLong()), Modifier.weight(1f), style = numberStyle(MaterialTheme.typography.headlineMedium.fontSize))
                Text("${answers.count { it.correct }}/${answers.size}", style = MaterialTheme.typography.titleMedium)
            }
            GamePanel {
                Text(question.text, Modifier.fillMaxWidth().testTag("drill_question"), style = numberStyle(MaterialTheme.typography.displaySmall.fontSize),
                    textAlign = TextAlign.Center)
                AnswerSlot(input)
                if (last.isNotEmpty()) Text(last, Modifier.fillMaxWidth(), color = Play.InkSoft, textAlign = TextAlign.Center)
            }
            fun answer(given: String?) {
                val right = given?.toLongOrNull() == question.answer
                answers += SkillAnswer(question.key, right, SystemClock.elapsedRealtime() - askedAt)
                last = if (right) "Correct" else "${question.text} = ${question.answer}"
                input = ""
                askedAt = SystemClock.elapsedRealtime()
                if (at + 1 >= queue.size) finish() else at++
            }
            GameKeypad(input.isNotEmpty(), { if (input.length < ANSWER_DIGITS) input += it }, { input = input.dropLast(1) }, { answer(input) },
                onSkip = { answer(null) })
            GameLink("Finish now", { finish() }, Modifier.fillMaxWidth())
        }
        Drill.Done -> {
            GamePanel(tone = Tone.Night) {
                Text("${answers.count { it.correct }} / ${answers.size} correct", style = MaterialTheme.typography.displaySmall)
                if (saved.isNotEmpty()) Text(saved, color = Play.Quiet)
            }
            val before = current.boxes.associateBy { it.key }
            moves.forEach { (outcome, box) ->
                val was = before[outcome.key]?.box ?: 0
                val move = when {
                    box.box >= GRADUATED_BOX -> "Graduated!"
                    box.box > was -> "Up to box ${box.box + 1}"
                    box.box < was || box.box == 0 -> "Practise again soon"
                    else -> "Same box, keep going"
                }
                GamePanel(spacing = 2.dp) {
                    Text(skillLabel(outcome.key), style = MaterialTheme.typography.titleMedium)
                    Text("${outcome.correct}/${outcome.total} right · $move")
                    Text("Next review ${shortDay(box.dueOn)}", style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
            }
            GameButton({ phase = Drill.Ready; version++ }, Modifier.fillMaxWidth(), tone = Tone.Leaf, big = true) { Text("Done") }
        }
    }
}
