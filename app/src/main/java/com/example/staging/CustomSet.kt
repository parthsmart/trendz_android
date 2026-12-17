package com.example.staging

import android.os.SystemClock.elapsedRealtime
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A Jr. MCWC practice set the student builds. Practice only: nothing is saved to their rounds. */
internal class CustomSet {
    var options by mutableStateOf<JSONObject?>(null)
    val counts = mutableStateMapOf<String, Int>()
    var difficulty by mutableStateOf("easy")
    var set by mutableStateOf<JSONObject?>(null)
    val answers = mutableStateMapOf<String, String>()
    var index by mutableIntStateOf(0)
    var activeMs by mutableLongStateOf(0L)
    var result by mutableStateOf<JSONObject?>(null)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")
    val running get() = set != null && result == null
}

private val Difficulties = listOf("easy" to "Easy", "medium" to "Medium", "hard" to "Hard")
private const val PerSheet = 5

@Composable
internal fun CustomSetScreen(model: StagingModel, menu: MainMenu, custom: CustomSet) {
    val scope = rememberCoroutineScope()
    var leaving by remember(custom) { mutableStateOf(false) }
    val close = { menu.custom = null }
    val back = { if (custom.running) leaving = true else close() }
    BackHandler(onBack = back)
    if (leaving) GameConfirm("Leave this set?", "Your answers will be lost.", "Leave", "Keep going", { leaving = false; close() }, { leaving = false })

    fun send(body: JSONObject, receive: (JSONObject) -> Unit) {
        if (custom.busy) return
        custom.busy = true
        custom.problem = ""
        scope.launch {
            try { receive(model.call { mainRound(body) }) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { custom.problem = friendlyError(e) }
            finally { custom.busy = false }
        }
    }
    fun load() = send(JSONObject().put("action", "custom_options")) { data ->
        custom.counts.clear()
        data.optJSONArray("categories")?.records()?.forEach { custom.counts[it.field("category_key")] = PerSheet }
        custom.options = data
    }

    val result = custom.result
    val set = custom.set
    if (result != null) {
        GameTitleBar("Set checked", back)
        CustomResult(menu, result, close)
        return
    }
    if (set != null) {
        CustomRunner(menu, custom, set, back) {
            send(JSONObject().put("action", "custom_grade").put("token", set.getString("token"))
                .put("answers", JSONObject(custom.answers.filterValues { it.isNotBlank() }))
                .put("active_ms", custom.activeMs)) { custom.result = it.getJSONObject("custom_result") }
        }
        return
    }

    GameTitleBar("Build a practice set", back)
    if (custom.problem.isNotEmpty()) GamePanel(tone = Tone.Sand) { Text(custom.problem) }
    val options = custom.options
    LaunchedEffect(custom) { if (custom.options == null) load() }
    if (options == null) {
        if (custom.problem.isEmpty()) GameLoading() else GameButton({ load() }, tone = Tone.Leaf) { Text("Try again") }
        return
    }
    val categories = options.optJSONArray("categories")?.records().orEmpty()
    if (categories.isEmpty()) {
        GameEmpty("No sheets for you yet", "Ask your teacher to open some categories.")
        return
    }
    val maxPer = options.optInt("max_per_sheet", 20)
    val maxTotal = options.optInt("max_questions", 150)
    Text("Practice only: these scores are not added to your rounds.", color = Play.Quiet)
    GameChoices(Difficulties, custom.difficulty, tone = Tone.Bead) { custom.difficulty = it }
    Text(when (custom.difficulty) {
        "easy" -> "Only the first questions of each sheet"
        "medium" -> "From the start to a little before the hardest questions"
        else -> "From the whole sheet"
    }, color = Play.Quiet, style = MaterialTheme.typography.bodySmall)
    categories.forEach { category ->
        val key = category.field("category_key")
        val count = custom.counts[key] ?: 0
        GamePanel(spacing = 4.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(menu.title(key), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                GameButton({ custom.counts[key] = count - 1 }, enabled = count > 0, tone = Tone.Sand) { Text("−") }
                Text("$count", style = MaterialTheme.typography.titleLarge)
                GameButton({ custom.counts[key] = count + 1 }, enabled = count < maxPer, tone = Tone.Sand) { Text("+") }
            }
        }
    }
    val total = custom.counts.values.sum()
    Text(if (total > maxTotal) "$total questions: the limit is $maxTotal. Lower some counts."
        else "$total ${if (total == 1) "question" else "questions"}", color = if (total > maxTotal) Play.Gold else Play.Quiet)
    GameButton({
        val sheets = org.json.JSONArray()
        categories.forEach { category ->
            val key = category.field("category_key")
            val count = custom.counts[key] ?: 0
            if (count > 0) sheets.put(JSONObject().put("category_key", key).put("count", count))
        }
        send(JSONObject().put("action", "custom_create").put("difficulty", custom.difficulty).put("sheets", sheets)) { data ->
            custom.answers.clear()
            custom.index = 0
            custom.activeMs = 0
            custom.set = data.getJSONObject("custom_set")
        }
    }, Modifier.fillMaxWidth(), enabled = total in 1..maxTotal && !custom.busy, big = true) {
        Text(if (custom.busy) "Making your set…" else "Start set")
    }
}

@Composable
private fun CustomRunner(menu: MainMenu, custom: CustomSet, set: JSONObject, back: () -> Unit, submit: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    var confirm by remember(set) { mutableStateOf(false) }
    // The clock only runs while the set is on screen.
    LaunchedEffect(owner, set) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = elapsedRealtime()
            while (true) {
                delay(500)
                val now = elapsedRealtime()
                custom.activeMs += now - last
                last = now
            }
        }
    }
    val questions = set.optJSONArray("questions")?.records().orEmpty()
    if (questions.isEmpty()) {
        GameTitleBar("Practice set", back)
        GameEmpty("This set has no questions")
        return
    }
    val question = questions[custom.index.coerceIn(0, questions.lastIndex)]
    val id = question.field("id")
    val done = custom.answers.values.count { it.isNotBlank() }
    val seconds = custom.activeMs / 1000
    GameTitleBar("Practice set", back)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SceneText("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}")
        GameBar(done.toFloat() / questions.size, Modifier.weight(1f), color = Play.Gold)
        SceneText("$done/${questions.size}", style = MaterialTheme.typography.titleLarge)
    }
    if (custom.problem.isNotEmpty()) GamePanel(tone = Tone.Sand) { Text(custom.problem) }
    GamePanel(spacing = 14.dp) {
        Text("Question ${custom.index + 1} · ${menu.title(question.field("category_key"))}", color = Play.InkSoft, style = MaterialTheme.typography.labelLarge)
        Text(question.field("prompt"), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(custom.answers[id].orEmpty(), { if (it.length <= 200) custom.answers[id] = it }, Modifier.fillMaxWidth(),
            label = { Text("Answer") }, singleLine = true, textStyle = MaterialTheme.typography.headlineSmall, shape = MaterialTheme.shapes.medium,
            supportingText = { Text(question.optJSONObject("input")?.field("placeholder").orEmpty()) })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GameButton({ custom.index-- }, Modifier.weight(1f), enabled = custom.index > 0, tone = Tone.Sand) { Text("Previous") }
        GameButton({ custom.index++ }, Modifier.weight(1f), enabled = custom.index < questions.lastIndex, tone = Tone.Leaf) { Text("Next") }
    }
    GameButton({ confirm = true }, Modifier.fillMaxWidth(), enabled = !custom.busy) { Text(if (custom.busy) "Checking…" else "Check my answers") }
    if (confirm) GameConfirm("Check this set?", "$done answered, ${questions.size - done} unanswered.", "Check", "Keep going",
        { confirm = false; submit() }, { confirm = false }, !custom.busy, Tone.Leaf)
}

@Composable
private fun CustomResult(menu: MainMenu, result: JSONObject, done: () -> Unit) {
    val score = result.optJSONObject("score") ?: JSONObject()
    GamePanel {
        Text("${score.field("marks")} / ${score.field("max_marks")} marks", style = MaterialTheme.typography.displaySmall)
        listOf("correct" to "Correct", "partial" to "Partly correct", "wrong" to "Wrong", "skipped" to "Skipped").forEach { (key, label) ->
            Row { Text(label, Modifier.weight(1f)); Text("${score.optInt(key)}", style = MaterialTheme.typography.titleMedium) }
        }
    }
    GameButton(done, Modifier.fillMaxWidth(), big = true) { Text("Done") }
    val review = result.optJSONArray("review")?.records().orEmpty().filter { it.field("verdict") != "correct" }
    if (review.isNotEmpty()) GameHeading("Look again at these")
    review.forEach { item ->
        GamePanel(spacing = 4.dp) {
            Text(menu.title(item.field("category_key")), color = Play.InkSoft, style = MaterialTheme.typography.labelLarge)
            Text(item.field("prompt"), style = MaterialTheme.typography.titleMedium)
            Text("You wrote: ${item.field("student_answer").ifBlank { "nothing" }}")
            Text("Answer: ${item.field("expected")}", style = MaterialTheme.typography.titleSmall)
            if (item.field("explanation").isNotBlank()) Text(item.field("explanation"), style = MaterialTheme.typography.bodySmall)
        }
    }
}
