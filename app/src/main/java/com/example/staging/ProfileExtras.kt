package com.example.staging

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private val FAVOURITES = listOf("basics" to "Basics", "flash" to "Flash Anzan", "elements" to "Elements",
    "memoriad" to "Memoriad", "main_round" to "Jr.MCWC", "oral" to "Calling rounds")
private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August",
    "September", "October", "November", "December")

/** "2026-11" or "2026-11-01" as "November 2026". */
internal fun seasonName(season: String): String {
    val (year, month) = Regex("""^(\d{4})-(\d{2})""").find(season)?.destructured ?: return season
    return MONTHS.getOrNull(month.toInt() - 1)?.let { "$it $year" } ?: season
}

/** The same short weekly note the website builds for parents. */
internal fun parentSummary(data: JSONObject): String {
    val profile = data.optJSONObject("profile") ?: JSONObject()
    val week = data.optJSONObject("week") ?: JSONObject()
    val name = profile.field("full_name").trim().split(Regex("\\s+")).first().ifBlank { "Your child" }
    val lines = mutableListOf("Trendz Tracker weekly summary for $name",
        "Week: ${shortDay(week.field("from"))} to ${shortDay(week.field("to"))}", "")
    val rounds = week.optInt("rounds")
    if (rounds == 0) lines += "$name has not practised online yet this week."
    else {
        val days = week.optInt("practice_days")
        lines += "• Practised on $days day${if (days == 1) "" else "s"} ($rounds round${if (rounds == 1) "" else "s"})"
        val total = week.optInt("total")
        if (total > 0) lines += "• Answered ${week.optInt("correct")} of $total correctly (${Math.round(100.0 * week.optInt("correct") / total)}%)"
        lines += "• Earned ${data.optInt("week_xp")} XP this week"
    }
    val streak = data.optJSONObject("streak")?.optInt("current") ?: 0
    if (streak > 0) lines += "• Practice streak: $streak day${if (streak == 1) "" else "s"}"
    week.optJSONArray("new_bests")?.records().orEmpty().takeIf { it.isNotEmpty() }?.let { bests ->
        lines += "• New personal best: " + bests.joinToString { "${it.field("label")} (${it.field("score")})" }
    }
    week.optJSONArray("new_badges")?.records().orEmpty().takeIf { it.isNotEmpty() }?.let { badges ->
        lines += "• New badge: " + badges.joinToString { it.field("name") }
    }
    val tier = data.optJSONObject("tier")?.field("name").orEmpty().ifBlank { "Bronze" }
    lines += "• Level: ${profile.field("level").ifBlank { "—" }} · Season tier: $tier (${data.optInt("season_xp")} XP this month)"
    lines += ""
    lines += if (rounds >= 5) "Great effort this week, keep it up!" else "A little practice every day makes a big difference."
    return lines.joinToString("\n")
}

/** The website's short Hindi version of the same weekly numbers. */
internal fun parentSummaryHindi(data: JSONObject): String {
    val profile = data.optJSONObject("profile") ?: JSONObject()
    val week = data.optJSONObject("week") ?: JSONObject()
    val name = profile.field("full_name").trim().split(Regex("\\s+")).first().ifBlank { "आपका बच्चा" }
    val lines = mutableListOf("$name का इस हफ्ते का Trendz अबेकस सारांश")
    val rounds = week.optInt("rounds")
    if (rounds == 0) lines += "$name ने इस हफ्ते अभी तक ऑनलाइन अभ्यास नहीं किया है।"
    else {
        lines += "• ${week.optInt("practice_days")} दिन अभ्यास किया ($rounds राउंड)"
        val total = week.optInt("total")
        if (total > 0) lines += "• $total में से ${week.optInt("correct")} सही (${Math.round(100.0 * week.optInt("correct") / total)}%)"
    }
    val streak = data.optJSONObject("streak")?.optInt("current") ?: 0
    if (streak > 0) lines += "• लगातार $streak दिन से अभ्यास"
    lines += if (rounds >= 5) "बहुत बढ़िया मेहनत, ऐसे ही जारी रखें!" else "रोज़ थोड़ा अभ्यास बड़ा फर्क लाता है।"
    return lines.joinToString("\n")
}

@Composable
internal fun ProfileExtras(model: StagingModel, data: JSONObject, saved: () -> Unit) {
    val profile = data.optJSONObject("profile") ?: return
    var editing by remember { mutableStateOf(false) }
    PhotoControls(model, data, saved)
    GameButton({ editing = true }, Modifier.fillMaxWidth(), !model.busy, Tone.Paper) { Text("Edit my motto and favourite") }
    if (editing) AboutMe(model, profile, { editing = false }) { editing = false; saved() }

    GameHeading("Seasons")
    val seasons = data.optJSONArray("seasons")?.records().orEmpty().take(24)
    if (seasons.isEmpty()) Text("Each month is a new season. Finished seasons show here with the tier you reached.")
    else GamePanel(spacing = 10.dp) {
        seasons.forEach { season ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(seasonName(season.field("season")), style = MaterialTheme.typography.titleMedium)
                    val rank = season.optInt("level_rank")
                    if (rank > 0) Text(rankText(rank, season.optInt("level_size"), season.field("level")), color = Play.InkSoft)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(season.field("tier"), style = MaterialTheme.typography.titleMedium)
                    Text("${season.optInt("xp")} XP", color = Play.InkSoft)
                }
            }
        }
    }

    GameHeading("This week, for parents")
    val context = LocalContext.current
    val summary = parentSummary(data)
    // With the centre's Sunday parents switch on, the shared message also carries a Hindi version.
    val message = if (data.optBoolean("parents_hindi")) "$summary\n\n${parentSummaryHindi(data)}" else summary
    GamePanel {
        Text(summary)
        if (message != summary) Text("Sharing also adds the same note in Hindi.", style = MaterialTheme.typography.bodySmall)
        GameButton({
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
            context.startActivity(Intent.createChooser(send, "Share with a parent"))
        }, Modifier.fillMaxWidth(), tone = Tone.Leaf) { Text("Share with a parent") }
    }
}

@Composable
private fun AboutMe(model: StagingModel, profile: JSONObject, close: () -> Unit, saved: () -> Unit) {
    var motto by remember { mutableStateOf(profile.field("motto")) }
    var favourite by remember { mutableStateOf(profile.field("favourite_practice")) }
    var problem by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = close,
        title = { Text("About me") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Everyone in your class can see these.")
                OutlinedTextField(motto, { motto = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("My motto") },
                    supportingText = { Text("${motto.length}/60") })
                Text("Favourite practice", style = MaterialTheme.typography.titleSmall)
                GameChoices(FAVOURITES, favourite) { favourite = if (favourite == it) "" else it }
                if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                saving = true
                scope.launch {
                    try { model.saveAboutMe(motto.trim(), favourite); saved() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { problem = friendlyError(e); saving = false }
                }
            }, enabled = !saving) { Text("Save") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
