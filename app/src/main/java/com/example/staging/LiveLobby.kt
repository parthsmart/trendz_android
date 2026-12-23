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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun LiveLobby(model: StagingModel) {
    val lobby = model.lobby
    val sent = lobby?.optJSONArray("sent")?.optJSONObject(0)
    val incoming = lobby?.optJSONArray("invites")?.optJSONObject(0)
    val enabled = lobby?.optBoolean("enabled") == true
    val active = lobby != null && !lobby.isNull("active")
    if (model.lobbyOffline) GamePanel(tone = Tone.Sand, padding = PaddingValues(12.dp)) { Text("Reconnecting to live duels…") }
    if (!enabled && !active) return
    if (incoming != null && !active && !model.lobbyOffline) {
        val id = incoming.getString("id")
        AlertDialog(onDismissRequest = {}, title = { Text("Race time!") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlayerFace(incoming.getString("from_name"), 64.dp)
                    Text("${incoming.getString("from_name")} wants to race you in ${incoming.getString("category_name")}.", style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { GameButton({ model.respond(id, true) }, enabled = !model.busy, tone = Tone.Leaf) { Text("Accept") } },
            dismissButton = { GameButton({ model.respond(id, false) }, enabled = !model.busy, tone = Tone.Sand) { Text("Not now") } })
    }
    if (active) {
        GameButton(model::playNow, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Gold, big = true) { Text("Back to your race") }
    } else if (sent != null) {
        GamePanel(tone = Tone.Night) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayerFace(sent.getString("to_name"))
                Text("Waiting for ${sent.getString("to_name")}…", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                GameButton({ model.respond(sent.getString("id"), null) }, enabled = !model.busy, tone = Tone.Sand) { Text("Cancel") }
            }
        }
    } else if (model.social == null) {
        if (!model.showInbox) LiveBanner(!model.busy, model::playNow)
        if (model.online.isNotEmpty()) {
            GameHeading("Online now", trailing = "${model.onlineCount}")
            GamePanel {
                model.online.forEach { player ->
                    val name = player.getString("display_name")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlayerFace(name, online = true)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text(player.onlineLabel(), style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                        }
                        if (player.optBoolean("busy")) Text("In a round", style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                        else GameButton({ model.invite(player) }, enabled = !model.busy, tone = Tone.Sea) { Text("Race") }
                    }
                }
                if (model.moreOnline) GameButton(model::showMoreOnline, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Sand) { Text("Show more players") }
            }
        } else if (model.presenceReady && model.showInbox) Text("Nobody is online right now. Send a duel and they can play it later.")
    }
}

internal fun JSONObject.onlineLabel(): String {
    val from = when {
        optBoolean("friend") -> "Friend"
        optBoolean("classmate") -> "Your centre"
        else -> field("centre_name").ifBlank { "Another centre" }
    }
    return listOf(from, field("level")).filter { it.isNotBlank() }.joinToString(" · ")
}
