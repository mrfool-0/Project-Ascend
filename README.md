# Project ASCEND

**1.13.0 · Android**

ASCEND is an offline-first native Android health, training, nutrition, habit, and progression tracker. Its original **ASCEND SYSTEM UI** uses a restrained dark-fantasy RPG language—player status, protocols, quests, ranks, and progression—while keeping health data legible and grounded.

## First run and Focus

Choose a portrait and optionally sign in with Google. Review notification, Health Connect and Focus access separately. Backups begin only after you choose cloud save. Existing players keep their data and can reach these settings through **Profile**.

- **Home → All quests** opens the daily ledger. The current session shows actual movements from your plan.
- **Profile → Preferences → Notifications** controls morning and workout alerts, the evening summary hour, nutrition, water and short walks.
- **Profile → Explore → Focus timer & app blocking** lets you choose apps and a time limit. Opening a selected app during a timer returns you to Home. The optional missed-quest rule starts at 15 minutes. Stop a timer here at any time.
- **Habits → Suggested for you** uses your setup and recent logs. You choose which suggestions become habits.

See [design and Android research, privacy boundaries, verification and device checklist](docs/AWAKENING.md).

## Connect a phone or watch

Open **Home → Health Connect → Choose metrics** or use **Profile → Explore → Health Connect**. Steps is the only preselected option. Choose additional metrics individually, continue to Android’s permission sheet and grant only what you want to share. Use **Manage permissions** to change access or revoke it in Health Connect.

- Set a personal step target with **Edit goal**. Open **Step history** or tap a metric for its 7-day and 30-day chart and daily readings.
- ASCEND can read steps, distance, active energy, exercise duration, floors, sleep duration, heart rate, resting heart rate and weight. Active energy excludes resting calories. Imported weight and exercise stay separate from manual progress.
- Health Connect supplies the data. Supported Android 14+ phones can count steps directly. Other devices need a compatible app or tracker that shares data with Health Connect. Open a linked dashboard to refresh, or tap the refresh icon. A missing reading is shown as missing.
- Health Connect is optional. Its readings stay in memory during foreground use and never enter ASCEND’s Google snapshots or SYSTEM chat. All existing offline features remain available without access.

See the [design research, provider requirements, test results and phone checklist](docs/HEALTH_CONNECT.md).

## Talk to SYSTEM

Open **SYSTEM** and describe a meal, a workout change or how your day went. These are examples of what you can say.

| You say | What happens |
| --- | --- |
| “I had two eggs and rice for lunch” | SYSTEM asks which rice. Reply “150 g brown rice”, then “actually 3 eggs” and “also add 500 ml water”. Check the portions and totals, then tap **Confirm log**. |
| “How much protein in 150 g chicken breast?” | Check the estimate first. Say “log that for dinner” to get a preview. |
| “Repeat yesterday’s breakfast” or “Log my saved meal Morning snack for dinner” | Review a copy for today. Use the name shown under Nutrition. |
| “My macros”, “My habits” or “My week” | See current totals, scheduled habits or the week including swaps. |
| “Log weight” or “Mark reading done” | Check the weigh-in or the matching habit before saving. |
| “Add a treadmill session to all my existing sessions” | Give the duration when prompted. Review the affected training days. |
| “I had a rough day” | Talk it through or ask for a small next step. Choose Ally, Command or Ruthless to change the tone. |

Type **cancel** to discard a preview. New topics supersede earlier previews. Follow-up context lasts up to 15 minutes on the same day. Chat history stays on the device until cleared. See [how SYSTEM works, design references and verification](docs/SYSTEM_1_11.md).

## Build or adjust a training week

During player setup, pick the days you can train, your equipment, time budget, lifting priorities and movement limits. Review the proposed week before saving. Full body selects all seven focus regions. The weekly split controls which regions train together.

Existing players keep their plan after updating. Open **Home → View & edit training plan → Customize plan** to try the new planner. Check the preview before selecting **Save plan**. Saving replaces upcoming prescriptions, manual changes and remaining swaps. Earlier workouts, started sessions and nutrition targets stay in place.

To make a smaller change, tap a training day and edit an exercise, or use the arrows to swap two days this week. The weekly set chart counts each movement under its primary muscle. See the [training decisions and limits](docs/TRAINING_SYSTEM_AUDIT.md) and [interface review](docs/PREMIUM_UI_AUDIT.md).

## What is implemented

- Sixteen-stage game-style player creation with safe-area-aware spacing, selectable Full Body or targeted focus areas, injury screening, training frequency, exact workout weekdays, mindset calibration, animated graphs, a generated report, and a staggered tactical initialization sequence
- Mifflin–St Jeor calorie estimation with transparent maintenance calculation; bounded calorie, macro, and water inputs; smart milliliter/liter formatting; and live macro-energy feedback
- Level 1–100 progression, eleven original ranks, a durable XP ledger, duplicate-source protection, streaks and achievements
- A custom 2–6 day program generated from focus, experience, equipment, schedule, reported limitations, and the selected Full Body, Push/Pull/Legs, Upper/Lower, or Automatic architecture; frequency-aware working sets and rotating A/B/C movement patterns keep weekly volume balanced instead of repeating the same session
- A finite signal-lock quest-entry glitch, short press feedback, staggered reveals and smooth screen transitions. Decorative motion and robotic typing respect Android's Remove animations setting. Workout demonstrations remain animation-free.
- Validated set/weight/rep logging, atomic session creation, duplicate-launch protection, a background-accurate rest timer with cancel controls, confirmed exercise removal, completion rewards, progression suggestions and PR detection
- A searchable offline catalog of global everyday foods—including common grains, fruit, vegetables, dairy, pulses, beef, poultry, seafood, and prepared meals—plus manual custom-food creation, meal logging, scaled servings, saved meals, and hydration
- Checkbox, number, duration and avoidance habit models with configurable difficulty and a 75 XP daily anti-farming cap
- Body-weight logging, trend-focused charting, 7-day averages, consistency heatmap, training/nutrition summaries and ASCEND game scores
- Daily, weekly, and player-created quest ledger; rank badges; level-up/quest/PR presentation; configurable WorkManager reminders; and settings. Quest and Progress are available from the player profile while the bottom bar stays focused on Home, Nutrition, Habits, and SYSTEM.
- On-device SYSTEM with follow-up questions, live training and nutrition data, emotional check-ins, three coaching styles and animated replies
- Review and confirm food, water, weight, habit, quest and training changes. The app rejects expired, stale or duplicate approvals.
- Three original illustrated athletes and a portal scene link setup, quest entry, Home and Profile. The navigation indicator, nutrition meter, habit feedback and chat adapt to Android’s reduced-motion preference.
- A dedicated Training center with calibrated plan previews, session time budgets, complete Full Body region selection, versioned exercise prescriptions and week-only rest-day swaps. Existing workout logs and nutrition targets survive a rebuild.
- The evening recap lists open objectives or confirms a clear day. Notification timing is approximate under Android battery management.
- Room persistence and Preferences DataStore; no analytics, ads, or mandatory network access
- A local player profile photo picker that stores the selected image privately and decodes it efficiently for display
- Optional Credential Manager Google sign-in with Firebase Authentication/Firestore progress snapshots; strict owner-only Firestore rules, verified identities, server timestamps, and build-appropriate Firebase App Check providers protect the backend while private offline mode remains fully supported
- A read-only Health Connect dashboard with individual permissions, daily step quests and seven- and thirty-day history

## Technology

- Kotlin 2.3.21
- Jetpack Compose + Material 3 (Compose BOM 2026.08.00)
- Manrope and JetBrains Mono variable typography with bundled OFL license notices
- Coil Compose 3.6.2 for asynchronous, downsampled profile-image loading
- Android Gradle Plugin 9.4.0 / Gradle 9.7.1
- Navigation Compose 2.10.0
- Room 2.8.4 with KSP 2.3.9
- DataStore 1.2.1
- Coroutines and StateFlow
- ML Kit Prompt 1.0.0 for optional conversation on devices with Gemini Nano already available
- WorkManager 2.11.2
- AndroidX Health Connect client 1.1.0
- MVVM with a repository boundary and testable domain engines

The project targets Android API 37 and supports Android 8.0/API 26 and newer. Dependency versions are pinned and there are no dynamic versions.

Third-party attribution is documented in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and is also summarized in the app's Profile → Account & privacy section. Bundled font license texts remain available inside the APK under `assets/licenses/`.

## Build and run

1. Open this directory in a current stable Android Studio that supports AGP 9.4.
2. Install Android SDK Platform 37 and Build Tools 37.x through SDK Manager.
3. Use JDK 17 or newer (JDK 21 is tested).
4. Sync Gradle, select the `app` run configuration, and run on an API 26+ emulator or device.

Command line:

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

Version 1.8's architecture changes, verification and remaining setup requirements are recorded in [the training and SYSTEM audit](docs/TRAINING_SYSTEM_AUDIT.md). Earlier design decisions are recorded in [the interface audit](docs/PREMIUM_UI_AUDIT.md).

Version 1.8.2 fixes the post-account-selection hang: bounded authentication and backup waits, distinct connection stages, persistent backup status, and non-blocking local logging. The approved Mumbai Firestore database and private rules are now configured. See [Firebase setup and verification](FIREBASE_SETUP.md) for tested behavior and remaining physical-device verification.

For earlier behavior and verification see [the 1.9.0 SYSTEM notes](docs/SYSTEM_1_9_REPAIR.md). Version 1.11.0 removes Firebase AI Logic. The APK is development-signed.

## Architecture

```text
com.ascend.app/
├── core/
│   ├── database/       Room entities, DAO, database
│   ├── datastore/      Preferences and feature settings
│   └── notifications/  WorkManager reminder scheduling
├── domain/             Nutrition, level, rank, quest, streak, PR and trend engines
├── healthconnect/      Read-only Android gateway, foreground state, charts and permissions
├── ui/
│   ├── components/     Premium UI primitives and avatars
│   ├── screens/        Onboarding and feature screens
│   └── theme/          Obsidian palette, shape system and typography
├── AscendRepository    Offline data orchestration and XP transaction rules
├── AscendViewModel     Stable reactive screen state and user actions
└── MainActivity        Compose navigation and system-level presentation
```

Room owns ASCEND’s manual logs and progression records. Health Connect readings are held separately in memory. DataStore owns lightweight preferences that are not relational. UI code observes repository flows through the ViewModel; composables never access the database directly.

## Database

Schema 9 adds a local follow-up field to chat messages. Existing messages get an empty field during migration. The database stores lifting priority, return after a break, excluded movements and optional walking time. It includes the user profile and nutrition target, foods/logs/saved meals, weight and body measurements, versioned exercises/templates/sessions/sets (including timed cardio duration), date-specific workout overrides, durable SYSTEM proposals, habits/completions, scheduled quests/completions, XP transactions, achievements/unlocks, and daily summaries. Non-destructive migrations preserve older installations.

Daily records use a local calendar date string (`YYYY-MM-DD`) in addition to an event timestamp. This preserves the day the user intended even if their timezone changes later.

XP events use a unique `(sourceType, sourceId, sourceDate)` index. Inserting the same reward again is ignored. Reverting a recurring action removes its exact ledger row, so check → uncheck → check restores one reward instead of farming XP. Level is always derived from lifetime ledger XP; it is never stored separately.

## Gamification model

The XP needed to leave level `L` is centralized in `LevelEngine`:

```text
100 + round(10 × L^1.2)
```

Levels stop at 100. Ranks are Recruit, Striker, Vanguard, Elite, Champion, Ascendant, Mythic, Paragon, Apex, Sovereign, and Transcendent. Habit XP is capped at 75 per local day. Quest rewards are granted once per source/day. Lifetime XP is never removed because a streak ends.

ASCEND scores (Strength, Endurance, Nutrition, Discipline, Recovery and Consistency) are explicitly game metrics derived from logged activity, not medical or physiological measurements.

## Nutrition model

ASCEND estimates BMR with Mifflin–St Jeor, applies the selected activity multiplier, then applies a moderate objective adjustment. Protein begins near `2.0 g/kg`, fat near `0.8 g/kg`, and remaining calories become carbohydrate at 4/4/9 kcal per gram. Water begins near `35 ml/kg`, rounded to 250 ml.

All outputs are labeled as estimates and remain editable. Calorie adherence rewards the configured target band (90–110% by default); eating dramatically below or above the goal does not earn a better score. Protein and hydration produce one bounded daily reward rather than scaling without limit.

## Tests

Local unit tests cover:

- XP thresholds, level transitions and level 100 cap
- rank boundaries
- Mifflin–St Jeor and macro energy coherence
- calorie adherence behavior
- current/longest streak calculation
- daily and weekly quest thresholds
- player-frequency weekly quest thresholds and future-date exclusion
- duplicate XP rejection and reversion
- estimated 1RM and PR detection
- Health Connect availability, missing readings, partial permissions, revocation, retry and local day boundaries
- weight trend calculation
- nutrition-target bounds, macro coherence, and liter-to-milliliter conversion
- Full Body and selected-split weekly-map scaling across 3/4/5-day routines
- Full Body movement coverage, workout variation, training limits, equipment substitutions and time estimates across 4,800 combinations
- typo-tolerant SYSTEM intent detection, contextual follow-ups, and exercise-form answers
- food portions, unit conversion, ambiguous food names, corrections, custom foods and read-only lookups
- safe natural-language parsing for habit and custom-quest creation commands
- workout input bounds, finite numeric values and valid custom-exercise ranges

Instrumented Compose and Room tests cover offline onboarding, plan previews and edits, progress across rebuilds, training pauses, schema upgrades, completed-set locking, confirmed exercise removal, reduced-motion quest entry and atomic session creation. See the interface audit for commands and the tested device scope.

## Privacy and safety

SYSTEM processes chat on the device. Supported phones can also use an already available Gemini Nano model for open-ended replies. [Google’s ML Kit terms](https://developers.google.com/ml-kit/terms) describe its API usage and performance metrics. ASCEND uses no cloud language model. Google sign-in and compact progress backup remain optional and separate from chat. Chat messages and profile photos stay out of progress sync. Nutrition values are estimates. Check product labels and consult a clinician for injury or medical questions.

## Roadmap

The repository interfaces leave room for a verified online food database, encrypted export, alternative themes, richer body measurements, editable programs and wearable support. Social systems, leaderboards and subscriptions remain outside this release.
