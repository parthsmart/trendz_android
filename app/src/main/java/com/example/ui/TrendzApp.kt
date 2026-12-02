package com.example.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.LocalSampleDuelRepository
import com.example.domain.logic.DuelScoringEngine
import com.example.domain.model.QuestionAnswerRecord
import com.example.ui.screens.DuelInvitationScreen
import com.example.ui.screens.DuelResultScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayRoundScreen
import com.example.ui.state.TrendzScreen
import com.example.ui.state.TrendzUiState
import com.example.ui.state.TrendzViewModel
import com.example.ui.theme.TrendzTrackerTheme

@Composable
fun TrendzApp(
    modifier: Modifier = Modifier,
    viewModel: TrendzViewModel = viewModel(factory = TrendzViewModel.provideFactory())
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onLifecycleStop()
                Lifecycle.Event.ON_START -> viewModel.onLifecycleStart()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    TrendzAppContent(
        uiState = uiState,
        onOpenChallenge = viewModel::openChallenge,
        onViewLatestResult = viewModel::openLatestResult,
        onStartDuel = viewModel::startDuel,
        onPlayAgain = viewModel::playAgain,
        onBackToHome = viewModel::navigateBackToHome,
        onDigitPressed = viewModel::onDigitPressed,
        onDeletePressed = viewModel::onDeletePressed,
        onSubmitAnswer = viewModel::onSubmitAnswer,
        modifier = modifier
    )
}

@Composable
fun TrendzAppContent(
    uiState: TrendzUiState,
    onOpenChallenge: () -> Unit,
    onViewLatestResult: () -> Unit,
    onStartDuel: () -> Unit,
    onPlayAgain: () -> Unit,
    onBackToHome: () -> Unit,
    onDigitPressed: (Int) -> Unit,
    onDeletePressed: () -> Unit,
    onSubmitAnswer: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Crossfade(
        targetState = uiState.screen,
        animationSpec = tween(durationMillis = 220),
        modifier = modifier,
        label = "trendz_screen_transition"
    ) { screen ->
        when (screen) {
            TrendzScreen.HOME -> {
                HomeScreen(
                    snapshot = uiState.home,
                    onOpenChallenge = onOpenChallenge,
                    onViewLatestResult = onViewLatestResult,
                    onPlayAgain = onPlayAgain
                )
            }

            TrendzScreen.INVITATION -> {
                DuelInvitationScreen(
                    challenge = uiState.activeChallenge,
                    studentName = uiState.home.student.displayName,
                    onBack = onBackToHome,
                    onStartDuel = onStartDuel
                )
            }

            TrendzScreen.PLAY_ROUND -> {
                val activeRound = uiState.activeRound
                if (activeRound != null) {
                    PlayRoundScreen(
                        round = activeRound,
                        onDigitPressed = onDigitPressed,
                        onDeletePressed = onDeletePressed,
                        onSubmitAnswer = onSubmitAnswer,
                        onAbandonRound = onBackToHome
                    )
                } else {
                    HomeScreen(
                        snapshot = uiState.home,
                        onOpenChallenge = onOpenChallenge,
                        onViewLatestResult = onViewLatestResult,
                        onPlayAgain = onPlayAgain
                    )
                }
            }

            TrendzScreen.RESULT -> {
                val result = uiState.currentResult ?: uiState.home.latestResult
                if (result != null) {
                    DuelResultScreen(
                        result = result,
                        onPlayAgain = onPlayAgain,
                        onBackToHome = onBackToHome
                    )
                } else {
                    HomeScreen(
                        snapshot = uiState.home,
                        onOpenChallenge = onOpenChallenge,
                        onViewLatestResult = onViewLatestResult,
                        onPlayAgain = onPlayAgain
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "Home - Incoming Duel")
@Composable
private fun HomePreview() {
    val repo = LocalSampleDuelRepository()
    TrendzTrackerTheme {
        HomeScreen(
            snapshot = repo.homeSnapshot.value,
            onOpenChallenge = {},
            onViewLatestResult = {},
            onPlayAgain = {}
        )
    }
}

@Preview(showBackground = true, name = "Duel Invitation")
@Composable
private fun InvitationPreview() {
    val repo = LocalSampleDuelRepository()
    TrendzTrackerTheme {
        DuelInvitationScreen(
            challenge = repo.getFeaturedChallenge(),
            studentName = repo.homeSnapshot.value.student.displayName,
            onBack = {},
            onStartDuel = {}
        )
    }
}

@Preview(showBackground = true, name = "Duel Result - Tie-Break Win")
@Composable
private fun ResultPreview() {
    val repo = LocalSampleDuelRepository()
    val challenge = repo.getFeaturedChallenge()
    val answers = challenge.questions.mapIndexed { idx, q ->
        QuestionAnswerRecord(
            questionIndex = q.index,
            operands = q.operands,
            submittedAnswer = if (idx == 4) q.correctAnswer - 1 else q.correctAnswer,
            correctAnswer = q.correctAnswer
        )
    }
    val result = DuelScoringEngine.evaluateRound(
        challenge = challenge,
        answers = answers,
        studentTimeMillis = 16_250L,
        studentName = "Aarav"
    )
    TrendzTrackerTheme {
        DuelResultScreen(
            result = result,
            onPlayAgain = {},
            onBackToHome = {}
        )
    }
}
