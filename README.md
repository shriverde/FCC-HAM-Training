# Amateur Radio Exam Coach

An offline-first native Android app for studying the U.S. amateur radio Technician, General, and Amateur Extra exams. Official question wording and answers come from the NCVEC-published question pools bundled in the app; the app does not generate or paraphrase official questions.

## Get started

1. Open this repository folder in Android Studio and allow the Gradle sync to finish.
2. Install **Android SDK Platform 36** if Android Studio prompts you.
3. Select an API 24 or newer emulator, or connect an Android device with USB debugging enabled.
4. Click **Run** and choose the `app` configuration.

The app's minimum SDK is **API 24 (Android 7.0)**; compile and target SDK are both API 36. Gradle targets Java 17, which is provided by Android Studio's bundled JDK (JBR). No account, network connection, or server is required for studying. Opening an official source link hands the URL to another app, typically a browser.

Command-line build and checks:

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
python3 tools/build_pools.py --validate-only
```

The Python pool tooling requires Python 3.10+, Poppler's `pdftotext`, and Pillow for regenerating diagrams. The Android Gradle build requires JDK 17 and Android SDK Platform 36. `testDebugUnitTest` checks the bundled pools, mock-exam coverage, and spaced-repetition scheduling.

## Study features

- Study by license element and subelement/topic, or choose random practice with an optional topic filter and question count.
- Practice questions you answered incorrectly or marked for review.
- Take a timed mock exam with one question from each official exam group. Use the question grid to jump between questions and flag items. Answer feedback appears after submission.
- Use Daily Smart Queue to review due cards before unseen questions. Study sessions can shuffle the display order of answers.
- Open the offline RF Workbench from Study for circuit and RF calculators, FCC band privileges, and Q-code and phonetic drills. Tap a question figure to zoom.
- Review your selected answer, correct answer, published study explanation (when available), and NCVEC source.
- Track subelement readiness using 40% pool coverage and 60% answer accuracy. Review weak exam groups and recent sessions.
- Store progress locally with Room. Export/import JSON or CSV through Android's Storage Access Framework; both replacing imported data and clearing progress require confirmation.

Exam settings: Technician — 35 questions, 26 to pass, 35 minutes; General — 35, 26, 35 minutes; Amateur Extra — 50, 37, 50 minutes.

NCVEC provides pool questions, four answer choices, and an answer key, but does not publish study explanations in these releases. In that case the app clearly says that no NCVEC study explanation is available rather than inventing one.

## Bundled official question pools

| Element | Version and effective dates | Errata included through | Active questions | NCVEC source |
| --- | --- | --- | ---: | --- |
| Technician | 2026–2030 · 2026-07-01–2030-06-30 | 2026-02-19 | 408 | [Pool release](https://www.ncvec.org/index.php/2026-2030-technician-question-pool) |
| General | 2023–2027 · 2023-07-01–2027-06-30 | 2026-02-04 | 423 | [Pool release](https://www.ncvec.org/index.php/2023-2027-general-question-pool-release) |
| Amateur Extra | 2024–2028 · 2024-07-01–2028-06-30 | 2026-02-04 | 599 | [Pool release](https://www.ncvec.org/index.php/2024-2028-extra-class-question-pool-release) |

Pool PDFs are released into the public domain by the NCVEC Question Pool Committee. Published errata are applied to the bundled questions, and withdrawn question IDs are retained as notice records but excluded from practice. The app bundles the official diagrams referenced by questions so these remain viewable offline.

## Documentation

- [Architecture and app behavior](docs/ARCHITECTURE.md) — modules, UI/navigation, MVVM/data flow, Room schema, session behavior, privacy, and progress interchange.
- [Official pool data and updates](docs/POOL_DATA.md) — sources and versions, JSON fields, withdrawn-question rules, diagrams, importer/validator, and the update checklist.

## Local data and privacy

Android stores attempts and sessions in `amateur_radio_exam_coach.db` and review schedules in `ham_srs_progress.db` in the app’s private directory. Settings shows the progress database path. JSON and CSV exports retain the original format. On import the app rebuilds review schedules from the imported answer history. There is no Internet permission, no account, and no server-side study-data storage. Android app backup is disabled. User-selected export files are written only after choosing a destination in the system document picker.

## Project files

- `app/` — Android application, Compose screens, Room database, and bundled pool/diagram assets.
- `tools/build_pools.py` — convert and validate authoritative NCVEC pool PDFs as versioned app JSON.
- `tools/build_diagrams.py` — crop official NCVEC figure PDFs into the bundled offline PNGs.
- `gradlew` and `gradle/wrapper/` — Gradle 8.13 wrapper.
- `FCC-HAM-Training.code-workspace` — optional VS Code workspace configuration.
