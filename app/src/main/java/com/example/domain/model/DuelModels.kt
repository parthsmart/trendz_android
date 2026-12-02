package com.example.domain.model

data class StudentProfile(
    val id: String,
    val displayName: String,
    val batchLabel: String,
    val streakDays: Int
)

data class DuelFormat(
    val code: String,
    val title: String,
    val plainMeaning: String,
    val questionCount: Int,
    val operandCount: Int
)

data class DuelQuestion(
    val index: Int,
    val operands: List<Int>
) {
    val correctAnswer: Int
        get() = operands.sum()
}

data class OpponentAttempt(
    val playerName: String,
    val correctCount: Int,
    val totalQuestions: Int,
    val completionTimeMillis: Long,
    val completedLabel: String
)

enum class DuelChallengeStatus {
    PENDING_STUDENT_TURN,
    COMPLETED
}

data class DuelChallenge(
    val id: String,
    val challengerName: String,
    val challengerTag: String,
    val format: DuelFormat,
    val questions: List<DuelQuestion>,
    val opponentAttempt: OpponentAttempt,
    val status: DuelChallengeStatus = DuelChallengeStatus.PENDING_STUDENT_TURN
)

data class TeacherTask(
    val id: String,
    val title: String,
    val formatTag: String,
    val detail: String,
    val dueLabel: String,
    val teacherName: String
)

data class PersonalBestSummary(
    val formatCode: String,
    val bestCorrect: Int,
    val bestTotal: Int,
    val fastestTimeMillis: Long,
    val totalDuelsPlayed: Int,
    val winsCount: Int
)

data class QuestionAnswerRecord(
    val questionIndex: Int,
    val operands: List<Int>,
    val submittedAnswer: Int,
    val correctAnswer: Int
) {
    val isCorrect: Boolean
        get() = submittedAnswer == correctAnswer
}

enum class DuelOutcome {
    WIN,
    LOSS,
    DRAW
}

enum class DuelDecisionReason {
    HIGHER_SCORE,
    FASTER_TIME_TIEBREAK,
    EXACT_TIE
}

data class DuelResult(
    val challengeId: String,
    val studentName: String,
    val opponentName: String,
    val format: DuelFormat,
    val studentCorrect: Int,
    val totalQuestions: Int,
    val studentTimeMillis: Long,
    val opponentCorrect: Int,
    val opponentTimeMillis: Long,
    val outcome: DuelOutcome,
    val decisionReason: DuelDecisionReason,
    val answers: List<QuestionAnswerRecord>
) {
    val timeDifferenceMillis: Long
        get() = kotlin.math.abs(studentTimeMillis - opponentTimeMillis)
}

data class HomeSnapshot(
    val student: StudentProfile,
    val featuredChallenge: DuelChallenge,
    val teacherTask: TeacherTask,
    val personalBest: PersonalBestSummary,
    val latestResult: DuelResult? = null
)
