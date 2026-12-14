package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

private val faces = listOf(Tone.Sea, Tone.Brass, Tone.Leaf, Tone.Bead, Tone.Gold)

/** A player's initial on a coloured bead. The same name always gets the same colour. */
@Composable
internal fun PlayerFace(name: String, size: Dp = 46.dp, online: Boolean = false, avatar: String? = null) = Box {
    val tone = faces[Math.floorMod(name.hashCode(), faces.size)]
    val context = androidx.compose.ui.platform.LocalContext.current
    // The cartoon avatar the student dressed in the shop; the initial shows until it is drawn, or if it can't be.
    val photos = LocalPhotos.current
    val picture by produceState(avatar?.let { AvatarArt.cached(it) ?: PhotoCache[it] }, avatar) {
        if (value == null && avatar != null) value =
            if (isLookToken(avatar)) AvatarArt.picture(context, avatar) else photos?.let { PhotoCache.load(avatar, it) }
    }
    Box(Modifier.size(size).chunky(tone.face, tone.lip, size * .36f, 4.dp).padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
        val art = picture
        if (art != null) androidx.compose.foundation.Image(art, null, Modifier.fillMaxSize().clip(RoundedCornerShape(size * .36f)))
        else Text(name.trim().take(1).uppercase().ifBlank { "?" }, color = tone.ink,
            style = if (size > 60.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge)
    }
    if (online) Box(Modifier.align(Alignment.TopEnd).size(14.dp).background(Color.White, CircleShape).padding(2.dp).background(Play.Leaf, CircleShape))
}

@Composable
internal fun DuelInbox(model: StagingModel) {
    BackHandler { model.showInbox = false }
    GameTitleBar("Your duels", { model.showInbox = false }, refresh = model::home, refreshEnabled = !model.busy)
    LiveLobby(model)
    GameButton({ model.chooseClassmate() }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) {
        SwordsArt(Modifier.size(38.dp)); Text("Challenge a classmate")
    }
    if (model.sentMessage.isNotEmpty()) GamePanel(tone = Tone.Leaf) { Text(model.sentMessage, style = MaterialTheme.typography.titleMedium) }
    if (model.inbox.isEmpty() && !model.busy && model.error.isBlank()) GameEmpty("No duels yet", "Pick a classmate and send the first challenge.")
    val groups = model.inbox.groupBy { it.duelSection() }
    DuelSection.entries.forEach { section ->
        val rows = groups[section].orEmpty()
        if (rows.isNotEmpty()) GameHeading(section.title, trailing = "${rows.size}")
        rows.forEach { row ->
            val other = row.getString("other_name")
            val ready = section == DuelSection.YOUR_TURN && !row.optBoolean("my_started")
            GamePanel(tone = if (ready) Tone.Gold else Tone.Paper) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlayerFace(other)
                    Column(Modifier.weight(1f)) {
                        Text(if (!ready) other else if (row.optString("role") == "opponent") "$other challenged you!" else "Your duel with $other",
                            style = MaterialTheme.typography.titleMedium)
                        Text("${row.getString("category_name")} · ${clock(row.optInt("seconds"))}", style = MaterialTheme.typography.bodySmall)
                        Text(if (!ready) row.outcomeLabel() else if (row.optBoolean("other_done")) "They’ve finished their turn" else "Nobody has played yet",
                            style = MaterialTheme.typography.labelLarge)
                    }
                    if (ready) GameButton({ model.selected = row }, enabled = !model.busy) { Text("Play") }
                    else if (row.optBoolean("my_done")) GameButton({ model.viewResult(row) }, tone = Tone.Sand, enabled = !model.busy) { Text("Result") }
                }
            }
        }
    }
}

@Composable
internal fun DuelIntro(model: StagingModel, row: JSONObject) {
    BackHandler { model.home() }
    GameTitleBar("Duel", model::home, !model.busy)
    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Fighter("You", "Ready", Modifier.weight(1f))
        SceneText("VS", style = MaterialTheme.typography.displayMedium, color = Play.Gold)
        Fighter(row.getString("other_name"), if (row.optBoolean("other_done")) "Finished" else "Still to play", Modifier.weight(1f))
    }
    GamePanel {
        Text(row.getString("category_name"), style = MaterialTheme.typography.headlineSmall)
        Text("${clock(row.getInt("seconds"))} on the clock. Most correct answers wins, and time breaks a tie.")
        if (row.optBoolean("other_done")) Text("You’ll see their score after you play.", color = Play.InkSoft)
    }
    GameButton(model::start, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Start duel") }
}

@Composable
private fun Fighter(name: String, status: String, modifier: Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PlayerFace(name, 92.dp)
        SceneText(name, style = MaterialTheme.typography.titleLarge, align = TextAlign.Center)
        Text(status, style = MaterialTheme.typography.labelLarge)
    }

@Composable
internal fun DuelResult(model: StagingModel) {
    BackHandler { model.home() }
    val row = model.resultRow
    if (row == null || !row.optBoolean("my_done")) {
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            BeadRod(Modifier.size(200.dp, 50.dp), moving = true)
            GamePanel(Modifier.widthIn(max = 460.dp)) {
                Text(model.result.substringBefore('\n'), style = MaterialTheme.typography.titleLarge)
                if ('\n' in model.result) Text(model.result.substringAfter('\n'))
            }
            GameButton(model::home, Modifier.widthIn(max = 460.dp).fillMaxWidth(), enabled = !model.busy, big = true) { Text("Back to duels") }
        }
        return
    }
    val other = row.getString("other_name")
    val won = row.optString("result") == "won"
    ResultStage(
        title = when (row.optString("result")) {
            "won" -> "You won!"
            "lost" -> "$other won this one"
            "draw" -> "It’s a draw!"
            else -> "Turn played!"
        },
        score = "${row.optInt("my_correct")} correct",
        stars = starsFor(row.optInt("my_correct"), row.optInt("my_total")),
        facts = buildList {
            add("You" to "${row.optInt("my_correct")}/${row.optInt("my_total")}")
            add("Your time" to clock(row.optInt("my_time")))
            if (row.optBoolean("other_done")) {
                add(other to "${row.optInt("other_correct")}/${row.optInt("other_total")}")
                add("Their time" to clock(row.optInt("other_time")))
            }
        }, cheer = won, key = row.optString("id"),
        note = row.optString("category_name") + if (row.optBoolean("other_done")) "" else " · Waiting for $other to play") {
        GameButton(model::home, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Back to duels") }
    }
}

@Composable
internal fun TimedRound(model: StagingModel, round: JSONObject) {
    var ready by remember(round) { mutableStateOf(false) }
    LaunchedEffect(round) {
        while (model.round === round) {
            model.tick()
            ready = model.ready()
            delay(200)
        }
    }
    val total = round.getInt("time_limit_seconds")
    val question = round.getJSONArray("questions").optJSONObject(model.answers.size)
    val playing = !model.finished() && question != null
    PlayField(top = {
        PlayTop(null, model.remaining, model.remaining.toFloat() / total.coerceAtLeast(1), "${model.answers.size}", "answered")
    }, keys = {
        if (playing) GameKeypad(ready && !model.busy && model.input.toLongOrNull() != null, { model.typeAnswer(model.input + it) },
            { model.typeAnswer(model.input.dropLast(1)) }, model::next, enabled = ready && !model.busy,
            onSign = { model.typeAnswer(if (model.input.startsWith("-")) model.input.drop(1) else "-" + model.input) })
        if (playing && model.answers.isNotEmpty()) GameLink("Finish round", model::finish, enabled = !model.busy)
    }) {
        if (question == null || model.finished()) Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GamePanel { Text(if (model.busy) "Saving your round…" else "Round over. Your answers are safe on this phone.", style = MaterialTheme.typography.titleLarge) }
            if (model.answers.isNotEmpty()) GameButton(model::finish, Modifier.fillMaxWidth(), enabled = !model.busy) {
                Text(if (model.error.isBlank()) "Finish round" else "Retry submission")
            }
            if (model.finished() && model.error.isNotBlank())
                GameButton(model::checkSubmission, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Sand) { Text("Check saved result") }
        } else if (!ready) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BeadRod(Modifier.size(200.dp, 50.dp), moving = true)
            SceneText("Get ready", style = MaterialTheme.typography.displaySmall)
            SceneText(round.optString("title"))
        } else PopStage(model.answers.size, modifier = Modifier.fillMaxSize()) {
            val rows = question.optJSONArray("rows")
            QuestionBoard(if (rows == null) question.getString("text") else null, rows?.let { r -> List(r.length()) { r.getInt(it).toString() } },
                model.input, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun ChallengeForm(model: StagingModel, options: JSONObject) {
    BackHandler { model.home() }
    val people = options.getJSONArray("opponents").records()
    val formats = options.getJSONArray("categories").records()
    val left = (options.getInt("daily_limit") - options.getInt("created_today")).coerceAtLeast(0)
    var opponentId by rememberSaveable { mutableStateOf(model.challengeTarget?.takeIf { id -> people.any { it.getString("id") == id } }.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(formats.firstOrNull()?.getString("id").orEmpty()) }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    val opponent = people.firstOrNull { it.getString("id") == opponentId && !it.optBoolean("busy") }
    GameTitleBar("New challenge", model::home, !model.busy)
    Text(if (left == 0) "You’ve sent all of today’s challenges. More tomorrow!" else "They can play any time. $left left to send today.")
    GameHeading("Who?")
    if (people.isEmpty()) GamePanel { Text("No classmates available for a duel.") }
    GameChoices(people.map { it.getString("id") to it.getString("display_name") + if (it.optBoolean("busy")) " · Duel open" else "" }, opponentId, !model.busy,
        allowed = { id -> people.none { it.getString("id") == id && it.optBoolean("busy") } }) { opponentId = it }
    GameHeading("What?")
    if (formats.isEmpty()) GamePanel { Text("No practice formats available.") }
    GameChoices(formats.map { it.getString("id") to it.getString("name") }, categoryId, !model.busy, Tone.Brass) { categoryId = it }
    GameHeading("How long?")
    GameChoices((1..3).map { it * 60 to "$it min" }, seconds, !model.busy, Tone.Leaf) { seconds = it }
    Spacer(Modifier.height(4.dp))
    GameButton({ opponent?.let { model.sendChallenge(it, categoryId, seconds) } }, Modifier.fillMaxWidth(),
        enabled = !model.busy && left > 0 && opponent != null && categoryId.isNotEmpty(), big = true) {
        Text(opponent?.let { "Challenge ${it.getString("display_name")}" } ?: "Pick a classmate", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val medals = listOf(Play.Gold, Color(0xFFD5DAE0), Color(0xFFD1AC66))

/** One line of a leaderboard. [place] 1 to 3 gets a medal; [rank] is what the student is allowed to see. */
@Composable
internal fun BoardRow(rank: String, place: Int, name: String, value: String, me: Boolean, note: String = "", avatar: String? = null) {
    GamePanel(tone = if (me) Tone.Gold else Tone.Paper, padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val medal = medals.getOrNull(place - 1)?.takeIf { rank == "#$place" }
            Box(Modifier.widthIn(min = 36.dp).heightIn(min = 36.dp).then(if (medal == null) Modifier
                else Modifier.background(Play.Ink, CircleShape).padding(2.dp).background(medal, CircleShape)), contentAlignment = Alignment.Center) {
                Text(if (medal == null) rank else "$place", style = MaterialTheme.typography.titleMedium, color = if (medal == null) LocalContentColor.current else Play.Ink)
            }
            PlayerFace(name, 38.dp, avatar = avatar)
            Column(Modifier.weight(1f)) {
                Text(if (me) "You" else name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.labelMedium)
            }
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}
