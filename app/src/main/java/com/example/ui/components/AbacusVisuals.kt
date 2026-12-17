package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NumericFontFamily
import com.example.ui.theme.TrendzTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Compact 3-rod soroban brand emblem used in the Trendz header.
 */
@Composable
fun MiniAbacusMark(
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val gold = TrendzTheme.colors.heroBannerAccent
    val rodColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)

    Canvas(modifier = modifier.size(34.dp)) {
        val w = size.width
        val h = size.height
        val rodYs = listOf(h * 0.22f, h * 0.50f, h * 0.78f)
        val beadXs = listOf(w * 0.30f, w * 0.68f, w * 0.48f)
        val beadColors = listOf(primary, gold, primary)

        // Frame rails
        drawRoundRect(
            color = rodColor,
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.92f),
            cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
        )

        rodYs.forEachIndexed { i, y ->
            drawLine(
                color = rodColor,
                start = Offset(w * 0.12f, y),
                end = Offset(w * 0.88f, y),
                strokeWidth = 1.8.dp.toPx()
            )
            // Diamond-shaped soroban bead
            val cx = beadXs[i]
            val rx = w * 0.16f
            val ry = h * 0.10f
            val path = Path().apply {
                moveTo(cx, y - ry)
                lineTo(cx + rx, y)
                lineTo(cx, y + ry)
                lineTo(cx - rx, y)
                close()
            }
            drawPath(path = path, color = beadColors[i])
        }
    }
}

/**
 * Animated soroban bead rail for the Duel Invitation intro card.
 * Beads glide smoothly onto the center reckoning mark when the screen enters.
 */
@Composable
fun AnimatedSorobanRail(
    modifier: Modifier = Modifier,
    beadCount: Int = 5,
    accentColor: Color = TrendzTheme.colors.heroBannerAccent,
    secondaryColor: Color = MaterialTheme.colorScheme.primary
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    val rodColor = Color.White.copy(alpha = 0.22f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
    ) {
        val cy = size.height / 2f
        val startX = 10.dp.toPx()
        val endX = size.width - 10.dp.toPx()
        drawLine(
            color = rodColor,
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = 2.dp.toPx()
        )

        val beadRx = 11.dp.toPx()
        val beadRy = 7.5.dp.toPx()
        val usableWidth = (endX - startX).coerceAtLeast(1f)
        val spacing = beadRx * 2.35f

        for (i in 0 until beadCount) {
            val isLeftGroup = i < 2
            val targetX = if (isLeftGroup) {
                startX + beadRx * 1.4f + i * spacing
            } else {
                endX - beadRx * 1.4f - (beadCount - 1 - i) * spacing
            }
            val initialX = startX + usableWidth * (0.2f + 0.15f * i)
            val cx = initialX + (targetX - initialX) * progress.value

            val beadPath = Path().apply {
                moveTo(cx, cy - beadRy)
                lineTo(cx + beadRx, cy)
                lineTo(cx, cy + beadRy)
                lineTo(cx - beadRx, cy)
                close()
            }
            drawPath(
                path = beadPath,
                color = if (i % 2 == 0) accentColor else secondaryColor
            )
        }
    }
}

/**
 * Quiet, clear 5-bead progress strip for the Play Round header.
 * Completed questions show filled beads, active question shows a wider coral bead.
 */
@Composable
fun RoundProgressBeads(
    currentIndex: Int,
    totalQuestions: Int,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val completedColor = TrendzTheme.colors.success
    val upcomingColor = MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (idx in 0 until totalQuestions) {
            val isCompleted = idx < currentIndex
            val isCurrent = idx == currentIndex
            val width by animateDpAsState(
                targetValue = if (isCurrent) 26.dp else 12.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "bead_width_$idx"
            )
            val color = when {
                isCompleted -> completedColor
                isCurrent -> primary
                else -> upcomingColor
            }
            Box(
                modifier = Modifier
                    .size(width = width, height = 10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Subtle celebratory bead-burst graphic for a duel victory.
 */
@Composable
fun WinCelebrationBurst(
    modifier: Modifier = Modifier
) {
    val burstProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        burstProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
        )
    }

    val gold = TrendzTheme.colors.heroBannerAccent
    val vermilion = MaterialTheme.colorScheme.primary
    val emerald = TrendzTheme.colors.success

    val alpha by animateFloatAsState(
        targetValue = if (burstProgress.value > 0.85f) 0.55f else 1f,
        label = "burst_alpha"
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = size.minDimension * 0.46f
        val beadCount = 12
        val colors = listOf(gold, vermilion, emerald)

        for (i in 0 until beadCount) {
            val angleRad = (i * (360.0 / beadCount) - 90.0) * PI / 180.0
            val ringFactor = if (i % 2 == 0) 1f else 0.72f
            val dist = maxRadius * ringFactor * burstProgress.value
            val bx = center.x + (cos(angleRad) * dist).toFloat()
            val by = center.y + (sin(angleRad) * dist).toFloat()
            val beadSize = (if (i % 2 == 0) 6.dp else 4.5.dp).toPx() * (0.4f + 0.6f * burstProgress.value)

            val path = Path().apply {
                moveTo(bx, by - beadSize)
                lineTo(bx + beadSize * 1.25f, by)
                lineTo(bx, by + beadSize)
                lineTo(bx - beadSize * 1.25f, by)
                close()
            }
            drawPath(
                path = path,
                color = colors[i % colors.size].copy(alpha = alpha)
            )
        }
    }
}

@Composable
fun AvatarBadge(
    @DrawableRes drawableRes: Int?,
    contentDescription: String,
    ringColor: Color,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    if (drawableRes == null) {
        Box(modifier.size(size).border(2.dp, ringColor, CircleShape), contentAlignment = Alignment.Center) {
            Text(contentDescription.take(1).uppercase(), color = ringColor, style = MaterialTheme.typography.titleLarge)
        }
        return
    }
    Image(
        painter = painterResource(id = drawableRes),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .border(width = 2.5.dp, color = ringColor, shape = CircleShape)
    )
}

@Composable
fun FormatChip(
    code: String,
    modifier: Modifier = Modifier,
    containerColor: Color = TrendzTheme.colors.goldContainer,
    contentColor: Color = TrendzTheme.colors.onGoldContainer
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.16f))
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = NumericFontFamily,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            ),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
