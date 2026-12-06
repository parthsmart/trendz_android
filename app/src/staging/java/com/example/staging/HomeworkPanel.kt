package com.example.staging

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

@Composable
internal fun HomeworkPanel(model: StagingModel, items: List<Assignment>?) {
    var history by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Assignment?>(null) }
    Text("Homework", style = MaterialTheme.typography.titleLarge)
    Text("Homework is separate from your daily streak.", style = MaterialTheme.typography.bodySmall)
    if (items == null) {
        Text("Homework unavailable. Retrying automatically.")
        return
    }
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    }.format(Date())
    val visible = items.filter { history || !it.done || it.row.field("assigned_date") == today }
    if (visible.isEmpty()) Text("No homework due.")
    visible.forEach { item ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                item.row.field("instructions").takeIf { it.isNotEmpty() }?.let { Text(it) }
                item.row.field("due_date").takeIf { it.isNotEmpty() }?.let { Text("Due $it") }
                Text(when {
                    item.done -> "Completed"
                    item.pending -> "Awaiting teacher review"
                    else -> "${item.count} of ${item.required} completed"
                })
                if (!item.done && !item.pending) {
                    if (item.paper) Button({ confirm = item }, enabled = !model.busy) { Text("Submit for review") }
                    else if (item.mode != null) Button({ model.startAssignment(item) }, enabled = !model.busy) { Text("Start homework") }
                }
            }
        }
    }
    if (items.size > visible.size || history) TextButton({ history = !history }) {
        Text(if (history) "Show current homework" else "Homework history")
    }
    confirm?.let { item ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Submit for teacher review?") },
            text = { Text("Confirm you have finished “${item.title}”. Your teacher will check it.") },
            confirmButton = { Button({ confirm = null; model.submitPaper(item) }, enabled = !model.busy) { Text("Submit") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
}
