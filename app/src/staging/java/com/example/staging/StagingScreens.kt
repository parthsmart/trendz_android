package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.components.*
import com.example.ui.screens.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// Polling intervals. Every request is a line in Supabase's API logs (Logs Ingest quota),
// so keep these as slow as the screen allows.
private const val DASHBOARD_REFRESH_MS = 180_000L
private const val LOBBY_FAST_MS = 3_000L
private const val LOBBY_IDLE_MS = 10_000L
private const val VISIBLE_DUELS_REFRESH_MS = 30_000L

@Composable
internal fun StagingDuels(model: StagingModel = viewModel()) {
    model.practice?.let { (mode, session) ->
        PracticeRoom(mode, session, model::closePractice, model.mainHomework)
        return
    }
    val owner = LocalLifecycleOwner.current
    if (model.watchDuels && model.result.isBlank()) {
        if (!model.showInbox && model.social == null) {
            LaunchedEffect(owner, model) {
                owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        model.refreshDashboard()
                        // Each refresh is ~12 API calls; every call is a Supabase log line.
                        delay(DASHBOARD_REFRESH_MS)
                    }
                }
            }
        }
        LaunchedEffect(owner, model) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { model.trackPlayers() }
                while (true) {
                    model.updateLobby()
                    // Fast only while our own invite waits for an answer; incoming
                    // invites can wait a few seconds.
                    delay(if (model.waitingOnInvite) LOBBY_FAST_MS else LOBBY_IDLE_MS)
                }
            }
        }
    }
    if (model.watchDuels) {
        LaunchedEffect(owner, model) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    model.refreshVisibleDuels()
                    delay(VISIBLE_DUELS_REFRESH_MS)
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        val scroll = rememberScrollState()
        LaunchedEffect(model.error, model.playerTab, model.trainingRun, model.arena, model.showRushSetup, model.mainRun, model.expedition, model.journeyResult) {
            scroll.scrollTo(0)
        }
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniAbacusMark()
                Text("Trendz Tracker", style = MaterialTheme.typography.titleLarge)
                FormatChip("Staging")
                if (model.watchDuels && model.result.isBlank() && model.social == null) {
                    Spacer(Modifier.weight(1f))
                    TextButton(model::openFriends, enabled = !model.busy) { Text("Friends") }
                }
            }
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (model.error.isNotBlank()) Text(model.error, color = MaterialTheme.colorScheme.error)
            when {
                !model.signedIn -> {
                    var id by remember { mutableStateOf("") }
                    var password by remember { mutableStateOf("") }
                    Text("Student sign-in", style = MaterialTheme.typography.headlineMedium)
                    OutlinedTextField(id, { id = it }, label = { Text("Student ID or email") }, singleLine = true)
                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Button({ model.login(id, password); password = "" }, enabled = !model.busy && id.isNotBlank() && password.isNotEmpty()) { Text("Sign in") }
                }
                model.playerTab != null -> PlayerScreen(model, requireNotNull(model.playerTab))
                model.arena != null -> PracticeArena(model)
                model.rush != null -> RushScreen(model, requireNotNull(model.rush))
                model.showRushSetup -> RushSetup(model)
                model.live != null -> LiveRaceScreen(requireNotNull(model.live), model::exitRace)
                model.round != null -> TimedRound(model, requireNotNull(model.round))
                model.result.isNotBlank() -> {
                    BackHandler { model.home() }
                    val row = model.resultRow
                    Text(model.result.substringBefore('\n'), style = MaterialTheme.typography.headlineMedium)
                    if (row != null && row.optBoolean("my_done")) {
                        FormatChip(row.getString("category_name"))
                        if (row.optString("result") == "won") WinCelebrationBurst(Modifier.fillMaxWidth().height(48.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlayerScore(row, "my", "You", Modifier.weight(1f))
                            if (row.optBoolean("other_done"))
                                PlayerScore(row, "other", row.getString("other_name"), Modifier.weight(1f))
                        }
                    } else if ('\n' in model.result) Text(model.result.substringAfter('\n'))
                    Button(model::home, enabled = !model.busy) { Text("Back to Duels") }
                }
                model.selected != null -> {
                    val row = requireNotNull(model.selected)
                    BackHandler { model.home() }
                    Text("Duel challenge", style = MaterialTheme.typography.headlineMedium)
                    MatchupIntroCard(row.getString("other_name"), row.getString("category_name"),
                        if (row.optBoolean("other_done")) "Round complete" else "Still to play",
                        "You", opponentAvatar = null, studentAvatar = null,
                        opponentStatus = if (row.optBoolean("other_done")) "Score hidden until you play" else "Awaiting their round")
                    Text("${row.getString("category_name")} · ${row.getInt("seconds")} seconds", style = MaterialTheme.typography.titleLarge)
                    Text("Most correct answers wins. Time breaks a tie.")
                    Button(model::start, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Start duel") }
                    TextButton(model::home, enabled = !model.busy) { Text("Back to Duels") }
                }
                model.challengeOptions != null -> ChallengeForm(model, requireNotNull(model.challengeOptions))
                model.social != null -> {
                    LiveLobby(model)
                    FriendsScreen(model, requireNotNull(model.social))
                }
                !model.showInbox -> StudentGameHome(model)
                else -> {
                    BackHandler { model.showInbox = false }
                    TextButton({ model.showInbox = false }) { Text("← Home") }
                    LiveLobby(model)
                    Text("Your duels", style = MaterialTheme.typography.headlineMedium)
                    Button(model::chooseClassmate, enabled = !model.busy) { Text("Challenge a classmate") }
                    if (model.sentMessage.isNotEmpty()) Text(model.sentMessage)
                    if (model.inbox.isEmpty() && !model.busy && model.error.isBlank()) Text("No challenges yet.")
                    val groups = model.inbox.groupBy { it.duelSection() }
                    DuelSection.entries.forEach { section ->
                        val rows = groups[section].orEmpty()
                        if (rows.isNotEmpty()) Text(section.title, style = MaterialTheme.typography.titleLarge)
                        rows.forEach { row ->
                            val other = row.getString("other_name")
                            if (section == DuelSection.YOUR_TURN && !row.optBoolean("my_started")) {
                                val incoming = row.optString("role") == "opponent"
                                IncomingDuelHeroCard(format = row.getString("category_name"),
                                    headline = if (incoming) "$other challenged you" else "Your duel with $other",
                                    description = "${row.getInt("seconds")} seconds",
                                    status = if (row.optBoolean("other_done")) "Your opponent has finished" else "Both players can take their turn",
                                    avatarLabel = other, badge = if (incoming) "INCOMING DUEL" else "YOUR TURN",
                                    onOpenChallenge = { if (!model.busy) model.selected = row })
                            } else OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(other, style = MaterialTheme.typography.titleMedium)
                                    Text(row.getString("category_name"))
                                    Text(row.outcomeLabel())
                                    if (row.optBoolean("my_done")) TextButton({ model.viewResult(row) }) { Text("View result") }
                                }
                            }
                        }
                    }
                    OutlinedButton(model::home, enabled = !model.busy) { Text("Refresh") }
                    TextButton(model::signOut, enabled = !model.busy) { Text("Sign out") }
                }
            }
        }
    }
}

@Composable
private fun ChallengeForm(model: StagingModel, options: JSONObject) {
    BackHandler { model.home() }
    val people = options.getJSONArray("opponents")
    val formats = options.getJSONArray("categories")
    val left = (options.getInt("daily_limit") - options.getInt("created_today")).coerceAtLeast(0)
    var opponentId by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable {
        mutableStateOf(formats.optJSONObject(0)?.getString("id").orEmpty())
    }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    Text("Challenge a classmate", style = MaterialTheme.typography.headlineMedium)
    Text(if (left == 0) "Daily limit reached. Try again tomorrow." else "Play later · $left remaining today")
    var opponent: JSONObject? = null
    Text("Classmate", style = MaterialTheme.typography.titleMedium)
    if (people.length() == 0) Text("No classmates available for a duel.")
    repeat(people.length()) { index ->
        val person = people.getJSONObject(index)
        val busy = person.optBoolean("busy")
        val id = person.getString("id")
        if (opponentId == id && !busy) opponent = person
        FilterChip(selected = opponentId == id, onClick = { opponentId = id }, enabled = !model.busy && !busy,
            label = { Text(person.getString("display_name") + if (busy) " · Duel open" else "") })
    }
    Text("Practice format", style = MaterialTheme.typography.titleMedium)
    if (formats.length() == 0) Text("No practice formats available.")
    repeat(formats.length()) { index ->
        val format = formats.getJSONObject(index)
        val id = format.getString("id")
        FilterChip(selected = categoryId == id, onClick = { categoryId = id }, enabled = !model.busy,
            label = { Text(format.getString("name")) })
    }
    Text("Round length", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (minutes in 1..3) FilterChip(selected = seconds == minutes * 60, onClick = { seconds = minutes * 60 },
            enabled = !model.busy, label = { Text("$minutes min") })
    }
    Button({ opponent?.let { model.sendChallenge(it, categoryId, seconds) } }, Modifier.fillMaxWidth(),
        enabled = !model.busy && left > 0 && opponent != null && categoryId.isNotEmpty()) { Text("Send challenge") }
    TextButton(model::home, enabled = !model.busy) { Text("Back to Duels") }
}

@Composable
private fun PlayerScore(row: JSONObject, side: String, label: String, modifier: Modifier) {
    val won = row.optString("result") == if (side == "my") "won" else "lost"
    ScorecardPlayerColumn(label, null, label, row.getInt("${side}_correct"), row.getInt("${side}_total"),
        row.optLong("${side}_time") * 1000, won, "${side}_score", "${side}_time", modifier)
}

@Composable
private fun TimedRound(model: StagingModel, round: JSONObject) {
    var ready by remember(round) { mutableStateOf(false) }
    LaunchedEffect(round) {
        while (model.round === round) {
            model.tick()
            ready = model.ready()
            delay(200)
        }
    }
    Text("${round.getString("title")} · ${model.remaining}s", style = MaterialTheme.typography.titleLarge)
    val question = round.getJSONArray("questions").optJSONObject(model.answers.size)
    if (!model.finished() && question != null) {
        Text("Question ${model.answers.size + 1}")
        val rows = question.optJSONArray("rows")
        if (ready && rows != null) {
            OperandDrillStage(List(rows.length()) { rows.getInt(it) }, model.input, 30.sp, 28.sp, true)
        } else {
            Text(if (ready) question.getString("text") else "Get ready", style = MaterialTheme.typography.headlineMedium)
            if (ready) Text(model.input.ifBlank { "Your answer" }, style = MaterialTheme.typography.titleLarge)
        }
        NumericKeypad(ready && !model.busy && model.input.toLongOrNull() != null, false, 44.dp,
            { model.typeAnswer(model.input + it) }, { model.typeAnswer(model.input.dropLast(1)) }, model::next)
        TextButton({ model.typeAnswer(if (model.input.startsWith("-")) model.input.drop(1) else "-" + model.input) },
            enabled = ready && !model.busy) { Text("Change sign (±)") }
    }
    if (model.answers.isNotEmpty()) OutlinedButton(model::finish, enabled = !model.busy) {
        Text(if (model.finished()) "Retry submission" else "Finish round")
    }
    if (model.finished() && model.error.isNotBlank()) TextButton(model::checkSubmission, enabled = !model.busy) { Text("Check saved result") }
}
