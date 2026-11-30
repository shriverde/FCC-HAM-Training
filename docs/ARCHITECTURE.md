# Architecture and App Behavior

## Platform and dependencies

Amateur Radio Exam Coach is a native Kotlin Android application:

- Minimum SDK: **24 (Android 7.0)**.
- Compile SDK and target SDK: **36**.
- Kotlin/JVM bytecode target: **17**.
- UI: Jetpack Compose and Material 3.
- Navigation: AndroidX Navigation Compose.
- State and lifecycle: AndroidX `ViewModel`, lifecycle Compose integration, Kotlin coroutines and flows.
- Persistence: Room, with KSP-generated database code.

Dependency versions are declared in `app/build.gradle.kts`; Android and Kotlin Gradle plugins and the Gradle wrapper version are declared at the repository root.

## Source layout

Application source is under `app/src/main/java/com/shriverde/amateurradioexamcoach/`.

| Path | Responsibility |
| --- | --- |
| `CoachApplication.kt` | Builds the Room database and application-scoped data repositories. |
| `MainActivity.kt` | Android entry point; installs the Compose theme and root app. |
| `data/PoolModels.kt` | License elements, pool metadata, questions, answer choices, and withdrawal notices. |
| `data/QuestionPoolRepository.kt` | Reads the bundled JSON assets and rejects malformed or inconsistent pool content. |
| `data/ProgressDatabase.kt` | Room entities, DAO queries, clear/import transactions, and database declaration. |
| `data/ProgressRepository.kt` | Progress operations and versioned JSON/CSV serialization and parsing. |
| `ui/CoachViewModel.kt` | UI state, pool selection, practice/exam sessions, scoring, dashboard summaries, and persistence calls. |
| `ui/CoachApp.kt` | Navigation Compose routes, app bar, and user notices. |
| `ui/CoachScreens.kt` | Dashboard, practice and exam setup, questions, results, review, pool information, and settings. |
| `ui/theme/Theme.kt` | Material 3 color scheme. |
| `app/src/main/assets/pools/` | One versioned JSON question pool per license element. |
| `app/src/main/assets/diagrams/` | Offline copies of the official diagrams referenced by bundled questions. |

The UI consumes state exposed by a single `CoachViewModel`. Pool data is read-only and loaded from assets; user-generated progress is persisted separately through Room. UI screens do not query the database or parse pool files directly.

## Startup and navigation

`CoachApplication` creates `amateur_radio_exam_coach.db`, a `ProgressRepository`, and a `QuestionPoolRepository`. `MainActivity` installs `CoachApp`. On first load, the view model parses the Technician, General, and Extra JSON files on an I/O dispatcher while observing Room's progress flows.

The root `NavHost` uses these routes:

| Route | Screen |
| --- | --- |
| `home` | Progress dashboard and links to study tasks. |
| `study` | Select study mode, license element, topics, and random-set size. |
| `examSetup` | Select exam element and optional topic filters. |
| `question` | Study question or timed exam, depending on the active session. |
| `examResults` | Score, pass threshold, and submitted answer review. |
| `missed` | Previously incorrect and explicitly marked questions. |
| `pools` | Bundled pool versions, dates, source links, active counts, and withdrawal notices. |
| `settings` | JSON/CSV progress export/import and confirmed progress clearing. |

User notices (including data and source-link errors) are shown in the app's snackbar.

## Pool loading and question selection

`QuestionPoolRepository` loads `assets/pools/{technician,general,extra}.json`. It checks the schema version, matching element and pool version, effective dates, question classifications, four ordered A–D choices, a valid correct-answer label, unique active IDs, and separation of active questions from withdrawn notices. A missing or invalid pool produces an explicit error on the dashboard instead of substituting sample questions.

Each question carries its own source URL. An optional figure reference maps to `assets/diagrams/{reference}.png`, which is decoded only when the question screen is composed. A missing referenced image produces a visible message instead of a broken image placeholder.

Practice sessions use only the selected element's active questions:

- **Study by topic** presents the selected questions in question-ID order, one at a time.
- **Random practice** shuffles eligible questions and takes the selected count.
- **Missed & review** shuffles eligible question IDs with at least one incorrect recorded attempt, or an active review marker. If a question is both incorrect and marked, it appears only once.
- Questions with `withdrawn: true` are rejected by the pool loader; withdrawal notice IDs are stored separately and never used to populate a session.

In non-exam study, a submitted answer is recorded immediately. The screen reveals whether it was correct, the user's selected option, the correct option, explanation availability, and the source. It locks the choice until **Retry** is selected, then permits another attempt. The last question can end a study session.

## Exam simulation

The exam parameters are part of the `LicenseElement` enum: Technician and General each use 35 questions, a passing score of 26, and a 35-minute timer; Amateur Extra uses 50 questions, a passing score of 37, and a 50-minute timer. An optional topic filter must still leave enough active questions for the selected exam; otherwise the app explains that the filter needs to be cleared.

An exam shuffles a full-length set when started. The user can move between questions and change selections until submitting. Choices and explanations are hidden during the timed exam. On submission or timer expiry, the app calculates the score, records one attempt for each exam question (an unanswered question uses an empty selected-answer value and is incorrect), saves the session result, and displays review cards.

The active exam and countdown are held in the view model while the app process remains alive; the in-progress exam state is not checkpointed for process-death recovery. Completed exam history is saved to Room.

## Progress persistence and dashboard

Room uses the app's private database file `amateur_radio_exam_coach.db` (the runtime path is available through `Context.getDatabasePath` and displayed in Settings). Its tables are:

### `question_attempts`

One row per submitted study answer or per question in a submitted exam:

- Auto-generated `attemptId` primary key.
- Stable question ID, license-element ID, and subelement.
- Selected answer label; empty string for unanswered exam questions.
- Correct/incorrect result and Unix epoch-millisecond attempt timestamp.

Repeated tries create distinct attempt rows. Attempt counts and accuracy are calculated from all stored attempts; question coverage is counted by distinct attempted question ID.

### `review_markers`

One row per marked question, keyed by stable question ID. Toggling the marker saves or removes the row and its license-element ID and mark timestamp.

### `practice_sessions`

One row per active or completed study/exam session, keyed by session ID. Stores mode, element, start/finish Unix epoch-millisecond timestamps, score, and the number of submitted/graded questions recorded so far. The dashboard observes up to ten most recent sessions; export includes all rows.

The dashboard derives overall and element/subelement accuracy from attempt rows. It includes all official pool subelements (including subelements with no attempts yet), recent session rows, distinct question coverage, and suggested weak topics ordered by lowest observed accuracy.

The database schema currently starts at version 1. When changing Room entities in a later release, update the schema version and provide the necessary migration rather than discarding existing user progress.

## Export, import, and clearing progress

Settings uses Android's Storage Access Framework:

- **Export JSON** and **Export CSV** ask the system for a destination document.
- **Import** opens a user-selected JSON or CSV file and asks for confirmation because importing replaces all local attempts, markers, and session rows.
- **Clear all local progress** displays a separate confirmation before deleting all three tables.

JSON imports use `schemaVersion: 1` and validate IDs, element/prefix agreement, answer labels, dates, score ranges, and session modes before replacing the local tables transactionally. CSV imports use a 13-column header and the same record semantics. CSV records can contain quoted fields and escaped double quotes.

These are user-owned files chosen through the Android document picker. The app does not access broad external storage or automatically transfer progress. Import/export and database errors are reported in the UI.

## Privacy and offline behavior

Pool JSON and figures ship in the APK. No HTTP client or Internet permission is used by the app; question selection, scoring, diagrams, and progress all work offline. There is no account or backend. Android's application backup is disabled. The user can choose to export progress to a document provider and separately launch an external browser to open a source page.

## Accessibility and layout

Question choices use labeled radio-button semantics; topic filters use checkbox semantics. Interactive question and topic rows have minimum 56 dp touch height. Screens use vertically scrollable layouts for long question text, answers, and review lists; figures scale to the available content width and preserve their aspect ratio. Material theme typography respects Android accessibility font scaling.

## Validation and tests

The pool generation/validation scripts are documented in [POOL_DATA.md](POOL_DATA.md). Gradle provides `testDebugUnitTest` and `assembleDebug`; there are currently no dedicated Kotlin unit-test sources. Use Android Studio or an environment with JDK 17 and Android SDK Platform 36 to run those tasks.
