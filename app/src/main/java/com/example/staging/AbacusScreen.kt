package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.random.Random

// Same practice as the website's virtual abacus (shared/abacus.js). Nothing is saved to the server.

internal enum class AbacusMode(val title: String) { Free("Free play"), Set("Set the number"), Solve("Solve"), Anzan("Anzan") }

internal data class AbacusSum(val rows: List<Int>, val answer: Int)

/** KA-1, KA-2 or KA-3 from the student's level; anything else practises like KA-1. */
internal fun kaLevel(level: String?): Int =
    when (level.orEmpty().lowercase().replace(Regex("[^a-z0-9]"), "")) { "ka2" -> 2; "ka3" -> 3; else -> 1 }

/** Rows of 1- or 2-digit numbers; the running total never goes below zero. */
internal fun abacusSum(ka: Int, random: Random = Random.Default): AbacusSum {
    val (minRows, maxRows, twoDigits, subtract) = when (ka) {
        2 -> listOf(3, 4, 0, 40)
        3 -> listOf(3, 4, 1, 40)
        else -> listOf(2, 3, 0, 30)
    }
    val lo = if (twoDigits == 1) 10 else 1
    val hi = if (twoDigits == 1) 99 else 9
    val rows = mutableListOf<Int>()
    var total = 0
    repeat(random.nextInt(minRows, maxRows + 1)) { i ->
        var n = random.nextInt(lo, hi + 1)
        if (i > 0 && total > lo && random.nextInt(100) < subtract) n = -random.nextInt(lo, minOf(hi, total) + 1)
        rows += n
        total += n
    }
    return AbacusSum(rows, total)
}

/** A number to set: up to 2 digits for KA-1 and KA-2, up to 4 digits otherwise. */
internal fun targetNumber(ka: Int, young: Boolean, random: Random = Random.Default): Int {
    val digits = random.nextInt(1, (if (young && ka < 3) 2 else 4) + 1)
    return if (digits == 1) random.nextInt(0, 10) else random.nextInt(pow10(digits - 1), pow10(digits))
}

private fun pow10(n: Int) = (1..n).fold(1) { acc, _ -> acc * 10 }

internal fun sumText(rows: List<Int>) =
    rows.mapIndexed { i, n -> if (i == 0) "$n" else if (n < 0) "− ${-n}" else "+ $n" }.joinToString(" ")

/** How visible the abacus is for Anzan question [index]: it fades away over [fadeOver] questions. */
internal fun anzanOpacity(index: Int, fadeOver: Int = 6): Float =
    if (index >= fadeOver) 0f else 1f - index.toFloat() / fadeOver

@Composable
internal fun AbacusScreen(model: StagingModel) {
    BackHandler { model.playerPage(null) }
    val feel = rememberGameFeel()
    val level = model.dashboard?.level
    val ka = kaLevel(level)
    val young = level.orEmpty().lowercase().replace(Regex("[^a-z0-9]"), "").startsWith("ka")
    var mode by rememberSaveable { mutableStateOf(AbacusMode.Free) }
    val digits = remember { mutableStateListOf(0, 0, 0, 0, 0) }
    var target by remember { mutableIntStateOf(0) }
    var sum by remember { mutableStateOf(AbacusSum(emptyList(), 0)) }
    var anzanIndex by rememberSaveable { mutableIntStateOf(0) }
    var solved by rememberSaveable { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf("" to false) }
    var typed by remember { mutableStateOf("") }
    var next by remember { mutableIntStateOf(0) }
    val value = digits.fold(0) { acc, d -> acc * 10 + d }

    fun newTask() {
        for (i in digits.indices) digits[i] = 0
        typed = ""
        feedback = "" to false
        target = targetNumber(ka, young)
        sum = abacusSum(ka)
    }
    LaunchedEffect(mode) { anzanIndex = 0; newTask() }
    LaunchedEffect(next) { if (next > 0) { delay(1200); newTask() } }

    fun right(text: String) {
        solved++
        feedback = text to true
        feel.play(Fx.Correct)
        next++
    }
    fun check() {
        val answer = if (mode == AbacusMode.Set) target else sum.answer
        if (value == answer) right("Right! The abacus shows $value.")
        else { feedback = "The abacus shows $value. Try again." to false; feel.play(Fx.Wrong) }
    }
    fun checkAnzan() {
        val n = typed.trim().toIntOrNull() ?: return
        if (n == sum.answer) { anzanIndex++; right("Right! ${sumText(sum.rows)} = ${sum.answer}") }
        else { feedback = "Not quite. The answer is ${sum.answer}. Here’s another one." to false; feel.play(Fx.Wrong); next++ }
    }

    GameTitleBar("Abacus", { model.playerPage(null) }, extra = { if (solved > 0) GameTag("$solved solved") })
    GameChoices(AbacusMode.entries.map { it to it.title }, mode, tone = Tone.Brass) { mode = it }
    GamePanel(tone = Tone.Night, spacing = 4.dp) {
        Text(when (mode) {
            AbacusMode.Free -> "Move the beads and watch the number."
            AbacusMode.Set -> "Set this number"
            AbacusMode.Solve -> "Work it out on the abacus (KA-$ka)"
            AbacusMode.Anzan -> anzanOpacity(anzanIndex).let {
                if (it > 0f) "Question ${anzanIndex + 1}. The abacus fades as you go." else "Question ${anzanIndex + 1}. Abacus in your head!"
            }
        }, style = MaterialTheme.typography.titleMedium)
        if (mode != AbacusMode.Free) Text(when (mode) {
            AbacusMode.Set -> "$target"
            else -> "${sumText(sum.rows)} = ?"
        }, style = numberStyle(MaterialTheme.typography.displaySmall.fontSize))
    }
    val shown by animateFloatAsState(if (mode == AbacusMode.Anzan) anzanOpacity(anzanIndex) else 1f, label = "fade")
    Column(Modifier.alpha(shown), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Soroban(digits, Modifier.fillMaxWidth().height(236.dp), "Abacus showing $value. Tap beads to change it.") { rod, bead ->
            if (mode == AbacusMode.Anzan && shown == 0f) return@Soroban
            digits[rod] = pushBead(digits[rod], bead)
            feel.play(Fx.Tap)
        }
        if (mode == AbacusMode.Free || mode == AbacusMode.Solve) RodNumbers(digits)
    }
    if (feedback.first.isNotBlank()) Text(feedback.first, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (feedback.second) Play.Gold else Play.Coral, style = MaterialTheme.typography.titleMedium)
    when (mode) {
        AbacusMode.Free -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameButton({ for (i in digits.indices) digits[i] = 0 }, Modifier.weight(1f), tone = Tone.Sand) { Text("Clear") }
        }
        AbacusMode.Set, AbacusMode.Solve -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameButton({ for (i in digits.indices) digits[i] = 0 }, Modifier.weight(1f), tone = Tone.Sand) { Text("Clear") }
            GameButton(::check, Modifier.weight(2f), tone = Tone.Leaf, fx = null) { Text("Check") }
        }
        AbacusMode.Anzan -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(typed, { typed = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f), singleLine = true,
                label = { Text("Your answer") }, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { checkAnzan() }))
            GameButton(::checkAnzan, Modifier.align(androidx.compose.ui.Alignment.CenterVertically), enabled = typed.isNotBlank(),
                tone = Tone.Leaf, fx = null) { Text("Check") }
        }
    }
    Text("Practice only: nothing here changes your scores.", color = Play.Quiet, style = MaterialTheme.typography.bodySmall)
}
