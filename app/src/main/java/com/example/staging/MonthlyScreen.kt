package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

internal fun reportMonth(day: String, delta: Int = 0, pattern: String = "yyyy-MM-dd"): String {
    val india = TimeZone.getTimeZone("Asia/Kolkata")
    val calendar = Calendar.getInstance(india, Locale.ENGLISH)
    calendar.clear()
    calendar.set(day.take(4).toInt(), day.substring(5,7).toInt() - 1, 1)
    calendar.add(Calendar.MONTH, delta)
    return SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = india }.format(calendar.time)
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ model.playerPage(null) }) { Text("← Home") }
        TextButton({ refresh++ }, enabled = report != null || failed) { Text("Refresh") }
    }
    Text("Monthly report", style = MaterialTheme.typography.headlineMedium)
    if (failed) {
        Text("Couldn’t load this month. Tap Refresh to retry.")
        if (month != null) TextButton({ month = null }) { Text("This month") }
        return
    }
    val data = report
    if (data == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    val start = data.getString("month_start")
    val current = data.optJSONObject("practice") ?: JSONObject()
    val prior = data.optJSONObject("previous") ?: JSONObject()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton({ month = reportMonth(start, -1) }) { Text("← Prev") }
        Text(reportMonth(start, 0, "MMM yyyy"), style = MaterialTheme.typography.titleLarge)
        OutlinedButton({ month = reportMonth(start, 1).takeUnless { it >= latest } }, enabled = start < latest) { Text("Next →") }
    }
    if (start < latest) TextButton({ month = null }) { Text("Back to this month") }
    val days = data.optInt("days_elapsed")
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(if (start == latest) "First $days days · Month so far" else "Full month", style = MaterialTheme.typography.labelLarge)
            Text("${current.optInt("correct")} of ${current.optInt("total")} correct", style = MaterialTheme.typography.headlineSmall)
            Text("Change versus all of ${reportMonth(start, -1, "MMMM")}", style = MaterialTheme.typography.bodySmall)
            listOf("practice_days" to "Practice days", "entries" to "Entries", "accuracy" to "Accuracy", "qpm" to "Questions/min").forEach { (key, label) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(label, Modifier.weight(1.6f))
                    Text(current.metric(key, if (key == "accuracy") "%" else ""), Modifier.weight(.8f), fontWeight = FontWeight.Bold)
                    Text(reportDelta(current, prior, key))
                }
            }
        }
    }
    Text("Weekly activity", style = MaterialTheme.typography.titleLarge)
    val weeks = data.optJSONArray("weeks")?.records().orEmpty()
    val peak = weeks.maxOfOrNull { it.optInt("entries") } ?: 0
    if (peak == 0) Text("No practice recorded this month.")
    else {
        Text("Week starting · Entries · Accuracy", style = MaterialTheme.typography.labelMedium)
        weeks.forEach { week ->
            val date = week.field("week_start")
            val count = week.optInt("entries")
            val label = if (date.length == 10) date.takeLast(2) + " " + reportMonth(date, 0, "MMM") else date
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, Modifier.width(64.dp))
                LinearProgressIndicator(progress = { count.toFloat()/peak }, modifier = Modifier.weight(1f).height(8.dp))
                Text("$count · ${week.metric("accuracy","%")}")
            }
        }
    }
    val categories = measuredCategories(data.optJSONArray("categories")?.records().orEmpty())
    if (categories.isNotEmpty()) {
        Text("Category accuracy", style = MaterialTheme.typography.titleLarge)
        val best = categories.first().optDouble("accuracy")
        val low = categories.last().optDouble("accuracy")
        categories.forEach { row ->
            val accuracy = row.optDouble("accuracy")
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tag = when {
                        best > low && accuracy == best -> "Highest accuracy"
                        accuracy == low && row.optInt("wrong") > 0 -> "Review next"
                        else -> row.field("section").replaceFirstChar { it.uppercase() }
                    }
                    Text(tag, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text("${row.field("name")} · ${number(accuracy)}%", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { accuracy.toFloat()/100 }, modifier = Modifier.fillMaxWidth())
                    Text("${row.optInt("entries")} entries · ${row.optInt("wrong")} incorrect")
                }
            }
        }
    }
    Text("Weekly test results", style = MaterialTheme.typography.titleLarge)
    val tests = data.optJSONArray("weekly_tests")?.records().orEmpty()
    if (tests.isEmpty()) Text("No test scores recorded this month.")
    tests.forEach { test ->
        Text(test.field("title"), fontWeight = FontWeight.Bold)
        Text("${test.field("date")} · ${test.field("category")}")
        Text(weeklyScore(test))
    }
    Text("Attendance and goals", style = MaterialTheme.typography.titleLarge)
    data.optJSONObject("attendance")?.let {
        Text("${it.optInt("present")} present · ${it.optInt("absent")} absent · ${it.optInt("excused")} excused")
        if (!it.isNull("percent")) Text("Attendance · ${it.metric("percent","%")}")
    }
    data.optJSONObject("targets")?.let {
        Text(if (it.optInt("measured") == 0) "No targets measured" else "${it.optInt("met")} of ${it.optInt("measured")} targets met")
    }
    data.optJSONObject("streak")?.let { Text("Current streak · ${it.optInt("current")} days · Best ${it.optInt("best")} days") }
}
