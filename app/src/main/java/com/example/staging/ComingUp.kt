package com.example.staging

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.delay
import org.json.JSONObject

/** What a "coming up" line is about. The order here is the order of urgency among equal ones. */
internal enum class Due { CLASS, TEST, HOMEWORK, REMINDER }

internal data class ComingItem(
    val kind: Due,
    val title: String,
    val detail: String,
    val tag: String,
    /** Lower comes first. */
    val rank: Int,
    val row: JSONObject? = null,
    val homework: Assignment? = null,
    /** A class that can be joined this minute. */
    val join: Boolean = false,
)

/** Today in India, the calendar the centre runs on. */
internal fun indiaDay(now: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date(now))

/** Whole days from [today] to [day], both "yyyy-MM-dd"; null when either can't be read. */
internal fun daysUntil(day: String, today: String): Int? {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
    fun millis(value: String) = runCatching { format.parse(value.take(10))?.time }.getOrNull()
    val to = millis(day) ?: return null
    val from = millis(today) ?: return null
    return Math.round((to - from) / 86_400_000.0).toInt()
}

internal fun dayTag(days: Int?): String = when {
    days == null -> "Soon"
    days <= 0 -> "Today"
    days == 1 -> "Tomorrow"
    days <= 7 -> "In $days days"
    else -> "Later"
}

/** True once every section of an online test is in, the same rule the website's home uses. */
internal fun testDone(test: JSONObject): Boolean {
    if (!test.field("type").equals("online", true)) return false
    val sections = test.optJSONArray("sections")?.records().orEmpty()
    return sections.isNotEmpty() && sections.all {
        it.field("attempt") == "submitted" || (!it.isNull("correct") && it.optInt("total") > 0)
    }
}

/** Everything with a date, most urgent first: a class you can join, today's work, then what's later. */
internal fun comingUp(
    classes: List<JSONObject>,
    tests: List<JSONObject>,
    homework: List<Assignment>,
    reminders: List<JSONObject>,
    now: Long,
): List<ComingItem> {
    val today = indiaDay(now)
    val items = mutableListOf<ComingItem>()

    classes.forEach { cls ->
        if (cls.field("status") == "cancelled") return@forEach
        val state = classState(cls, now)
        if (state == "past") return@forEach
        val start = parseMoment(cls.field("scheduled_start_time"))
        val days = start?.let { daysUntil(indiaDay(it), today) }
        val join = canJoin(state)
        items += ComingItem(Due.CLASS, cls.field("title").ifBlank { "Abacus live class" },
            "Live class · " + classWhen(start, now),
            when { state == "live" -> "Live now"; join -> "Join"; else -> dayTag(days) },
            when { join -> 0; days == 0 -> 30; else -> 60 + (days ?: 30) }, cls, join = join)
    }

    tests.forEach { test ->
        val state = test.field("state").lowercase()
        val days = daysUntil(test.field("test_date"), today)
        val title = test.field("title").ifBlank { "Weekly test" }
        if (state == "open" || state == "today") {
            if (!testDone(test)) items += ComingItem(Due.TEST, title,
                if (test.field("type") == "online") "Weekly test · open now" else "Weekly test · with your trainer",
                "Today", 10, test)
        } else if (state == "upcoming") {
            items += ComingItem(Due.TEST, title, "Weekly test · " + shortDay(test.field("test_date")),
                dayTag(days), 60 + (days ?: 30), test)
        }
    }

    homework.forEach { task ->
        if (task.done || task.pending) return@forEach
        val day = task.row.field("due_date")
        val days = daysUntil(day, today)
        if (days == null || days < 0) return@forEach
        items += ComingItem(Due.HOMEWORK, task.title, "Homework · due " + shortDay(day),
            dayTag(days), if (days == 0) 20 else 60 + days, task.row, task)
    }

    reminders.filter { !it.isMessage() && it.field("title").isNotBlank() }.take(3).forEach { note ->
        val day = note.field("event_date")
        val days = daysUntil(day, today)
        if (days != null && days < 0) return@forEach
        items += ComingItem(Due.REMINDER, note.field("title"),
            if (days == null) "Reminder" else "Reminder · " + shortDay(day),
            if (days == null) "New" else dayTag(days), 100 + (days ?: 30), note)
    }

    return items.sortedWith(compareBy({ it.rank }, { it.kind.ordinal }))
}

/** One slot under Play for the most urgent thing, so home doesn't grow a card for every kind of news. */
@Composable
internal fun NextUpPanel(model: StagingModel, home: StudentHome) {
    // The clock ticks on the phone only, so "Join" appears on time without asking the server again.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val items = comingUp(home.classes, home.tests, home.homework.orEmpty(),
        model.notices.filter { it.activeNotice() }, now)
    NextUpList(items, !model.busy) { item ->
        when (item.kind) {
            Due.CLASS -> if (item.join) model.openSite(item.title, "/pages/live-room.html?classId=" + android.net.Uri.encode(item.row!!.field("id")))
                else model.playerPage(PlayerTab.Classes)
            Due.TEST -> model.loadWeekly()
            Due.HOMEWORK -> item.homework?.let { if (it.mode != null) model.startAssignment(it) }
            Due.REMINDER -> model.openNotices()
        }
    }
}

/** Paper homework is handed in from the homework list further down, so its line isn't a button. */
private fun ComingItem.opens() = kind != Due.HOMEWORK || homework?.mode != null

@Composable
internal fun NextUpList(items: List<ComingItem>, enabled: Boolean, open: (ComingItem) -> Unit) {
    val first = items.firstOrNull() ?: return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rest = items.drop(1)
    GamePanel(Modifier.testTag("next_up"), tone = if (first.join) Tone.Leaf else Tone.Paper, spacing = 8.dp) {
        ComingRow(first, enabled, big = true, open)
        if (first.join) GameButton({ open(first) }, Modifier.fillMaxWidth(), enabled = enabled, tone = Tone.Gold, big = true) {
            Icon(Icons.Rounded.Videocam, null, Modifier.size(26.dp)); Spacer(Modifier.width(10.dp)); Text("Join class")
        }
        if (expanded) rest.take(8).forEach { ComingRow(it, enabled, big = false, open) }
        if (rest.isNotEmpty()) GameLink(if (expanded) "Show less" else "${rest.size} more coming up", { expanded = !expanded })
    }
}

@Composable
private fun ComingRow(item: ComingItem, enabled: Boolean, big: Boolean, open: (ComingItem) -> Unit) {
    val tap = if (item.opens()) Modifier.clickable(enabled, role = Role.Button) { open(item) } else Modifier
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(tap).heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DueArt(item.kind, Modifier.size(if (big) 40.dp else 28.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
            Text(item.detail, style = MaterialTheme.typography.bodySmall)
        }
        GameTag(item.tag, color = if (item.rank < 30) Play.Gold else Play.Sand, ink = Play.Ink)
    }
}

@Composable
private fun DueArt(kind: Due, modifier: Modifier) = when (kind) {
    Due.CLASS -> Icon(Icons.Rounded.Videocam, null, modifier, tint = LocalContentColor.current)
    Due.TEST -> ScrollArt(modifier)
    Due.HOMEWORK -> BeadRod(modifier)
    Due.REMINDER -> Icon(Icons.Rounded.Notifications, null, modifier, tint = LocalContentColor.current)
}
