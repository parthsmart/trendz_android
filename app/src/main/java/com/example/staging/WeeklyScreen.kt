package com.example.staging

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
import org.json.JSONArray
import org.json.JSONObject

internal fun weeklyRun(data: JSONObject, now: Long): TrainingRun {
    val kind = data.getString("kind")
    require(kind in setOf("flash","elements","basics","memoriad"))
    val limits = data.optJSONObject("limits")
    val key = when (kind) {
        "memoriad" -> data.getString("module") + ":" + (data.optJSONObject("settings")?.optInt("digits", 4) ?: 4)
        "elements" -> data.getString("drill")
        else -> data.field("category_id")
    }
    data.put("weekly", true).put("prep_seconds", limits?.optInt("concentration_seconds") ?: 0)
        .put("time_limit_seconds", limits?.optInt("time_limit_seconds") ?: data.optInt("seconds", data.optInt("time_limit_seconds")))
    return TrainingRun(TrainingConfig(kind == "flash", key, elements = kind == "elements", memory = kind == "memoriad"), data, now)
}

internal fun TrainingRun.weeklyAnswers() = JSONObject().put("action", "submit")
    .put("session_id", data.getString("session_id")).apply {
        if (config.flash) put("answer", input.toLong())
        else put("answers", if (config.worksheet) worksheetPayload() else JSONArray(answers.toList()))
    }

internal fun weeklyPlayable(section: JSONObject, progress: JSONObject?, open: Boolean): Boolean {
    if (!open || section.field("kind") !in setOf("basics","flash","elements","memoriad")) return false
    val status = progress?.let { it.field("status").ifBlank { it.field("attempt") } }.orEmpty()
    return status.isEmpty() || (status == "started" && section.field("kind") == "flash" &&
        (progress?.optInt("tries_started") ?: 0) < section.optInt("question_count", 1))
}

internal fun weeklyScore(row: JSONObject): String {
    val total = row.optInt("total", row.optInt("attempted"))
    val correct = row.optInt("correct")
    return if (total <= 0 || row.isNull("correct")) "No score recorded"
        else "$correct / $total correct · ${Math.round(correct * 100.0 / total)}%"
}

@Composable
internal fun WeeklyScreen(model: StagingModel) {
    val run = model.trainingRun
    val history = model.weeklyHistory
    val practiceId = history?.field("test_id")
    var confirm by remember { mutableStateOf<JSONObject?>(null) }
    var leaving by remember { mutableStateOf(false) }
    fun back() {
        if (model.busy) return
        if (run != null && run.result == null) leaving = true
        else if (run != null || history != null) model.loadWeekly(if (run != null) practiceId else null)
        else model.playerPage(null)
    }
    BackHandler { back() }
    if (leaving) GameConfirm("Leave section?", "Unsaved answers will be lost and you may lose this attempt.", "Leave", "Keep going",
        { leaving = false; model.loadWeekly(practiceId) }, { leaving = false }, !model.busy)
    if (run != null) {
        val label = if (history == null) "Official test" else "Practice only"
        val result = run.result
        if (result == null) Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            SceneText(label, style = MaterialTheme.typography.titleSmall)
            Box(Modifier.weight(1f).fillMaxWidth()) { TrainingPlayer(model, run) { back() } }
        } else {
            val more = result.opt("done") == false
            ResultStage(if (more) "Answer recorded" else "Section submitted",
                if (more) "Try ${result.field("try_no")} of ${result.field("question_count")}" else weeklyScore(result).substringBefore(" · "),
                null, emptyList(), false, result,
                listOf(label, if (more) "Score after the final try" else weeklyScore(result).substringAfter(" · ", "")).filter { it.isNotBlank() }.joinToString(" · ")) {
                GameButton({ model.loadWeekly(practiceId) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true, tone = Tone.Sea) { Text("Back to sections") }
            }
        }
        return
    }
    GameTitleBar(if (history == null) "Weekly tests" else "Practice only", { back() }, !model.busy)
    if (history != null) Text("Practice scores stay separate from official results.")
    val practice = history?.optJSONArray("runs")?.optJSONObject(0)
    if (model.tests.isEmpty()) GameEmpty("No weekly tests yet", "Your teacher will add one here.")
    model.tests.filter { history == null || it.field("id") == practiceId }.forEach { test ->
        val id = test.getString("id")
        val online = test.field("type") == "online"
        val open = online && if (history == null) test.field("state") == "open"
            else history.optBoolean("can_practise") && practice != null
        val rows = test.optJSONArray(if (online) "sections" else "scores")?.records().orEmpty().sortedBy { it.optInt("position") }
        GamePanel(spacing = 10.dp) {
            Text(test.field("title"), style = MaterialTheme.typography.headlineSmall)
            Text(shortDay(test.field("test_date")) + " · " + if (history == null) test.field("state").replaceFirstChar { it.uppercase() } else "Practice", color = Play.InkSoft)
            test.field("notes").takeIf { it.isNotBlank() }?.let { Text(it) }
            if (history != null) {
                if (history.optBoolean("can_practise")) GameButton({ model.loadWeekly(id, true) }, enabled = !model.busy, tone = Tone.Sea) {
                    Text(if (practice == null) "Start practice" else "New practice run")
                } else Text(history.field("reason").ifBlank { "Practice is unavailable." })
            }
            rows.forEach { row ->
                val sid = row.field("section_id")
                val progress = if (history == null) row else practice?.optJSONArray("sections")?.records()?.find { it.field("section_id") == sid }
                val name = listOf("name","category","activity_key","kind").map { row.field(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
                val flash = row.field("kind") == "flash"
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Play.Sand).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(name.replace('_',' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium)
                        if (flash) Text("${progress?.optInt("tries_started") ?: 0} / ${row.optInt("question_count",1)} tries started")
                        else sectionFacts(row).takeIf { it.isNotBlank() }?.let { Text(it) }
                        if (!(weeklyPlayable(row, progress, open) && sid.isNotBlank())) {
                            if (progress != null && (!online || progress.field("attempt") == "submitted" || progress.field("status") == "submitted")) {
                                Text(weeklyScore(progress), style = MaterialTheme.typography.titleSmall)
                                if (progress.optInt("time_seconds") > 0) Text("${progress.optInt("time_seconds")}s used")
                            } else if (open) Text("Attempt already started")
                        }
                    }
                    if (weeklyPlayable(row, progress, open) && sid.isNotBlank()) GameButton({
                        confirm = JSONObject().put("test_id", id).put("section_id", sid)
                            .put("action", if (history == null) "start" else "practice_start")
                            .apply { if (history != null) put("run_id", requireNotNull(practice).getString("run_id")) }
                    }, enabled = !model.busy, tone = Tone.Sea) { Text(if (flash) "Start try" else "Start") }
                }
            }
            if (online && history == null && test.field("state") == "closed")
                GameButton({ model.loadWeekly(id) }, enabled = !model.busy, tone = Tone.Sand) { Text("Practise this test") }
        }
    }
    confirm?.let { body ->
        GameConfirm("Ready to start?", if (history == null) "This uses an official attempt. Finish before leaving." else "This is a practice attempt.",
            "Start now", "Cancel", { confirm = null; model.startWeekly(body) }, { confirm = null }, !model.busy, Tone.Sea)
    }
}

/** "20 questions · 2 min" from whichever fields the section carries (Memoriad keeps them under limits or settings). */
internal fun sectionFacts(row: JSONObject): String {
    val limits = row.optJSONObject("limits")
    val settings = row.optJSONObject("settings")
    val seconds = listOf(row.optInt("seconds"), row.optInt("time_limit_seconds"), limits?.optInt("time_limit_seconds") ?: 0,
        settings?.optInt("time_limit_seconds") ?: 0, settings?.optInt("seconds") ?: 0).firstOrNull { it > 0 } ?: 0
    val count = listOf(row.optInt("question_count"), settings?.optInt("question_count") ?: 0, settings?.optInt("count") ?: 0,
        limits?.optInt("question_count") ?: 0).firstOrNull { it > 0 } ?: 0
    val time = when {
        seconds <= 0 -> ""
        seconds % 60 == 0 -> "${seconds / 60} min"
        seconds > 60 -> "${seconds / 60} min ${seconds % 60} s"
        else -> "$seconds seconds"
    }
    return listOf(if (count > 0) "$count ${if (count == 1) "question" else "questions"}" else "", time).filter { it.isNotBlank() }.joinToString(" · ")
}
