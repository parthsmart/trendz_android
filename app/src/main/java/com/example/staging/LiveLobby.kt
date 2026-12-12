package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun LiveLobby(model: StagingModel) {
    val lobby = model.lobby
    val sent = lobby?.optJSONArray("sent")?.optJSONObject(0)
    val incoming = lobby?.optJSONArray("invites")?.optJSONObject(0)
    val enabled = lobby?.optBoolean("enabled") == true
    val active = lobby != null && !lobby.isNull("active")
    if (model.lobbyOffline) Text("Reconnecting to live duels…")
    if (!enabled && !active) return
    if (incoming != null && !active && !model.lobbyOffline) {
        val id = incoming.getString("id")
        AlertDialog(onDismissRequest = {}, title = { Text("Live challenge") },
            text = { Text("${incoming.getString("from_name")} wants to race you in ${incoming.getString("category_name")}.") },
            confirmButton = { Button({ model.respond(id, true) }, enabled = !model.busy) { Text("Accept") } },
            dismissButton = { TextButton({ model.respond(id, false) }, enabled = !model.busy) { Text("Not now") } })
    }
    if (active) {
        Button(model::playNow, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Resume live race") }
    } else if (sent != null) {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Waiting for ${sent.getString("to_name")}", style = MaterialTheme.typography.titleMedium)
                TextButton({ model.respond(sent.getString("id"), null) }, enabled = !model.busy) { Text("Cancel challenge") }
            }
        }
    } else if (model.social == null) {
        if (!model.showInbox) LiveBanner(!model.busy, model::playNow)
        if (model.online.isNotEmpty()) {
            Text("Online now", style = MaterialTheme.typography.titleLarge)
            model.online.forEach { player ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(player.getString("display_name"), style = MaterialTheme.typography.titleMedium)
                            Text(if (player.optBoolean("friend")) "Friend" else "Classmate")
                        }
                        Button({ model.invite(player) }, enabled = !model.busy) { Text("Challenge live") }
                    }
                }
            }
        } else if (model.presenceReady) Text("Nobody online? Send a Play later challenge.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
