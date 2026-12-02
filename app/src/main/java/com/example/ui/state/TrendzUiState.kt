package com.example.ui.state

import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelQuestion
import com.example.domain.model.DuelResult
import com.example.domain.model.HomeSnapshot

enum class TrendzScreen {
    HOME,
    INVITATION,
    PLAY_ROUND,
    RESULT
}

data class ActiveRoundState(
    val challenge: DuelChallenge,
    val currentQuestionIndex: Int,
    val currentInput: String,
    val elapsedMillis: Long,
    val isTimerRunning: Boolean
) {
    val currentQuestion: DuelQuestion
        get() = challenge.questions[currentQuestionIndex.coerceIn(0, challenge.questions.lastIndex)]

    val totalQuestions: Int
        get() = challenge.questions.size

    val canSubmit: Boolean
        get() = currentInput.isNotBlank()

    val isLastQuestion: Boolean
        get() = currentQuestionIndex >= challenge.questions.lastIndex
}

data class TrendzUiState(
    val screen: TrendzScreen,
    val home: HomeSnapshot,
    val activeChallenge: DuelChallenge,
    val activeRound: ActiveRoundState? = null,
    val currentResult: DuelResult? = null
)
