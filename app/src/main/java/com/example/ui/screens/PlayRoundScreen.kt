package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.logic.TimeFormatter
import com.example.ui.components.RoundProgressBeads
import com.example.ui.state.ActiveRoundState
import com.example.ui.theme.NumericFontFamily
import com.example.ui.theme.TrendzTheme

@Composable
fun PlayRoundScreen(
    round: ActiveRoundState,
    onDigitPressed: (Int) -> Unit,
    onDeletePressed: () -> Unit,
    onSubmitAnswer: (Int) -> Unit,
    onAbandonRound: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        showLeaveDialog = true
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.play_leave_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.play_leave_body),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveDialog = false
                        onAbandonRound()
                    },
                    modifier = Modifier.testTag("leave_round_confirm_button")
                ) {
                    Text(
                        text = stringResource(R.string.play_leave_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLeaveDialog = false },
                    modifier = Modifier.testTag("leave_round_cancel_button")
                ) {
                    Text(text = stringResource(R.string.play_leave_cancel))
                }
            }
        )
    }

    // Visually quiet, calm drill surface
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val availableHeight = maxHeight
            val isLandscapeSplit = maxWidth >= 540.dp && maxWidth > availableHeight
            val isCompactHeight = availableHeight < 640.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                PlayTopBar(
                    currentQuestionNumber = round.currentQuestionIndex + 1,
                    totalQuestions = round.totalQuestions,
                    elapsedMillis = round.elapsedMillis,
                    onExitClick = { showLeaveDialog = true }
                )

                if (isLandscapeSplit) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OperandDrillStage(
                            operands = round.currentQuestion.operands,
                            currentInput = round.currentInput,
                            operandFontSize = if (availableHeight < 380.dp) 30.sp else 38.sp,
                            answerFontSize = if (availableHeight < 380.dp) 28.sp else 34.sp,
                            compact = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        NumericKeypad(
                            canSubmit = round.canSubmit,
                            isLastQuestion = round.isLastQuestion,
                            keyMinHeight = if (availableHeight < 380.dp) 48.dp else 54.dp,
                            onDigitPressed = onDigitPressed,
                            onDeletePressed = onDeletePressed,
                            onSubmitPressed = { onSubmitAnswer(round.currentQuestionIndex) },
                            modifier = Modifier
                                .weight(1.1f)
                                .widthIn(max = 380.dp)
                        )
                    }
                } else {
                    OperandDrillStage(
                        operands = round.currentQuestion.operands,
                        currentInput = round.currentInput,
                        operandFontSize = if (isCompactHeight) 38.sp else 46.sp,
                        answerFontSize = if (isCompactHeight) 32.sp else 38.sp,
                        compact = isCompactHeight,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 14.dp))

                    NumericKeypad(
                        canSubmit = round.canSubmit,
                        isLastQuestion = round.isLastQuestion,
                        keyMinHeight = if (isCompactHeight) 50.dp else 58.dp,
                        onDigitPressed = onDigitPressed,
                        onDeletePressed = onDeletePressed,
                        onSubmitPressed = { onSubmitAnswer(round.currentQuestionIndex) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayTopBar(
    currentQuestionNumber: Int,
    totalQuestions: Int,
    elapsedMillis: Long,
    onExitClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onExitClick,
            modifier = Modifier.testTag("play_exit_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.play_question_counter,
                    currentQuestionNumber,
                    totalQuestions
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("question_progress_text")
            )
            RoundProgressBeads(
                currentIndex = currentQuestionNumber - 1,
                totalQuestions = totalQuestions
            )
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = TimeFormatter.formatStopwatch(elapsedMillis),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = NumericFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("round_timer_text")
                )
            }
        }
    }
}

@Composable
internal fun OperandDrillStage(
    operands: List<Int>,
    currentInput: String,
    operandFontSize: TextUnit,
    answerFontSize: TextUnit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 320.dp)
                .testTag("question_operand_card"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 28.dp,
                        vertical = if (compact) 14.dp else 22.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.play_add_prompt, operands.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(if (compact) 8.dp else 14.dp))

                // Vertical abacus operand stack
                Column(
                    modifier = Modifier.width(120.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                ) {
                    operands.forEachIndexed { index, value ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (index == operands.lastIndex) "+" else "",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = value.toString(),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = operandFontSize,
                                    lineHeight = operandFontSize * 1.12f
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("operand_row_$index")
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier
                        .width(148.dp)
                        .padding(vertical = if (compact) 10.dp else 14.dp),
                    thickness = 2.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )

                // Answer box
                Surface(
                    modifier = Modifier
                        .width(156.dp)
                        .heightIn(min = if (compact) 52.dp else 62.dp)
                        .testTag("answer_display_box"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (currentInput.isNotEmpty()) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = if (currentInput.isNotEmpty()) 2.dp else 1.dp,
                        color = if (currentInput.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = currentInput.ifEmpty { stringResource(R.string.play_answer_placeholder) },
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFamily = NumericFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = answerFontSize
                            ),
                            color = if (currentInput.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("answer_display_text")
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NumericKeypad(
    canSubmit: Boolean,
    isLastQuestion: Boolean,
    keyMinHeight: Dp,
    onDigitPressed: (Int) -> Unit,
    onDeletePressed: () -> Unit,
    onSubmitPressed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val digitRows = listOf(
            listOf(1, 2, 3),
            listOf(4, 5, 6),
            listOf(7, 8, 9)
        )

        digitRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { digit ->
                    KeypadDigitButton(
                        digit = digit,
                        minHeight = keyMinHeight,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDigitPressed(digit)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Bottom row: Delete | 0 | Next/Finish
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDeletePressed()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = keyMinHeight)
                    .testTag("keypad_delete"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = stringResource(R.string.cd_delete_digit),
                    modifier = Modifier.size(24.dp)
                )
            }

            KeypadDigitButton(
                digit = 0,
                minHeight = keyMinHeight,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDigitPressed(0)
                },
                modifier = Modifier.weight(1f)
            )

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSubmitPressed()
                },
                enabled = canSubmit,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = keyMinHeight)
                    .testTag("keypad_submit"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    disabledContainerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text(
                    text = if (isLastQuestion) {
                        stringResource(R.string.play_finish)
                    } else {
                        stringResource(R.string.play_submit)
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (isLastQuestion) {
                        Icons.Rounded.Check
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = stringResource(R.string.cd_submit_answer),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun KeypadDigitButton(
    digit: Int,
    minHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = minHeight)
            .testTag("keypad_digit_$digit"),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TrendzTheme.colors.keypadSurface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        contentPadding = PaddingValues(0.dp)
    ) {
        Text(
            text = digit.toString(),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = NumericFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp
            )
        )
    }
}
