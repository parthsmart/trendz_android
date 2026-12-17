package com.example.staging

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.random.Random

/*
 * The student app is drawn with one object: the soroban. Beads, rods and the beam are the only
 * things drawn by hand, everything else is a Material Rounded icon in a single colour.
 */

// ---------------------------------------------------------------- Icons

/** The highlight colour that stays readable on both the dark pages and the cream panels. */
@Composable
private fun accent() = if (LocalContentColor.current.luminance() > .5f) Play.Gold else LocalContentColor.current

@Composable
private fun Glyph(icon: ImageVector, modifier: Modifier, tint: Color = LocalContentColor.current) = Icon(icon, null, modifier, tint)

@Composable internal fun FlameArt(modifier: Modifier = Modifier, lit: Boolean = true) =
    Glyph(Icons.Rounded.LocalFireDepartment, modifier, if (!lit) LocalContentColor.current.copy(alpha = .55f)
        else if (LocalContentColor.current.luminance() > .5f) Play.Coral else Play.Flame)
@Composable internal fun BoltArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.Timer, modifier)
@Composable internal fun ShieldArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.Shield, modifier)
@Composable internal fun HeartArt(modifier: Modifier = Modifier, full: Boolean = true) =
    Glyph(if (full) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, modifier, if (full) accentHeart() else LocalContentColor.current.copy(alpha = .6f))
@Composable private fun accentHeart() = if (LocalContentColor.current.luminance() > .5f) Play.Coral else LocalContentColor.current
@Composable internal fun StarArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.Star, modifier, accent())
@Composable internal fun TrophyArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.EmojiEvents, modifier, accent())
@Composable internal fun FlagArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.SportsScore, modifier)
@Composable internal fun SwordsArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.SportsMma, modifier)
@Composable internal fun ClassArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.School, modifier)
@Composable internal fun ScrollArt(modifier: Modifier = Modifier) = Glyph(Icons.AutoMirrored.Rounded.Assignment, modifier)
@Composable internal fun ChartArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.BarChart, modifier)
@Composable internal fun ShirtArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.Checkroom, modifier)
@Composable internal fun LockArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.Lock, modifier)
@Composable internal fun CheckArt(modifier: Modifier = Modifier) = Glyph(Icons.Rounded.CheckCircle, modifier,
    if (LocalContentColor.current.luminance() > .5f) LocalContentColor.current else Play.Leaf)

@Composable
internal fun TabArt(tab: GameTab, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) = Glyph(when (tab) {
    GameTab.Play -> Icons.Rounded.SportsEsports
    GameTab.Arena -> Icons.Rounded.TrackChanges
    GameTab.Journey -> Icons.Rounded.Map
    GameTab.Rewards -> Icons.Rounded.CardGiftcard
    GameTab.Me -> Icons.Rounded.Person
}, modifier, tint)

/** Store items and journey companions arrive from the server as plain names. */
internal fun itemIcon(key: String): ImageVector? = when (key) {
    "hamster", "turtle", "cat", "pup", "penguin" -> Icons.Rounded.Pets
    "phoenix", "flame", "dragon" -> Icons.Rounded.Whatshot
    "beetle" -> Icons.Rounded.BugReport
    "owl" -> Icons.Rounded.FlutterDash
    "bot" -> Icons.Rounded.SmartToy
    "bead", "beads" -> Icons.Rounded.Hexagon
    "plane" -> Icons.Rounded.Flight
    "rocket" -> Icons.Rounded.RocketLaunch
    "racecar" -> Icons.Rounded.DirectionsCar
    "comet", "spark", "fireworks" -> Icons.Rounded.AutoAwesome
    "lightning" -> Icons.Rounded.Bolt
    "whoosh" -> Icons.Rounded.Air
    "portal" -> Icons.Rounded.Cyclone
    "thunder" -> Icons.Rounded.Thunderstorm
    "confetti" -> Icons.Rounded.Celebration
    "trophy" -> Icons.Rounded.EmojiEvents
    "crown" -> Icons.Rounded.WorkspacePremium
    "spotlight" -> Icons.Rounded.Star
    else -> null
}

// ---------------------------------------------------------------- Beads

/** A turned bead seen from the side: widest at its ridge, lighter above it and darker below. */
private fun DrawScope.bead(center: Offset, w: Float, h: Float, top: Color, bottom: Color) {
    val x = center.x
    val y = center.y
    val flat = w * .24f
    drawPath(Path().apply { moveTo(x - w / 2, y); lineTo(x - flat, y - h / 2); lineTo(x + flat, y - h / 2); lineTo(x + w / 2, y); close() }, top)
    drawPath(Path().apply { moveTo(x - w / 2, y); lineTo(x - flat, y + h / 2); lineTo(x + flat, y + h / 2); lineTo(x + w / 2, y); close() }, bottom)
}

internal enum class BeadPaint(val top: Color, val bottom: Color) {
    Coral(Play.Coral, Color(0xFFD63F1E)),
    Marigold(Play.Gold, Color(0xFFCE8D14)),
    Brass(Color(0xFFE0C58A), Play.Brass),
    Slate(Color(0xFF4A5B70), Color(0xFF3A495C)),
}

/** A coin is a marigold bead with the rod hole showing. */
@Composable
internal fun CoinArt(modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.minDimension
    bead(center, w, w * .72f, BeadPaint.Marigold.top, BeadPaint.Marigold.bottom)
    drawLine(Play.Ink, Offset(center.x, center.y - w * .36f), Offset(center.x, center.y - w * .2f), w * .12f)
    drawLine(Play.Ink, Offset(center.x, center.y + w * .2f), Offset(center.x, center.y + w * .36f), w * .12f)
}

/** Beads on one rod. They slide across in turn while something loads, and sit still otherwise. */
@Composable
internal fun BeadRod(modifier: Modifier = Modifier, paint: BeadPaint = BeadPaint.Coral, moving: Boolean = false) {
    val run = if (!moving) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "Rod")
        .animateFloat(0f, 8f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "slide")
    Canvas(modifier) {
        val w = size.width / 6f
        val h = minOf(w * 1.5f, size.height)
        val y = size.height / 2
        drawLine(Play.Brass, Offset(0f, y), Offset(size.width, y), h * .12f)
        for (i in 0..3) {
            // The right-hand bead leaves first and comes back last.
            val there = (run.value - (3 - i)).coerceIn(0f, 1f) - (run.value - 4 - i).coerceIn(0f, 1f)
            val x = w * (i + .5f) + FastOutSlowInEasing.transform(there.coerceIn(0f, 1f)) * w * 2
            rotate(90f, Offset(x, y)) { bead(Offset(x, y), h, w * .92f, paint.bottom, paint.top) }
        }
    }
}

/** A medal for a badge: the server sends a picture character, the app shows a bead of its own instead. */
@Composable
internal fun BadgeBead(name: String, modifier: Modifier = Modifier) {
    val pick = name.sumOf { it.code }
    val paint = listOf(BeadPaint.Coral, BeadPaint.Marigold, BeadPaint.Brass)[pick % 3]
    val icon = listOf(Icons.Rounded.Star, Icons.Rounded.Bolt, Icons.Rounded.EmojiEvents, Icons.Rounded.Check, Icons.Rounded.WorkspacePremium)[pick % 5]
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) { bead(center, size.width, size.height, paint.top, paint.bottom) }
        Icon(icon, null, Modifier.fillMaxHeight(.5f).aspectRatio(1f), tint = Play.Ink)
    }
}

/** A prize (a "chest" on the server) is sealed inside one big bead. Opening it parts the two halves along the ridge. */
@Composable
internal fun ChestArt(modifier: Modifier = Modifier, kind: String = "daily", locked: Boolean = false, open: () -> Float = { 0f }) = Canvas(modifier) {
    val paint = if (locked) BeadPaint.Slate else when (kind) { "weekly" -> BeadPaint.Marigold; "levelup" -> BeadPaint.Brass; else -> BeadPaint.Coral }
    val part = open().coerceAtLeast(0f) * size.height * .17f
    val w = size.width * .96f
    val h = size.height * .56f
    val rod = size.width * .07f
    drawRect(Play.Brass, Offset(center.x - rod / 2, 0f), Size(rod, size.height))
    if (part > 0f) bead(center, w * .5f, h * .55f, BeadPaint.Marigold.top, BeadPaint.Marigold.bottom)
    clipRect(0f, -size.height, size.width, center.y - part) { bead(center.copy(y = center.y - part), w, h, paint.top, paint.top) }
    clipRect(0f, center.y + part, size.width, size.height * 2) { bead(center.copy(y = center.y + part), w, h, paint.bottom, paint.bottom) }
}

// ---------------------------------------------------------------- The soroban

/** One rod's digit: the 5-bead above the beam and how many 1-beads are pushed up to it. */
internal data class RodBeads(val five: Boolean, val ones: Int)

internal fun rodBeads(digit: Int) = digit.coerceIn(0, 9).let { RodBeads(it >= 5, it % 5) }

/** The number as rod digits, most valuable first, padded so a small number still sits on an abacus. */
internal fun rodDigits(value: Int, least: Int = 4): List<Int> =
    value.coerceAtLeast(0).toString().padStart(least, '0').map { it - '0' }

/** The digit after a child pushes one bead: 0 is the 5-bead, 1 to 4 the 1-beads, which take their neighbours along. */
internal fun pushBead(digit: Int, bead: Int): Int {
    val (five, ones) = rodBeads(digit)
    if (bead == 0) return if (five) ones else ones + 5
    return (if (five) 5 else 0) + if (bead <= ones) bead - 1 else bead
}

private val places = listOf("Ones", "Tens", "Hundreds", "Thousands", "Ten thousands", "Hundred thousands", "Millions")

/** What a child reads after tapping a rod: "Tens rod: 5 + 2 = 7, worth 70." */
internal fun rodLesson(digits: List<Int>, rod: Int): String {
    val place = digits.size - 1 - rod
    val digit = digits[rod]
    val (five, ones) = rodBeads(digit)
    val sum = when { digit == 0 -> "no beads touch the bar, so 0"; five && ones > 0 -> "5 + $ones = $digit"; else -> "$digit" }
    val worth = if (digit == 0 || place == 0) "" else ", worth $digit" + "0".repeat(place)
    return "${places.getOrElse(place) { "Next" }} rod: $sum$worth."
}

/**
 * A big working soroban. Beads that touch the beam count and are coloured, the rest wait in slate.
 * [tap] gets the rod and the bead, as in [pushBead].
 */
@Composable
internal fun Soroban(digits: List<Int>, modifier: Modifier = Modifier, label: String, tap: (rod: Int, bead: Int) -> Unit) {
    val fives = digits.map { animateFloatAsState(if (rodBeads(it).five) 1f else 0f, tween(220), label = "five") }
    val ones = digits.map { d -> List(4) { i -> animateFloatAsState(if (i < rodBeads(d).ones) 1f else 0f, tween(220, i * 25), label = "one") } }
    val latest by rememberUpdatedState(tap)
    Canvas(modifier.semantics { contentDescription = label }.pointerInput(digits.size) {
        detectTapGestures { p ->
            val rod = (p.x / size.width * digits.size).toInt().coerceIn(0, digits.size - 1)
            val y = p.y / size.height
            latest(rod, if (y < .29f) 0 else (((y - .29f) / .1775f).toInt() + 1).coerceIn(1, 4))
        }
    }) {
        val h = size.height
        val pitch = size.width / digits.size
        val high = h * .15f
        val gap = h * .085f
        val beam = h * .045f
        val top = h * .01f
        val wide = minOf(pitch * .88f, high * 1.9f)
        val rod = maxOf(wide * .09f, 4f)
        val beamY = top + high + gap
        digits.indices.forEach { r -> drawRect(Play.Brass, Offset(pitch * (r + .5f) - rod / 2, 0f), Size(rod, h)) }
        drawRect(Play.Paper, Offset(0f, beamY), Size(size.width, beam))
        digits.indices.forEach { r ->
            val x = pitch * (r + .5f)
            // A dot on the beam marks every third rod from the right, as on a real soroban.
            if ((digits.size - 1 - r) % 3 == 0) drawCircle(Play.Ink, beam * .26f, Offset(x, beamY + beam / 2))
            fun put(y: Float, on: Float) = bead(Offset(x, y), wide, high * .94f,
                lerp(BeadPaint.Slate.top, BeadPaint.Coral.top, on), lerp(BeadPaint.Slate.bottom, BeadPaint.Coral.bottom, on))
            val f = fives[r].value
            put(top + high / 2 + gap * f, f)
            for (i in 0..3) {
                val on = ones[r][i].value
                put(beamY + beam + high * (i + .5f) + gap * (1 - on), on)
            }
        }
    }
}

/** The digits printed under their own rods. Zeros in front of the number are dimmed. */
@Composable
internal fun RodNumbers(digits: List<Int>, modifier: Modifier = Modifier) {
    val first = digits.indexOfFirst { it != 0 }.let { if (it < 0) digits.size - 1 else it }
    val type = MaterialTheme.typography
    Row(modifier.fillMaxWidth()) {
        digits.forEachIndexed { i, d ->
            Text("$d", Modifier.weight(1f), color = if (i < first) Play.Quiet else Color.White, textAlign = TextAlign.Center, maxLines = 1,
                style = numberStyle((if (digits.size > 5) type.headlineMedium else type.displaySmall).fontSize))
        }
    }
}

/** A soroban to play with before signing in: push beads and read the number they make. */
@Composable
internal fun PlaySoroban(modifier: Modifier = Modifier) {
    val digits = remember { mutableStateListOf(0, 2, 5, 7) }
    val feel = rememberGameFeel()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Soroban(digits, Modifier.fillMaxWidth().height(236.dp), "Abacus showing ${digits.joinToString("").toInt()}. Tap beads to change it.") { rod, bead ->
            digits[rod] = pushBead(digits[rod], bead)
            feel.play(Fx.Tap)
        }
        RodNumbers(digits)
    }
}

// ---------------------------------------------------------------- Grounds

/** One flat colour per kind of play, and a slightly lighter one for the beads resting at the foot of it. */
internal enum class Scene(val ground: Color, val light: Color, val dark: Color) {
    Home(Play.Ground, Color(0xFF1F2A38), Color(0xFF1B2532)),
    Practice(Color(0xFF12302F), Color(0xFF183B3A), Color(0xFF153635)),
    Rush(Color(0xFF4A1B14), Color(0xFF58241B), Color(0xFF511F17)),
    Duel(Color(0xFF1B2A45), Color(0xFF223453), Color(0xFF1F2F4C)),
    Boss(Color(0xFF2B1518), Color(0xFF371C20), Color(0xFF31181C)),
    Test(Color(0xFF1C2A38), Color(0xFF1C2A38), Color(0xFF1C2A38)),
}

/** A flat ground. Pages with room to spare ([beads]) get big resting beads at the bottom; games and tests stay plain. */
@Composable
internal fun SceneBackdrop(scene: Scene, beads: Boolean, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxSize()) {
    drawRect(scene.ground)
    if (!beads) return@Canvas
    val rods = (size.width / 100.dp.toPx()).toInt().coerceAtLeast(3)
    val pitch = size.width / rods
    val high = pitch * .54f
    for (r in 0 until rods) {
        val x = pitch * (r + .5f)
        val stack = listOf(3, 5, 4, 2)[r % 4]
        drawRect(scene.dark, Offset(x - pitch * .04f, 0f), Size(pitch * .08f, size.height))
        for (i in 0 until stack) bead(Offset(x, size.height - high * (i + .5f)), pitch * .96f, high * .95f, scene.light, scene.dark)
    }
}

/** League tiers as beads on a rod: passed, current, still to reach. */
@Composable
internal fun TierRod(count: Int, at: Int, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(40.dp)
    .semantics { contentDescription = "Tier ${at + 1} of $count" }) {
    val pitch = size.width / count
    drawRect(Play.Brass, Offset(0f, center.y - 2.dp.toPx()), Size(size.width, 4.dp.toPx()))
    for (i in 0 until count) {
        val paint = if (i == at) BeadPaint.Marigold else if (i < at) BeadPaint.Brass else BeadPaint.Slate
        val w = minOf(pitch * .9f, (if (i == at) 64 else 46).dp.toPx())
        bead(Offset(pitch * (i + .5f), center.y), w, w * .6f, paint.top, paint.bottom)
    }
}

// ---------------------------------------------------------------- Celebrations

/** Loose beads thrown up from the lower corners. */
@Composable
internal fun Confetti(modifier: Modifier = Modifier, key: Any? = Unit, pieces: Int = 44) {
    val fall = remember(key) { Animatable(0f) }
    val bits = remember(key) { val r = Random(key.hashCode()); List(pieces) { FloatArray(5) { r.nextFloat() } } }
    LaunchedEffect(key) { fall.animateTo(1f, tween(2400, easing = LinearEasing)) }
    if (fall.value >= 1f) return
    val paints = listOf(BeadPaint.Coral, BeadPaint.Marigold, BeadPaint.Brass)
    Canvas(modifier.fillMaxSize()) {
        val t = fall.value * 2.6f
        bits.forEachIndexed { i, (a, b, c, d, e) ->
            val from = if (i % 2 == 0) 0f else size.width
            val vx = (if (i % 2 == 0) 1 else -1) * (.15f + a * .65f) * size.width
            val vy = -(.75f + b * .75f) * size.height
            val at = Offset(from + vx * t * (1 - t * .13f), size.height * .72f + vy * t + size.height * .62f * t * t)
            val w = (14 + e * 14).dp.toPx()
            rotate(360 * (c + t * d), at) { paints[i % 3].let { bead(at, w, w * .62f, it.top, it.bottom) } }
        }
    }
}

/** A score out of three: beads pushed up to the beam one after another. */
@Composable
internal fun StarRow(count: Int, modifier: Modifier = Modifier, size: Dp = 76.dp) {
    val feel = rememberGameFeel()
    val pops = remember { List(3) { Animatable(0f) } }
    LaunchedEffect(count) {
        pops.take(count).forEachIndexed { i, pop ->
            delay(if (i == 0) 250 else 120)
            feel.play(Fx.Coin)
            pop.animateTo(1f, spring(.55f, 380f))
        }
    }
    Canvas(modifier.size(size * 3.3f, size * 1.5f).semantics { contentDescription = "$count of 3 stars" }) {
        val pitch = this.size.width / 3
        val w = pitch * .9f
        val h = w * .56f
        val beam = 12.dp.toPx()
        for (i in 0..2) {
            val x = pitch * (i + .5f)
            val on = pops[i].value
            val shade = on.coerceIn(0f, 1f)
            val rest = this.size.height - h / 2
            val up = beam + h / 2 + 6.dp.toPx()
            drawRect(Play.Brass, Offset(x - 3.dp.toPx(), 0f), Size(6.dp.toPx(), this.size.height))
            bead(Offset(x, rest + (up - rest) * on), w, h, lerp(BeadPaint.Slate.top, BeadPaint.Marigold.top, shade),
                lerp(BeadPaint.Slate.bottom, BeadPaint.Marigold.bottom, shade))
        }
        drawRect(Play.Paper, Offset(0f, 6.dp.toPx()), Size(this.size.width, beam))
    }
}
