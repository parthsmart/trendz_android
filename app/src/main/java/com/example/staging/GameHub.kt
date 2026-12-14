package com.example.staging

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/** The five places a student can jump between from the bottom bar. */
internal enum class GameTab(val label: String) {
    Play("Play"), Arena("Arena"), Journey("Journey"), Rewards("Rewards"), Me("Me")
}

/** Which bottom tab is showing, or null when a game, test or detail screen has the whole screen. */
internal fun currentGameTab(s: HubState): GameTab? {
    if (!s.signedIn || s.inGame) return null
    if (s.playerTab == PlayerTab.Calling || s.playerTab == PlayerTab.Simple) return if (s.drilling) null else GameTab.Arena
    if (s.playerTab == PlayerTab.Events) return GameTab.Arena
    if (s.playerTab == PlayerTab.WeakSpots) return if (s.drilling) null else GameTab.Me
    return when {
        s.arenaOpen -> if (s.arenaDetail) null else GameTab.Arena
        s.playerTab == null -> if (s.otherScreen) null else GameTab.Play
        s.playerTab == PlayerTab.Journey -> if (s.journeyBusy) null else GameTab.Journey
        s.playerTab == PlayerTab.Rewards -> if (s.revealing) null else GameTab.Rewards
        s.playerTab == PlayerTab.Prizes -> GameTab.Rewards
        s.playerTab in meTabs -> GameTab.Me
        else -> null
    }
}

private val meTabs = setOf(PlayerTab.Ranks, PlayerTab.League, PlayerTab.Badges, PlayerTab.Profile, PlayerTab.ClassRace)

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
    val drilling: Boolean = false,
)

internal fun StagingModel.hubState() = HubState(
    signedIn = signedIn,
    inGame = practice != null || round != null || live != null || rush != null || showRushSetup ||
        trainingRun != null || mainRun != null || expedition != null || royale != null || mainMenu?.custom?.running == true,
    arenaOpen = arena != null,
    arenaDetail = training != null || mainMenu != null,
    playerTab = playerTab,
    otherScreen = selected != null || result.isNotBlank() || challengeOptions != null || social != null || showInbox,
    journeyBusy = journeyResult != null,
    revealing = reveal != null,
    drilling = drilling,
)

@Composable
internal fun GameTabBar(current: GameTab, enabled: Boolean, pick: (GameTab) -> Unit) {
    val feel = rememberGameFeel()
    Row(Modifier.fillMaxWidth().background(Tone.Night.face)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).height(74.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
        GameTab.entries.forEach { tab ->
            val on = tab == current
            val lift by animateFloatAsState(if (on) 1f else 0f, spring(.45f, 500f), label = "tab")
            Column(Modifier.weight(1f).fillMaxHeight().selectable(on, enabled = enabled, role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!on) { feel.play(Fx.Tap); pick(tab) } },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.graphicsLayer { translationY = -5.dp.toPx() * lift; scaleX = 1f + .12f * lift; scaleY = scaleX }, contentAlignment = Alignment.Center) {
                    TabArt(tab, Modifier.size(28.dp), if (on) Play.Gold else Play.Quiet)
                }
                Text(tab.label, Modifier.padding(top = 2.dp, bottom = 7.dp), color = if (on) Play.Gold else Play.Quiet,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Level, XP, streak and coins. Stays on top of all five tabs so a student always sees them move. */
@Composable
internal fun GameHud(home: StudentHome?, coins: Int?, enabled: Boolean, openLeague: () -> Unit, openStore: () -> Unit) {
    val xp = home?.xp
    val tier = xp?.optJSONObject("tier")
    val points = xp?.optInt("season_xp", xp.optInt("total_xp")) ?: 0
    val next = tier?.optInt("next_floor") ?: 0
    val streak = home?.streak
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(enabled = enabled, onClickLabel = "Open my league") { openLeague() }
            .background(Tone.Night.face).padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(42.dp).chunky(Tone.Gold.face, Tone.Gold.lip, 13.dp, 4.dp).padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
                Text(levelBadge(home?.level), color = Tone.Gold.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Column(Modifier.weight(1f).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(tier?.optString("name")?.ifBlank { null } ?: "Season", color = Color.White, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                GameBar(if (xp == null) 0f else tierFraction(points, tier?.optInt("floor") ?: 0, next), color = Play.Gold, track = Color(0x40FFFFFF), height = 10.dp)
                Text(when { xp == null -> "Loading XP…"; next > points -> "${next - points} left"; else -> "$points XP" },
                    if (next > points) Modifier.semantics { contentDescription = "${next - points} XP to the next tier" } else Modifier,
                    color = Play.Quiet, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        HudPill({ FlameArt(it, streak?.optBoolean("active_today") == true) }, streak?.optInt("current_streak")?.toString() ?: "–",
            if (streak == null) "Streak loading" else "${streak.optInt("current_streak")} day streak")
        Box {
            HudPill({ CoinArt(it) }, coins?.toString() ?: "–", if (coins == null) "Coins loading" else "$coins coins", if (enabled) openStore else null)
            CoinGain(coins)
        }
    }
}

@Composable
private fun HudPill(art: @Composable (Modifier) -> Unit, value: String, label: String, tap: (() -> Unit)? = null) {
    Row(Modifier.clip(RoundedCornerShape(18.dp)).then(if (tap == null) Modifier else Modifier.clickable(onClickLabel = "Open the store") { tap() })
        .background(Tone.Night.face).heightIn(min = 54.dp).padding(horizontal = 10.dp).semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        art(Modifier.size(24.dp))
        Text(value, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

internal fun levelBadge(level: String?): String {
    val text = level?.trim().orEmpty()
    Regex("""(?i)^level\s*(\d+)$""").find(text)?.let { return "L" + it.groupValues[1] }
    return text.uppercase().replace(" ", "").take(4).ifBlank { "–" }
}

internal data class Celebration(val title: String, val detail: String, val fx: Fx)

/** Compares two home refreshes and picks the moment worth celebrating, if any. */
internal fun celebrationFor(before: StudentHome?, after: StudentHome): Celebration? {
    if (before == null) return null
    val oldTier = before.xp?.optJSONObject("tier")?.optString("name").orEmpty()
    val newTier = after.xp?.optJSONObject("tier")?.optString("name").orEmpty()
    val oldFloor = before.xp?.optJSONObject("tier")?.optInt("floor") ?: 0
    val newFloor = after.xp?.optJSONObject("tier")?.optInt("floor") ?: 0
    if (oldTier.isNotBlank() && newTier.isNotBlank() && newTier != oldTier && newFloor > oldFloor)
        return Celebration("Level up!", "You reached $newTier. A tier prize may be waiting in Rewards.", Fx.LevelUp)
    val oldStreak = before.streak?.optInt("current_streak") ?: return null
    val newStreak = after.streak?.optInt("current_streak") ?: return null
    if (newStreak > oldStreak && newStreak > 0) {
        val milestone = newStreak in setOf(3, 7, 14, 30, 50, 100, 200, 365)
        return Celebration(if (milestone) "$newStreak-day streak!" else "Streak +1",
            if (milestone) "Amazing! You've practised $newStreak days in a row." else "Today counts. Come back tomorrow to keep it going.",
            if (milestone) Fx.LevelUp else Fx.Coin)
    }
    return null
}

@Composable
internal fun CelebrationDialog(moment: Celebration, dismiss: () -> Unit) {
    val feel = rememberGameFeel()
    val pop = remember(moment) { Animatable(0.2f) }
    LaunchedEffect(moment) {
        feel.play(moment.fx)
        pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 180f))
    }
    FullMoment(dismiss) {
        Box(Modifier.size(190.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, contentAlignment = Alignment.Center) {
            if (moment.title == "Level up!") TrophyArt(Modifier.fillMaxSize()) else FlameArt(Modifier.fillMaxSize())
        }
        SceneText(moment.title, style = MaterialTheme.typography.displayMedium, align = TextAlign.Center)
        SceneText(moment.detail, style = MaterialTheme.typography.titleLarge, align = TextAlign.Center)
        GameButton(dismiss, Modifier.widthIn(min = 220.dp), tone = Tone.Gold, big = true) { Text("Nice!") }
    }
}

/** A whole-screen moment with confetti: level ups, streaks and opened chests. */
@Composable
internal fun FullMoment(dismiss: () -> Unit, confetti: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CoverSystemBars()
        Box(Modifier.fillMaxSize().background(Scene.Home.ground), contentAlignment = Alignment.Center) {
            if (confetti) Confetti()
            Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().widthIn(max = 420.dp).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/** Dialog windows stop below the status bar unless told otherwise, which left a dark strip behind the clock. */
@Composable
private fun CoverSystemBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        window.attributes = window.attributes.apply {
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
    }
}

/** "+12" that drops from the coin counter whenever the balance grows. */
@Composable
internal fun CoinGain(coins: Int?) {
    val feel = rememberGameFeel()
    val last = remember { arrayOf(coins) }
    var gain by remember { mutableIntStateOf(0) }
    val rise = remember { Animatable(0f) }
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
    if (gain > 0) SceneText("+$gain", Modifier.graphicsLayer { translationY = 60.dp.toPx() * rise.value; alpha = 1f - rise.value * rise.value }
        .padding(start = 26.dp, top = 12.dp), MaterialTheme.typography.titleLarge, Play.Gold)
}
