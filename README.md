# RepStride

**Train. Track. Progress.** | ICT602 Mobile Technology and Development · Individual Assignment

RepStride is an offline native Android utility for recreational runners and calisthenics users. It turns manually entered activity data into performance reports, compares saved sessions and tracks user-defined goals. It is not a medical or professional training prescription.

## Features
- Multi-exercise workouts with individual sets and targets. Repetition-based movements include pike push-ups and calf raises; plank and hollow body hold use duration in seconds, with a per-set stopwatch and manual entry.
- Running reports: distance, duration, pace, speed, target completion and remaining distance.
- SharedPreferences history: save, reopen, filter, delete, compare and share activity reports.
- Monday–Sunday dashboard with daily distance, repetitions, hold duration, session count, weighted average pace and personal records.
- Persistent weekly running, repetition and workout-frequency goals; rest countdown timer.
- Material XML layouts, system/light/dark themes, custom launcher icon, About page and native Android text sharing.

## Screenshots
<!-- Replace these placeholders with real screenshots from the final Android build. Create docs/screenshots/ in the repository. Remove unused rows. Do not use the concept wireframes as screenshots. -->
| Home | Workout | Running |
| --- | --- | --- |
| ![Home screenshot](docs/screenshots/home.png) | ![Workout screenshot](docs/screenshots/workout.png) | ![Running screenshot](docs/screenshots/running.png) |

| History | Timed hold | About |
| --- | --- | --- |
| ![History screenshot](docs/screenshots/history.png) | ![Stopwatch screenshot](docs/screenshots/hold.png) | ![About screenshot](docs/screenshots/about.png) |

## Setup and run
1. Install Android Studio with the Android SDK required by the project's Gradle configuration.
2. Clone the repository (authorized GitHub access required if private):
   ```sh
   git clone https://github.com/idinder/RepStride.git
   ```
3. In Android Studio, open the RepStride project root (the directory containing `settings.gradle.kts`). Allow Gradle sync to finish. Use the Gradle wrapper and existing dependency versions.
4. Select the `app` run configuration and an emulator or connected Android device compatible with the project's `minSdk`. See `app/build.gradle.kts` for exact SDK settings.
5. Run the app. Core features operate offline; the GitHub link and external sharing destinations may need internet.
6. On Windows, build an installable debug APK from the project root using `./gradlew.bat assembleDebug` (PowerShell: `.\gradlew.bat assembleDebug`). Check the output under `app/build/outputs/apk/debug/`.

## Processing rules
- Per-exercise target = target sets × target reps or seconds per set. Actual = sum of completed sets. Completion = actual / target × 100; remaining = max(0, target − actual).
- For rep-only or hold-only workouts, overall percentage uses total actual / total target in the corresponding unit. For mixed workouts it is the equal-weight mean of each exercise's completion capped at 100%. Remaining amounts are summed separately per exercise and unit. Extra reps in one movement do not erase another movement's shortfall.
- Running duration = minutes × 60 + seconds; pace = duration seconds / distance km; speed = distance km × 3600 / duration seconds. Distances are stored as integer hundredths of a kilometre.
- Weekly totals use local Monday–Sunday boundaries and saved timestamps. Weighted pace = total running time / total running distance. Personal records use retained history.
- Weekly goal progress = completed / target × 100; visual bars cap at 100%. Goals are user-defined, not recommendations.

## Source structure
| File | Responsibility |
| --- | --- |
| MainActivity.kt, TrackFragment.kt | Main navigation and tracker tabs |
| WorkoutFragment.kt, RunningFragment.kt | Inputs, validation and reports |
| FitnessCalculator.kt, RunningCalculator.kt | Pure Kotlin calculation rules |
| ActivityRecord.kt, StorageManager.kt, ReportSaver.kt | Record model, JSON persistence and save/comparison |
| HistoryFragment.kt | Retrieval, filtering and deletion |
| DashboardCalculator.kt, HomeFragment.kt | Weekly totals and personal records |
| WeeklyGoals.kt, GoalSettings.kt, GoalPanel.kt | Goal logic and settings |
| RestTimer.kt, RestTimerController.kt | Rest countdown |
| HoldStopwatch.kt, HoldStopwatchDialog.kt | Per-set hold stopwatch |
| ShareText.kt, ShareManager.kt | Plain-text report and Android share chooser |
| AboutFragment.kt, ThemeSettings.kt | Developer information and appearance |
| res/layout, res/values, res/values-night | XML screens and themes |

## Application flow
```mermaid
flowchart TD
    A[Home / Track / History / About] --> B[Select workout or running]
    B --> C[Enter and validate inputs]
    C -->|Invalid| B
    C -->|Valid| D[Calculate performance]
    D --> E[Display report]
    E --> F[Save JSON to SharedPreferences]
    E --> G[Android share chooser]
    F --> H[History and weekly dashboard]
    H --> G
```

## Storage and privacy
SharedPreferences stores history (`repstride_history`), goals (`repstride_goals`) and appearance (`repstride_appearance`). Up to 100 recent saved activities are retained. Records are saved explicitly after analysis; dates reflect save time. The app does not require a login, GPS or a cloud database. Reports omit student identifiers and location by default; users choose whether to share fitness data with other apps. Keep the repository private if it contains student details and provide lecturer access.

## Testing
See the completed test evidence document in the assignment submission. The Android build must be verified on two screen sizes, including light/dark modes, normal/boundary/invalid inputs, history after restart and the actual share chooser. Supplementary standalone verification scripts from development can be retained under `verification/phaseN/`; they do not replace Android testing.

## Known limitations
- Running data are entered manually; no GPS, wearable integration or live heart rate tracking.
- Up to 10 exercises per workout, 10 sets per exercise, 100 reps or 600 whole seconds per set; running distance 0.10–100 km. These are software scope limits, not training recommendations.
- Personal records and weekly statistics reflect the most recent 100 saved activities, not lifetime activity.
- Rest timer has no background notification/alarm; leaving Track resets it. Unapplied stopwatch time and unsaved reports may be lost during navigation or recreation.
- No cloud synchronization or export/import of the local history. Faster pace or higher reps does not establish better training quality.

## Developer and repository
- Student: [enter name]
- Student number: [enter ID if appropriate for repository visibility]
- Group / programme: [enter group and programme]
- Repository: https://github.com/idinder/RepStride
- Demonstration: [insert unlisted YouTube URL after recording]

AI-assisted development is documented in the accompanying AI Use Declaration. © 2026 RepStride. All rights reserved.
