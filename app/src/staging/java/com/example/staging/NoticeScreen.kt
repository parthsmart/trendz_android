package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ model.playerPage(null) }, enabled = !model.busy) { Text("← Home") }
        TextButton(model::openNotices, enabled = !model.busy) { Text("Refresh") }
    }
    Text("Notifications", style = MaterialTheme.typography.headlineMedium)
    val unread = model.notices.count { it.isMessage() && it.activeNotice() }
    Text("$unread unread teacher messages", style = MaterialTheme.typography.bodyMedium)
    TabRow(selectedTabIndex = tab) {
        listOf("All", "Messages", "Notices").forEachIndexed { i, label ->
            Tab(tab == i, { tab = i }, text = { Text(label) })
        }
    }
    if (model.noticeError) Text("Couldn’t update notifications. Refresh to try again.", color = MaterialTheme.colorScheme.error)
    val rows = model.notices.filter { tab == 0 || (tab == 1 && it.isMessage()) || (tab == 2 && it.field("kind") == "announcement") }
    val turns = if (tab == 0) model.inbox.filter { it.duelNotice() } else emptyList()
    if (rows.isEmpty() && turns.isEmpty() && !model.busy && !model.noticeError)
        Text(listOf("You’re all caught up.", "No teacher messages yet.", "No announcements yet.")[tab])
    turns.forEach { duel ->
        OutlinedButton({ model.playerPage(null); model.showInbox = true }, Modifier.fillMaxWidth(), enabled = !model.busy) {
            Text("⚔  " + duel.field("other_name").ifBlank { "A classmate" } + " challenged you · View duels")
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
            if (message && row.activeNotice()) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(row.field("title"), style = MaterialTheme.typography.titleLarge)
                val date = row.field("event_date").ifBlank { row.field("created_at") }.take(10)
                if (date.isNotBlank()) Text(date, style = MaterialTheme.typography.bodySmall)
                if (row.optBoolean("needs_attention")) Text(row.field("attention_reason").ifBlank { "Needs attention" },
                    color = MaterialTheme.colorScheme.error)
                if (row.field("body").isNotBlank()) Text(row.field("body"))
                val type = row.field("linked_type")
                if (type in setOf("score","attempt","weekly_test") && row.field("linked_id").isNotBlank())
                    Button({ model.showLinked(row) }, enabled = !model.busy) {
                        Text(if (type == "weekly_test") "View linked test" else "View linked score")
                    }
                else if (row.field("link").substringBefore('?') == "/pages/weekly-test.html" || row.field("kind") == "weekly_test")
                    Button({ model.loadWeekly() }, enabled = !model.busy) { Text("Open weekly tests") }
                if (message && row.activeNotice() && ref.startsWith("msg:"))
                    TextButton({ model.acknowledge(row) }, enabled = !model.busy) { Text("Mark as read") }
                if (!message && ref.isNotBlank()) TextButton({ dismiss = row }, enabled = !model.busy) { Text("Dismiss") }
            }
        }
    }
    dismiss?.let { row ->
        AlertDialog(onDismissRequest = { dismiss = null }, title = { Text("Dismiss this notification?") },
            text = { Text(row.field("title")) },
            confirmButton = { TextButton({ dismiss = null; model.acknowledge(row) }) { Text("Dismiss") } },
            dismissButton = { TextButton({ dismiss = null }) { Text("Cancel") } })
    }
    model.linkedDetail?.let { detail ->
        AlertDialog(onDismissRequest = { model.linkedDetail = null }, title = { Text("Linked record") },
            text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ model.linkedDetail = null }) { Text("Done") } })
    }
}
