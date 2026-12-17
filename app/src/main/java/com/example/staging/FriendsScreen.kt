package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class FriendAction(val rpc: String, val label: String) {
    ADD("social_request_friend", "Add friend"),
    CANCEL("social_cancel_request", "Cancel"),
    ACCEPT("social_respond_request", "Accept"),
    DECLINE("social_respond_request", "Decline")
}

internal fun JSONObject.friendActions(): List<FriendAction> = when {
    optString("direction") == "out" -> listOf(FriendAction.CANCEL)
    optString("direction") == "in" && optString("status") == "pending_student" ->
        listOf(FriendAction.ACCEPT, FriendAction.DECLINE)
    else -> emptyList()
}

internal fun JSONObject.people(key: String, search: String = ""): List<JSONObject> {
    val list = optJSONArray(key) ?: return emptyList()
    return (0 until list.length()).map { list.getJSONObject(it) }
        .filter { it.getString("name").contains(search.trim(), ignoreCase = true) }
}

private const val NEWS = 3

@Composable
internal fun FriendsScreen(model: StagingModel, home: JSONObject) {
    BackHandler { model.closeFriends() }
    GameTitleBar(if (model.classFirst) "My class" else "Friends", model::closeFriends, !model.busy)
    if (home.optJSONObject("enabled")?.optBoolean("friends") != true) {
        ClassFeed(model)
        MyMoments(model, home)
        BlockedList(model, home)
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(if (model.classFirst) NEWS else 0) }
    var search by rememberSaveable { mutableStateOf("") }
    var managing by rememberSaveable { mutableStateOf("") }
    var asking by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    asking?.let { (id, blocking) ->
        GameConfirm(if (blocking) "Block this classmate?" else "Stop being friends?",
            if (blocking) "They will not see you, challenge you or send you requests. They are not told." else "They are not told.",
            if (blocking) "Block" else "Unfriend", "Keep", {
                asking = null
                managing = ""
                if (blocking) model.block(id) else model.unfriend(id)
            }, { asking = null }, enabled = !model.busy, yesTone = Tone.Bead)
    }
    var reporting by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var thanks by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    reporting?.let { (student, context, contextId) ->
        ReportDialog({ reason ->
            reporting = null
            managing = ""
            scope.launch {
                thanks = try {
                    model.call { report(student, contextId, reason, context) }
                    "Thank you. Your teacher will look at it."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { friendlyError(e) }
            }
        }, { reporting = null })
    }
    val friends = home.people("friends")
    val requests = home.people("requests")
    val online = friends.count { it.getString("id") in model.presentIds }
    val incoming = requests.count { FriendAction.ACCEPT in it.friendActions() }
    if (tab != NEWS) Text(if (model.presenceReady) "$online online · ${friends.size} in total" else "${friends.size} in total", style = MaterialTheme.typography.titleMedium)
    GameChoices(listOf(NEWS to "News", 0 to "Friends", 1 to if (incoming == 0) "Requests" else "Requests ($incoming)", 2 to "Find"), tab) { tab = it; search = "" }
    if (tab == NEWS) {
        ClassFeed(model)
        MyMoments(model, home)
        return
    }
    if (thanks.isNotBlank()) GamePanel(tone = Tone.Sand) { Text(thanks) }
    GamePanel(padding = PaddingValues(12.dp)) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search by name") }, shape = MaterialTheme.shapes.medium)
    }
    val rows = home.people(listOf("friends", "requests", "classmates")[tab], search)
        .sortedByDescending { if (tab == 1) FriendAction.ACCEPT in it.friendActions() else it.getString("id") in model.presentIds }
    if (rows.isEmpty()) GameEmpty(when {
        search.isNotBlank() -> "No matches for this name"
        tab == 0 -> "No friends yet"
        tab == 1 -> "No pending requests"
        else -> "No more classmates to add"
    }, if (tab == 0 && search.isBlank()) "Open Find to add a classmate." else "")
    rows.forEach { person ->
        val id = person.getString("id")
        val name = person.getString("name")
        val player = model.online.firstOrNull { it.getString("id") == id }
        val detail = when {
            tab != 1 -> listOfNotNull(person.optString("level").takeIf { it.isNotBlank() },
                if (!model.presenceReady) null else if (id in model.presentIds) "Online" else "Offline").joinToString(" · ")
            person.optString("status") == "pending_staff" -> "Waiting for staff approval"
            person.optString("direction") == "out" -> "Request sent"
            else -> "Wants to be friends"
        }
        GamePanel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayerFace(name, online = id in model.presentIds, avatar = person.field("avatar_path").ifBlank { null })
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                if (tab == 2) GameButton({ model.friendAction(FriendAction.ADD, id) }, enabled = !model.busy, tone = Tone.Leaf) { Text("Add") }
                if (tab == 0 && player != null && model.lobby?.optBoolean("enabled") == true &&
                    model.lobby?.isNull("active") == true && model.lobby?.optJSONArray("sent")?.length() == 0)
                    GameButton({ model.invite(player) }, enabled = !model.busy && !model.lobbyOffline, tone = Tone.Sea) { Text("Race") }
                else if (tab == 0) GameButton({ model.chooseClassmate(id) }, enabled = !model.busy, tone = Tone.Sand) { Text("Duel") }
                if (tab != 1) IconButton({ managing = if (managing == id) "" else id }, enabled = !model.busy) {
                    Icon(Icons.Rounded.MoreVert, "More about $name", tint = Play.InkSoft)
                }
            }
            val actions = if (tab == 1) person.friendActions() else emptyList()
            if (actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { action ->
                    GameButton({ model.friendAction(action, id) }, enabled = !model.busy,
                        tone = if (action == FriendAction.ACCEPT) Tone.Leaf else Tone.Sand) { Text(action.label) }
                }
            }
            if (tab != 1 && managing == id) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == 0) GameButton({ asking = id to false }, enabled = !model.busy, tone = Tone.Sand) { Text("Unfriend") }
                GameButton({ asking = id to true }, enabled = !model.busy, tone = Tone.Sand) { Text("Block") }
                GameLink("Report", { reporting = Triple(id, "student", id) }, enabled = !model.busy, color = Play.InkSoft)
            }
            val from = person.field("other_id")
            if (tab == 1 && FriendAction.ACCEPT in person.friendActions() && from.isNotBlank())
                GameLink("Report this request", { reporting = Triple(from, "friend_request", id) }, enabled = !model.busy, color = Play.InkSoft)
        }
    }
    if (tab == 0 && search.isBlank()) BlockedList(model, home)
}

@Composable
private fun BlockedList(model: StagingModel, home: JSONObject) {
    val blocked = home.people("blocked")
    if (blocked.isEmpty()) return
    GameHeading("Blocked")
    blocked.forEach { person ->
        GamePanel(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(person.field("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                GameButton({ model.unblock(person.getString("id")) }, enabled = !model.busy, tone = Tone.Sand) { Text("Unblock") }
            }
        }
    }
}

/** The website's "My moments": whether new ones are shared, and hiding any already posted. */
@Composable
private fun MyMoments(model: StagingModel, home: JSONObject) {
    if (!home.has("auto_post") && !home.has("my_events")) return
    GameHeading("My moments")
    val sharing = home.optBoolean("auto_post", true)
    GamePanel(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Share my new moments with my class", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(sharing, { model.shareMoments(it) }, enabled = !model.busy)
        }
        val events = home.optJSONArray("my_events")?.records().orEmpty()
        if (events.isEmpty()) Text("New levels, badges and personal bests show up here.", color = Play.InkSoft)
        events.forEach { event ->
            val hidden = event.optBoolean("hidden")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(feedLine(JSONObject(event.toString()).put("name", "You")), style = MaterialTheme.typography.titleSmall)
                    Text(listOf(timeAgo(event.field("created_at"), System.currentTimeMillis()), if (hidden) "Hidden" else "")
                        .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                GameButton({ model.hideMoment(event.getLong("id"), !hidden) }, enabled = !model.busy, tone = Tone.Sand) {
                    Text(if (hidden) "Show" else "Hide")
                }
            }
        }
    }
}
