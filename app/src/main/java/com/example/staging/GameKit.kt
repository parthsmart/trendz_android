package com.example.staging

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours of the student app, taken from the Trendz app icon: ink navy, brass, coral and marigold. */
internal object Play {
    val Ground = Color(0xFF17202C)
    val Ink = Color(0xFF17202C)
    val InkSoft = Color(0xFF566273)
    val Paper = Color(0xFFFFF8EA)
    val PaperLip = Color(0xFFD3C5A6)
    val Sand = Color(0xFFF1E6CF)
    val Quiet = Color(0xFF9DABBC)
    val Gold = Color(0xFFF2B02C)
    val GoldInk = Color(0xFF805400)
    val Brass = Color(0xFFB98A3A)
    val Coral = Color(0xFFFF5A36)
    val Leaf = Color(0xFF23734F)
    val Bead = Color(0xFFC53A1B)
    val Sea = Color(0xFF2F5D7C)
    val Flame = Color(0xFFC53A1B)
}

/** The face, the thicker edge under it, and what is printed on top. */
internal enum class Tone(val face: Color, val lip: Color, val ink: Color) {
    Bead(Color(0xFFFF5A36), Color(0xFFB23A1C), Color(0xFF17202C)),
    Leaf(Color(0xFF23734F), Color(0xFF144A32), Color.White),
    Sea(Color(0xFF2F5D7C), Color(0xFF1C3C53), Color.White),
    Brass(Color(0xFFD1AC66), Color(0xFF94702E), Color(0xFF17202C)),
    Gold(Color(0xFFF2B02C), Color(0xFFB57C0E), Color(0xFF17202C)),
    Paper(Color(0xFFFFF8EA), Color(0xFFD3C5A6), Color(0xFF17202C)),
    Sand(Color(0xFFF1E6CF), Color(0xFFC8B993), Color(0xFF17202C)),
    Night(Color(0xFF2A3848), Color(0xFF0E151E), Color.White),
    Off(Color(0xFFCFCBBF), Color(0xFFA7A294), Color(0xFF57534A)),
}

// The bundled files hold one regular weight each. Naming only that weight lets Android draw true-looking bolds;
// claiming the same file is also "Bold", as the shared theme does, leaves every heading thin.
private val gameFont = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
private val numberFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.ExtraBold) = TextStyle(
    fontFamily = gameFont, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val gameType = Typography(
    displayLarge = display(52, 58), displayMedium = display(42, 48), displaySmall = display(34, 40),
    headlineLarge = display(30, 36), headlineMedium = display(25, 31), headlineSmall = display(22, 28),
    titleLarge = display(19, 25), titleMedium = display(16, 22), titleSmall = display(14, 19),
    bodyLarge = display(16, 23, FontWeight.Medium), bodyMedium = display(15, 21, FontWeight.Medium),
    bodySmall = display(13, 18, FontWeight.Medium),
    labelLarge = display(14, 19, FontWeight.Bold), labelMedium = display(12, 16, FontWeight.Bold),
    labelSmall = display(11, 15, FontWeight.Bold),
)

private val gameColors = lightColorScheme(
    primary = Play.Sea, onPrimary = Color.White, primaryContainer = Color(0xFFD3ECFF), onPrimaryContainer = Color(0xFF07365F),
    secondary = Play.Brass, onSecondary = Color.White, secondaryContainer = Color(0xFFFFE7A8), onSecondaryContainer = Color(0xFF432A00),
    tertiary = Play.Leaf, onTertiary = Color.White, tertiaryContainer = Color(0xFFD2F3DD), onTertiaryContainer = Color(0xFF0A4A23),
    background = Color(0xFFBDE7FF), onBackground = Play.Ink, surface = Play.Paper, onSurface = Play.Ink,
    surfaceVariant = Play.Sand, onSurfaceVariant = Play.InkSoft, outline = Color(0xFF9A8E72), outlineVariant = Play.PaperLip,
    surfaceContainerLowest = Play.Paper, surfaceContainerLow = Play.Paper, surfaceContainer = Play.Paper,
    surfaceContainerHigh = Play.Paper, surfaceContainerHighest = Play.Sand, error = Color(0xFFB3261E), onError = Color.White,
)

@Composable
internal fun GameTheme(content: @Composable () -> Unit) = MaterialTheme(gameColors,
    Shapes(RoundedCornerShape(10.dp), RoundedCornerShape(14.dp), RoundedCornerShape(18.dp), RoundedCornerShape(22.dp), RoundedCornerShape(28.dp)),
    gameType, content)

/** A solid block with a thicker edge underneath; [press] pushes the face down onto the edge. */
internal fun Modifier.chunky(face: Color, lip: Color, radius: Dp = 20.dp, depth: Dp = 5.dp, press: () -> Float = { 0f }) = drawBehind {
    val d = depth.toPx()
    val r = CornerRadius(radius.toPx())
    val down = d * press()
    drawRoundRect(lip, Offset(0f, d), Size(size.width, size.height - d), r)
    drawRoundRect(face, Offset(0f, down), Size(size.width, size.height - d), r)
}

@Composable
internal fun GameButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tone: Tone = Tone.Bead,
    big: Boolean = false, fx: Fx? = Fx.Tap, content: @Composable RowScope.() -> Unit) {
    val feel = rememberGameFeel()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, spring(0.5f, 1800f), label = "press")
    val paint = if (enabled) tone else Tone.Off
    val depth = if (big) 7.dp else 5.dp
    Row(modifier.clickable(source, null, enabled, role = Role.Button) { fx?.let(feel::play); onClick() }
        .chunky(paint.face, paint.lip, if (big) 24.dp else 18.dp, depth) { press }
        .defaultMinSize(minHeight = if (big) 70.dp else 53.dp)
        .padding(bottom = depth).offset(y = depth * press)
        .padding(horizontal = if (big) 22.dp else 18.dp, vertical = if (big) 12.dp else 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides paint.ink) {
            ProvideTextStyle(if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium) { content() }
        }
    }
}

/** A quieter action printed straight on the page. */
@Composable
internal fun GameLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = LocalContentColor.current) {
    val feel = rememberGameFeel()
    TextButton({ feel.play(Fx.Tap); onClick() }, modifier, enabled, colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = .5f))) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** Opens the privacy policy in the phone's browser. */
@Composable
internal fun PrivacyLink(modifier: Modifier = Modifier) {
    val browser = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    // A phone with no browser throws here; show the address instead.
    GameLink(if (failed) PRIVACY_URL else "Privacy policy", {
        try { browser.openUri(PRIVACY_URL) } catch (_: RuntimeException) { failed = true }
    }, modifier)
}

@Composable
internal fun GameIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, tone: Tone = Tone.Paper) {
    val feel = rememberGameFeel()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, spring(0.5f, 1800f), label = "press")
    val paint = if (enabled) tone else Tone.Off
    Box(modifier.size(48.dp).clickable(source, null, enabled, role = Role.Button) { feel.play(Fx.Tap); onClick() }
        .chunky(paint.face, paint.lip, 16.dp, 4.dp) { press }.padding(bottom = 4.dp).offset(y = 4.dp * press),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint = paint.ink)
    }
}

@Composable
internal fun GamePanel(modifier: Modifier = Modifier, tone: Tone = Tone.Paper, onClick: (() -> Unit)? = null, enabled: Boolean = true,
    padding: PaddingValues = PaddingValues(16.dp), spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    val feel = rememberGameFeel()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, spring(0.5f, 1800f), label = "press")
    val tap = if (onClick == null) Modifier else Modifier.clickable(source, null, enabled, role = Role.Button) { feel.play(Fx.Tap); onClick() }
    Column(modifier.fillMaxWidth().then(tap).chunky(tone.face, tone.lip, 22.dp) { press }
        .padding(bottom = 5.dp).offset(y = 5.dp * press).padding(padding), verticalArrangement = Arrangement.spacedBy(spacing)) {
        CompositionLocalProvider(LocalContentColor provides tone.ink) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
        }
    }
}

/** A filled track, used for XP, timers and quest progress. */
@Composable
internal fun GameBar(progress: Float, modifier: Modifier = Modifier, color: Color = Play.Leaf, track: Color = Color(0x2417202C),
    height: Dp = 16.dp, animate: Boolean = true) {
    val target = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(target, if (animate) tween(700, easing = FastOutSlowInEasing) else snap(), label = "bar")
    Spacer(modifier.fillMaxWidth().height(height)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }
        .drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            if (shown > 0f) {
                val w = (size.width * shown).coerceAtLeast(size.height)
                drawRoundRect(color, size = Size(w, size.height), cornerRadius = r)
            }
        })
}

/** Chunky single-choice switch. Wraps onto more lines when labels are long. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> GameChoices(options: List<Pair<T, String>>, current: T?, enabled: Boolean = true, tone: Tone = Tone.Sea,
    allowed: (T) -> Boolean = { true }, pick: (T) -> Unit) {
    val feel = rememberGameFeel()
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            val on = key == current
            val open = enabled && allowed(key)
            val paint = if (on) tone else if (allowed(key)) Tone.Paper else Tone.Off
            Box(Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                .selectable(on, enabled = open, role = Role.RadioButton, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    feel.play(Fx.Tap); pick(key)
                }
                .chunky(paint.face, paint.lip, 15.dp, 4.dp) { if (on) .6f else 0f }
                .padding(bottom = if (on) 2.dp else 4.dp, top = if (on) 2.dp else 0.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(label, color = paint.ink, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Back, page title and an optional refresh, the same on every page that is not a bottom tab. */
@Composable
internal fun GameTitleBar(title: String, back: (() -> Unit)? = null, enabled: Boolean = true, refresh: (() -> Unit)? = null,
    refreshEnabled: Boolean = enabled, extra: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (back != null) GameIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", back, enabled = enabled)
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        extra()
        if (refresh != null) GameIconButton(Icons.Rounded.Refresh, "Refresh", refresh, enabled = refreshEnabled)
    }
}

@Composable
internal fun GameHeading(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.titleMedium)
    }
}

/** An empty page: a rod of resting beads, then what to do about it. */
@Composable
internal fun GameEmpty(title: String, detail: String = "", action: (@Composable () -> Unit)? = null) {
    GamePanel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BeadRod(Modifier.padding(bottom = 6.dp).size(132.dp, 34.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (detail.isNotBlank()) Text(detail, textAlign = TextAlign.Center, color = Play.InkSoft)
            action?.invoke()
        }
    }
}

@Composable
internal fun GameLoading(text: String = "Loading…") {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BeadRod(Modifier.padding(bottom = 6.dp).size(132.dp, 34.dp), moving = true)
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Two-button confirm used before leaving a round, spending coins or sending work. */
@Composable
internal fun GameConfirm(title: String, text: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit,
    enabled: Boolean = true, yesTone: Tone = Tone.Bead) {
    AlertDialog(onDismissRequest = onNo, title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { GameButton(onYes, enabled = enabled, tone = yesTone) { Text(yes) } },
        dismissButton = { GameButton(onNo, tone = Tone.Sand) { Text(no) } })
}

/** Opens a list of choices; used where there are too many for buttons. */
@Composable
internal fun <T> GamePicker(options: List<Pair<T, String>>, current: T?, placeholder: String, enabled: Boolean = true, pick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        GameButton({ open = true }, Modifier.fillMaxWidth(), enabled = enabled && options.isNotEmpty(), tone = Tone.Paper) {
            Text(options.firstOrNull { it.first == current }?.second ?: placeholder, Modifier.weight(1f))
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(24.dp))
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (key, label) -> DropdownMenuItem({ Text(label, style = MaterialTheme.typography.titleSmall) }, { pick(key); open = false }) }
        }
    }
}

/** Lettering printed straight on the page ground. */
@Composable
internal fun SceneText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = Color.White, align: TextAlign? = null) =
    Text(text, modifier, color, style = style, textAlign = align)

/** Numbers that should not wobble as they change. */
internal fun numberStyle(size: TextUnit) = TextStyle(fontFamily = numberFont, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.15f)
