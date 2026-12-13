package com.example.staging

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// ---------------------------------------------------------------------------
// Pure rules (same as the website's shared/fees.js, account.js and studentLiveClassesView.js)
// ---------------------------------------------------------------------------

internal data class FeeState(val key: String, val paidUntil: String?, val renewalPending: Boolean = false, val reason: String = "")

/** Paid (until a date), Pending check, Rejected or Due, from the student's own claims. */
internal fun feeState(claims: List<JSONObject>, today: String): FeeState {
    val list = claims.sortedByDescending { it.field("created_at") }
    val paidUntil = list.filter { it.field("status") == "approved" && it.field("paid_until").isNotBlank() }
        .map { it.field("paid_until") }.maxOrNull()
    val pending = list.any { it.field("status") == "pending" }
    val last = list.firstOrNull()
    return when {
        paidUntil != null && paidUntil >= today -> FeeState("paid", paidUntil, pending)
        pending -> FeeState("pending", paidUntil)
        last?.field("status") == "rejected" -> FeeState("rejected", paidUntil, reason = last.field("reject_reason"))
        else -> FeeState("due", paidUntil)
    }
}

internal fun feeLabel(state: FeeState) = when (state.key) {
    "paid" -> "Paid until ${shortDay(state.paidUntil.orEmpty())}"
    "pending" -> "Pending check"
    "rejected" -> if (state.reason.isBlank()) "Rejected" else "Rejected: ${state.reason}"
    else -> "Due"
}

/** "₹12,000" with Indian digit grouping. */
internal fun rupees(amount: Double): String {
    if (!amount.isFinite()) return "—"
    val whole = amount.toLong()
    val digits = whole.toString()
    val grouped = if (digits.length <= 3) digits else {
        val head = digits.dropLast(3)
        head.reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
    }
    val paise = Math.round((amount - whole) * 100)
    return "₹" + grouped + if (paise > 0) ".%02d".format(paise) else ""
}

private val india: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

internal fun indiaToday(now: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply { timeZone = india }.format(now)

/** Epoch millis for a Postgres timestamp such as 2026-12-13T10:00:00.123+00:00, or null. */
internal fun parseMoment(raw: String): Long? {
    val m = Regex("""^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2}(?::\d{2})?)(?:\.\d+)?(Z|[+-]\d{2}(?::?\d{2})?)?$""").find(raw.trim()) ?: return null
    val (day, time, zone) = m.destructured
    val seconds = if (time.length == 5) "$time:00" else time
    val offset = when {
        zone.isEmpty() || zone == "Z" -> "+00:00"
        zone.length == 3 -> "$zone:00"
        zone.length == 5 -> zone.take(3) + ":" + zone.takeLast(2)
        else -> zone
    }
    return runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ENGLISH).parse("${day}T$seconds$offset")?.time }.getOrNull()
}

/** Students can open the room this many minutes before the start. */
internal const val JOIN_OPENS_BEFORE_MIN = 15

/** live, starting, soon, upcoming or past: the website's classifyClass. */
internal fun classState(cls: JSONObject, now: Long): String {
    val status = cls.field("status")
    val provider = cls.field("provider_status")
    if (status == "ended" || status == "cancelled" || provider == "ended" || provider == "completed") return "past"
    if (status == "live") return "live"
    val start = parseMoment(cls.field("scheduled_start_time")) ?: return "upcoming"
    val minutes = cls.optInt("duration_minutes").takeIf { it > 0 } ?: 60
    return when {
        now >= start + minutes * 60_000L -> "past"
        now >= start || status == "waiting" -> "starting"
        start - now <= JOIN_OPENS_BEFORE_MIN * 60_000L -> "soon"
        else -> "upcoming"
    }
}

internal fun canJoin(state: String) = state == "live" || state == "starting" || state == "soon"

/** "in 2 h 5 min", "in 3 days" or "now". */
internal fun countdown(start: Long, now: Long): String {
    val minutes = ((start - now) / 60_000L).toInt()
    return when {
        minutes <= 0 -> "now"
        minutes < 60 -> "in $minutes min"
        minutes < 24 * 60 -> "in ${minutes / 60} h" + if (minutes % 60 > 0) " ${minutes % 60} min" else ""
        else -> (minutes / (24 * 60)).let { if (it == 1) "tomorrow" else "in $it days" }
    }
}

internal fun classWhen(start: Long?, now: Long): String {
    if (start == null) return "Time to be announced"
    val day = indiaToday(start)
    val label = when (day) {
        indiaToday(now) -> "Today"
        indiaToday(now + 86_400_000L) -> "Tomorrow"
        indiaToday(now - 86_400_000L) -> "Yesterday"
        else -> SimpleDateFormat("EEE d MMM", Locale.ENGLISH).apply { timeZone = india }.format(start)
    }
    return label + ", " + SimpleDateFormat("h:mm a", Locale.ENGLISH).apply { timeZone = india }.format(start)
}

internal data class AccessRow(val name: String, val state: String, val text: String)

private fun JSONObject?.count(key: String): Int {
    if (this == null) return 0
    optJSONArray(key)?.let { return it.length() }
    return optJSONObject(key)?.let { map -> map.keys().asSequence().count { map.optJSONObject(it)?.opt("allowed") != false } } ?: 0
}

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** One line per practice area, as the website's Account page lists it. */
internal fun accessRows(settings: JSONObject?): List<AccessRow> {
    val s = settings ?: JSONObject()
    fun area(name: String, key: String, field: String, one: String, many: String, all: String): AccessRow {
        val rule = s.optJSONObject(key)
        val n = rule.count(field)
        return when {
            rule?.opt("allowed") == false -> AccessRow(name, "none", "Not open yet")
            rule?.opt("all") == true -> AccessRow(name, "full", all)
            n > 0 -> AccessRow(name, "some", plural(n, one, many))
            else -> AccessRow(name, "none", "Not open yet")
        }
    }
    val flash = s.optJSONObject("flash")?.opt("allowed") != false
    val memoriad = s.optJSONObject("memoriad")
    val modules = memoriad.count("modules")
    return listOf(
        area("Basics", "basics", "categories", "category", "categories", "All categories"),
        AccessRow("Flash Anzan", if (flash) "full" else "none", if (flash) "Every speed your level allows" else "Not open yet"),
        area("Elements", "elements", "drills", "drill", "drills", "All drills"),
        when {
            memoriad?.opt("all") == true -> AccessRow("Memoriad", "full", "All modules")
            modules > 0 -> AccessRow("Memoriad", "some", "$modules of 4 modules")
            else -> AccessRow("Memoriad", "none", "Not open yet")
        },
        area("Jr.MCWC", "main_round", "categories", "category", "categories", "All categories"),
    )
}

// ---------------------------------------------------------------------------
// Me tab: the way into the account pages
// ---------------------------------------------------------------------------

@Composable
internal fun MoreForMe(model: StagingModel, flags: JSONObject) {
    val feesOn = flags.optBoolean("fees_on")
    GameHeading("More for you")
    GamePanel(padding = PaddingValues(6.dp), spacing = 0.dp) {
        if (flags.optBoolean("progress_on")) MoreRow(Icons.Rounded.Insights, "Progress", "Score sheet, attendance and resources", !model.busy) {
            model.openSite("Progress", "/pages/progress.html")
        }
        if (flags.optBoolean("skills_on")) MoreRow(Icons.Rounded.Healing, "Fix my weak spots", "Short drills on what you miss most", !model.busy) {
            model.openSite("Fix my weak spots", "/pages/skills.html")
        }
        MoreRow(Icons.Rounded.Videocam, "Live classes", "Join your teacher’s class", !model.busy) { model.playerPage(PlayerTab.Classes) }
        if (feesOn) MoreRow(Icons.Rounded.CurrencyRupee, "Fees", "See if your fee is paid", !model.busy) { model.playerPage(PlayerTab.Fees) }
        MoreRow(Icons.Rounded.ManageAccounts, "Account", "Your details, sounds and sign out", !model.busy) { model.playerPage(PlayerTab.Account) }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, detail: String, enabled: Boolean, open: () -> Unit) {
    Surface(open, Modifier.fillMaxWidth(), enabled, shape = RoundedCornerShape(14.dp), color = Color.Transparent, contentColor = Play.Ink) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Play.Sand), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(24.dp), tint = Play.Sea)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(22.dp), tint = Play.InkSoft)
        }
    }
}

/** Loads [load] once per refresh and shows loading and error states around [content]. */
@Composable
private fun <T> Loaded(title: String, model: StagingModel, load: suspend () -> T, content: @Composable (T) -> Unit) {
    BackHandler { model.playerPage(PlayerTab.Profile) }
    var retry by remember { mutableIntStateOf(0) }
    var data by remember(retry) { mutableStateOf<T?>(null) }
    var failed by remember(retry) { mutableStateOf("") }
    LaunchedEffect(retry) {
        try { data = load() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = e.message.orEmpty().ifBlank { "Check your internet and try again." } }
    }
    GameTitleBar(title, { model.playerPage(PlayerTab.Profile) }, !model.busy, refresh = { retry++ }, refreshEnabled = data != null || failed.isNotEmpty())
    val current = data
    when {
        failed.isNotEmpty() -> GameEmpty("This page didn’t load", failed) { GameButton({ retry++ }, tone = Tone.Leaf) { Text("Try again") } }
        current == null -> GameLoading()
        else -> content(current)
    }
}

// ---------------------------------------------------------------------------
// Account
// ---------------------------------------------------------------------------

@Composable
internal fun AccountScreen(model: StagingModel) = Loaded("Account", model, model::account) { data ->
    val context = LocalContext.current
    val p = data.getJSONObject("profile")
    val name = p.field("full_name").ifBlank { "Student" }
    val active = p.opt("active") != false
    GamePanel(tone = Tone.Night, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PlayerFace(name, 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(listOf(p.field("level"), p.field("student_code")).filter(String::isNotBlank).joinToString(" · "))
                GameTag(if (active) "Active" else "Paused", color = if (active) Play.Leaf else Play.Bead, ink = Color.White)
            }
        }
    }
    GamePanel(spacing = 0.dp) {
        Fact("Student ID", p.field("student_code").ifBlank { "—" })
        Fact("Level", p.field("level").ifBlank { "—" })
        Fact("Status", if (active) "Active" else "Paused, talk to your trainer")
        Fact("Leaderboard", if (p.opt("leaderboard_visible") == false) "Hidden by your trainer" else "Shown")
        Fact("Joined", parseMoment(p.field("created_at"))?.let {
            SimpleDateFormat("MMM yyyy", Locale.ENGLISH).apply { timeZone = india }.format(it)
        } ?: "—", last = true)
    }

    val access = data.optJSONObject("access")
    GameHeading("What you can practise")
    GamePanel(spacing = 10.dp) {
        if (access == null || access.opt("ok") != true) Text("Your practice access didn’t load. Tap refresh to try again.")
        else {
            Text(if (access.optBoolean("has_override")) "Set for you by your trainer" else "Set for ${access.field("level").ifBlank { "your level" }}",
                style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            accessRows(access.optJSONObject("settings")).forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(when (row.state) { "full" -> Icons.Rounded.CheckCircle; "some" -> Icons.Rounded.Adjust; else -> Icons.Rounded.Lock },
                        null, Modifier.size(24.dp), tint = when (row.state) { "full" -> Play.Leaf; "some" -> Play.GoldInk; else -> Play.InkSoft })
                    Column(Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.titleMedium)
                        Text(row.text, style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                    }
                    Text(when (row.state) { "full" -> "Open"; "some" -> "Some"; else -> "Locked" }, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    GameHeading("Sounds")
    var on by remember { mutableStateOf(!GameSounds.muted(context)) }
    GamePanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Game sounds", style = MaterialTheme.typography.titleMedium)
                Text("Taps, right answers and rewards", style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
            }
            Switch(on, { on = it; GameSounds.setMuted(context, !it) })
        }
    }
    Text("To change your password or your details, ask your teacher.", color = Play.Quiet, style = MaterialTheme.typography.bodySmall)
    GameButton(model::signOut, Modifier.fillMaxWidth(), enabled = !model.busy, tone = Tone.Sand) {
        Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)); Text("Sign out")
    }
    PrivacyLink()
}

@Composable
private fun Fact(label: String, value: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Play.InkSoft)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
    if (!last) HorizontalDivider(color = Play.PaperLip.copy(alpha = .6f))
}

// ---------------------------------------------------------------------------
// Fees: status and history here, payment on the website (decided 2026-12-13)
// ---------------------------------------------------------------------------

@Composable
internal fun FeesScreen(model: StagingModel) = Loaded("Fees", model, model::fees) { data ->
    val context = LocalContext.current
    val settings = data.optJSONObject("settings") ?: JSONObject()
    val claims = data.optJSONArray("claims")?.records().orEmpty()
    val state = feeState(claims, indiaToday())
    val amount = settings.optDouble("annual_amount")
    GamePanel(tone = when (state.key) { "paid" -> Tone.Leaf; "pending" -> Tone.Sea; else -> Tone.Paper }, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Fee status", style = MaterialTheme.typography.titleMedium)
                Text(feeLabel(state), style = MaterialTheme.typography.headlineSmall)
            }
            if (amount.isFinite()) Column(horizontalAlignment = Alignment.End) {
                Text(rupees(amount), style = MaterialTheme.typography.titleLarge)
                Text("per year", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(when (state.key) {
            "paid" -> if (state.renewalPending) "Thank you! Your renewal payment is waiting for the centre to check it." else "Thank you! Your fee is paid."
            "pending" -> "We have your payment details. It’s confirmed after the centre checks it."
            "rejected" -> "The centre couldn’t confirm your last payment. Check the reason, then pay or send the details again."
            else -> "The yearly fee is due. You can still practise as normal."
        })
    }
    val renewSoon = state.key == "paid" && !state.renewalPending && state.paidUntil.orEmpty() < indiaToday(System.currentTimeMillis() + 30L * 86_400_000L)
    if (state.key == "due" || state.key == "rejected" || renewSoon) {
        if (settings.opt("configured") != true) GamePanel {
            Text("Online fee payment isn’t set up yet. Your centre will share the details soon.")
        } else GamePanel(spacing = 10.dp) {
            Text("Paying the fee", style = MaterialTheme.typography.titleLarge)
            Text("Fees are paid on the Trendz website with any UPI app. Ask a parent to open it and sign in with your student ID.",
                color = Play.InkSoft)
            GameButton({
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${Backend.api}/pages/fees.html"))) }
            }, Modifier.fillMaxWidth(), tone = Tone.Leaf) {
                Text("Open the fees page"); Spacer(Modifier.width(8.dp)); Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(20.dp))
            }
        }
    }
    GameHeading("Your payments")
    if (claims.isEmpty()) GameEmpty("No payments yet", "Payments sent from the website show up here.")
    else GamePanel(spacing = 0.dp) {
        claims.sortedByDescending { it.field("created_at") }.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val status = c.field("status")
                Icon(when (status) { "approved" -> Icons.Rounded.CheckCircle; "rejected" -> Icons.Rounded.Cancel; else -> Icons.Rounded.Schedule },
                    null, Modifier.size(24.dp), tint = when (status) { "approved" -> Play.Leaf; "rejected" -> Play.Bead; else -> Play.Sea })
                Column(Modifier.weight(1f)) {
                    Text("${rupees(c.optDouble("amount"))} · paid ${shortDay(c.field("paid_on"))}", style = MaterialTheme.typography.titleSmall)
                    Text(when (status) {
                        "approved" -> "Approved · paid until ${shortDay(c.field("paid_until"))}"
                        "rejected" -> "Rejected" + c.field("reject_reason").takeIf(String::isNotBlank)?.let { ": $it" }.orEmpty()
                        else -> "Waiting for the centre to check"
                    } + if (c.field("method") == "cash") " · cash" else "", style = MaterialTheme.typography.bodySmall, color = Play.InkSoft)
                }
            }
            if (i < claims.size - 1) HorizontalDivider(color = Play.PaperLip.copy(alpha = .6f))
        }
    }
}

// ---------------------------------------------------------------------------
// Live classes
// ---------------------------------------------------------------------------

@Composable
internal fun ClassesScreen(model: StagingModel) {
    // Refetch every 30 seconds, like the website, so a class that goes live shows up.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var classes by remember { mutableStateOf<List<JSONObject>?>(null) }
    LaunchedEffect(tick) {
        now = System.currentTimeMillis()
        if (tick > 0) runCatching { classes = model.liveClasses() }
    }
    Loaded("Live classes", model, { model.liveClasses().also { classes = it } }) { first ->
        val list = (classes ?: first).filter { it.field("status") != "cancelled" }
        val items = list.map { it to classState(it, now) }
        val live = items.filter { canJoin(it.second) }.sortedBy { parseMoment(it.first.field("scheduled_start_time")) ?: 0 }
        val upcoming = items.filter { it.second == "upcoming" }.sortedBy { parseMoment(it.first.field("scheduled_start_time")) ?: Long.MAX_VALUE }
        val past = items.filter { it.second == "past" }.sortedByDescending { parseMoment(it.first.field("scheduled_start_time")) ?: 0 }
        var allPast by rememberSaveable { mutableStateOf(false) }

        GameHeading("Happening now", trailing = live.size.takeIf { it > 0 }?.toString())
        if (live.isEmpty()) GamePanel {
            Text("No class is running right now." + (upcoming.firstOrNull()?.first?.let { parseMoment(it.field("scheduled_start_time")) }
                ?.let { " Your next class starts ${countdown(it, now)}." } ?: ""))
        }
        live.forEach { (cls, state) -> ClassCard(cls, state, now, !model.busy) {
            model.openSite(cls.field("title").ifBlank { "Live class" }, "/pages/live-room.html?classId=" + Uri.encode(cls.field("id")))
        } }

        GameHeading("Coming up", trailing = upcoming.size.takeIf { it > 0 }?.toString())
        if (upcoming.isEmpty()) GameEmpty("No classes scheduled yet", "New classes from your teacher will show up here.")
        upcoming.forEach { (cls, state) -> ClassCard(cls, state, now, false) {} }

        if (past.isNotEmpty()) {
            GameHeading("Past classes", trailing = past.size.toString())
            past.take(if (allPast) 20 else 5).forEach { (cls, state) -> ClassCard(cls, state, now, false) {} }
            if (past.size > 5) GameLink(if (allPast) "Show fewer" else "Show all past classes", { allPast = !allPast })
        }
    }
}

@Composable
private fun ClassCard(cls: JSONObject, state: String, now: Long, enabled: Boolean, join: () -> Unit) {
    val start = parseMoment(cls.field("scheduled_start_time"))
    val missed = state == "past" && cls.field("status") != "ended" && cls.field("provider_status") != "completed"
    GamePanel(tone = when (state) { "live" -> Tone.Leaf; "past" -> Tone.Sand; else -> Tone.Paper }, spacing = 6.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(classWhen(start, now), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            GameTag(when (state) {
                "live" -> "Live now"; "starting" -> "Starting"; "soon" -> "Starting soon"
                "upcoming" -> start?.let { countdown(it, now).replaceFirstChar(Char::uppercase) } ?: "Upcoming"
                else -> if (missed) "Didn’t go live" else "Ended"
            }, color = if (state == "live") Play.Gold else Tone.Night.face, ink = if (state == "live") Play.Ink else Color.White)
        }
        Text(cls.field("title").ifBlank { "Abacus live class" }, style = MaterialTheme.typography.titleLarge)
        Text(listOfNotNull("Teacher: " + cls.field("teacher_name").ifBlank { "Your teacher" },
            "${cls.optInt("duration_minutes").takeIf { it > 0 } ?: 60} min",
            cls.field("target_level").takeIf(String::isNotBlank)?.let { "Level $it" }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall)
        if (canJoin(state)) GameButton(join, Modifier.fillMaxWidth(), enabled = enabled, tone = if (state == "live") Tone.Gold else Tone.Bead, big = true) {
            Icon(Icons.Rounded.Videocam, null, Modifier.size(26.dp)); Spacer(Modifier.width(10.dp))
            Text(if (state == "starting") "Join, teacher is getting ready" else "Join class")
        } else if (state == "upcoming") Text("You can join $JOIN_OPENS_BEFORE_MIN minutes before it starts.", style = MaterialTheme.typography.bodySmall)
    }
}
