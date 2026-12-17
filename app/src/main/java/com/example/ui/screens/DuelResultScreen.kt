package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TrendingUp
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.logic.TimeFormatter
import com.example.domain.model.DuelDecisionReason
import com.example.domain.model.DuelOutcome
import com.example.domain.model.DuelResult
import com.example.domain.model.QuestionAnswerRecord
import com.example.ui.components.AvatarBadge
import com.example.ui.components.FormatChip
import com.example.ui.components.WinCelebrationBurst
import com.example.ui.theme.NumericFontFamily
import com.example.ui.theme.TrendzTheme

@Composable
fun DuelResultScreen(
    result: DuelResult,
    onPlayAgain: () -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackToHome)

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
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                OutcomeHeroBanner(result = result)

                if (result.decisionReason == DuelDecisionReason.FASTER_TIME_TIEBREAK) {
                    TieBreakCalloutBanner(result = result)
                }

                OfficialScorecardCard(result = result)

                QuestionBreakdownCard(answers = result.answers)

                Spacer(modifier = Modifier.height(6.dp))
            }

            // Bottom action bar: Play again + Back to Home
            Surface(
                color = MaterialTheme.colorScheme.background,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onBackToHome,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("back_to_home_button"),
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.result_back_home),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Button(
                        onClick = onPlayAgain,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("play_again_button"),
                        shape = RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.result_play_again),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeHeroBanner(result: DuelResult) {
    val isWin = result.outcome == DuelOutcome.WIN
    val isDraw = result.outcome == DuelOutcome.DRAW
    val isTimeDecided = result.decisionReason == DuelDecisionReason.FASTER_TIME_TIEBREAK

    val heroStart = when (result.outcome) {
        DuelOutcome.WIN -> Color(0xFF143D2B)
        DuelOutcome.LOSS -> TrendzTheme.colors.heroBannerBg
        DuelOutcome.DRAW -> Color(0xFF3A2D12)
    }
    val heroEnd = when (result.outcome) {
        DuelOutcome.WIN -> Color(0xFF0E291D)
        DuelOutcome.LOSS -> Color(0xFF102038)
        DuelOutcome.DRAW -> Color(0xFF241B09)
    }
    val accent = when (result.outcome) {
        DuelOutcome.WIN -> TrendzTheme.colors.heroBannerAccent
        DuelOutcome.LOSS -> MaterialTheme.colorScheme.primary
        DuelOutcome.DRAW -> TrendzTheme.colors.heroBannerAccent
    }

    val badgeText = when (result.outcome) {
        DuelOutcome.WIN -> stringResource(R.string.result_win_badge)
        DuelOutcome.LOSS -> stringResource(R.string.result_loss_badge)
        DuelOutcome.DRAW -> stringResource(R.string.result_draw_badge)
    }

    val headline = when (result.outcome) {
        DuelOutcome.WIN -> if (isTimeDecided) {
            stringResource(R.string.result_win_tiebreak_headline, result.opponentName)
        } else {
            stringResource(R.string.result_win_headline, result.opponentName)
        }
        DuelOutcome.LOSS -> if (isTimeDecided) {
            stringResource(R.string.result_loss_tiebreak_headline, result.opponentName)
        } else {
            stringResource(R.string.result_loss_headline, result.opponentName)
        }
        DuelOutcome.DRAW -> stringResource(R.string.result_draw_headline, result.opponentName)
    }

    val subline = when (result.outcome) {
        DuelOutcome.WIN -> stringResource(R.string.result_win_subline)
        DuelOutcome.LOSS -> stringResource(R.string.result_loss_subline)
        DuelOutcome.DRAW -> stringResource(R.string.result_draw_subline)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("result_outcome_banner"),
        shape = MaterialTheme.shapes.extraLarge,
        color = heroStart,
        shadowElevation = 5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(heroStart, heroEnd)))
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isWin) {
                    WinCelebrationBurst(modifier = Modifier.fillMaxSize())
                }
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.22f),
                    border = BorderStroke(2.dp, accent),
                    modifier = Modifier.size(62.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                isWin -> Icons.Rounded.EmojiEvents
                                isDraw -> Icons.Rounded.Handshake
                                else -> Icons.Rounded.TrendingUp
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.20f)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = headline,
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 26.sp),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("result_headline_text")
            )

            Text(
                text = subline,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TieBreakCalloutBanner(result: DuelResult) {
    val deltaText = TimeFormatter.formatTimeDelta(result.timeDifferenceMillis)
    val message = if (result.outcome == DuelOutcome.WIN) {
        stringResource(
            R.string.result_tiebreak_banner_win,
            result.studentCorrect,
            result.totalQuestions,
            deltaText
        )
    } else {
        stringResource(
            R.string.result_tiebreak_banner_loss,
            result.studentCorrect,
            result.totalQuestions,
            result.opponentName,
            deltaText
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tiebreak_explanation_banner"),
        shape = MaterialTheme.shapes.large,
        color = TrendzTheme.colors.goldContainer,
        border = BorderStroke(1.2.dp, TrendzTheme.colors.gold.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = TrendzTheme.colors.gold,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = TrendzTheme.colors.onGoldContainer
            )
        }
    }
}

@Composable
private fun OfficialScorecardCard(result: DuelResult) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("result_scorecard"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.result_scorecard_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FormatChip(code = result.format.code)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScorecardPlayerColumn(
                    playerName = stringResource(R.string.result_you_label, result.studentName),
                    avatarRes = R.drawable.img_avatar_aarav,
                    avatarCd = stringResource(R.string.cd_student_avatar),
                    correct = result.studentCorrect,
                    total = result.totalQuestions,
                    timeMillis = result.studentTimeMillis,
                    isWinner = result.outcome == DuelOutcome.WIN,
                    scoreTag = "student_score_text",
                    timeTag = "student_time_text",
                    modifier = Modifier.weight(1f)
                )

                ScorecardPlayerColumn(
                    playerName = result.opponentName,
                    avatarRes = R.drawable.img_avatar_riya,
                    avatarCd = stringResource(R.string.cd_riya_avatar),
                    correct = result.opponentCorrect,
                    total = result.totalQuestions,
                    timeMillis = result.opponentTimeMillis,
                    isWinner = result.outcome == DuelOutcome.LOSS,
                    scoreTag = "opponent_score_text",
                    timeTag = "opponent_time_text",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun ScorecardPlayerColumn(
    playerName: String,
    avatarRes: Int?,
    avatarCd: String,
    correct: Int,
    total: Int,
    timeMillis: Long,
    isWinner: Boolean,
    scoreTag: String,
    timeTag: String,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isWinner) {
        TrendzTheme.colors.success
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = if (isWinner) {
        TrendzTheme.colors.successContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(if (isWinner) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AvatarBadge(
                drawableRes = avatarRes,
                contentDescription = avatarCd,
                ringColor = if (isWinner) TrendzTheme.colors.success else MaterialTheme.colorScheme.outline,
                size = 48.dp
            )
            Text(
                text = playerName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "$correct / $total",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = NumericFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp
                ),
                color = if (isWinner) TrendzTheme.colors.success else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(scoreTag)
            )
            Text(
                text = TimeFormatter.formatScorecardTime(timeMillis),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = NumericFontFamily
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(timeTag)
            )
        }
    }
}

@Composable
private fun QuestionBreakdownCard(answers: List<QuestionAnswerRecord>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.result_breakdown_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            answers.forEachIndexed { idx, record ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (record.isCorrect) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Cancel
                            },
                            contentDescription = null,
                            tint = if (record.isCorrect) {
                                TrendzTheme.colors.success
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Q${record.questionIndex + 1} · ${record.operands.joinToString(" + ")}",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!record.isCorrect) {
                                Text(
                                    text = "${stringResource(R.string.result_your_answer, record.submittedAnswer)} · ${stringResource(R.string.result_correct_answer, record.correctAnswer)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    Text(
                        text = "= ${record.correctAnswer}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = NumericFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (record.isCorrect) {
                            TrendzTheme.colors.success
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
