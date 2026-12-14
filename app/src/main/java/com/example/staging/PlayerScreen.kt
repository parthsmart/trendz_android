package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal enum class PlayerTab { Ranks, League, Badges, Profile, Store, Journey, Rewards, Weekly, Report, Notices, Account, Fees, Classes, Abacus, Progress, ClassRace, Prizes, Calling, Simple, WeakSpots, Events }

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
    "streak" to "Streak", "todo" to "Daily tasks", "weekly_test" to "Weekly tests")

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
    if (tab == PlayerTab.Account) {
        AccountScreen(model)
        return
    }
    if (tab == PlayerTab.Events) {
        EventsScreen(model)
        return
    }
    if (tab == PlayerTab.Calling) {
        CallingScreen(model)
        return
    }
    if (tab == PlayerTab.Simple) {
        SimpleScreen(model)
        return
    }
    if (tab == PlayerTab.WeakSpots) {
        WeakSpotsScreen(model)
        return
    }
    if (tab == PlayerTab.Prizes) {
        PrizeShopScreen(model)
        return
    }
    if (tab == PlayerTab.Progress) {
        ProgressScreen(model)
        return
    }
    if (tab == PlayerTab.Fees) {
        FeesScreen(model)
        return
    }
    if (tab == PlayerTab.Abacus) {
        AbacusScreen(model)
        return
    }
    if (tab == PlayerTab.Classes) {
        ClassesScreen(model)
        return
    }
    BackHandler { model.playerPage(null) }
    var board by rememberSaveable { mutableStateOf("xp") }
    var period by rememberSaveable { mutableStateOf("week") }
    var retry by remember { mutableIntStateOf(0) }
    var data by remember(tab, board, period, retry) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(tab, board, period, retry) { mutableStateOf(false) }
    var why by remember(tab, board, period, retry) { mutableStateOf("") }
    LaunchedEffect(tab, board, period, retry) {
        try {
            data = model.playerData(tab, board, period)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { why = friendlyError(e); failed = true }
    }
    GameTitleBar(when (tab) { PlayerTab.Ranks -> "Leaderboard"; PlayerTab.League -> "My league"; PlayerTab.Badges -> "Badges"; PlayerTab.ClassRace -> "Class vs class"; else -> "Me" },
        refresh = { retry++ }, refreshEnabled = data != null || failed)
    GameChoices(listOf(PlayerTab.Profile to "Me", PlayerTab.Badges to "Badges", PlayerTab.League to "League", PlayerTab.Ranks to "Ranks"),
        if (tab == PlayerTab.ClassRace) PlayerTab.League else tab,
        tone = Tone.Brass) { model.playerPage(it) }
    if (tab == PlayerTab.Ranks) {
        GamePicker(boards.toList(), board, "Leaderboard") { board = it; period = "week" }
        if (board != "streak") GameChoices(listOf("week" to "Week", "month" to if (board == "xp") "Season" else "Month", "all" to "All time"), period) { period = it }
    }
    if (tab == PlayerTab.League || tab == PlayerTab.ClassRace)
        GameChoices(listOf(PlayerTab.League to "My league", PlayerTab.ClassRace to "Class vs class"), tab) { model.playerPage(it) }
    if (tab == PlayerTab.ClassRace) GameChoices(listOf("week" to "This week", "month" to "This month"), period) { period = it }
    val current = data
    when {
        failed -> GameEmpty("This page didn’t load", if (why == OFFLINE_MESSAGE || why.isBlank()) "Tap refresh to try again." else why)
        current == null -> GameLoading()
        tab == PlayerTab.Badges -> BadgeWall(current)
        tab == PlayerTab.Profile -> {
            PersonalProfile(current) { PhotoControls(model, current) { retry++ } }
            ProfileExtras(model, current) { retry++ }
            MoreForMe(model, current)
        }
        tab == PlayerTab.ClassRace -> ClassRace(current)
        else -> Standings(current, tab == PlayerTab.League, model.dashboard?.level, board)
    }
}

@Composable
private fun Standings(data: JSONObject, league: Boolean, level: String?, board: String) {
    val rows = data.optJSONArray("rows")?.records().orEmpty()
    if (league) {
        val tiers = data.optJSONArray("tiers")?.records().orEmpty().sortedBy { it.optInt("tier") }
        val tier = tiers.find { it.optInt("tier") == data.optInt("tier") }
        GamePanel(tone = Tone.Night) {
            Text(if (tier != null) "${tier.field("name")} League" else "My league", style = MaterialTheme.typography.headlineMedium)
            Text("Weekly XP. Top players move up on Monday.")
            if (tiers.size > 1 && tier != null) TierRod(tiers.size, tiers.indexOf(tier))
        }
    } else Text(listOf(level.orEmpty(), "Top 10").filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
    if (rows.isEmpty()) GameEmpty("No results yet", "Complete a round and check back.")
    rows.forEach { row ->
        val me = row.optBoolean("is_me")
        val rank = row.optInt("rank")
        val value = row.field(if (league) "xp" else "value")
        val zone = if (league) row.field("zone") else ""
        BoardRow(rankText(rank, if (league && row.optBoolean("is_me")) rows.size else 0, level), rank, row.field("display_name").ifBlank { "Student" },
            if (league || board == "xp") "$value XP" else if (board == "weekly_test") "$value pts" else value, me,
            if (zone == "up") "Moving up" else if (me && zone == "down") "Earn XP to stay" else "", row.field("avatar_path").ifBlank { null })
    }
}

@Composable
private fun BadgeWall(data: JSONObject) {
    val badges = data.optJSONArray("badges")?.records().orEmpty().sortedBy { it.field("earned_at").isBlank() }
    val earned = badges.count { it.field("earned_at").isNotBlank() }
    GamePanel(tone = Tone.Brass) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TrophyArt(Modifier.size(64.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("$earned of ${badges.size} unlocked", style = MaterialTheme.typography.headlineSmall)
                GameBar(earned.toFloat() / badges.size.coerceAtLeast(1), color = Play.Ink, track = Color(0x4017202C))
            }
        }
    }
    var shown by remember { androidx.compose.runtime.mutableStateOf<Certificate?>(null) }
    shown?.let { CertificateDialog(it) { shown = null } }
    badges.chunked(2).forEach { pair ->
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { badge ->
                val date = badge.field("earned_at").take(10)
                val won = date.isNotEmpty()
                GamePanel(Modifier.weight(1f).fillMaxHeight(), if (won) Tone.Paper else Tone.Off, padding = PaddingValues(13.dp), spacing = 4.dp) {
                    if (won) BadgeBead(badge.field("name"), Modifier.size(68.dp, 46.dp)) else LockArt(Modifier.size(46.dp))
                    Text(badge.field("name"), style = MaterialTheme.typography.titleMedium)
                    Text(badge.field("description"), style = MaterialTheme.typography.bodySmall)
                    if (won) Text("Earned ${shortDay(date)}", color = Play.Leaf, style = MaterialTheme.typography.labelMedium)
                    if (won && badge.field("category") in setOf("rank", "award", "league")) GameLink("Certificate", { shown = certificate(data, badge) }, color = Play.Sea)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, art: @Composable (Modifier) -> Unit) {
    GamePanel(modifier, padding = PaddingValues(12.dp), spacing = 2.dp) {
        art(Modifier.size(34.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Play.InkSoft)
    }
}

@Composable
private fun PersonalProfile(data: JSONObject, photo: @Composable () -> Unit) {
    val profile = data.optJSONObject("profile")
    if (profile == null) {
        GameEmpty("Your profile isn’t ready yet", "Tap refresh to try again.")
        return
    }
    GamePanel(tone = Tone.Night, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PlayerFace(profile.field("full_name"), 68.dp, avatar = data.field("my_avatar").ifBlank { profile.field("avatar_path") }.ifBlank { null })
            Column(Modifier.weight(1f)) {
                Text(profile.field("full_name"), style = MaterialTheme.typography.headlineMedium)
                Text(listOf(profile.field("level"), profile.field("student_code")).filter(String::isNotBlank).joinToString(" · "))
            }
        }
        profile.field("motto").takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text(listOf(data.optJSONObject("tier")?.field("name").orEmpty(), "${data.optInt("season_xp")} season XP").filter(String::isNotBlank).joinToString(" · "))
    }
    photo()
    val streak = data.optJSONObject("streak")
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("${data.optInt("week_xp")}", "XP this week", Modifier.weight(1f).fillMaxHeight()) { BoltArt(it) }
        Stat("${data.optInt("lifetime_xp", data.optInt("total_xp"))}", "Lifetime XP", Modifier.weight(1f).fillMaxHeight()) { StarArt(it) }
    }
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("${data.optInt("rounds_total")}", "Rounds played", Modifier.weight(1f).fillMaxHeight()) { TabArt(GameTab.Arena, it) }
        if (streak != null) Stat("${streak.optInt("current")} days", "Streak, best ${streak.optInt("best")}", Modifier.weight(1f).fillMaxHeight()) {
            FlameArt(it, streak.optInt("current") > 0)
        } else Spacer(Modifier.weight(1f))
    }
    GameHeading("Personal bests")
    val bests = data.optJSONArray("bests")?.records().orEmpty()
    if (bests.isEmpty()) GameEmpty("No personal best yet", "Play a round and your first one will appear here.")
    bests.forEach { item ->
        GamePanel(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TrophyArt(Modifier.size(34.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.field("label"), style = MaterialTheme.typography.titleMedium)
                    Text(shortDay(item.field("day")), style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                Text(item.field("score"), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
