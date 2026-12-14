package com.example.staging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class SheetRound(val number: Int, val date: String, val lines: List<Pair<String, String>>,
    val correct: Int, val total: Int)

/** Series that have rounds, newest last, and the one to open first (the current one when it has any). */
internal fun sheetSeries(data: JSONObject): Pair<List<JSONObject>, String?> {
    val used = data.getJSONArray("rounds").records().map { it.field("series_id") }.toSet()
    val series = data.getJSONArray("series").records().filter { it.field("id") in used }.sortedBy { it.optInt("sort_order") }
    return series to (series.find { it.optBoolean("is_current") } ?: series.lastOrNull())?.field("id")
}

/** One entry per competition round, newest first, matching the website's score sheet. */
internal fun scoreSheet(data: JSONObject, series: String?): List<SheetRound> {
    val categories = data.getJSONArray("categories").records().associateBy { it.field("id") }
    val inSeries = data.getJSONArray("category_series").records().filter { it.field("series_id") == series }
        .sortedBy { it.optInt("sort_order") }.mapNotNull { categories[it.field("category_id")] }
    val columns = inSeries.ifEmpty { categories.values.filter { it.optBoolean("active", true) }.sortedBy { it.optInt("sort_order") } }
    // Sent newest first; the website keeps the last one it reads for a round and category.
    val results = data.getJSONArray("results").records().associateBy { it.field("student_round_id") to it.field("category_id") }
    return data.getJSONArray("rounds").records().filter { it.field("series_id") == series }
        .sortedByDescending { it.optInt("round_number") }
        .map { round ->
            var correct = 0
            var total = 0
            val lines = columns.mapNotNull { category ->
                val result = results[round.field("id") to category.field("id")] ?: return@mapNotNull null
                val scored = !result.isNull("correct") || !result.isNull("total")
                if (scored) {
                    correct += result.optInt("correct")
                    total += result.optInt("total")
                    category.field("name") to "${result.optInt("correct")}/${result.optInt("total")}"
                } else result.field("note").takeIf { it.isNotBlank() }?.let { category.field("name") to it }
            }
            val day = round.field("round_date").ifBlank { parseMoment(round.field("created_at"))?.let(::indiaDay).orEmpty() }
            SheetRound(round.optInt("round_number"), day, lines, correct, total)
        }
}

@Composable
internal fun ProgressScreen(model: StagingModel) = Loaded("Progress", model, model::progress) { data ->
    data.optJSONObject("attendance")?.let { Attendance(it) }
    val (series, first) = sheetSeries(data)
    var chosen by rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var shown by rememberSaveable { mutableIntStateOf(5) }
    val current = chosen ?: first
    val rounds = scoreSheet(data, current)
    GameHeading("Score sheet")
    if (series.size > 1) GameChoices(series.map { it.field("id") to it.field("name") }, current.orEmpty()) { chosen = it; shown = 5 }
    if (rounds.isEmpty()) GameEmpty("No rounds yet", "Your competition rounds will show here.")
    rounds.take(shown).forEach { round ->
        GamePanel(spacing = 4.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Round ${round.number}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (round.total > 0) Text("${round.correct}/${round.total}", style = MaterialTheme.typography.headlineMedium)
            }
            if (round.date.isNotBlank()) Text(shortDay(round.date), style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            if (round.lines.isEmpty()) Text("No scores entered yet", color = Play.InkSoft)
            round.lines.forEach { (name, score) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.weight(1f))
                    Text(score, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    if (rounds.size > shown) GameLink("Show older rounds", { shown += 5 }, Modifier.fillMaxWidth())
    GameLink("Charts and resources on the website", { model.openSite("Progress", "/pages/progress.html") }, Modifier.fillMaxWidth(), !model.busy)
}

@Composable
private fun Attendance(summary: JSONObject) {
    GameHeading("Attendance")
    GamePanel(tone = Tone.Night) {
        val marked = !summary.isNull("attendance_pct")
        Text(if (marked) "${Math.round(summary.optDouble("attendance_pct"))}%" else "No classes marked yet",
            style = if (marked) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge)
        Text("${summary.optInt("present_count")} present · ${summary.optInt("absent_count")} absent · ${summary.optInt("excused_count")} excused")
        Text("Last 90 days. Excused classes are not counted.", style = MaterialTheme.typography.bodySmall)
    }
}

/** Every level's average XP, so a small class has the same chance as a big one. */
@Composable
internal fun ClassRace(data: JSONObject) {
    val classes = data.optJSONArray("classes")?.records().orEmpty()
    if (classes.isEmpty()) {
        GameEmpty("No classes to compare yet", "Practise this week to put your class on the board.")
        return
    }
    Text("${shortDay(data.field("from"))} to ${shortDay(data.field("to"))}. Average XP for each student.", style = MaterialTheme.typography.titleMedium)
    val top = classes.maxOf { it.optDouble("avg_xp", 0.0) }.coerceAtLeast(1.0)
    classes.forEach { row ->
        val mine = row.optBoolean("is_mine")
        val tone = if (mine) Tone.Gold else Tone.Paper
        GamePanel(tone = tone, spacing = 6.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("#${row.optInt("rank")}", style = MaterialTheme.typography.titleLarge)
                Text(row.field("level") + if (mine) " (your class)" else "", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("${Math.round(row.optDouble("avg_xp", 0.0))} XP", style = MaterialTheme.typography.titleLarge)
            }
            LinearProgressIndicator(progress = { (row.optDouble("avg_xp", 0.0) / top).toFloat() }, Modifier.fillMaxWidth().height(10.dp),
                color = if (mine) Play.Ink else Play.Sea, trackColor = Play.Sand, drawStopIndicator = {})
            Text("${row.optInt("active")} of ${row.optInt("students")} practised", style = MaterialTheme.typography.bodySmall)
        }
    }
}
