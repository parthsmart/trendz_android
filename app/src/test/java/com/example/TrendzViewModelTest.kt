package com.example

import androidx.lifecycle.SavedStateHandle
import com.example.data.LocalSampleDuelRepository
import com.example.domain.logic.ElapsedClock
import com.example.domain.model.DuelDecisionReason
import com.example.domain.model.DuelOutcome
import com.example.ui.state.TrendzScreen
import com.example.ui.state.TrendzViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class TrendzViewModelTest {

    private class FakeClock(var nowMillis: Long = 1_000L) : ElapsedClock {
        override fun elapsedRealtimeMillis(): Long = nowMillis
    }

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `empty answer cannot advance question`() {
        val clock = FakeClock()
        val vm = TrendzViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = LocalSampleDuelRepository(Random(42)),
            clock = clock
        )

        vm.openChallenge()
        vm.startDuel()

        assertEquals(0, vm.uiState.value.activeRound?.currentQuestionIndex)
        val accepted = vm.onSubmitAnswer(expectedQuestionIndex = 0)

        assertFalse(accepted)
        assertEquals(0, vm.uiState.value.activeRound?.currentQuestionIndex)
        assertEquals(TrendzScreen.PLAY_ROUND, vm.uiState.value.screen)
    }

    @Test
    fun `rapid double tap does not skip the next question or double-score`() {
        val clock = FakeClock()
        val vm = TrendzViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = LocalSampleDuelRepository(Random(42)),
            clock = clock
        )

        vm.openChallenge()
        vm.startDuel()

        // Enter multi-digit answer "21" for question 0
        vm.onDigitPressed(2)
        vm.onDigitPressed(1)
        assertEquals("21", vm.uiState.value.activeRound?.currentInput)

        // First tap succeeds and advances to question 1
        assertTrue(vm.onSubmitAnswer(expectedQuestionIndex = 0))
        assertEquals(1, vm.uiState.value.activeRound?.currentQuestionIndex)
        assertEquals("", vm.uiState.value.activeRound?.currentInput)

        // Rapid second tap with stale question index 0 is ignored
        assertFalse(vm.onSubmitAnswer(expectedQuestionIndex = 0))
        // Even a second tap with current index 1 while empty is ignored
        assertFalse(vm.onSubmitAnswer(expectedQuestionIndex = 1))
        assertEquals(1, vm.uiState.value.activeRound?.currentQuestionIndex)
    }

    @Test
    fun `clock starts only when startDuel is tapped and pauses across app switches`() {
        val clock = FakeClock(nowMillis = 5_000L)
        val vm = TrendzViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = LocalSampleDuelRepository(Random(42)),
            clock = clock
        )

        // Viewing Home and Invitation should not start the clock
        clock.nowMillis += 10_000L
        vm.openChallenge()
        clock.nowMillis += 10_000L
        assertNull(vm.uiState.value.activeRound)

        // Clock starts at 0 when Start duel is tapped
        vm.startDuel()
        assertEquals(0L, vm.uiState.value.activeRound?.elapsedMillis)

        // Student plays for 4.2s, then briefly switches apps for 30s
        clock.nowMillis += 4_200L
        vm.onLifecycleStop()
        assertEquals(4_200L, vm.uiState.value.activeRound?.elapsedMillis)
        assertEquals(false, vm.uiState.value.activeRound?.isTimerRunning)

        clock.nowMillis += 30_000L
        vm.onLifecycleStart()

        // Play for another 3.8s -> total elapsed must be 8.0s (not 38.0s)
        clock.nowMillis += 3_800L
        vm.onLifecycleStop()
        assertEquals(8_000L, vm.uiState.value.activeRound?.elapsedMillis)
    }

    @Test
    fun `savedStateHandle preserves active question, typed multi-digit input, and prior answers on recreation`() {
        val sharedHandle = SavedStateHandle()
        val repo = LocalSampleDuelRepository(Random(42))
        val clock = FakeClock(nowMillis = 1_000L)

        val vm1 = TrendzViewModel(sharedHandle, repo, clock)
        vm1.openChallenge()
        vm1.startDuel()

        // Answer Q0 correctly ("21")
        vm1.onDigitPressed(2)
        vm1.onDigitPressed(1)
        clock.nowMillis += 3_000L
        vm1.onSubmitAnswer(expectedQuestionIndex = 0)

        // Partially type "2" on Q1 before rotation/process recreation
        vm1.onDigitPressed(2)
        clock.nowMillis += 2_500L
        vm1.onLifecycleStop()

        // Recreate ViewModel with the same SavedStateHandle
        val vm2 = TrendzViewModel(sharedHandle, repo, clock)
        assertEquals(TrendzScreen.PLAY_ROUND, vm2.uiState.value.screen)
        assertEquals(1, vm2.uiState.value.activeRound?.currentQuestionIndex)
        assertEquals("2", vm2.uiState.value.activeRound?.currentInput)
        assertEquals(5_500L, vm2.uiState.value.activeRound?.elapsedMillis)

        // Finish remaining digit ("3" -> "23") and complete the rest of the round
        vm2.onDigitPressed(3)
        assertEquals("23", vm2.uiState.value.activeRound?.currentInput)
        vm2.onSubmitAnswer(expectedQuestionIndex = 1)
        assertEquals(2, vm2.uiState.value.activeRound?.currentQuestionIndex)
    }

    @Test
    fun `completing round calculates result, updates Home snapshot, and Play again starts fresh round`() {
        val clock = FakeClock(nowMillis = 10_000L)
        val repo = LocalSampleDuelRepository(Random(123))
        val vm = TrendzViewModel(SavedStateHandle(), repo, clock)

        vm.openChallenge()
        vm.startDuel()

        val initialQuestions = vm.uiState.value.activeRound!!.challenge.questions
        // Answer first 4 correctly and 5th wrong -> 4/5 in 15_000ms (beats Riya's 4/5 in 18_600ms via tie-break!)
        initialQuestions.forEachIndexed { idx, q ->
            val answer = if (idx < 4) q.correctAnswer else q.correctAnswer + 1
            answer.toString().forEach { ch -> vm.onDigitPressed(ch.digitToInt()) }
            clock.nowMillis += 3_000L
            assertTrue(vm.onSubmitAnswer(expectedQuestionIndex = idx))
        }

        assertEquals(TrendzScreen.RESULT, vm.uiState.value.screen)
        val result = vm.uiState.value.currentResult
        assertNotNull(result)
        assertEquals(4, result!!.studentCorrect)
        assertEquals(15_000L, result.studentTimeMillis)
        assertEquals(DuelOutcome.WIN, result.outcome)
        assertEquals(DuelDecisionReason.FASTER_TIME_TIEBREAK, result.decisionReason)

        // Back to Home shows completed result instead of unanswered invitation
        vm.navigateBackToHome()
        assertEquals(TrendzScreen.HOME, vm.uiState.value.screen)
        assertNotNull(vm.uiState.value.home.latestResult)
        assertEquals(7, vm.uiState.value.home.personalBest.totalDuelsPlayed)
        assertEquals(5, vm.uiState.value.home.personalBest.winsCount)

        // Play again starts a fresh local 5-question round
        vm.playAgain()
        assertEquals(TrendzScreen.PLAY_ROUND, vm.uiState.value.screen)
        val replayRound = vm.uiState.value.activeRound!!
        assertEquals(0, replayRound.currentQuestionIndex)
        assertEquals(5, replayRound.totalQuestions)
        assertNotEquals(initialQuestions.map { it.operands }, replayRound.challenge.questions.map { it.operands })
    }
}
