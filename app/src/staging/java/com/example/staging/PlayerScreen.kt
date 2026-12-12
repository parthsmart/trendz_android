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

internal enum class PlayerTab { Ranks, League, Badges, Profile, Store, Journey, Rewards, Weekly, Report, Notices }

internal fun rankText(rank: Int, size: Int, level: String?): String {
    if (rank <= 0) return "Unranked"
    val young = level.isNullOrBlank() || level.lowercase().replace(Regex("[^a-z0-9]"), "") in setOf("ka1", "ka2", "ka3")
    if (!young) return if (size > 0) "#$rank of $size" else "#$rank"
    return when {
        rank <= 3 -> "Top 3"
        rank * 10 <= size -> "Top 10%"
        rank * 4 <= size -> "Top 25%"
        rank * 2 <= size -> "Top half"
        else -> "Growing"
    }
}

private val boards = linkedMapOf("xp" to "XP", "points" to "Points", "practice_days" to "Practice days",
    "streak" to "Streak", "todo" to "Daily tasks")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerScreen(model: StagingModel, tab: PlayerTab) {
    if (tab == PlayerTab.Notices) {
        NoticeScreen(model)
        return
    }
    if (tab == PlayerTab.Report) {
        MonthlyScreen(model)
        return
    }
    if (tab == PlayerTab.Weekly) {
        WeeklyScreen(model)
        return
    }
    if (tab == PlayerTab.Rewards) {
        RewardsScreen(model)
        return
    }
    if (tab == PlayerTab.Journey) {
        JourneyScreen(model)
        return
    }
    if (tab == PlayerTab.Store) {
        StoreScreen(model)
        return
    }
    BackHandler { model.playerPage(null) }
    var board by rememberSaveable { mutableStateOf("xp") }
    var period by rememberSaveable { mutableStateOf("week") }
    var retry by remember { mutableIntStateOf(0) }
    var data by remember(tab, board, period, retry) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(tab, board, period, retry) { mutableStateOf(false) }
    LaunchedEffect(tab, board, period, retry) {
        try {
            data = model.playerData(tab, board, period)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ model.playerPage(null) }) { Text("← Home") }
        TextButton({ retry++ }, enabled = data != null || failed) { Text("Refresh") }
    }
    SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
        PlayerTab.entries.takeWhile { it != PlayerTab.Journey }.forEach { page ->
            Tab(tab == page, { model.playerPage(page) }, text = { Text(page.name) })
        }
    }
    if (tab == PlayerTab.Ranks) {
        Text("Level leaderboard", style = MaterialTheme.typography.headlineMedium)
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) { Text("${boards[board]}  ▼") }
            DropdownMenu(expanded, { expanded = false }) {
                boards.forEach { (key, title) ->
                    DropdownMenuItem({ Text(title) }, { board = key; period = "week"; expanded = false })
                }
            }
        }
        if (board != "streak") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(period == "week", { period = "week" }, { Text("Week") })
            FilterChip(period == "month", { period = "month" }, { Text(if (board == "xp") "Season" else "Month") })
            FilterChip(period == "all", { period = "all" }, { Text("All time") })
        }
    }
    val current = data
    when {
        failed -> Text("Couldn’t load ${tab.name.lowercase()}. Tap Refresh to try again.")
        current == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        tab == PlayerTab.Badges -> BadgeWall(current)
        tab == PlayerTab.Profile -> PersonalProfile(current)
        else -> Standings(current, tab == PlayerTab.League, model.dashboard?.level, board)
    }
}

@Composable
private fun Standings(data: JSONObject, league: Boolean, level: String?, board: String) {
    val rows = data.optJSONArray("rows")?.records().orEmpty()
    if (league) {
        val tier = data.optJSONArray("tiers")?.records()?.find { it.optInt("tier") == data.optInt("tier") }
        Text(if (tier != null) "${tier.field("icon")} ${tier.field("name")} League" else "My league",
            style = MaterialTheme.typography.headlineMedium)
        Text("Weekly XP · Top players move up on Monday.")
    } else Text("${level.orEmpty()} · Top 10", style = MaterialTheme.typography.titleMedium)
    if (rows.isEmpty()) Text("No results yet. Complete a round and check back.")
    rows.forEach { row ->
        val me = row.optBoolean("is_me")
        val rank = row.optInt("rank")
        val value = row.field(if (league) "xp" else "value")
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
            if (me) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(rankText(rank, if (league) rows.size else 0, level), fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f)) {
                    Text(if (me) "You" else row.field("display_name").ifBlank { "Student" }, fontWeight = FontWeight.Bold)
                    if (league && row.field("zone") == "up") Text("Moving up", style = MaterialTheme.typography.labelSmall)
                    if (league && me && row.field("zone") == "down") Text("Earn XP to stay", style = MaterialTheme.typography.labelSmall)
                }
                Text(if (league || board == "xp") "$value XP" else value, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun BadgeWall(data: JSONObject) {
    val badges = data.optJSONArray("badges")?.records().orEmpty().sortedBy { it.field("earned_at").isBlank() }
    val earned = badges.count { it.field("earned_at").isNotBlank() }
    Text("Achievements", style = MaterialTheme.typography.headlineMedium)
    Text("$earned of ${badges.size} badges unlocked")
    if (badges.isNotEmpty()) LinearProgressIndicator(progress = { earned.toFloat() / badges.size }, modifier = Modifier.fillMaxWidth())
    badges.forEach { badge ->
        val date = badge.field("earned_at").take(10)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${if (date.isEmpty()) "🔒" else badge.field("icon")}  ${badge.field("name")}", style = MaterialTheme.typography.titleMedium)
                Text(badge.field("description"))
                if (date.isNotEmpty()) Text("Earned $date", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun PersonalProfile(data: JSONObject) {
    val profile = data.optJSONObject("profile") ?: return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profile.field("full_name"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(listOf(profile.field("level"), profile.field("student_code")).filter(String::isNotBlank).joinToString(" · "))
            profile.field("motto").takeIf(String::isNotBlank)?.let { Text(it) }
            Text("${data.optJSONObject("tier")?.field("name").orEmpty()} · ${data.optInt("season_xp")} season XP")
        }
    }
    Text("My progress", style = MaterialTheme.typography.titleLarge)
    Text("${data.optInt("week_xp")} XP this week · ${data.optInt("lifetime_xp", data.optInt("total_xp"))} lifetime XP")
    Text("${data.optInt("rounds_total")} rounds played")
    data.optJSONObject("streak")?.let { Text("${it.optInt("current")} day streak · Best ${it.optInt("best")} days") }
    Text("Personal bests", style = MaterialTheme.typography.titleLarge)
    val bests = data.optJSONArray("bests")?.records().orEmpty()
    if (bests.isEmpty()) Text("Your first personal best will appear here.")
    bests.forEach { item ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.field("label"), style = MaterialTheme.typography.titleMedium)
                Text(item.field("day"), style = MaterialTheme.typography.bodySmall)
            }
            Text(item.field("score"), fontWeight = FontWeight.Bold)
        }
    }
}
