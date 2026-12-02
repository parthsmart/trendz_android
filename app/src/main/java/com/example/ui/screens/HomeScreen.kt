package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.logic.TimeFormatter
import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelDecisionReason
import com.example.domain.model.DuelOutcome
import com.example.domain.model.DuelResult
import com.example.domain.model.HomeSnapshot
import com.example.domain.model.PersonalBestSummary
import com.example.domain.model.TeacherTask
import com.example.ui.components.AvatarBadge
import com.example.ui.components.FormatChip
import com.example.ui.components.MiniAbacusMark
import com.example.ui.theme.NumericFontFamily
import com.example.ui.theme.TrendzTheme

@Composable
fun HomeScreen(
    snapshot: HomeSnapshot,
    onOpenChallenge: () -> Unit,
    onViewLatestResult: () -> Unit,
    onPlayAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            HomeHeader(
                studentName = snapshot.student.displayName,
                batchLabel = snapshot.student.batchLabel,
                streakDays = snapshot.student.streakDays
            )

            // Strongest item on screen: either the incoming duel or the completed result
            val latestResult = snapshot.latestResult
            if (latestResult == null) {
                IncomingDuelHeroCard(
                    format = snapshot.featuredChallenge.format.code,
                    headline = stringResource(R.string.home_duel_headline, snapshot.featuredChallenge.challengerName),
                    description = "${snapshot.featuredChallenge.format.plainMeaning} · ${snapshot.featuredChallenge.format.questionCount} sums",
                    status = stringResource(R.string.home_duel_subline, snapshot.featuredChallenge.challengerName),
                    avatarLabel = snapshot.featuredChallenge.challengerName,
                    avatar = R.drawable.img_avatar_riya,
                    onOpenChallenge = onOpenChallenge
                )
            } else {
                CompletedDuelHeroCard(
                    result = latestResult,
                    onViewResult = onViewLatestResult,
                    onPlayAgain = onPlayAgain
                )
            }

            TeacherTaskSection(task = snapshot.teacherTask)

            PersonalBestSection(summary = snapshot.personalBest)

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HomeHeader(
    studentName: String,
    batchLabel: String,
    streakDays: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiniAbacusMark()
            Column {
                Text(
                    text = stringResource(R.string.brand_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${stringResource(R.string.home_greeting, studentName)} · $batchLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = TrendzTheme.colors.goldContainer,
            border = BorderStroke(1.dp, TrendzTheme.colors.gold.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.home_streak_badge, streakDays),
                    style = MaterialTheme.typography.labelMedium,
                    color = TrendzTheme.colors.onGoldContainer
                )
            }
        }
    }
}

@Composable
internal fun IncomingDuelHeroCard(
    format: String,
    headline: String,
    description: String,
    status: String,
    avatarLabel: String,
    avatar: Int? = null,
    badge: String = stringResource(R.string.home_duel_incoming_tag),
    onOpenChallenge: () -> Unit
) {
    val heroBg = TrendzTheme.colors.heroBannerBg
    val heroAccent = TrendzTheme.colors.heroBannerAccent

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("incoming_duel_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = heroBg,
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(heroBg, Color(0xFF10223A))
                    )
                )
        ) {
            // Subtle background abacus rod motif
            Canvas(
                modifier = Modifier
                    .matchParentSize()
            ) {
                val rodColor = Color.White.copy(alpha = 0.06f)
                val beadColor = heroAccent.copy(alpha = 0.12f)
                for (i in 0..2) {
                    val y = size.height * (0.22f + i * 0.28f)
                    drawLine(
                        color = rodColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2.dp.toPx()
                    )
                    val cx = size.width * (0.78f + (i % 2) * 0.11f)
                    val rx = 18.dp.toPx()
                    val ry = 11.dp.toPx()
                    val path = Path().apply {
                        moveTo(cx, y - ry)
                        lineTo(cx + rx, y)
                        lineTo(cx, y + ry)
                        lineTo(cx - rx, y)
                        close()
                    }
                    drawPath(path = path, color = beadColor)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    FormatChip(
                        code = format,
                        containerColor = heroAccent.copy(alpha = 0.20f),
                        contentColor = heroAccent
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AvatarBadge(
                        drawableRes = avatar,
                        contentDescription = avatarLabel,
                        ringColor = heroAccent,
                        size = 62.dp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.86f)
                        )
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = Color.White.copy(alpha = 0.10f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = heroAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.90f)
                        )
                    }
                }

                Button(
                    onClick = onOpenChallenge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("open_challenge_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_open_challenge),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletedDuelHeroCard(
    result: DuelResult,
    onViewResult: () -> Unit,
    onPlayAgain: () -> Unit
) {
    val badgeColor = when (result.outcome) {
        DuelOutcome.WIN -> TrendzTheme.colors.success
        DuelOutcome.LOSS -> MaterialTheme.colorScheme.secondary
        DuelOutcome.DRAW -> TrendzTheme.colors.gold
    }

    val summaryHeadline = when (result.outcome) {
        DuelOutcome.WIN -> if (result.decisionReason == DuelDecisionReason.FASTER_TIME_TIEBREAK) {
            "You beat ${result.opponentName} on speed"
        } else {
            "You beat ${result.opponentName}!"
        }
        DuelOutcome.LOSS -> if (result.decisionReason == DuelDecisionReason.FASTER_TIME_TIEBREAK) {
            "${result.opponentName} won on speed"
        } else {
            "${result.opponentName} won this duel"
        }
        DuelOutcome.DRAW -> "Exact draw with ${result.opponentName}"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("completed_duel_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, badgeColor.copy(alpha = 0.45f)),
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_duel_completed_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor
                        )
                    }
                }
                FormatChip(code = result.format.code)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AvatarBadge(
                    drawableRes = R.drawable.img_avatar_riya,
                    contentDescription = stringResource(R.string.cd_riya_avatar),
                    ringColor = badgeColor,
                    size = 54.dp
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = summaryHeadline,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "You ${result.studentCorrect}/${result.totalQuestions} (${TimeFormatter.formatScorecardTime(result.studentTimeMillis)}) · " +
                            "${result.opponentName} ${result.opponentCorrect}/${result.totalQuestions} (${TimeFormatter.formatScorecardTime(result.opponentTimeMillis)})",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = NumericFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onViewResult,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_view_result_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = stringResource(R.string.home_view_result),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Button(
                    onClick = onPlayAgain,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_play_again_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_play_again),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun TeacherTaskSection(
    task: TeacherTask
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.home_section_teacher_task),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("teacher_task_card"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Assignment,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        FormatChip(
                            code = task.formatTag,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = task.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(R.string.home_task_assigned_by, task.teacherName)} · ${task.dueLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalBestSection(
    summary: PersonalBestSummary
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.home_section_personal_best),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("personal_best_card"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.home_pb_best_score),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${summary.bestCorrect}/${summary.bestTotal} in ${TimeFormatter.formatScorecardTime(summary.fastestTimeMillis)}",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = NumericFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = TrendzTheme.colors.gold,
                        modifier = Modifier.size(28.dp)
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CompactStatItem(
                        label = stringResource(R.string.home_pb_duels_played),
                        value = summary.totalDuelsPlayed.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    CompactStatItem(
                        label = stringResource(R.string.home_pb_wins),
                        value = summary.winsCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    CompactStatItem(
                        label = "Format",
                        value = summary.formatCode,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = NumericFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
