package com.example.staging

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** Three stars for 90% and up, two for 70%, one for 40%. Only for show; scores come from the server. */
internal fun starsFor(correct: Int, total: Int): Int {
    if (total <= 0) return 0
    val percent = correct * 100 / total
    return when { percent >= 90 -> 3; percent >= 70 -> 2; percent >= 40 -> 1; else -> 0 }
}

internal fun clock(seconds: Int) = if (seconds < 60) "${seconds}s" else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** The layout of every timed game: controls on top, question in the middle, keypad in thumb reach. */
@Composable
internal fun PlayField(top: @Composable ColumnScope.() -> Unit, keys: @Composable ColumnScope.() -> Unit, stage: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // On its side the phone has no room for a board above the keys, so they sit next to each other.
        val wide = maxWidth > maxHeight && maxHeight < 480.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            top()
            if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center, content = stage)
                Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = keys)
            } else {
                Box(Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(), contentAlignment = Alignment.Center, content = stage)
                keys()
            }
        }
    }
}

/** Leave button, time tube and a score, across the top of a game. */
@Composable
internal fun PlayTop(leave: (() -> Unit)?, seconds: Int?, fraction: Float, score: String, scoreLabel: String, enabled: Boolean = true) {
    val hurry = seconds != null && seconds <= 10
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (leave != null) GameIconButton(Icons.Rounded.Close, "Leave", leave, enabled = enabled, tone = Tone.Night)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (seconds != null) SceneText(clock(seconds) + " left", style = MaterialTheme.typography.titleMedium, color = if (hurry) Play.Gold else Color.White)
            GameBar(fraction, color = if (hurry) Play.Coral else Play.Gold, track = Color(0x55000000), animate = seconds == null)
        }
        Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x66000000)).padding(horizontal = 14.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(score, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text(scoreLabel, color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Runs [content] with a quick pop every time [step] changes, and a shake every time [misses] goes up. */
@Composable
internal fun PopStage(step: Any, misses: Int = 0, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val pop = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(step) { pop.snapTo(.88f); pop.animateTo(1f, spring(.45f, 900f)) }
    LaunchedEffect(misses) {
        if (misses > 0) shake.animateTo(0f, keyframes { durationMillis = 320; 18f at 50; -16f at 110; 11f at 170; -7f at 230 })
    }
    Box(modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; translationX = shake.value * density }, contentAlignment = Alignment.Center, content = content)
}

/** The board a question is written on. Numbers are sized to fill it, so ten rows fit as well as two. */
@Composable
internal fun QuestionBoard(text: String? = null, rows: List<String>? = null, input: String, modifier: Modifier = Modifier, placeholder: String = "?") {
    Column(modifier.fillMaxHeight().chunky(Play.Paper, Play.PaperLip, 28.dp, 7.dp).padding(bottom = 7.dp).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            @Composable fun fit(lines: Int, chars: Int, limit: Dp) = with(density) {
                minOf(maxHeight / (lines * 1.36f), maxWidth / (max(chars, 1) * .62f), limit).toSp()
            }
            if (rows != null) {
                val longest = (rows.maxOfOrNull { it.trimStart('-').length } ?: 1) + 2
                val size = fit(rows.size, longest, 52.dp)
                Column(Modifier.width(IntrinsicSize.Max)) {
                    rows.forEachIndexed { i, value ->
                        Row(Modifier.fillMaxWidth().testTag("question_row_$i")) {
                            Text(if (value.startsWith("-")) "−" else if (i == rows.lastIndex) "+" else " ", style = numberStyle(size),
                                color = if (value.startsWith("-")) Play.Bead else Play.InkSoft)
                            Spacer(Modifier.weight(1f).defaultMinSize(minWidth = 10.dp))
                            Text(value.trimStart('-'), style = numberStyle(size), color = Play.Ink, softWrap = false)
                        }
                    }
                }
            } else {
                val words = text.orEmpty()
                // Long sums wrap; short ones are printed as large as the board allows.
                val lines = if (words.length > 18) (words.length + 13) / 14 else 1
                Text(words, style = numberStyle(fit(lines, if (lines == 1) words.length else 16, 62.dp)), color = Play.Ink, textAlign = TextAlign.Center)
            }
        }
        AnswerSlot(input, placeholder)
    }
}

@Composable
internal fun AnswerSlot(input: String, placeholder: String = "?", modifier: Modifier = Modifier) {
    val blink by rememberInfiniteTransition(label = "cursor").animateFloat(1f, .25f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "blink")
    Box(modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(16.dp)).background(Play.Sand).padding(horizontal = 14.dp, vertical = 6.dp)
        .testTag("answer_slot"), contentAlignment = Alignment.Center) {
        if (input.isEmpty()) Text(placeholder, Modifier.graphicsLayer { alpha = blink }, style = numberStyle(MaterialTheme.typography.displaySmall.fontSize), color = Play.InkSoft)
        else Text(input, style = numberStyle(MaterialTheme.typography.displaySmall.fontSize), color = Play.Ink, maxLines = 1)
    }
}

/** Number pad with big keys. GO grows to fill whatever the sign and skip keys leave free. */
@Composable
internal fun GameKeypad(canSubmit: Boolean, onDigit: (Int) -> Unit, onDelete: () -> Unit, onSubmit: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, submitLabel: String = "GO", onSign: (() -> Unit)? = null, onSkip: (() -> Unit)? = null) {
    val tall = LocalConfiguration.current.screenHeightDp
    val key = (tall * .074f).coerceIn(46f, 66f).dp
    val gap = 7.dp
    val extras = listOfNotNull(onSign, onSkip).size
    Row(modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(gap)) {
            listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(0)).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { digit ->
                        Key(Modifier.weight(1f).height(key).testTag("keypad_digit_$digit"), Tone.Paper, enabled, { onDigit(digit) }) {
                            Text(digit.toString(), style = numberStyle(MaterialTheme.typography.headlineMedium.fontSize), color = it)
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(gap)) {
            Key(Modifier.fillMaxWidth().height(key).testTag("keypad_delete"), Tone.Sand, enabled, onDelete) {
                Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", Modifier.size(25.dp), tint = it)
            }
            if (onSign != null) Key(Modifier.fillMaxWidth().height(key).semantics { contentDescription = "Change sign" }, Tone.Sand, enabled, onSign) {
                Text("±", style = MaterialTheme.typography.headlineSmall, color = it)
            }
            if (onSkip != null) Key(Modifier.fillMaxWidth().height(key), Tone.Sand, enabled, onSkip) { Text("Skip", style = MaterialTheme.typography.titleMedium, color = it) }
            val rows = 3 - extras
            Key(Modifier.fillMaxWidth().height(key * rows + gap * (rows - 1)).testTag("keypad_submit"), Tone.Leaf, enabled && canSubmit, onSubmit) {
                Text(submitLabel, style = MaterialTheme.typography.titleLarge, color = it, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Key(modifier: Modifier, tone: Tone, enabled: Boolean, tap: () -> Unit, label: @Composable (Color) -> Unit) {
    val feel = rememberGameFeel()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = if (pressed && enabled) 1f else 0f
    val paint = if (enabled) tone else Tone.Off
    Box(modifier.clickable(source, null, enabled, role = Role.Button) { feel.play(Fx.Tap); tap() }
        .chunky(paint.face, paint.lip, 15.dp, 5.dp) { press }.padding(bottom = 5.dp).offset(y = 5.dp * press), contentAlignment = Alignment.Center) { label(paint.ink) }
}

/** The 3, 2, 1 before a round. */
@Composable
internal fun Countdown(seconds: Long, tip: String) {
    val feel = rememberGameFeel()
    val pop = remember { Animatable(1f) }
    LaunchedEffect(seconds) { feel.play(Fx.Tap); pop.snapTo(1.7f); pop.animateTo(1f, spring(.5f, 300f)) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SceneText("$seconds", Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, MaterialTheme.typography.displayLarge.copy(
            fontSize = MaterialTheme.typography.displayLarge.fontSize * 1.8f, lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 1.8f), Play.Gold)
        SceneText(tip, align = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
    }
}

/**
 * The end of every game: stars drop in, then the score, then what to do next.
 * [stars] is null where the round was not about accuracy.
 */
@Composable
internal fun ResultStage(title: String, score: String, stars: Int?, facts: List<Pair<String, String>>, cheer: Boolean, key: Any,
    note: String = "", gain: RoundGain? = null, more: @Composable ColumnScope.() -> Unit = {}, actions: @Composable ColumnScope.() -> Unit) {
    val feel = rememberGameFeel()
    LaunchedEffect(key) { if (cheer) feel.play(Fx.Win) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxHeight
        if (cheer) Confetti(key = key)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = room), Arrangement.Center, Alignment.CenterHorizontally) {
            Spacer(Modifier.height(12.dp))
            if (stars != null) StarRow(stars) else BeadRod(Modifier.size(200.dp, 50.dp), if (cheer) BeadPaint.Marigold else BeadPaint.Coral)
            Spacer(Modifier.height(10.dp))
            SceneText(title, style = MaterialTheme.typography.displaySmall, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            GamePanel(Modifier.widthIn(max = 460.dp), spacing = 12.dp) {
                Text(score, Modifier.fillMaxWidth(), style = MaterialTheme.typography.displayMedium, color = Play.Ink, textAlign = TextAlign.Center)
                if (note.isNotBlank()) Text(note, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = Play.InkSoft)
                if (facts.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    facts.forEach { (label, value) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Play.Sand).padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value, style = MaterialTheme.typography.titleLarge)
                            Text(label, style = MaterialTheme.typography.labelMedium, color = Play.InkSoft, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            GainRow(gain)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) { actions(); more() }
            Spacer(Modifier.height(20.dp))
        }
    }
}

internal data class Totals(val xp: Int, val coins: Int)
internal class Purse { var before: Totals? = null }
internal data class RoundGain(val xp: Int, val coins: Int)

/** The XP and coins this round really added. Its space is kept free, so the buttons below never move when the totals arrive. */
@Composable
private fun GainRow(gain: RoundGain?) = Box(Modifier.padding(top = 14.dp).heightIn(min = 50.dp), contentAlignment = Alignment.Center) {
    androidx.compose.animation.AnimatedVisibility(gain != null && (gain.xp > 0 || gain.coins > 0), enter = scaleIn(spring(.5f, 300f))) {
        val won = gain ?: return@AnimatedVisibility
        val feel = rememberGameFeel()
        LaunchedEffect(won) { feel.play(Fx.Coin) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (won.xp > 0) GainPill("+${won.xp} XP", "${won.xp} XP earned") { StarArt(it) }
            if (won.coins > 0) GainPill("+${won.coins}", "${won.coins} coins earned") { CoinArt(it) }
        }
    }
}

@Composable
private fun GainPill(text: String, label: String, art: @Composable (Modifier) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Tone.Night.face).padding(horizontal = 18.dp, vertical = 10.dp)
        .clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        art(Modifier.size(26.dp))
        Text(text, color = Play.Gold, style = MaterialTheme.typography.titleLarge)
    }
}

/** A rounded tag on a scene or panel. */
@Composable
internal fun GameTag(text: String, modifier: Modifier = Modifier, color: Color = Color(0x2617202C), ink: Color = LocalContentColor.current) =
    Text(text, modifier.clip(CircleShape).background(color).padding(horizontal = 11.dp, vertical = 5.dp), ink, style = MaterialTheme.typography.labelLarge)
