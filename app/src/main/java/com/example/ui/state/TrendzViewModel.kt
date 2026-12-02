package com.example.ui.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.DuelRepository
import com.example.data.LocalSampleDuelRepository
import com.example.domain.logic.DuelScoringEngine
import com.example.domain.logic.ElapsedClock
import com.example.domain.logic.SystemElapsedClock
import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelQuestion
import com.example.domain.model.QuestionAnswerRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates the four-screen Trendz Duel experience while keeping UI state, timer ticks,
 * duplicate-submission guards, and process/rotation restoration strictly outside Compose.
 */
class TrendzViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val repository: DuelRepository = LocalSampleDuelRepository(),
    private val clock: ElapsedClock = SystemElapsedClock()
) : ViewModel() {

    companion object {
        private const val MAX_INPUT_DIGITS = 3
        private const val TIMER_TICK_MS = 50L

        private const val KEY_SCREEN = "trendz_screen"
        private const val KEY_CHALLENGE_ID = "trendz_challenge_id"
        private const val KEY_QUESTIONS = "trendz_questions"
        private const val KEY_QUESTION_INDEX = "trendz_question_index"
        private const val KEY_CURRENT_INPUT = "trendz_current_input"
        private const val KEY_ANSWERS = "trendz_answers"
        private const val KEY_ACCUMULATED_MS = "trendz_accumulated_ms"

        fun provideFactory(
            repository: DuelRepository = LocalSampleDuelRepository(),
            clock: ElapsedClock = SystemElapsedClock()
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                TrendzViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    repository = repository,
                    clock = clock
                )
            }
        }
    }

    private var timerJob: Job? = null
    private var activeSegmentStartMillis: Long? = null
    private var accumulatedElapsedMillis: Long = 0L
    private val submittedAnswers = linkedMapOf<Int, QuestionAnswerRecord>()

    private val _uiState: MutableStateFlow<TrendzUiState>
    val uiState: StateFlow<TrendzUiState>

    init {
        val snapshot = repository.homeSnapshot.value
        val restored = restoreStateOrDefault(snapshot)
        _uiState = MutableStateFlow(restored)
        uiState = _uiState.asStateFlow()

        viewModelScope.launch {
            repository.homeSnapshot.collect { updatedHome ->
                _uiState.update { state -> state.copy(home = updatedHome) }
            }
        }

        if (restored.screen == TrendzScreen.PLAY_ROUND) {
            resumeTimer()
        }
    }

    fun openChallenge() {
        val challenge = repository.getFeaturedChallenge()
        _uiState.update { state ->
            state.copy(
                screen = TrendzScreen.INVITATION,
                activeChallenge = challenge
            )
        }
        persistScreen(TrendzScreen.INVITATION)
    }

    fun openLatestResult() {
        val latest = _uiState.value.home.latestResult ?: return
        _uiState.update { state ->
            state.copy(
                screen = TrendzScreen.RESULT,
                currentResult = latest
            )
        }
        persistScreen(TrendzScreen.RESULT)
    }

    fun startDuel() {
        val challenge = _uiState.value.activeChallenge
        beginRoundWithChallenge(challenge)
    }

    fun playAgain() {
        val freshChallenge = repository.createFreshReplayChallenge()
        beginRoundWithChallenge(freshChallenge)
    }

    fun navigateBackToHome() {
        stopAndClearRoundState()
        _uiState.update { state ->
            state.copy(
                screen = TrendzScreen.HOME,
                activeChallenge = state.home.featuredChallenge,
                activeRound = null
            )
        }
        persistScreen(TrendzScreen.HOME)
    }

    fun onDigitPressed(digit: Int) {
        if (digit !in 0..9) return
        val currentState = _uiState.value
        if (currentState.screen != TrendzScreen.PLAY_ROUND) return
        val round = currentState.activeRound ?: return

        val currentInput = round.currentInput
        if (currentInput.length >= MAX_INPUT_DIGITS) return

        val nextInput = if (currentInput == "0") {
            digit.toString()
        } else {
            currentInput + digit.toString()
        }

        savedStateHandle[KEY_CURRENT_INPUT] = nextInput
        _uiState.update { state ->
            state.copy(activeRound = round.copy(currentInput = nextInput))
        }
    }

    fun onDeletePressed() {
        val currentState = _uiState.value
        if (currentState.screen != TrendzScreen.PLAY_ROUND) return
        val round = currentState.activeRound ?: return
        if (round.currentInput.isEmpty()) return

        val nextInput = round.currentInput.dropLast(1)
        savedStateHandle[KEY_CURRENT_INPUT] = nextInput
        _uiState.update { state ->
            state.copy(activeRound = round.copy(currentInput = nextInput))
        }
    }

    /**
     * Submits the student's current answer for the active question.
     *
     * Protections:
     * - Empty input cannot advance.
     * - Providing [expectedQuestionIndex] prevents rapid double-taps from submitting or skipping
     *   the next question before recomposition finishes.
     * - Recording answers keyed by question index prevents duplicate scoring of the same question.
     */
    fun onSubmitAnswer(expectedQuestionIndex: Int? = null): Boolean {
        val currentState = _uiState.value
        if (currentState.screen != TrendzScreen.PLAY_ROUND) return false
        val round = currentState.activeRound ?: return false

        val questionIndex = round.currentQuestionIndex
        if (expectedQuestionIndex != null && expectedQuestionIndex != questionIndex) {
            return false
        }
        if (round.currentInput.isBlank()) {
            return false
        }
        if (submittedAnswers.containsKey(questionIndex)) {
            return false
        }

        val parsedAnswer = round.currentInput.toIntOrNull() ?: return false
        val question = round.currentQuestion
        submittedAnswers[questionIndex] = QuestionAnswerRecord(
            questionIndex = question.index,
            operands = question.operands,
            submittedAnswer = parsedAnswer,
            correctAnswer = question.correctAnswer
        )
        savedStateHandle[KEY_ANSWERS] = encodeAnswers(submittedAnswers.values.toList())

        val nextIndex = questionIndex + 1
        if (nextIndex >= round.totalQuestions) {
            finishRound(round.challenge)
        } else {
            savedStateHandle[KEY_QUESTION_INDEX] = nextIndex
            savedStateHandle[KEY_CURRENT_INPUT] = ""
            _uiState.update { state ->
                state.copy(
                    activeRound = round.copy(
                        currentQuestionIndex = nextIndex,
                        currentInput = "",
                        elapsedMillis = computeCurrentElapsedMillis()
                    )
                )
            }
        }
        return true
    }

    /**
     * Pauses the monotonic stopwatch when the app moves to background or activity stops,
     * preserving the accumulated elapsed time in [SavedStateHandle].
     */
    fun onLifecycleStop() {
        if (_uiState.value.screen != TrendzScreen.PLAY_ROUND) return
        accumulatedElapsedMillis = computeCurrentElapsedMillis()
        activeSegmentStartMillis = null
        timerJob?.cancel()
        timerJob = null
        savedStateHandle[KEY_ACCUMULATED_MS] = accumulatedElapsedMillis

        _uiState.update { state ->
            state.activeRound?.let { round ->
                state.copy(
                    activeRound = round.copy(
                        elapsedMillis = accumulatedElapsedMillis,
                        isTimerRunning = false
                    )
                )
            } ?: state
        }
    }

    /**
     * Resumes the monotonic stopwatch when the student returns to the active round.
     */
    fun onLifecycleStart() {
        if (_uiState.value.screen == TrendzScreen.PLAY_ROUND && activeSegmentStartMillis == null) {
            resumeTimer()
        }
    }

    private fun beginRoundWithChallenge(challenge: DuelChallenge) {
        stopAndClearRoundState()
        accumulatedElapsedMillis = 0L
        activeSegmentStartMillis = clock.elapsedRealtimeMillis()

        savedStateHandle[KEY_SCREEN] = TrendzScreen.PLAY_ROUND.name
        savedStateHandle[KEY_CHALLENGE_ID] = challenge.id
        savedStateHandle[KEY_QUESTIONS] = encodeQuestions(challenge.questions)
        savedStateHandle[KEY_QUESTION_INDEX] = 0
        savedStateHandle[KEY_CURRENT_INPUT] = ""
        savedStateHandle[KEY_ANSWERS] = ""
        savedStateHandle[KEY_ACCUMULATED_MS] = 0L

        _uiState.update { state ->
            state.copy(
                screen = TrendzScreen.PLAY_ROUND,
                activeChallenge = challenge,
                activeRound = ActiveRoundState(
                    challenge = challenge,
                    currentQuestionIndex = 0,
                    currentInput = "",
                    elapsedMillis = 0L,
                    isTimerRunning = true
                )
            )
        }
        startTickerLoop()
    }

    private fun finishRound(challenge: DuelChallenge) {
        val totalTimeMillis = computeCurrentElapsedMillis()
        timerJob?.cancel()
        timerJob = null
        activeSegmentStartMillis = null

        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = submittedAnswers.values.toList(),
            studentTimeMillis = totalTimeMillis,
            studentName = _uiState.value.home.student.displayName
        )

        repository.recordDuelResult(result)
        val updatedHome = repository.homeSnapshot.value
        clearRoundSavedState()
        persistScreen(TrendzScreen.RESULT)

        _uiState.update { state ->
            state.copy(
                screen = TrendzScreen.RESULT,
                home = updatedHome,
                activeChallenge = updatedHome.featuredChallenge,
                activeRound = null,
                currentResult = result
            )
        }
    }

    private fun resumeTimer() {
        activeSegmentStartMillis = clock.elapsedRealtimeMillis()
        _uiState.update { state ->
            state.activeRound?.let { round ->
                state.copy(activeRound = round.copy(isTimerRunning = true))
            } ?: state
        }
        startTickerLoop()
    }

    private fun startTickerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(TIMER_TICK_MS)
                val currentElapsed = computeCurrentElapsedMillis()
                savedStateHandle[KEY_ACCUMULATED_MS] = currentElapsed
                _uiState.update { state ->
                    val round = state.activeRound ?: return@update state
                    state.copy(activeRound = round.copy(elapsedMillis = currentElapsed))
                }
            }
        }
    }

    private fun computeCurrentElapsedMillis(): Long {
        val start = activeSegmentStartMillis ?: return accumulatedElapsedMillis
        val delta = (clock.elapsedRealtimeMillis() - start).coerceAtLeast(0L)
        return accumulatedElapsedMillis + delta
    }

    private fun stopAndClearRoundState() {
        timerJob?.cancel()
        timerJob = null
        activeSegmentStartMillis = null
        accumulatedElapsedMillis = 0L
        submittedAnswers.clear()
        clearRoundSavedState()
    }

    private fun clearRoundSavedState() {
        savedStateHandle.remove<String>(KEY_CHALLENGE_ID)
        savedStateHandle.remove<String>(KEY_QUESTIONS)
        savedStateHandle.remove<Int>(KEY_QUESTION_INDEX)
        savedStateHandle.remove<String>(KEY_CURRENT_INPUT)
        savedStateHandle.remove<String>(KEY_ANSWERS)
        savedStateHandle.remove<Long>(KEY_ACCUMULATED_MS)
    }

    private fun persistScreen(screen: TrendzScreen) {
        savedStateHandle[KEY_SCREEN] = screen.name
    }

    private fun restoreStateOrDefault(snapshot: com.example.domain.model.HomeSnapshot): TrendzUiState {
        val savedScreenName = savedStateHandle.get<String>(KEY_SCREEN)
        val savedScreen = TrendzScreen.entries.firstOrNull { it.name == savedScreenName }
            ?: TrendzScreen.HOME

        val baseChallenge = snapshot.featuredChallenge

        if (savedScreen == TrendzScreen.PLAY_ROUND) {
            val encodedQuestions = savedStateHandle.get<String>(KEY_QUESTIONS)
            val restoredQuestions = decodeQuestions(encodedQuestions) ?: baseChallenge.questions
            val restoredChallengeId = savedStateHandle.get<String>(KEY_CHALLENGE_ID) ?: baseChallenge.id
            val restoredChallenge = baseChallenge.copy(
                id = restoredChallengeId,
                questions = restoredQuestions
            )
            val savedIndex = (savedStateHandle.get<Int>(KEY_QUESTION_INDEX) ?: 0)
                .coerceIn(0, restoredQuestions.lastIndex)
            val savedInput = savedStateHandle.get<String>(KEY_CURRENT_INPUT).orEmpty()
            val savedElapsed = (savedStateHandle.get<Long>(KEY_ACCUMULATED_MS) ?: 0L).coerceAtLeast(0L)
            accumulatedElapsedMillis = savedElapsed

            val decodedAnswers = decodeAnswers(
                raw = savedStateHandle.get<String>(KEY_ANSWERS),
                questions = restoredQuestions
            )
            submittedAnswers.clear()
            decodedAnswers.forEach { submittedAnswers[it.questionIndex] = it }

            return TrendzUiState(
                screen = TrendzScreen.PLAY_ROUND,
                home = snapshot,
                activeChallenge = restoredChallenge,
                activeRound = ActiveRoundState(
                    challenge = restoredChallenge,
                    currentQuestionIndex = savedIndex,
                    currentInput = savedInput,
                    elapsedMillis = savedElapsed,
                    isTimerRunning = true
                ),
                currentResult = snapshot.latestResult
            )
        }

        if (savedScreen == TrendzScreen.RESULT && snapshot.latestResult != null) {
            return TrendzUiState(
                screen = TrendzScreen.RESULT,
                home = snapshot,
                activeChallenge = baseChallenge,
                currentResult = snapshot.latestResult
            )
        }

        val resolvedScreen = if (savedScreen == TrendzScreen.RESULT) TrendzScreen.HOME else savedScreen
        return TrendzUiState(
            screen = resolvedScreen,
            home = snapshot,
            activeChallenge = baseChallenge,
            currentResult = snapshot.latestResult
        )
    }

    private fun encodeQuestions(questions: List<DuelQuestion>): String =
        questions.joinToString("|") { q -> q.operands.joinToString(",") }

    private fun decodeQuestions(raw: String?): List<DuelQuestion>? {
        if (raw.isNullOrBlank()) return null
        val rows = raw.split("|").mapIndexedNotNull { idx, part ->
            val nums = part.split(",").mapNotNull { it.toIntOrNull() }
            if (nums.isEmpty()) null else DuelQuestion(index = idx, operands = nums)
        }
        return rows.takeIf { it.isNotEmpty() }
    }

    private fun encodeAnswers(answers: List<QuestionAnswerRecord>): String =
        answers.joinToString("|") { "${it.questionIndex}:${it.submittedAnswer}" }

    private fun decodeAnswers(
        raw: String?,
        questions: List<DuelQuestion>
    ): List<QuestionAnswerRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("|").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size != 2) return@mapNotNull null
            val idx = parts[0].toIntOrNull() ?: return@mapNotNull null
            val submitted = parts[1].toIntOrNull() ?: return@mapNotNull null
            val question = questions.getOrNull(idx) ?: return@mapNotNull null
            QuestionAnswerRecord(
                questionIndex = idx,
                operands = question.operands,
                submittedAnswer = submitted,
                correctAnswer = question.correctAnswer
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }
}
