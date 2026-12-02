package com.example

import com.example.data.LocalSampleDuelRepository
import com.example.domain.logic.DuelScoringEngine
import com.example.domain.model.DuelDecisionReason
import com.example.domain.model.DuelOutcome
import com.example.domain.model.QuestionAnswerRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class DuelScoringEngineTest {

    private val challenge = LocalSampleDuelRepository().getFeaturedChallenge()

    private fun buildAnswers(correctCount: Int): List<QuestionAnswerRecord> {
        return challenge.questions.mapIndexed { idx, q ->
            val submitted = if (idx < correctCount) q.correctAnswer else q.correctAnswer + 3
            QuestionAnswerRecord(
                questionIndex = q.index,
                operands = q.operands,
                submittedAnswer = submitted,
                correctAnswer = q.correctAnswer
            )
        }
    }

    @Test
    fun `higher score wins even when student is slower than opponent`() {
        // Riya's fixed attempt is 4/5 in 18_600ms; student gets 5/5 in 24_000ms
        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = buildAnswers(correctCount = 5),
            studentTimeMillis = 24_000L,
            studentName = "Aarav"
        )

        assertEquals(5, result.studentCorrect)
        assertEquals(4, result.opponentCorrect)
        assertEquals(DuelOutcome.WIN, result.outcome)
        assertEquals(DuelDecisionReason.HIGHER_SCORE, result.decisionReason)
    }

    @Test
    fun `lower score loses even when student is much faster than opponent`() {
        // Riya is 4/5 in 18_600ms; student gets 3/5 in 11_000ms
        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = buildAnswers(correctCount = 3),
            studentTimeMillis = 11_000L,
            studentName = "Aarav"
        )

        assertEquals(3, result.studentCorrect)
        assertEquals(DuelOutcome.LOSS, result.outcome)
        assertEquals(DuelDecisionReason.HIGHER_SCORE, result.decisionReason)
    }

    @Test
    fun `tied score awards win to faster student via time tie-breaker`() {
        // Both score 4/5; student finishes in 16_250ms vs Riya's 18_600ms
        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = buildAnswers(correctCount = 4),
            studentTimeMillis = 16_250L,
            studentName = "Aarav"
        )

        assertEquals(4, result.studentCorrect)
        assertEquals(DuelOutcome.WIN, result.outcome)
        assertEquals(DuelDecisionReason.FASTER_TIME_TIEBREAK, result.decisionReason)
        assertEquals(2_350L, result.timeDifferenceMillis)
    }

    @Test
    fun `tied score awards loss when student is slower via time tie-breaker`() {
        // Both score 4/5; student finishes in 20_100ms vs Riya's 18_600ms
        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = buildAnswers(correctCount = 4),
            studentTimeMillis = 20_100L,
            studentName = "Aarav"
        )

        assertEquals(4, result.studentCorrect)
        assertEquals(DuelOutcome.LOSS, result.outcome)
        assertEquals(DuelDecisionReason.FASTER_TIME_TIEBREAK, result.decisionReason)
        assertEquals(1_500L, result.timeDifferenceMillis)
    }

    @Test
    fun `identical score and identical time results in an exact draw`() {
        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = buildAnswers(correctCount = 4),
            studentTimeMillis = 18_600L,
            studentName = "Aarav"
        )

        assertEquals(DuelOutcome.DRAW, result.outcome)
        assertEquals(DuelDecisionReason.EXACT_TIE, result.decisionReason)
        assertEquals(0L, result.timeDifferenceMillis)
    }

    @Test
    fun `duplicate answer records for the same question index are deduplicated before scoring`() {
        val q0 = challenge.questions[0]
        val duplicateRecords = listOf(
            QuestionAnswerRecord(q0.index, q0.operands, q0.correctAnswer, q0.correctAnswer),
            QuestionAnswerRecord(q0.index, q0.operands, q0.correctAnswer, q0.correctAnswer),
            QuestionAnswerRecord(q0.index, q0.operands, q0.correctAnswer, q0.correctAnswer)
        )

        val result = DuelScoringEngine.evaluateRound(
            challenge = challenge,
            answers = duplicateRecords,
            studentTimeMillis = 15_000L,
            studentName = "Aarav"
        )

        assertEquals(1, result.answers.size)
        assertEquals(1, result.studentCorrect)
        assertEquals(DuelOutcome.LOSS, result.outcome)
    }
}
