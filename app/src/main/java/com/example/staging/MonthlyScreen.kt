package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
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
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal fun reportMonth(day: String, delta: Int = 0, pattern: String = "yyyy-MM-dd"): String {
    val india = TimeZone.getTimeZone("Asia/Kolkata")
    val calendar = Calendar.getInstance(india, Locale.ENGLISH)
    calendar.clear()
    calendar.set(day.take(4).toInt(), day.substring(5,7).toInt() - 1, 1)
    calendar.add(Calendar.MONTH, delta)
    return SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = india }.format(calendar.time)
}

/** "2026-12-15" as "15 Dec 2026". Anything that isn't a date is shown as it came. */
internal fun shortDay(day: String): String {
    val (year, month, date) = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(day)?.destructured ?: return day
    val name = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ").getOrNull(month.toInt() - 1) ?: return day
    return "${date.toInt()} $name $year"
}

private fun number(value: Double) = String.format(Locale.ENGLISH, "%.1f", value).removeSuffix(".0")

internal fun reportDelta(current: JSONObject, prior: JSONObject, key: String): String {
    val diff = current.optDouble(key) - prior.optDouble(key)
    if (!diff.isFinite()) return "—"
    val suffix = if (key == "accuracy") " pts" else ""
    return (if (diff > 0) "+" else "") + number(diff) + suffix
}

internal fun measuredCategories(rows: List<JSONObject>) = rows.filter {
    it.optInt("entries") > 0 && it.optDouble("accuracy") in 0.0..100.0
}.sortedByDescending { it.optDouble("accuracy") }

private fun JSONObject.metric(key: String, suffix: String = "") =
    optDouble(key).takeIf { it.isFinite() }?.let { number(it) + suffix } ?: "—"

@Composable
internal fun MonthlyScreen(model: StagingModel) {
    BackHandler { model.playerPage(null) }
    var month by rememberSaveable { mutableStateOf<String?>(null) }
    var latest by rememberSaveable { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var report by remember(month, refresh) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(month, refresh) { mutableStateOf(false) }
    LaunchedEffect(month, refresh) {
        try {
            val row = model.report(month)
            val start = row.getString("month_start")
            require(start.matches(Regex("[0-9]{4}-(0[1-9]|1[0-2])-01")))
            if (month == null) latest = start
            report = row
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    GameTitleBar("My report", { model.playerPage(null) }, refresh = { refresh++ }, refreshEnabled = report != null || failed)
    if (failed) {
        GameEmpty("This month didn’t load", "Tap refresh to try again.") {
            if (month != null) GameButton({ month = null }, tone = Tone.Sea) { Text("This month") }
        }
        return
    }
    val data = report
    if (data == null) { GameLoading("Adding up your month…"); return }
    val start = data.getString("month_start")
    val current = data.optJSONObject("practice") ?: JSONObject()
    val prior = data.optJSONObject("previous") ?: JSONObject()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        GameIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Previous month", { month = reportMonth(start, -1) })
        Text(reportMonth(start, 0, "MMM yyyy"), style = MaterialTheme.typography.headlineSmall)
        GameIconButton(Icons.AutoMirrored.Rounded.ArrowForward, "Next month", { month = reportMonth(start, 1).takeUnless { it >= latest } }, enabled = start < latest)
    }
    if (start < latest) GameLink("Back to this month", { month = null })
    val days = data.optInt("days_elapsed")
    GamePanel(tone = Tone.Night, spacing = 10.dp) {
        Text(if (start == latest) "First $days days, month so far" else "Full month", style = MaterialTheme.typography.labelLarge)
        Text("${current.optInt("correct")} of ${current.optInt("total")} correct", style = MaterialTheme.typography.headlineMedium)
        listOf("practice_days" to "Practice days", "entries" to "Entries", "accuracy" to "Accuracy", "qpm" to "Questions/min").forEach { (key, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1.5f))
                Text(current.metric(key, if (key == "accuracy") "%" else ""), Modifier.weight(.9f), style = MaterialTheme.typography.titleLarge)
                val change = reportDelta(current, prior, key)
                Text(change, color = if (change.startsWith("+")) Play.Gold else LocalContentColor.current, style = MaterialTheme.typography.titleSmall)
            }
        }
        Text("Change versus all of ${reportMonth(start, -1, "MMMM")}", style = MaterialTheme.typography.bodySmall)
    }
    GameHeading("Weekly activity")
    val weeks = data.optJSONArray("weeks")?.records().orEmpty()
    val peak = weeks.maxOfOrNull { it.optInt("entries") } ?: 0
    GamePanel(spacing = 10.dp) {
        if (peak == 0) Text("No practice recorded this month.")
        else {
            Text("Week starting, entries and accuracy", style = MaterialTheme.typography.labelMedium, color = Play.InkSoft)
            weeks.forEach { week ->
                val date = week.field("week_start")
                val count = week.optInt("entries")
                val label = if (date.length == 10) date.takeLast(2) + " " + reportMonth(date, 0, "MMM") else date
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(label, Modifier.widthIn(min = 56.dp), style = MaterialTheme.typography.titleSmall)
                    GameBar(count.toFloat() / peak, Modifier.weight(1f), Play.Sea)
                    Text("$count · ${week.metric("accuracy","%")}", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    val categories = measuredCategories(data.optJSONArray("categories")?.records().orEmpty())
    if (categories.isNotEmpty()) {
        GameHeading("Category accuracy")
        val best = categories.first().optDouble("accuracy")
        val low = categories.last().optDouble("accuracy")
        categories.forEach { row ->
            val accuracy = row.optDouble("accuracy")
            val top = best > low && accuracy == best
            val review = !top && accuracy == low && row.optInt("wrong") > 0
            GamePanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.field("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text("${number(accuracy)}%", style = MaterialTheme.typography.titleLarge)
                }
                GameBar(accuracy.toFloat() / 100, color = if (top) Play.Leaf else if (review) Play.Flame else Play.Sea)
                Text(listOf(if (top) "Highest accuracy" else if (review) "Review next" else row.field("section").replaceFirstChar { it.uppercase() },
                    "${row.optInt("entries")} entries", "${row.optInt("wrong")} incorrect").filter { it.isNotBlank() }.joinToString(" · "), color = Play.InkSoft)
            }
        }
    }
    GameHeading("Weekly test results")
    val tests = data.optJSONArray("weekly_tests")?.records().orEmpty()
    GamePanel(spacing = 12.dp) {
        if (tests.isEmpty()) Text("No test scores recorded this month.")
        tests.forEach { test ->
            Column {
                Text(test.field("title"), style = MaterialTheme.typography.titleMedium)
                Text("${shortDay(test.field("date"))} · ${test.field("category")}", color = Play.InkSoft)
                Text(weeklyScore(test))
            }
        }
    }
    GameHeading("Attendance and goals")
    GamePanel {
        data.optJSONObject("attendance")?.let {
            Text("${it.optInt("present")} present · ${it.optInt("absent")} absent · ${it.optInt("excused")} excused")
            if (!it.isNull("percent")) Text("Attendance ${it.metric("percent","%")}")
        }
        data.optJSONObject("targets")?.let {
            Text(if (it.optInt("measured") == 0) "No targets measured" else "${it.optInt("met")} of ${it.optInt("measured")} targets met")
        }
        data.optJSONObject("streak")?.let { Text("Current streak ${it.optInt("current")} days · Best ${it.optInt("best")} days") }
    }
}
