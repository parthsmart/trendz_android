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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(if (model.classFirst) NEWS else 0) }
    var search by rememberSaveable { mutableStateOf("") }
    val friends = home.people("friends")
    val requests = home.people("requests")
    val online = friends.count { it.getString("id") in model.presentIds }
    val incoming = requests.count { FriendAction.ACCEPT in it.friendActions() }
    if (tab != NEWS) Text(if (model.presenceReady) "$online online · ${friends.size} in total" else "${friends.size} in total", style = MaterialTheme.typography.titleMedium)
    GameChoices(listOf(NEWS to "News", 0 to "Friends", 1 to if (incoming == 0) "Requests" else "Requests ($incoming)", 2 to "Find"), tab) { tab = it; search = "" }
    if (tab == NEWS) {
        ClassFeed(model)
        return
    }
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
                PlayerFace(name, online = id in model.presentIds, avatar = person.optString("avatar_path").takeIf(::isLookToken))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                if (tab == 2) GameButton({ model.friendAction(FriendAction.ADD, id) }, enabled = !model.busy, tone = Tone.Leaf) { Text("Add") }
                if (tab == 0 && player != null && model.lobby?.optBoolean("enabled") == true &&
                    model.lobby?.isNull("active") == true && model.lobby?.optJSONArray("sent")?.length() == 0)
                    GameButton({ model.invite(player) }, enabled = !model.busy && !model.lobbyOffline, tone = Tone.Sea) { Text("Race") }
                else if (tab == 0) GameButton({ model.chooseClassmate(id) }, enabled = !model.busy, tone = Tone.Sand) { Text("Duel") }
            }
            val actions = if (tab == 1) person.friendActions() else emptyList()
            if (actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { action ->
                    GameButton({ model.friendAction(action, id) }, enabled = !model.busy,
                        tone = if (action == FriendAction.ACCEPT) Tone.Leaf else Tone.Sand) { Text(action.label) }
                }
            }
        }
    }
    GameLink("Remove or unblock classmates on the website", { model.openSite("Friends and class", "/pages/friends.html") }, enabled = !model.busy)
}
