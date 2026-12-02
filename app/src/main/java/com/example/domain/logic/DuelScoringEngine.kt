package com.example.domain.logic

import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelDecisionReason
import com.example.domain.model.DuelOutcome
import com.example.domain.model.DuelResult
import com.example.domain.model.QuestionAnswerRecord

/**
 * Pure prototype scoring and tie-breaking engine for Trendz Tracker duels.
 *
 * Prototype rules (see README for backend mapping):
 * 1. Count exact integer matches across all questions in the round.
 * 2. Higher correct count wins ([DuelDecisionReason.HIGHER_SCORE]).
 * 3. If correct counts are equal, shorter completion time wins ([DuelDecisionReason.FASTER_TIME_TIEBREAK]).
 * 4. If both correct count and completion time are identical, the match is a [DuelOutcome.DRAW]
 *    ([DuelDecisionReason.EXACT_TIE]).
 */
object DuelScoringEngine {

    fun evaluateRound(
        challenge: DuelChallenge,
        answers: List<QuestionAnswerRecord>,
        studentTimeMillis: Long,
        studentName: String
    ): DuelResult {
        val safeStudentTime = studentTimeMillis.coerceAtLeast(0L)
        val deduplicatedAnswers = answers
            .distinctBy { it.questionIndex }
            .sortedBy { it.questionIndex }

        val studentCorrect = deduplicatedAnswers.count { it.isCorrect }
        val opponent = challenge.opponentAttempt
        val (outcome, reason) = determineOutcome(
            studentCorrect = studentCorrect,
            studentTimeMillis = safeStudentTime,
            opponentCorrect = opponent.correctCount,
            opponentTimeMillis = opponent.completionTimeMillis
        )

        return DuelResult(
            challengeId = challenge.id,
            studentName = studentName,
            opponentName = opponent.playerName,
            format = challenge.format,
            studentCorrect = studentCorrect,
            totalQuestions = challenge.questions.size,
            studentTimeMillis = safeStudentTime,
            opponentCorrect = opponent.correctCount,
            opponentTimeMillis = opponent.completionTimeMillis,
            outcome = outcome,
            decisionReason = reason,
            answers = deduplicatedAnswers
        )
    }

    fun determineOutcome(
        studentCorrect: Int,
        studentTimeMillis: Long,
        opponentCorrect: Int,
        opponentTimeMillis: Long
    ): Pair<DuelOutcome, DuelDecisionReason> {
        return when {
            studentCorrect > opponentCorrect -> DuelOutcome.WIN to DuelDecisionReason.HIGHER_SCORE
            studentCorrect < opponentCorrect -> DuelOutcome.LOSS to DuelDecisionReason.HIGHER_SCORE
            studentTimeMillis < opponentTimeMillis ->
                DuelOutcome.WIN to DuelDecisionReason.FASTER_TIME_TIEBREAK
            studentTimeMillis > opponentTimeMillis ->
                DuelOutcome.LOSS to DuelDecisionReason.FASTER_TIME_TIEBREAK
            else -> DuelOutcome.DRAW to DuelDecisionReason.EXACT_TIE
        }
    }
}
