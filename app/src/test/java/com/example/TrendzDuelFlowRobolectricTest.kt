package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.example.data.LocalSampleDuelRepository
import com.example.domain.logic.ElapsedClock
import com.example.ui.TrendzApp
import com.example.ui.state.TrendzViewModel
import com.example.ui.theme.TrendzTrackerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrendzDuelFlowRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class SteppingClock : ElapsedClock {
        private var current = 1_000L
        override fun elapsedRealtimeMillis(): Long {
            current += 1_000L
            return current
        }
    }

    @Test
    fun `complete four screen duel flow updates home with completed result`() {
        val repository = LocalSampleDuelRepository(Random(99))
        val viewModel = TrendzViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = repository,
            clock = SteppingClock()
        )

        composeTestRule.setContent {
            TrendzTrackerTheme {
                TrendzApp(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        // 1. Student Home shows incoming duel from Riya
        composeTestRule.onNodeWithTag("incoming_duel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_challenge_button").performClick()
        composeTestRule.waitForIdle()

        // 2. Duel Invitation -> tap Start duel
        composeTestRule.onNodeWithTag("start_duel_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // 3. Play Round -> empty answer submit is disabled
        composeTestRule.onNodeWithTag("question_progress_text").assertTextContains("Question 1 of 5")
        composeTestRule.onNodeWithTag("keypad_submit").assertIsNotEnabled()

        // Answer all 5 sample questions correctly (21, 23, 25, 28, 23)
        val expectedAnswers = listOf("21", "23", "25", "28", "23")
        expectedAnswers.forEach { answer ->
            answer.forEach { ch ->
                composeTestRule.onNodeWithTag("keypad_digit_$ch").performClick()
            }
            composeTestRule.onNodeWithTag("keypad_submit").performClick()
            composeTestRule.waitForIdle()
        }

        // 4. Duel Result displays student 5/5 vs Riya 4/5
        composeTestRule.onNodeWithTag("result_scorecard").assertIsDisplayed()
        composeTestRule.onNodeWithTag("student_score_text").assertTextContains("5 / 5")
        composeTestRule.onNodeWithTag("opponent_score_text").assertTextContains("4 / 5")

        // Back to Home shows completed duel card instead of incoming unanswered duel
        composeTestRule.onNodeWithTag("back_to_home_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("completed_duel_card").assertIsDisplayed()
    }
}
