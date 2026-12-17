# Trendz Tracker (Android Prototype)

First playable Android prototype of **Trendz Tracker**, a student app for an Indian abacus and mental-maths institute, built with Kotlin and Jetpack Compose.

This build establishes the Android visual identity ("Competition Soroban") and delivers one complete, playable **1D 4R** play-later Duel end-to-end while keeping all sample data and round state cleanly separated from the Compose UI for backend handoff.

---

## Build & Run

### Prerequisites
- Android Studio (Ladybug / Meerkat or newer) with JDK 17+
- Android SDK 36 (configured in `app/build.gradle.kts`)

### Command Line (Clean Clone)
```bash
# Build debug APK
./gradlew assembleDebug

# Run all JVM unit tests and Robolectric Compose UI tests
./gradlew testDebugUnitTest
```

### Android Studio
1. Open the cloned repository root in Android Studio.
2. Let Gradle sync using the included Gradle Wrapper (`gradlew`, `gradle/wrapper/gradle-wrapper.properties`).
3. Run the `app` configuration on an emulator or physical Android device (minSdk 24), or inspect `@Preview` composables in `TrendzApp.kt`.

---

## Demo Flow (4 Connected Screens)

1. **Student Home (`HomeScreen.kt`)**
   - Displays an incoming play-later Duel invitation from **Riya** (`1D 4R`) as the primary hero card with an **Open challenge** action.
   - Displays one teacher-assigned task (**Basics: 1D 5R Warm-up**, assigned by **Ms. Kavita**) and a compact **Personal Best** summary.
   - After the student finishes a round, Home updates the hero card to display the completed match outcome with **View result** and **Play again** actions instead of showing the same invitation as unanswered.
   - Contains no dead-end buttons or unimplemented navigation tabs.

2. **Duel Invitation (`DuelInvitationScreen.kt`)**
   - Introduces the matchup (**Riya vs Aarav**) with an animated soroban bead rail.
   - Explains `1D 4R` in plain language (*"Add four single-digit numbers"*) alongside a visual 4-row mini stack.
   - Keeps Riya's score hidden until the student completes their turn.
   - Starts the stopwatch only when the student taps **Start duel**.

3. **Play Round (`PlayRoundScreen.kt`)**
   - Visually quiet, high-contrast drill screen showing the 4 operands vertically, question progress beads (`1 of 5`), and a live stopwatch (`MM:SS.t`).
   - Thumb-friendly numeric keypad supporting multi-digit answers, backspace/delete, and submit/finish.
   - Guards against empty submissions and rapid double-taps.
   - Preserves the current question, typed answer, prior answers, and elapsed time across rotation and brief app switches (`ViewModel` + `SavedStateHandle` + lifecycle pause/resume).
   - Adapts cleanly into a side-by-side layout in landscape orientation.

4. **Duel Result (`DuelResultScreen.kt`)**
   - Reveals Riya's benchmark alongside the student's actual score and completion time.
   - Shows a celebratory bead burst for wins, encouraging feedback for losses, and an explicit callout banner whenever completion time breaks a tied score.
   - Includes a 5-question breakdown and working **Play again** (starts a fresh local 5-question round) and **Back to Home** actions.

---

## Prototype Rules vs. Production Server Rules

> **Prototype Rules Notice:** The scoring rules implemented in `DuelScoringEngine.kt` are **prototype rules** for this offline demo and should be mapped to Trendz's authoritative server rules during backend integration:
> 1. Each round has **5 questions** (`1D 4R`: sum of four single-digit numbers).
> 2. **Most correct answers wins** (`DuelDecisionReason.HIGHER_SCORE`).
> 3. **Shorter total completion time breaks a tie** (`DuelDecisionReason.FASTER_TIME_TIEBREAK`).
> 4. Equal score and equal millisecond completion time produces a **Draw** (`DuelDecisionReason.EXACT_TIE`).

---

## Simulated Data & Architecture Boundaries

All sample data is fictional and isolated in `LocalSampleDuelRepository.kt`:

| Simulated Element | Prototype Source |
|---|---|
| Student profile (`Aarav`, Level 4 · Batch B, 4-day streak) | `LocalSampleDuelRepository` |
| Incoming play-later Duel from `Riya` (`1D 4R`, 5 curated questions) | `LocalSampleDuelRepository.INITIAL_SAMPLE_QUESTIONS` |
| Riya's fixed sample result (`4/5` correct in `18.60s`) | `LocalSampleDuelRepository.RIYA_FIXED_ATTEMPT` |
| Replay rounds ("Play again") | `LocalSampleDuelRepository.createFreshReplayChallenge()` |
| Teacher-assigned task (`Basics: 1D 5R Warm-up` by `Ms. Kavita`) | `LocalSampleDuelRepository` |
| Personal best stats (updates locally after each completed duel) | `LocalSampleDuelRepository.recordDuelResult()` |

### Where the Real Trendz Backend Connects

The Compose screens (`com.example.ui.screens.*`) never import sample data directly. They render immutable state emitted by `TrendzViewModel`.

To connect Trendz's existing backend without redesigning the UI:
1. **Data Layer (`com.example.data.DuelRepository`)**:
   - Create an API-backed implementation (e.g., `RemoteDuelRepository`) using Trendz's auth tokens and REST/GraphQL endpoints for:
     - Student home feed (`homeSnapshot`: pending duels, teacher-assigned tasks, personal records).
     - Fetching an active play-later duel payload and question seed (`getFeaturedChallenge()` / `createFreshReplayChallenge()`).
     - Submitting completed round answers and receiving server-verified scoring (`recordDuelResult()`).
2. **Scoring (`com.example.domain.logic.DuelScoringEngine`)**:
   - Keep `DuelScoringEngine` for instant optimistic preview or replace result evaluation with the authoritative result payload returned by Trendz's Duel submission endpoint.
3. **Dependency Injection (`TrendzViewModel.provideFactory`)**:
   - Swap `LocalSampleDuelRepository()` in `TrendzApp.kt` with your authenticated `RemoteDuelRepository` (or Hilt/Koin module).

---

## Tests

Focused unit and Robolectric tests live under `app/src/test/java/com/example/`:
- `DuelScoringEngineTest.kt` — Scoring accuracy, win/loss by score, tie-breaking by completion time, exact draws, and deduplication of duplicate question records.
- `TrendzViewModelTest.kt` — Empty-answer guard, rapid double-tap / duplicate submission protection, timer start discipline, `SavedStateHandle` rotation/process restoration, app-switch lifecycle pause/resume, and post-round Home state + fresh replay generation.
- `TrendzDuelFlowRobolectricTest.kt` — End-to-end Compose UI flow across all 4 screens in Robolectric.
## Staging Android pilot

Build `gradlew.bat :app:assembleStaging` for the native, server-backed play-later Duel pilot. The debug build still opens the four-screen fictional demo. The staging APK installs alongside it with the `.staging` application ID suffix.

1. Run the existing Trendz website preview on the development machine at port 3107 with the staging project `xhgzbbkvwojwfbexvcmh`. Confirm the project URL in `/api/config`. Only the public client key is read by the app.
2. Connect a phone or emulator, run `adb reverse tcp:3107 tcp:3107`, install the staging APK, and open it. With multiple devices, specify `adb -s SERIAL` for both commands.
3. Sign in with a staging student ID or email. Tap **Challenge a classmate**, choose an eligible student in the same centre and level, pick a drill and duration, and send. Both students can open the challenge from their Android Duel inbox and play at different times. The inbox and waiting scorecard check for updates every 10 seconds while visible. Backgrounding the app pauses these checks.
4. Submit answers individually, then finish or let the timer expire. The server grades the round. Refresh the website's Duel inbox to compare the result. If the submit response was interrupted, use **Check saved result** before retrying.

Once a round has loaded, the staging app checkpoints its session ID, questions, accepted answers, pending input, and original timer on the device. Reopening the app restores the same student and reconciles the attempt against the server. The refresh token is encrypted with Android Keystore. Drafts are scoped to the authenticated student and excluded from backups. After the submission window closes, check the inbox for the final status. For a live race, tap **Play now** on two eligible accounts at the same time. The website queue pairs the players or offers a ghost race after its waiting period. Both clients use server time, server grading and the final XP award. The Android client checks the live score about every two seconds. If interrupted, tap **Play now** to rejoin while the server still has an active race.
