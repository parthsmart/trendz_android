package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

// The website's home cards (js/homeGamify.js): Daily challenge and Stars of the level.

/** "42s" or "1m 05s". */
internal fun secondsText(value: Double): String {
    if (!value.isFinite() || value < 0) return ""
    val s = Math.round(value).toInt()
    return if (s < 60) "${s}s" else "${s / 60}m ${(s % 60).toString().padStart(2, '0')}s"
}

/** "17–23 Nov" or "28 Oct – 3 Nov". */
internal fun dayRange(from: String, to: String): String {
    val a = Regex("""^\d{4}-(\d{2})-(\d{2})""").find(from)?.destructured ?: return ""
    val b = Regex("""^\d{4}-(\d{2})-(\d{2})""").find(to)?.destructured ?: return ""
    val months = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ")
    val am = months.getOrNull(a.component1().toInt() - 1) ?: return ""
    val bm = months.getOrNull(b.component1().toInt() - 1) ?: return ""
    val ad = a.component2().toInt(); val bd = b.component2().toInt()
    return if (am == bm) "$ad–$bd $bm" else "$ad $am – $bd $bm"
}

@Composable
internal fun ChallengePanel(model: StagingModel, info: JSONObject, board: JSONArray?) {
    var open by rememberSaveable { mutableStateOf(false) }
    val rows = board?.records().orEmpty()
    GamePanel(tone = Tone.Sea, spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Casino, null, Modifier.size(40.dp))
            Column(Modifier.weight(1f)) {
                Text("Daily challenge", style = MaterialTheme.typography.titleLarge)
                val category = info.optJSONObject("category")?.field("name").orEmpty().ifBlank { "Basics" }
                val attempt = info.optJSONObject("attempt")
                Text(when {
                    info.opt("available") != true -> "No challenge for your level today. Check back tomorrow!"
                    attempt?.field("submitted_at")?.isNotBlank() == true ->
                        "$category · you scored ${attempt.optInt("correct")}/${attempt.optInt("total")}. New one tomorrow."
                    attempt?.field("started_at")?.isNotBlank() == true -> "$category · started but not finished. One try a day, so it counts."
                    else -> "$category · 1 minute · one try · same questions for your whole level"
                }, style = MaterialTheme.typography.bodySmall)
            }
        }
        val playable = info.opt("available") == true && info.optJSONObject("attempt")?.let {
            it.field("submitted_at").isBlank() && it.field("started_at").isBlank()
        } != false
        val categoryId = info.optJSONObject("category")?.field("id").orEmpty()
        if (playable && categoryId.isNotEmpty()) GameButton({ model.startChallenge(categoryId) }, Modifier.fillMaxWidth(),
            enabled = !model.busy, tone = Tone.Gold) { Text("Play today’s challenge") }
        if (info.opt("available") == true) {
            GameLink(if (open) "Hide today’s board" else if (rows.isEmpty()) "Today’s board" else "Today’s board · ${maxOf(rows.size, rows.maxOf { it.optInt("players") })} played",
                { open = !open })
            if (open) {
                if (rows.isEmpty()) Text("Nobody has played yet. Be the first!", style = MaterialTheme.typography.bodySmall)
                rows.take(10).forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(rankText(r.optInt("rank"), maxOf(rows.size, r.optInt("players")), r.field("level")), Modifier.widthIn(min = 56.dp),
                            style = MaterialTheme.typography.labelLarge)
                        PlayerFace(r.field("display_name"), 30.dp, avatar = r.field("avatar_path").ifBlank { null })
                        Text(r.field("display_name") + if (r.optBoolean("is_me")) " (you)" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${r.optInt("correct")}/${r.optInt("total")}" + secondsText(r.optDouble("time_seconds")).let { if (it.isBlank()) "" else " · $it" },
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
internal fun StarsPanel(data: JSONObject) {
    val month = data.optJSONObject("month") ?: JSONObject()
    val week = data.optJSONObject("week") ?: JSONObject()
    val youWon = (month.optJSONArray("winners")?.records().orEmpty() + week.optJSONArray("winners")?.records().orEmpty()).any { it.optBoolean("is_me") }
    GamePanel(tone = Tone.Brass, spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StarArt(Modifier.size(40.dp))
            Column(Modifier.weight(1f)) {
                Text("Stars of ${data.field("level").ifBlank { "your level" }}", style = MaterialTheme.typography.titleLarge)
                Text(if (youWon) "Congratulations, that’s you!" else "Earn the most XP to be next.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Winners("Star of last month" + month.field("label").let { if (it.isBlank()) "" else " · $it" }, month)
        Winners("Champion of last week" + dayRange(week.field("from"), week.field("to")).let { if (it.isBlank()) "" else " · $it" }, week)
    }
}

@Composable
private fun Winners(title: String, part: JSONObject) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    val list = part.optJSONArray("winners")?.records().orEmpty()
    if (list.isEmpty()) Text("Not decided yet.", style = MaterialTheme.typography.bodySmall)
    list.forEach { w ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayerFace(w.field("display_name"), 38.dp, avatar = w.field("avatar_path").ifBlank { null })
            Column(Modifier.weight(1f)) {
                Text(w.field("display_name") + if (w.optBoolean("is_me")) " (you!)" else "", style = MaterialTheme.typography.titleMedium)
                Text("${w.optInt("xp")} XP", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
