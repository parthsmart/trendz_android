package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

internal data class StudentHome(val xp: JSONObject?, val league: JSONObject?, val tasks: JSONArray?, val rush: JSONArray?, val level: String? = null)

internal fun tierFraction(points: Int, floor: Int, next: Int): Float =
    if (next <= floor) 1f else ((points - floor).toFloat() / (next - floor)).coerceIn(0f, 1f)

@Composable
internal fun StudentGameHome(model: StagingModel) {
    val home = model.dashboard
    val rating = model.lobby?.optJSONObject("rating")
    val turns = model.inbox.count { it.duelSection() == DuelSection.YOUR_TURN }
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (home == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    home?.xp?.let { xp ->
        val tier = xp.optJSONObject("tier")
        val points = xp.optInt("season_xp", xp.optInt("total_xp"))
        val next = tier?.optInt("next_floor") ?: 0
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tier?.optString("name") ?: "Season", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            Text("$points XP", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        }
        LinearProgressIndicator(progress = { tierFraction(points, tier?.optInt("floor") ?: 0, next) },
            modifier = Modifier.fillMaxWidth().height(8.dp))
        Row {
            Text("+${xp.optInt("today_xp")} XP today", Modifier.weight(1f))
            if (next > points) Text("${next - points} XP to ${tier?.optString("next_name")}")
        }
    }
    } }
    LiveLobby(model)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ElevatedCard(onClick = { model.showInbox = true }, modifier = Modifier.weight(1f)) {
            Column(Modifier.padding(14.dp)) {
                Text("Play later", style = MaterialTheme.typography.titleMedium)
                Text(if (turns == 0) "Your duels →" else "$turns to play →")
            }
        }
        if (home?.rush != null) {
            ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = androidx.compose.ui.graphics.Color(0xFFFFDB98), contentColor = androidx.compose.ui.graphics.Color(0xFF382400)), onClick = model::openRush, modifier = Modifier.weight(1f), enabled = !model.busy) {
                Column(Modifier.padding(14.dp)) {
                    Text("Rush", style = MaterialTheme.typography.titleMedium)
                    Text("Classic & Survival →")
                }
            }
        }
    }
    val league = home?.league
    if (league != null || rating != null) {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (league != null) Column(Modifier.weight(1f)) {
                    Text("${league.optString("name")} League", style = MaterialTheme.typography.titleMedium)
                    Text(if (league.isNull("rank")) "Unranked" else "#${league.optInt("rank")} of ${league.optInt("size")}")
                }
                if (rating != null) Column(Modifier.weight(1f)) {
                    Text("${rating.optInt("rating")} rating", style = MaterialTheme.typography.titleMedium)
                    Text("${rating.optInt("won")} wins · ${rating.optInt("played")} races")
                }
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
        for (item in items.take(if (expanded) items.size else 3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.getString("task_title"), Modifier.weight(1f))
                Text(if (item.optBoolean("done")) "Done" else "${item.optInt("done_count")} / ${item.optInt("required_count")}")
            }
        }
        if (items.size > 3) TextButton({ expanded = !expanded }) {
            Text(if (expanded) "Show less" else "All ${items.size} missions")
        }
    }
    if (home != null && (home.xp == null || home.tasks == null)) Text("Some progress is unavailable. Retrying automatically.")
    TextButton(model::signOut, enabled = !model.busy) { Text("Sign out") }
}
