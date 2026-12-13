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
import java.text.SimpleDateFormat
import java.util.*

@Composable
internal fun HomeworkPanel(model: StagingModel, items: List<Assignment>?) {
    var history by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Assignment?>(null) }
    GameHeading("Homework", trailing = items?.count { !it.done && !it.pending }?.takeIf { it > 0 }?.let { "$it to do" })
    if (items == null) {
        GamePanel(tone = Tone.Sand) { Text("Homework didn’t load. Trying again automatically.") }
        return
    }
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    }.format(Date())
    val visible = items.filter { history || !it.done || it.row.field("assigned_date") == today }
    if (visible.isEmpty()) GamePanel { Text("No homework due.", style = MaterialTheme.typography.titleMedium) }
    visible.forEach { item ->
        GamePanel(spacing = 6.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (item.done) CheckArt(Modifier.size(40.dp)) else ScrollArt(Modifier.size(40.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(when {
                        item.done -> "Completed"
                        item.pending -> "Waiting for your teacher to check"
                        else -> "${item.count} of ${item.required} done"
                    }, item.row.field("due_date").takeIf { it.isNotEmpty() }?.let { "Due ${shortDay(it)}" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
                if (!item.done && !item.pending) {
                    if (item.paper) GameButton({ confirm = item }, enabled = !model.busy, tone = Tone.Leaf) { Text("Hand in") }
                    else if (item.mode != null) GameButton({ model.startAssignment(item) }, enabled = !model.busy, tone = Tone.Leaf) { Text("Start") }
                }
            }
            item.row.field("instructions").takeIf { it.isNotEmpty() }?.let { Text(it) }
        }
    }
    Text("Homework doesn’t change your daily streak.", style = MaterialTheme.typography.bodySmall)
    if (items.size > visible.size || history) GameLink(if (history) "Show current homework" else "Show finished homework", { history = !history })
    confirm?.let { item ->
        GameConfirm("Hand in to your teacher?", "Only hand in “${item.title}” if you have finished it. Your teacher will check it.", "Hand in", "Cancel",
            { confirm = null; model.submitPaper(item) }, { confirm = null }, !model.busy, Tone.Leaf)
    }
}
