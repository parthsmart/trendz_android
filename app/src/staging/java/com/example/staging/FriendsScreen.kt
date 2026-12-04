package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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

@Composable
internal fun FriendsScreen(model: StagingModel, home: JSONObject) {
    BackHandler { model.closeFriends() }
    TextButton(model::closeFriends, enabled = !model.busy) { Text("← Back to Duels") }
    if (home.optJSONObject("enabled")?.optBoolean("friends") != true) {
        Text("Your centre has turned off Friends.")
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    val friends = home.people("friends")
    val requests = home.people("requests")
    val online = friends.count { it.getString("id") in model.presentIds }
    val incoming = requests.count { FriendAction.ACCEPT in it.friendActions() }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
        Color(0xFF121D49), Color(0xFF3445AD))), RoundedCornerShape(24.dp)).padding(20.dp)) {
        Text("Friends", color = Color.White, style = MaterialTheme.typography.headlineLarge)
        Text(if (model.presenceReady) "$online online  ·  ${friends.size} total" else "${friends.size} total",
            color = Color(0xFFFFCE60), style = MaterialTheme.typography.titleMedium)
    }
    TabRow(selectedTabIndex = tab) {
        listOf("Friends", if (incoming == 0) "Requests" else "Requests ($incoming)", "Find").forEachIndexed { i, label ->
            Tab(selected = tab == i, onClick = { tab = i; search = "" }, text = { Text(label) })
        }
    }
    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Search by name") })
    val rows = home.people(listOf("friends", "requests", "classmates")[tab], search)
        .sortedByDescending { if (tab == 1) FriendAction.ACCEPT in it.friendActions() else it.getString("id") in model.presentIds }
    if (rows.isEmpty()) Text(when {
        search.isNotBlank() -> "No matches for this name."
        tab == 0 -> "Use Find to add a classmate."
        tab == 1 -> "No pending requests."
        else -> "No more classmates to add."
    })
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
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.titleLarge)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(detail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (tab == 0 && player != null && model.lobby?.optBoolean("enabled") == true &&
                    model.lobby?.isNull("active") == true && model.lobby?.optJSONArray("sent")?.length() == 0) {
                    Button({ model.invite(player) }, enabled = !model.busy && !model.lobbyOffline) { Text("Challenge live") }
                }
                val actions = when (tab) {
                    1 -> person.friendActions()
                    2 -> listOf(FriendAction.ADD)
                    else -> emptyList()
                }
                if (actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { action ->
                        val click = { model.friendAction(action, id) }
                        if (action == FriendAction.DECLINE || action == FriendAction.CANCEL)
                            OutlinedButton(click, enabled = !model.busy) { Text(action.label) }
                        else Button(click, enabled = !model.busy) { Text(action.label) }
                    }
                }
            }
        }
    }
}
