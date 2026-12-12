package com.example.staging

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The five places a student can jump between from the bottom bar. */
internal enum class GameTab(val icon: String, val label: String) {
    Play("🎮", "Play"), Arena("🎯", "Arena"), Journey("🏝️", "Journey"), Rewards("🎁", "Rewards"), Me("🙂", "Me")
}

/** Which bottom tab is showing, or null when a game, test or detail screen has the whole screen. */
internal fun currentGameTab(s: HubState): GameTab? {
    if (!s.signedIn || s.inGame) return null
    return when {
        s.arenaOpen -> if (s.arenaDetail) null else GameTab.Arena
        s.playerTab == null -> if (s.otherScreen) null else GameTab.Play
        s.playerTab == PlayerTab.Journey -> if (s.journeyBusy) null else GameTab.Journey
        s.playerTab == PlayerTab.Rewards -> if (s.revealing) null else GameTab.Rewards
        s.playerTab in meTabs -> GameTab.Me
        else -> null
    }
}

private val meTabs = setOf(PlayerTab.Ranks, PlayerTab.League, PlayerTab.Badges, PlayerTab.Profile)

/** A plain snapshot of the model, so the tab rules can be unit tested. */
internal data class HubState(
    val signedIn: Boolean,
    val inGame: Boolean = false,
    val arenaOpen: Boolean = false,
    val arenaDetail: Boolean = false,
    val playerTab: PlayerTab? = null,
    val otherScreen: Boolean = false,
    val journeyBusy: Boolean = false,
    val revealing: Boolean = false,
)

internal fun StagingModel.hubState() = HubState(
    signedIn = signedIn,
    inGame = practice != null || round != null || live != null || rush != null || showRushSetup ||
        trainingRun != null || mainRun != null || expedition != null,
    arenaOpen = arena != null,
    arenaDetail = training != null || mainMenu != null,
    playerTab = playerTab,
    otherScreen = selected != null || result.isNotBlank() || challengeOptions != null || social != null || showInbox,
    journeyBusy = journeyResult != null,
    revealing = reveal != null,
)

@Composable
internal fun GameTabBar(current: GameTab, enabled: Boolean, pick: (GameTab) -> Unit) {
    NavigationBar {
        GameTab.entries.forEach { tab ->
            NavigationBarItem(selected = tab == current, enabled = enabled, onClick = { if (tab != current) pick(tab) },
                icon = { Text(tab.icon, style = MaterialTheme.typography.titleLarge) },
                label = { Text(tab.label) })
        }
    }
}

/** Level progress, coins and streak at the top of Play, like a game's player banner. */
@Composable
internal fun HeroBanner(home: StudentHome?, coins: Int?, modifier: Modifier = Modifier) {
    val xp = home?.xp
    val tier = xp?.optJSONObject("tier")
    val points = xp?.optInt("season_xp", xp.optInt("total_xp")) ?: 0
    val next = tier?.optInt("next_floor") ?: 0
    val target = tierFraction(points, tier?.optInt("floor") ?: 0, next)
    val shown by animateFloatAsState(if (xp == null) 0f else target, tween(900), label = "xp")
    val streak = home?.streak
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF243B9C), Color(0xFF5B3CC4), Color(0xFFB0459B))))
        .padding(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                    Text(levelBadge(home?.level), color = Color.White, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tier?.optString("name")?.ifBlank { null } ?: "Season", color = Color.White,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (xp == null) "Loading your progress…" else "$points XP" +
                        if (next > points) " · ${next - points} to ${tier?.optString("next_name")}" else "",
                        color = Color(0xDDFFFFFF), style = MaterialTheme.typography.bodySmall)
                }
            }
            LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                color = Color(0xFFFFD45C), trackColor = Color(0x33FFFFFF))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box { StatPill("🪙", coins?.toString() ?: "–"); CoinGain(coins) }
                StatPill("🔥", streak?.optInt("current_streak")?.toString() ?: "–")
                if ((streak?.optInt("shields") ?: 0) > 0) StatPill("🛡️", streak!!.optInt("shields").toString())
                if (xp != null) StatPill("⚡", "+${xp.optInt("today_xp")} today")
            }
        }
    }
}

internal fun levelBadge(level: String?): String {
    val text = level?.trim().orEmpty()
    Regex("""(?i)^level\s*(\d+)$""").find(text)?.let { return "L" + it.groupValues[1] }
    return text.uppercase().replace(" ", "").take(4).ifBlank { "★" }
}

@Composable
private fun StatPill(icon: String, value: String) {
    Row(Modifier.clip(CircleShape).background(Color(0x26FFFFFF)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(icon)
        Spacer(Modifier.width(4.dp))
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

internal data class Celebration(val icon: String, val title: String, val detail: String, val fx: Fx)

/** Compares two home refreshes and picks the moment worth celebrating, if any. */
internal fun celebrationFor(before: StudentHome?, after: StudentHome): Celebration? {
    if (before == null) return null
    val oldTier = before.xp?.optJSONObject("tier")?.optString("name").orEmpty()
    val newTier = after.xp?.optJSONObject("tier")?.optString("name").orEmpty()
    val oldFloor = before.xp?.optJSONObject("tier")?.optInt("floor") ?: 0
    val newFloor = after.xp?.optJSONObject("tier")?.optInt("floor") ?: 0
    if (oldTier.isNotBlank() && newTier.isNotBlank() && newTier != oldTier && newFloor > oldFloor)
        return Celebration("🏅", "Level up!", "You reached $newTier. A tier chest may be waiting in Rewards.", Fx.LevelUp)
    val oldStreak = before.streak?.optInt("current_streak") ?: return null
    val newStreak = after.streak?.optInt("current_streak") ?: return null
    if (newStreak > oldStreak && newStreak > 0) {
        val milestone = newStreak in setOf(3, 7, 14, 30, 50, 100, 200, 365)
        return Celebration("🔥", if (milestone) "$newStreak-day streak!" else "Streak +1",
            if (milestone) "Amazing! You've practised $newStreak days in a row." else "Today counts. Come back tomorrow to keep it going.",
            if (milestone) Fx.LevelUp else Fx.Coin)
    }
    return null
}

@Composable
internal fun CelebrationDialog(moment: Celebration, dismiss: () -> Unit) {
    val feel = rememberGameFeel()
    val pop = remember(moment) { androidx.compose.animation.core.Animatable(0.2f) }
    LaunchedEffect(moment) {
        feel.play(moment.fx)
        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 180f))
    }
    AlertDialog(onDismissRequest = dismiss, confirmButton = { Button(dismiss) { Text("Awesome!") } },
        title = { Text(moment.title, fontWeight = FontWeight.Black) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(moment.icon, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                    style = MaterialTheme.typography.displayLarge)
                com.example.ui.components.WinCelebrationBurst(Modifier.fillMaxWidth().height(40.dp))
                Text(moment.detail)
            }
        })
}

/** "+12 🪙" that floats up from the coin pill whenever the balance grows. */
@Composable
internal fun CoinGain(coins: Int?) {
    val feel = rememberGameFeel()
    val last = remember { arrayOf(coins) }
    var gain by remember { mutableIntStateOf(0) }
    val rise = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(coins) {
        val before = last[0]
        last[0] = coins
        if (before != null && coins != null && coins > before) {
            gain = coins - before
            feel.play(Fx.Coin)
            rise.snapTo(0f)
            rise.animateTo(1f, tween(1100))
            gain = 0
        }
    }
    if (gain > 0) Text("+$gain 🪙", Modifier.graphicsLayer { translationY = -60f * rise.value; alpha = 1f - rise.value },
        color = Color(0xFFFFD45C), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
}
