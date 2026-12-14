package com.example.staging

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Practice added up over a day or a week. */
internal data class Period(val label: String, val correct: Int, val total: Int, val seconds: Int) {
    val accuracy: Double? get() = if (total > 0) (correct * 1000.0 / total).roundToInt() / 10.0 else null
    /** Questions per minute. */
    val speed: Double? get() = if (total > 0 && seconds > 0) (total * 600.0 / seconds).roundToInt() / 10.0 else null
}

private fun utc(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
private const val DayMs = 86_400_000L

internal fun daysBefore(day: String, count: Int): String = utc("yyyy-MM-dd").format(Date(utc("yyyy-MM-dd").parse(day)!!.time - count * DayMs))

/** The Monday that starts [day]'s week. */
internal fun mondayOf(day: String): String =
    daysBefore(day, ((utc("yyyy-MM-dd").parse(day)!!.time / DayMs + 3) % 7).toInt())

private fun dayOf(result: JSONObject): String = result.field("entry_date").take(10)
    .ifBlank { parseMoment(result.field("created_at"))?.let(::indiaDay).orEmpty() }

private fun sum(label: String, rows: List<JSONObject>): Period {
    val used = rows.filter { it.optInt("total") > 0 }
    return Period(label, used.sumOf { minOf(it.optInt("correct"), it.optInt("total")) }, used.sumOf { it.optInt("total") },
        used.sumOf { it.optInt("time_seconds") })
}

internal fun lastSevenDays(results: List<JSONObject>, today: String): List<Period> {
    val byDay = results.groupBy(::dayOf)
    return (6 downTo 0).map { daysBefore(today, it) }.map { day ->
        sum(utc("EEE").format(utc("yyyy-MM-dd").parse(day)!!), byDay[day].orEmpty())
    }
}

internal fun lastFourWeeks(results: List<JSONObject>, today: String): List<Period> {
    val byWeek = results.filter { dayOf(it).isNotBlank() }.groupBy { mondayOf(dayOf(it)) }
    val monday = mondayOf(today)
    return (3 downTo 0).map { daysBefore(monday, it * 7) }.map { week ->
        sum(utc("d MMM").format(utc("yyyy-MM-dd").parse(week)!!), byWeek[week].orEmpty())
    }
}

/** This week's practice for each activity, in the order it was done most recently. */
internal fun thisWeek(results: List<JSONObject>, names: Map<String, String>, today: String): List<Period> =
    results.filter { dayOf(it) >= mondayOf(today) && it.optInt("total") > 0 }
        .groupBy { names[it.field("category_id")] ?: it.field("practice_mode").replace('_', ' ').replaceFirstChar(Char::uppercase).ifBlank { "Practice" } }
        .map { (name, rows) -> sum(name, rows) }

@Composable
private fun Bars(title: String, periods: List<Period>, top: Double, color: androidx.compose.ui.graphics.Color, value: (Period) -> Double?, unit: String) {
    GamePanel(spacing = 8.dp) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        val spoken = periods.joinToString(", ") { "${it.label} ${value(it)?.let { v -> "${v.roundToInt()}$unit" } ?: "none"}" }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$title: $spoken" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            periods.forEach { period ->
                val v = value(period)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(v?.roundToInt()?.toString() ?: "–", style = MaterialTheme.typography.labelLarge)
                    Box(Modifier.height(90.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height((90 * ((v ?: 0.0) / top)).coerceIn(2.0, 90.0).dp)
                            .background(if (v == null) Play.Sand else color, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                    }
                    Text(period.label, style = MaterialTheme.typography.labelSmall, color = Play.InkSoft, maxLines = 1)
                }
            }
        }
    }
}

/** The website's Progress page under the score sheet: charts, this week and learning resources. */
@Composable
internal fun ProgressExtras(model: StagingModel, data: JSONObject) {
    val results = data.optJSONArray("practice")?.records().orEmpty()
    val today = data.field("today")
    if (today.isNotBlank()) {
        var weeks by rememberSaveable { mutableStateOf(false) }
        GameHeading("Practice charts")
        GameChoices(listOf("days" to "7 days", "weeks" to "4 weeks"), if (weeks) "weeks" else "days") { weeks = it == "weeks" }
        val periods = if (weeks) lastFourWeeks(results, today) else lastSevenDays(results, today)
        if (periods.all { it.total == 0 }) GameEmpty("No practice to chart yet", "Play a round and it will show here.")
        else {
            Bars("Accuracy (%)", periods, 100.0, Play.Leaf, { it.accuracy }, " percent")
            if (periods.any { it.speed != null }) Bars("Questions per minute", periods, periods.maxOf { it.speed ?: 0.0 }.coerceAtLeast(1.0),
                Play.Sea, { it.speed }, " a minute")
        }
        val names = data.optJSONArray("activities")?.records().orEmpty().associate { it.field("id") to it.field("name") }
        val week = thisWeek(results, names, today)
        if (week.isNotEmpty()) {
            GameHeading("This week")
            GamePanel(spacing = 6.dp) {
                week.forEach {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(it.label, Modifier.weight(1f))
                        Text("${it.correct}/${it.total}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    val links = LocalUriHandler.current
    val resources = data.optJSONArray("resources")?.records().orEmpty()
        .filter { it.field("url").trim().let { url -> url.startsWith("http://") || url.startsWith("https://") } }
    GameHeading("Learning resources")
    resources.groupBy { it.field("topic").trim().ifBlank { "General guidelines" } }.forEach { (topic, items) ->
        GamePanel(spacing = 6.dp) {
            Text(topic, style = MaterialTheme.typography.labelLarge, color = Play.InkSoft)
            items.forEach { item ->
                GameLink(item.field("title"), { runCatching { links.openUri(item.field("url").trim()) } }, color = Play.Sea)
                if (item.field("description").isNotBlank()) Text(item.field("description"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    GameButton({ model.openSite("Video lectures", "/pages/resources.html") }, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Leaf) {
        Text("Video lectures")
    }
}
