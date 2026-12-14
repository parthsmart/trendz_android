package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

/** The fixed reactions the database accepts. There is no free text anywhere. */
internal val REACTIONS = listOf("clap" to "Clap", "fire" to "Fire", "gg" to "GG", "star" to "Star", "muscle" to "Strong", "party" to "Party")
internal val REPORT_REASONS = listOf("unkind" to "Unkind", "uncomfortable" to "Made me uncomfortable",
    "spam" to "Too many / spam", "other" to "Something else")

/** One positive line for a classmate's moment, worded like the website's. */
internal fun feedLine(item: JSONObject): String {
    val name = item.field("name").ifBlank { "A classmate" }
    val payload = item.optJSONObject("payload") ?: JSONObject()
    return when (item.field("kind")) {
        "level_up" -> "$name reached ${payload.field("level").ifBlank { "a new level" }}!"
        "badge" -> "$name earned the “${payload.field("name").ifBlank { "new" }}” badge!"
        "personal_best" -> "$name set a new personal best" +
            (payload.field("label").takeIf { it.isNotBlank() }?.let { " in $it" } ?: "") + "!"
        "batch_goal" -> payload.field("title").ifBlank { "Your batch reached a goal!" }
        else -> "$name did something great!"
    }
}

internal fun timeAgo(iso: String, now: Long): String {
    val then = parseMoment(iso) ?: return ""
    val minutes = maxOf(0L, (now - then + 30_000) / 60_000)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${(minutes + 30) / 60} h ago"
        else -> ((minutes + 12 * 60) / (24 * 60)).let { if (it <= 1) "yesterday" else "$it days ago" }
    }
}

/** The class's latest moments, with reactions, report and block. */
@Composable
internal fun ClassFeed(model: StagingModel) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var failed by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf<JSONObject?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(round) {
        try { data = model.classFeed(); failed = false }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    fun send(done: String, block: suspend () -> Unit) {
        if (sending) return
        sending = true
        scope.launch {
            try { block(); notice = done }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = e.message?.takeIf { it.length < 90 } ?: "That didn’t go through. Try again." }
            sending = false
            round++
        }
    }

    val feed = data
    if (notice.isNotBlank()) GamePanel(tone = Tone.Sand) { Text(notice) }
    when {
        failed && feed == null -> GameEmpty("Your class news didn’t load", "Check your internet, then try again.") {
            GameButton({ round++ }, tone = Tone.Sea) { Text("Try again") }
        }
        feed == null -> GameLoading("Loading your class…")
        !feed.optBoolean("enabled") -> GameEmpty("Class news is off", "Your centre has turned off the class feed.")
        else -> {
            val items = feed.optJSONArray("items")?.records().orEmpty()
            if (items.isEmpty()) GameEmpty("Nothing new yet", "When someone at your level levels up or earns a badge, it shows here.")
            val canReact = feed.optBoolean("reactions_enabled")
            items.forEach { item ->
                FeedCard(item, canReact && !item.optBoolean("mine") && !sending, System.currentTimeMillis(),
                    react = { key -> send("") { model.react(item.getString("id"), key) } },
                    report = if (!item.optBoolean("mine") && item.field("student_id").isNotBlank()) ({ reporting = item }) else null)
            }
        }
    }

    reporting?.let { item ->
        val student = item.field("student_id")
        AlertDialog(
            onDismissRequest = { reporting = null },
            title = { Text("Tell your teacher") },
            text = {
                Column {
                    REPORT_REASONS.forEach { (key, label) ->
                        GameLink(label, {
                            reporting = null
                            send("Thank you. Your teacher will look at it.") { model.reportClassmate(student, item.getString("id"), key) }
                        })
                    }
                }
            },
            confirmButton = {
                GameLink("Block this classmate", {
                    reporting = null
                    send("Blocked. They are not told.") { model.blockClassmate(student) }
                })
            },
            dismissButton = { GameLink("Cancel", { reporting = null }) },
        )
    }
}

@Composable
internal fun FeedCard(item: JSONObject, canReact: Boolean, now: Long, react: (String) -> Unit, report: (() -> Unit)?) {
    val reactions = item.optJSONObject("reactions")
    val counts = reactions?.optJSONObject("counts")
    val mine = reactions?.optJSONArray("mine")?.let { list -> (0 until list.length()).map(list::getString).toSet() }.orEmpty()
    GamePanel(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlayerFace(item.field("name"), 40.dp, avatar = item.field("avatar_path").takeIf(::isLookToken))
            Column(Modifier.weight(1f)) {
                Text(feedLine(item), style = MaterialTheme.typography.titleMedium)
                Text(listOf(timeAgo(item.field("created_at"), now), item.field("level")).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            }
        }
        // Every reaction is a toggle, so several can be on at once.
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            REACTIONS.forEach { (key, label) ->
                val count = counts?.optInt(key) ?: 0
                FilterChip(key in mine, { react(key) }, { Text(if (count > 0) "$label $count" else label) },
                    Modifier.heightIn(min = 48.dp), enabled = canReact)
            }
        }
        if (report != null) GameLink("Report or block", report)
    }
}
