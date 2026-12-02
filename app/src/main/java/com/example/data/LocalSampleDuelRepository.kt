package com.example.data

import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelChallengeStatus
import com.example.domain.model.DuelFormat
import com.example.domain.model.DuelOutcome
import com.example.domain.model.DuelQuestion
import com.example.domain.model.DuelResult
import com.example.domain.model.HomeSnapshot
import com.example.domain.model.OpponentAttempt
import com.example.domain.model.PersonalBestSummary
import com.example.domain.model.StudentProfile
import com.example.domain.model.TeacherTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/**
 * Local in-memory sample repository used for the first playable prototype.
 * All names, scores, teacher tasks, and duel rounds are fictional sample data.
 */
class LocalSampleDuelRepository(
    private val random: Random = Random.Default
) : DuelRepository {

    companion object {
        val FORMAT_1D_4R = DuelFormat(
            code = "1D 4R",
            title = "Single-Digit 4-Row Addition",
            plainMeaning = "Add four single-digit numbers",
            questionCount = 5,
            operandCount = 4
        )

        val INITIAL_SAMPLE_QUESTIONS = listOf(
            DuelQuestion(index = 0, operands = listOf(4, 7, 2, 8)), // 21
            DuelQuestion(index = 1, operands = listOf(9, 3, 6, 5)), // 23
            DuelQuestion(index = 2, operands = listOf(6, 8, 4, 7)), // 25
            DuelQuestion(index = 3, operands = listOf(5, 9, 8, 6)), // 28
            DuelQuestion(index = 4, operands = listOf(3, 7, 9, 4))  // 23
        )

        val RIYA_FIXED_ATTEMPT = OpponentAttempt(
            playerName = "Riya",
            correctCount = 4,
            totalQuestions = 5,
            completionTimeMillis = 18_600L,
            completedLabel = "Played 12 min ago"
        )
    }

    private var replayCounter = 0

    private val initialChallenge = DuelChallenge(
        id = "duel-riya-001",
        challengerName = "Riya",
        challengerTag = "Level 4 · Batch B",
        format = FORMAT_1D_4R,
        questions = INITIAL_SAMPLE_QUESTIONS,
        opponentAttempt = RIYA_FIXED_ATTEMPT,
        status = DuelChallengeStatus.PENDING_STUDENT_TURN
    )

    private val _homeSnapshot = MutableStateFlow(
        HomeSnapshot(
            student = StudentProfile(
                id = "student-aarav",
                displayName = "Aarav",
                batchLabel = "Level 4 · Batch B",
                streakDays = 4
            ),
            featuredChallenge = initialChallenge,
            teacherTask = TeacherTask(
                id = "task-basics-1d5r",
                title = "Basics: 1D 5R Warm-up",
                formatTag = "1D 5R",
                detail = "10 addition sums before Thursday abacus class",
                dueLabel = "Due today",
                teacherName = "Ms. Kavita"
            ),
            personalBest = PersonalBestSummary(
                formatCode = "1D 4R",
                bestCorrect = 5,
                bestTotal = 5,
                fastestTimeMillis = 16_200L,
                totalDuelsPlayed = 6,
                winsCount = 4
            ),
            latestResult = null
        )
    )

    override val homeSnapshot: StateFlow<HomeSnapshot> = _homeSnapshot.asStateFlow()

    override fun getFeaturedChallenge(): DuelChallenge = _homeSnapshot.value.featuredChallenge

    override fun createFreshReplayChallenge(): DuelChallenge {
        replayCounter += 1
        val freshQuestions = generateFreshQuestions()
        return DuelChallenge(
            id = "duel-riya-replay-$replayCounter",
            challengerName = "Riya",
            challengerTag = "Level 4 · Batch B",
            format = FORMAT_1D_4R,
            questions = freshQuestions,
            opponentAttempt = RIYA_FIXED_ATTEMPT,
            status = DuelChallengeStatus.PENDING_STUDENT_TURN
        )
    }

    override fun recordDuelResult(result: DuelResult) {
        _homeSnapshot.update { current ->
            val updatedChallenge = current.featuredChallenge.copy(
                id = result.challengeId,
                status = DuelChallengeStatus.COMPLETED
            )
            val prevPb = current.personalBest
            val isNewBestScore = result.studentCorrect > prevPb.bestCorrect ||
                (result.studentCorrect == prevPb.bestCorrect &&
                    result.studentTimeMillis < prevPb.fastestTimeMillis)
            val updatedPb = prevPb.copy(
                bestCorrect = if (isNewBestScore) result.studentCorrect else prevPb.bestCorrect,
                fastestTimeMillis = if (isNewBestScore) result.studentTimeMillis else prevPb.fastestTimeMillis,
                totalDuelsPlayed = prevPb.totalDuelsPlayed + 1,
                winsCount = if (result.outcome == DuelOutcome.WIN) prevPb.winsCount + 1 else prevPb.winsCount
            )
            current.copy(
                featuredChallenge = updatedChallenge,
                personalBest = updatedPb,
                latestResult = result
            )
        }
    }

    private fun generateFreshQuestions(): List<DuelQuestion> {
        val result = mutableListOf<DuelQuestion>()
        var previousOperands: List<Int>? = null
        for (idx in 0 until FORMAT_1D_4R.questionCount) {
            var operands: List<Int>
            do {
                operands = List(FORMAT_1D_4R.operandCount) { random.nextInt(1, 10) }
            } while (operands.sum() < 12 || operands == previousOperands)
            previousOperands = operands
            result.add(DuelQuestion(index = idx, operands = operands))
        }
        return result
    }
}
