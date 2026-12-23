package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun StagingDuels(model: StagingModel = viewModel()) {
    model.practice?.let { (mode, session) ->
        PracticeRoom(mode, session, model::closePractice, model.mainHomework)
        return
    }
    model.site?.let { visit ->
        SiteRoom(visit, model::closeSite)
        return
    }
    val owner = LocalLifecycleOwner.current
    if (model.watchDuels && model.result.isBlank()) {
        if (!model.showInbox && model.social == null) {
            LaunchedEffect(owner, model) {
                owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        model.refreshDashboard()
                        delay(60000)
                    }
                }
            }
        }
        LaunchedEffect(owner, model) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { model.trackPlayers() }
                var checks = 0
                while (true) {
                    // Challenges arrive as messages. This is the safety net, and the way while the socket is down.
                    if (!model.lobbyLive || checks % 5 == 0) model.updateLobby()
                    checks++
                    delay(3000)
                }
            }
        }
    }
    if (model.watchDuels) {
        LaunchedEffect(owner, model) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    model.refreshVisibleDuels()
                    delay(10_000)
                }
            }
        }
    }
    GameTheme { GameShell(model) }
}

/** True while a game or its result owns the whole screen: nothing scrolls and the keypad stays put. */
internal fun StagingModel.onStage() = signedIn && when {
    playerTab != null -> playerTab == PlayerTab.Events && royale != null ||
        playerTab == PlayerTab.Weekly && trainingRun != null ||
        playerTab == PlayerTab.Journey && (expedition != null || journeyResult != null)
    arena != null -> trainingRun != null && mainMenu == null
    rush != null -> true
    showRushSetup -> false
    else -> live != null || round != null || result.isNotBlank()
}

internal fun StagingModel.scene(): Scene {
    val tab = playerTab
    return when {
        !signedIn -> Scene.Home
        tab == PlayerTab.Events && royale != null -> Scene.Duel
        tab == PlayerTab.Weekly && trainingRun != null || tab == null && arena != null && mainRun != null -> Scene.Test
        tab == PlayerTab.Journey && (expedition != null || journeyResult != null) ->
            if ((expedition?.paper ?: journeyResult)?.field("kind") == "boss") Scene.Boss else Scene.Practice
        tab != null -> Scene.Home
        arena != null -> Scene.Practice
        rush != null || showRushSetup -> Scene.Rush
        live != null || round != null || result.isNotBlank() || selected != null || challengeOptions != null || social != null || showInbox -> Scene.Duel
        else -> Scene.Home
    }
}

@Composable
internal fun GameShell(model: StagingModel) {
    val tab = currentGameTab(model.hubState())
    val scene = model.scene()
    val scroll = rememberScrollState()
    LaunchedEffect(model.error, model.playerTab, model.trainingRun, model.arena, model.showRushSetup, model.mainRun, model.expedition, model.journeyResult) {
        scroll.scrollTo(0)
    }
    LaunchedEffect(model.signedIn, model.showInbox, model.social == null, model.selected, model.training, model.mainMenu) { scroll.scrollTo(0) }
    val insets = if (tab == null) WindowInsets.safeDrawing
        else WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    CompositionLocalProvider(LocalContentColor provides Color.White, LocalPhotos provides model::photo) {
        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
            Box(Modifier.fillMaxSize()) {
                SceneBackdrop(scene, beads = model.signedIn && !model.onStage() && tab != GameTab.Play)
                Column(Modifier.fillMaxSize()) {
                    val page = Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(insets).imePadding()
                    if (model.onStage()) Column(page.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErrorPanel(model.error)
                        Box(Modifier.weight(1f).fillMaxWidth()) { GamePage(model) }
                    } else Column(page, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (tab != null) Box(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                            GameHud(model.dashboard, model.coins, !model.busy, { model.openPage(PlayerTab.League) }, { model.openPage(PlayerTab.Store) })
                        }
                        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(scroll)
                            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            ErrorPanel(model.error)
                            GamePage(model)
                        }
                    }
                    if (tab != null) GameTabBar(tab, true, model::switchTab)
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).height(4.dp), color = Play.Gold, trackColor = Color.Transparent)
            }
        }
    }
}

@Composable
private fun ErrorPanel(text: String) {
    if (text.isBlank()) return
    Row(Modifier.fillMaxWidth().chunky(Color(0xFFFFE1D8), Color(0xFFD9A090), 16.dp, 4.dp).padding(bottom = 4.dp).padding(12.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(28.dp), tint = Color(0xFF7A1B10))
        Text(text, Modifier.weight(1f), color = Color(0xFF7A1B10), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun GamePage(model: StagingModel) {
    val player = model.playerTab
    when {
        !model.signedIn -> SignIn(model)
        player != null -> PlayerScreen(model, player)
        model.arena != null -> PracticeArena(model)
        model.rush != null -> RushScreen(model, requireNotNull(model.rush))
        model.showRushSetup -> RushSetup(model)
        model.live != null -> LiveRaceScreen(requireNotNull(model.live), model::exitRace)
        model.round != null -> TimedRound(model, requireNotNull(model.round))
        model.result.isNotBlank() -> DuelResult(model)
        model.selected != null -> DuelIntro(model, requireNotNull(model.selected))
        model.challengeOptions != null -> ChallengeForm(model, requireNotNull(model.challengeOptions))
        model.social != null -> {
            LiveLobby(model)
            FriendsScreen(model, requireNotNull(model.social))
        }
        !model.showInbox -> StudentGameHome(model)
        else -> DuelInbox(model)
    }
}

@Composable
private fun SignIn(model: StagingModel) {
    var id by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = !model.busy && id.isNotBlank() && password.isNotEmpty()
    fun enter() { if (ready) { model.login(id, password); password = "" } }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text("Trendz Abacus", style = MaterialTheme.typography.displaySmall)
        Text("Tap the beads. What number can you make?", color = Play.Quiet, style = MaterialTheme.typography.titleMedium)
    }
    PlaySoroban(Modifier.fillMaxWidth())
    GamePanel(spacing = 12.dp) {
        Text("Student sign-in", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(id, { id = it }, Modifier.fillMaxWidth(), label = { Text("Student ID or email") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { enter() }))
        GameButton({ enter() }, Modifier.fillMaxWidth(), enabled = ready, big = true) { Text(if (model.busy) "Opening…" else "Let’s go") }
        Text("Ask your teacher if you don’t know your student ID.", Modifier.fillMaxWidth(), color = Play.InkSoft,
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        PrivacyLink(Modifier.align(Alignment.CenterHorizontally))
    }
    if (Backend.label.isNotBlank()) GameTag(Backend.label, color = Tone.Night.face, ink = Color.White)
}
