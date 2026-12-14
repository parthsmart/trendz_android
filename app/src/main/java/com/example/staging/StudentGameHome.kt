package com.example.staging

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

internal data class StudentHome(val xp: JSONObject?, val league: JSONObject?, val tasks: JSONArray?, val rush: JSONArray?, val level: String? = null,
    val streak: JSONObject? = null, val homework: List<Assignment>? = null, val abacus: Boolean = false,
    val challenge: JSONObject? = null, val challengeBoard: JSONArray? = null, val stars: JSONObject? = null,
    /** XP and missions arrived; the rest of the home is still on its way. */
    val partial: Boolean = false,
    val classes: List<JSONObject> = emptyList(), val tests: List<JSONObject> = emptyList(),
    /** The class feed or friends are on, and how many friend requests are waiting. */
    val myClass: Boolean = false, val friendRequests: Int = 0)

internal fun tierFraction(points: Int, floor: Int, next: Int): Float =
    if (next <= floor) 1f else ((points - floor).toFloat() / (next - floor)).coerceIn(0f, 1f)

/** What the big Play button starts: today's first open mission, then homework. Null means free play. */
internal fun StudentHome.nextUp(): Assignment? =
    (tasks?.records().orEmpty().map { Assignment(it, false) } + homework.orEmpty())
        .firstOrNull { !it.done && !it.pending && it.mode != null }

/** The next streak day that gets a celebration. */
internal fun nextMilestone(streak: Int): Int =
    listOf(3, 7, 14, 30, 50, 100, 200, 365).firstOrNull { it > streak } ?: ((streak / 100 + 1) * 100)

/** The line under the abacus. It points at today's goal and never scolds about a missed day. */
internal fun greeting(home: StudentHome?): String {
    if (home == null) return "Setting the beads…"
    val tasks = home.tasks?.records() ?: return "Pick any game you like. The XP you win moves the beads."
    val left = tasks.count { !it.optBoolean("done") }
    return when {
        tasks.isEmpty() -> "No missions today. XP from any game moves the beads."
        left == 0 -> "All missions done. Tap a rod to read your number."
        left == 1 -> "One mission left today."
        left == tasks.size -> "You have $left missions today. Tap a rod to read your number."
        else -> "$left missions left today."
    }
}

@Composable
internal fun StudentGameHome(model: StagingModel) {
    val home = model.dashboard
    val turns = model.inbox.count { it.duelSection() == DuelSection.YOUR_TURN }
    var settings by remember { mutableStateOf(false) }
    val feel = rememberGameFeel()
    model.celebration?.let { CelebrationDialog(it, model::dismissCelebration) }
    if (settings) SettingsDialog(model) { settings = false }

    val alerts = model.notices.count { it.activeNotice() } + model.inbox.count { it.duelNotice() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Your XP", style = MaterialTheme.typography.headlineSmall)
            if (Backend.label.isNotBlank()) Text(Backend.label, color = Play.Quiet, style = MaterialTheme.typography.labelMedium)
        }
        Corner(Icons.Rounded.Notifications, if (alerts == 0) "Notifications" else "Notifications, $alerts new", alerts, !model.busy, model::openNotices)
        Corner(Icons.Rounded.Group, "Friends", 0, !model.busy, model::openFriends)
        Corner(Icons.Rounded.Settings, "Settings", 0, true) { settings = true }
    }
    // The child's real XP, set on a working abacus. Tapping a rod explains how to read it.
    val xp = home?.xp?.let { it.optInt("season_xp", it.optInt("total_xp")) }
    val digits = rodDigits(xp ?: 0)
    var rod by rememberSaveable(digits.size) { mutableIntStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // On short phones the abacus shrinks so the Play button stays on the first screen.
        val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        Soroban(digits, Modifier.fillMaxWidth().height(if (tall < 640) 150.dp else if (tall < 760) 180.dp else 236.dp), if (xp == null) "Abacus, XP loading" else "Abacus showing $xp XP") { r, _ -> rod = r; feel.play(Fx.Tap) }
        if (xp != null) RodNumbers(digits)
        Text(if (rod in digits.indices && xp != null) rodLesson(digits, rod) else greeting(home), Modifier.fillMaxWidth().testTag("home_says"), minLines = if (tall < 760) 1 else 2,
            style = MaterialTheme.typography.titleMedium)
    }
    val next = home?.nextUp()
    GameButton({
        if (next != null) model.startAssignment(next) else if (home?.rush != null) model.openRush() else model.switchTab(GameTab.Arena)
    }, Modifier.fillMaxWidth().testTag("play_button"), enabled = !model.busy && home != null, big = true) {
        Column(Modifier.weight(1f)) {
            Text("Play", style = MaterialTheme.typography.headlineMedium)
            Text(when {
                home == null -> "Loading your missions…"
                next != null -> (if (next.homework) "Homework: " else "Mission: ") + next.title
                home.rush != null -> "Beat your Rush score"
                else -> "Pick a game in the Arena"
            }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(44.dp))
    }
    if (home != null && !home.partial) NextUpPanel(model, home)
    LiveLobby(model)
    if (home != null) MissionPanel(model, home)
    if (home != null && !home.partial && (home.xp == null || home.tasks == null || home.streak == null))
        GamePanel(tone = Tone.Sand) { Text("Some of your progress didn’t load. Trying again automatically.") }

    GameHeading("Games and more")
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        if (home?.rush != null) add { GameTile("Rush", "Beat the clock", Tone.Bead, !model.busy, it, art = { m -> BoltArt(m) }, open = model::openRush) }
        if (home?.myClass == true) add { GameTile("My class", when (home.friendRequests) {
            0 -> "Cheer your classmates"; 1 -> "1 friend request"; else -> "${home.friendRequests} friend requests"
        }, Tone.Leaf, !model.busy, it, home.friendRequests, { m -> ClassArt(m) }) { model.openClass() } }
        add { GameTile("Duels", if (turns == 0) "Challenge a classmate" else "$turns waiting for you", Tone.Night, !model.busy, it, turns, { m -> SwordsArt(m) }) { model.showInbox = true } }
        add { GameTile("Leaderboard", "Your level’s best", Tone.Sea, !model.busy, it, art = { m -> TrophyArt(m) }) { model.playerPage(PlayerTab.Ranks) } }
        add { GameTile("Avatar shop", "Spend your coins", Tone.Brass, !model.busy, it, art = { m -> ShirtArt(m) }) { model.playerPage(PlayerTab.Store) } }
        if (home?.abacus == true) add { GameTile("Abacus", "Set numbers, solve sums", Tone.Sand, !model.busy, it, art = { m -> BeadRod(m) }) { model.playerPage(PlayerTab.Abacus) } }
        add { GameTile("Weekly test", "Tests and results", Tone.Leaf, !model.busy, it, art = { m -> ScrollArt(m) }) { model.loadWeekly() } }
        add { GameTile("My report", "This month", Tone.Gold, !model.busy, it, art = { m -> ChartArt(m) }) { model.playerPage(PlayerTab.Report) } }
    }
    tiles.chunked(2).forEach { pair ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
        }
    }
    if (home?.challenge != null) ChallengePanel(model, home.challenge, home.challengeBoard)
    LeaguePanel(model, home)
    if (home?.stars != null) StarsPanel(home.stars)
    if (home != null && !home.partial) HomeworkPanel(model, home.homework)
}

@Composable
private fun Corner(icon: ImageVector, label: String, count: Int, enabled: Boolean, open: () -> Unit) = Box {
    GameIconButton(icon, label, open, enabled = enabled)
    if (count > 0) CountDot(count, Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp))
}

@Composable
internal fun CountDot(count: Int, modifier: Modifier = Modifier) = Box(modifier.defaultMinSize(22.dp, 22.dp).clip(CircleShape).background(Play.Bead)
    .padding(horizontal = 6.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
    Text(if (count > 99) "99+" else "$count", color = Color.White, style = MaterialTheme.typography.labelMedium)
}

/** A game on the shelf: picture first, then its name. */
@Composable
internal fun GameTile(title: String, detail: String, tone: Tone, enabled: Boolean, modifier: Modifier = Modifier, count: Int = 0,
    art: @Composable (Modifier) -> Unit, open: () -> Unit) {
    GamePanel(modifier, tone, open, enabled, PaddingValues(14.dp), 2.dp) {
        Row(Modifier.fillMaxWidth()) {
            art(Modifier.size(40.dp))
            Spacer(Modifier.weight(1f))
            if (count > 0) CountDot(count)
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MissionPanel(model: StagingModel, home: StudentHome) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val items = home.tasks?.records()?.sortedBy { it.optBoolean("done") }
    val streak = home.streak
    if (items == null && streak == null) return
    GamePanel(spacing = 12.dp) {
        if (streak != null) {
            val days = streak.optInt("current_streak")
            val goal = nextMilestone(days)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FlameArt(Modifier.size(46.dp), streak.optBoolean("active_today"))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$days day streak", style = MaterialTheme.typography.titleLarge)
                    GameBar(days.toFloat() / goal, color = Play.Flame, height = 12.dp)
                    Text(when {
                        streak.optBoolean("active_today") -> "Today counts! Next celebration at $goal days."
                        items == null -> "Today’s missions didn’t load"
                        items.isEmpty() -> "Finish a practice round to count today"
                        else -> "Finish today’s missions to count today"
                    }, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Best ${streak.optInt("best_streak")}", style = MaterialTheme.typography.labelLarge)
                    if (streak.optInt("shields") > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        ShieldArt(Modifier.size(22.dp)); Text(" ${streak.optInt("shields")}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (items != null) {
            GameHeading("Today’s missions", trailing = if (items.isEmpty()) null else "${items.count { it.optBoolean("done") }} / ${items.size}")
            if (items.isEmpty()) Text("Nothing set for today.")
            items.take(if (expanded) items.size else 3).forEach { row ->
                val mission = Assignment(row, false)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Play.Sand).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (mission.done) CheckArt(Modifier.size(28.dp)) else Icon(Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(28.dp), tint = Play.InkSoft)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(mission.title, style = MaterialTheme.typography.titleMedium)
                        if (!mission.done) {
                            GameBar(mission.count.toFloat() / mission.required, height = 10.dp)
                            Text("${mission.count} of ${mission.required}", style = MaterialTheme.typography.labelMedium, color = Play.InkSoft)
                        }
                    }
                    if (!mission.done && mission.mode != null) GameButton({ model.startAssignment(mission) }, enabled = !model.busy, tone = Tone.Leaf) { Text("Go") }
                }
            }
            if (items.size > 3) GameLink(if (expanded) "Show fewer" else "Show all ${items.size} missions", { expanded = !expanded })
        }
    }
}

@Composable
private fun LeaguePanel(model: StagingModel, home: StudentHome?) {
    val league = home?.league
    val rating = model.lobby?.optJSONObject("rating")
    if (league == null && rating == null) return
    GamePanel(tone = Tone.Night, onClick = { model.playerPage(PlayerTab.League) }, enabled = !model.busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TrophyArt(Modifier.size(54.dp))
            if (league != null) Column(Modifier.weight(1f)) {
                Text("${league.optString("name")} League", style = MaterialTheme.typography.titleLarge)
                Text(rankText(league.optInt("rank"), league.optInt("size"), home.level), color = Play.Gold, style = MaterialTheme.typography.titleMedium)
            }
            if (rating != null) Column(if (league == null) Modifier.weight(1f) else Modifier) {
                Text("${rating.optInt("rating")} rating", style = MaterialTheme.typography.titleMedium)
                Text("${rating.optInt("won")} wins in ${rating.optInt("played")} races", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun SettingsDialog(model: StagingModel, close: () -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(!GameSounds.muted(context)) }
    AlertDialog(onDismissRequest = close, title = { Text("Settings") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Game sounds", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(on, { on = it; GameSounds.setMuted(context, !it) })
            }
            GameButton({ close(); model.signOut() }, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Sand) { Text("Sign out") }
            PrivacyLink(Modifier.align(Alignment.CenterHorizontally))
        }
    }, confirmButton = { GameButton(close, tone = Tone.Leaf) { Text("Done") } })
}
