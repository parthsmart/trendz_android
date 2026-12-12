package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

internal data class StudentHome(val xp: JSONObject?, val league: JSONObject?, val tasks: JSONArray?, val rush: JSONArray?, val level: String? = null,
    val streak: JSONObject? = null, val homework: List<Assignment>? = null)

internal fun tierFraction(points: Int, floor: Int, next: Int): Float =
    if (next <= floor) 1f else ((points - floor).toFloat() / (next - floor)).coerceIn(0f, 1f)

@Composable
private fun ModeTile(modifier: Modifier, label: String, title: String, detail: String,
    background: Color, ink: Color, enabled: Boolean, open: () -> Unit) {
    Card(onClick = open, modifier = modifier.fillMaxHeight(), enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = background, contentColor = ink)) {
        Column(Modifier.padding(14.dp)) {
            Row {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("↗", fontWeight = FontWeight.Bold)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun StudentGameHome(model: StagingModel) {
    val home = model.dashboard
    val rating = model.lobby?.optJSONObject("rating")
    val turns = model.inbox.count { it.duelSection() == DuelSection.YOUR_TURN }
    var expanded by rememberSaveable { mutableStateOf(false) }
    model.celebration?.let { CelebrationDialog(it, model::dismissCelebration) }
    HeroBanner(home, model.coins)
    if (home == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    val count = model.notices.count { it.activeNotice() } + model.inbox.count { it.duelNotice() }
    OutlinedButton(model::openNotices, Modifier.fillMaxWidth(), enabled = !model.busy) {
        Text("🔔   Notifications", Modifier.weight(1f))
        if (count > 0) Badge { Text(if (count > 99) "99+" else count.toString()) }
        else Text("Open →")
    }
    LiveLobby(model)
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ModeTile(Modifier.weight(1f), "DUELS", "Play later",
            if (turns == 0) "Your inbox" else "$turns to play", Color(0xFFDFE6FF), Color(0xFF182E78),
            !model.busy) { model.showInbox = true }
        if (home?.rush != null) {
            ModeTile(Modifier.weight(1f), "SOLO", "Rush", "Classic & Survival",
                Color(0xFFFFE5B0), Color(0xFF663400), !model.busy, model::openRush)
        }
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ModeTile(Modifier.weight(1f), "TESTS", "Weekly test", "Tests & results",
            Color(0xFFDDF5E6), Color(0xFF0F5132), !model.busy) { model.loadWeekly() }
        ModeTile(Modifier.weight(1f), "REPORT", "This month", "My progress",
            Color(0xFFF3E1FF), Color(0xFF4B1F70), !model.busy) { model.playerPage(PlayerTab.Report) }
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ModeTile(Modifier.weight(1f), "RANKS", "Leaderboard", "Beat your class",
            Color(0xFFFFE0D6), Color(0xFF7A2610), !model.busy) { model.playerPage(PlayerTab.Ranks) }
        ModeTile(Modifier.weight(1f), "STORE", "Avatar store", model.coins?.let { "🪙 $it to spend" } ?: "Looks & pets",
            Color(0xFFFFF4C2), Color(0xFF5C4600), !model.busy) { model.playerPage(PlayerTab.Store) }
    }
    val league = home?.league
    if (league != null || rating != null) {
        OutlinedCard(onClick = { model.playerPage(PlayerTab.League) }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (league != null) Column(Modifier.weight(1f)) {
                    Text("${league.optString("name")} League", style = MaterialTheme.typography.titleMedium)
                    Text(rankText(league.optInt("rank"), league.optInt("size"), home?.level))
                }
                if (rating != null) Column(Modifier.weight(1f)) {
                    Text("${rating.optInt("rating")} rating", style = MaterialTheme.typography.titleMedium)
                    Text("${rating.optInt("won")} wins · ${rating.optInt("played")} races")
                }
            }
        }
    }
    if (home != null) {
        val streak = home.streak
        if (streak == null) Text("Streak unavailable. Retrying automatically.")
        else Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("🔥 ${streak.optInt("current_streak")} day streak", style = MaterialTheme.typography.titleLarge)
                Text("Best ${streak.optInt("best_streak")} days")
                Text(when {
                    streak.optBoolean("active_today") -> "Today counts toward your streak"
                    home.tasks == null -> "Today’s progress is unavailable"
                    home.tasks.length() == 0 -> "Complete a practice round to count today"
                    else -> "Complete all daily missions to count today"
                })
            }
        }
    }
    home?.tasks?.let { tasks ->
        val items = List(tasks.length()) { tasks.getJSONObject(it) }.sortedBy { it.optBoolean("done") }
        val done = items.count { it.optBoolean("done") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Daily missions", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (items.isNotEmpty()) Text("$done / ${items.size}")
        }
        if (items.isEmpty()) Text("No tasks assigned today.")
        else LinearProgressIndicator(progress = { done.toFloat() / items.size }, modifier = Modifier.fillMaxWidth())
        for (item in items.take(if (expanded) items.size else 3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.getString("task_title"), Modifier.weight(1f))
                val mission = Assignment(item, false)
                if (mission.done) Text("Done")
                else {
                    Text("${mission.count} / ${mission.required}")
                    if (mission.mode != null) TextButton({ model.startAssignment(mission) }, enabled = !model.busy) { Text("Start") }
                }
            }
        }
        if (items.size > 3) TextButton({ expanded = !expanded }) {
            Text(if (expanded) "Show less" else "All ${items.size} missions")
        }
    }
    if (home != null && (home.xp == null || home.tasks == null)) Text("Some progress is unavailable. Retrying automatically.")
    if (home != null) HomeworkPanel(model, home.homework)
    SoundToggle()
    TextButton(model::signOut, enabled = !model.busy) { Text("Sign out") }
}

@Composable
private fun SoundToggle() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var on by remember { mutableStateOf(!GameSounds.muted(context)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (on) "🔊  Game sounds" else "🔇  Game sounds", Modifier.weight(1f))
        Switch(on, { on = it; GameSounds.setMuted(context, !it) })
    }
}
