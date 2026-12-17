package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

internal fun JSONObject.isMessage() = field("ref").startsWith("msg:") ||
    field("kind") in setOf("private_message", "student_message", "trainer_note")
internal fun JSONObject.activeNotice() = !isMessage() || field("read_at").isBlank()
internal fun JSONObject.duelNotice() = field("status") == "open" && field("role") == "opponent" &&
    !optBoolean("my_started") && field("id").isNotBlank()

internal fun mergeNotices(feed: List<JSONObject>, messages: List<JSONObject>): List<JSONObject> {
    val privateRows = messages.map { row ->
        JSONObject(row.toString()).put("ref", "msg:" + row.getString("id")).put("kind", "private_message")
    }
    return (privateRows + feed).distinctBy { it.field("ref").ifBlank { it.toString() } }
        .sortedByDescending { it.optBoolean("needs_attention") && it.activeNotice() }
}

@Composable
internal fun NoticeScreen(model: StagingModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dismiss by remember { mutableStateOf<JSONObject?>(null) }
    BackHandler { if (!model.busy) model.playerPage(null) }
    GameTitleBar("Messages", { model.playerPage(null) }, !model.busy, model::openNotices)
    val unread = model.notices.count { it.isMessage() && it.activeNotice() }
    Text(if (unread == 1) "1 unread teacher message" else "$unread unread teacher messages")
    GameChoices(listOf(0 to "All", 1 to "Messages", 2 to "Notices"), tab) { tab = it }
    if (model.noticeError) GamePanel(tone = Tone.Sand) { Text("Couldn’t update your messages. Tap refresh to try again.") }
    val rows = model.notices.filter { tab == 0 || (tab == 1 && it.isMessage()) || (tab == 2 && it.field("kind") == "announcement") }
    val turns = if (tab == 0) model.inbox.filter { it.duelNotice() } else emptyList()
    if (rows.isEmpty() && turns.isEmpty() && !model.busy && !model.noticeError)
        GameEmpty(listOf("You’re all caught up", "No teacher messages yet", "No announcements yet")[tab])
    turns.forEach { duel ->
        GamePanel(tone = Tone.Night, onClick = { model.playerPage(null); model.showInbox = true }, enabled = !model.busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SwordsArt(Modifier.size(46.dp))
                Column(Modifier.weight(1f)) {
                    Text(duel.field("other_name").ifBlank { "A classmate" } + " challenged you", style = MaterialTheme.typography.titleLarge)
                    Text("View duels")
                }
            }
        }
    }
    rows.forEach { row ->
        val message = row.isMessage()
        val ref = row.field("ref")
        val label = when {
            message && row.activeNotice() -> "Unread · Teacher message"
            message -> "Teacher message · Read"
            row.field("kind") == "announcement" -> "Announcement"
            else -> "Reminder"
        }
        GamePanel(tone = if (message && row.activeNotice()) Tone.Gold else Tone.Paper) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(row.field("title"), style = MaterialTheme.typography.titleLarge)
            val date = shortDay(row.field("event_date").ifBlank { row.field("created_at") })
            if (date.isNotBlank()) Text(date, style = MaterialTheme.typography.bodySmall)
            if (row.optBoolean("needs_attention")) Text(row.field("attention_reason").ifBlank { "Needs attention" }, style = MaterialTheme.typography.titleSmall)
            if (row.field("body").isNotBlank()) Text(row.field("body"), style = MaterialTheme.typography.bodyLarge)
            val type = row.field("linked_type")
            if (type in setOf("score","attempt","weekly_test") && row.field("linked_id").isNotBlank())
                GameButton({ model.showLinked(row) }, enabled = !model.busy, tone = Tone.Sea) {
                    Text(if (type == "weekly_test") "View linked test" else "View linked score")
                }
            else if (row.field("link").substringBefore('?') == "/pages/weekly-test.html" || row.field("kind") == "weekly_test")
                GameButton({ model.loadWeekly() }, enabled = !model.busy, tone = Tone.Sea) { Text("Open weekly tests") }
            if (message && row.activeNotice() && ref.startsWith("msg:"))
                GameLink("Mark as read", { model.acknowledge(row) }, enabled = !model.busy)
            if (!message && ref.isNotBlank()) GameLink("Dismiss", { dismiss = row }, enabled = !model.busy)
        }
    }
    dismiss?.let { row ->
        GameConfirm("Dismiss this notification?", row.field("title"), "Dismiss", "Cancel", { dismiss = null; model.acknowledge(row) }, { dismiss = null }, !model.busy)
    }
    model.linkedDetail?.let { detail ->
        AlertDialog(onDismissRequest = { model.linkedDetail = null }, title = { Text("Linked record") },
            text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { GameButton({ model.linkedDetail = null }, tone = Tone.Sea) { Text("Done") } })
    }
}
