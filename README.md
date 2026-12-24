# Project ASCEND

**1.10.0 · Android**

ASCEND is an offline-first native Android health, training, nutrition, habit, and progression tracker. Its original **ASCEND SYSTEM UI** uses a restrained dark-fantasy RPG language—player status, protocols, quests, ranks, and progression—while keeping health data legible and grounded.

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
- ASCEND SYSTEM, a tactical Firebase AI Logic performance OS with a capable on-device fallback and a custom hooded interface identity. It understands misspellings, natural fitness questions, exercise-form requests, compound requests, and follow-ups; reads the exact current sets/reps plus calibrated BMR, macros, hydration, weekly split, streaks, live totals, and recent behavior; offers Ally/Command/Ruthless voice modes; preserves local emergency safeguards; and renders concise robotic typewriter responses.
- Confirmation-based SYSTEM commands: create/update habits, create scheduled quests, add/edit/remove workout exercises and exchange two days within the current week. Durable change cards show the exact proposal; nothing changes until confirmed. Expired/stale proposals and duplicate confirmations are rejected. Coaching adapts to logged consistency; covert or coercive manipulation is explicitly forbidden.
- A dedicated Training center with calibrated plan previews, session time budgets, complete Full Body region selection, versioned exercise prescriptions and week-only rest-day swaps. Existing workout logs and nutrition targets survive a rebuild.
- Evening warnings name unfinished scheduled quests and habits, suppress completed/off-day objectives, and open the relevant screen. Notification timing is approximate under Android battery management.
- Room persistence and Preferences DataStore; no analytics, ads, or mandatory network access
- A local player profile photo picker that stores the selected image privately and decodes it efficiently for display
- Optional Credential Manager Google sign-in with Firebase Authentication/Firestore progress snapshots; strict owner-only Firestore rules, verified identities, server timestamps, and build-appropriate Firebase App Check providers protect the backend while private offline mode remains fully supported
- Optional Health Connect boundary in settings. V1 deliberately does not request health permissions or include a Health Connect runtime dependency.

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
- WorkManager 2.11.2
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

Version 1.9.0 adds confirmed program-wide set changes, timed treadmill blocks with duration clarification, greeting handling, and habit removal with preserved history. Online AI errors are visible; a live Gemini encouragement probe passed on September 15 after an initial server failure. See [SYSTEM repair verification and limits](docs/SYSTEM_1_9_REPAIR.md). This remains a development-signed APK, not a Play Store production release.

## Architecture

```text
com.ascend.app/
├── core/
│   ├── database/       Room entities, DAO, database
│   ├── datastore/      Preferences and feature settings
│   └── notifications/  WorkManager reminder scheduling
├── domain/             Nutrition, level, rank, quest, streak, PR and trend engines
├── ui/
│   ├── components/     Premium UI primitives and avatars
│   ├── screens/        Onboarding and feature screens
│   └── theme/          Obsidian palette, shape system and typography
├── AscendRepository    Offline data orchestration and XP transaction rules
├── AscendViewModel     Stable reactive screen state and user actions
└── MainActivity        Compose navigation and system-level presentation
```

Room owns structured health/progression records. DataStore owns lightweight preferences that are not relational. UI code observes repository flows through the ViewModel; composables never access the database directly.

## Database

Schema 8 stores lifting priority, return after a break, excluded movements and optional walking time. It includes the user profile and nutrition target, foods/logs/saved meals, weight and body measurements, versioned exercises/templates/sessions/sets (including timed cardio duration), date-specific workout overrides, durable SYSTEM proposals, habits/completions, scheduled quests/completions, XP transactions, achievements/unlocks, and daily summaries. Non-destructive migrations preserve older installations.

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
- weight trend calculation
- nutrition-target bounds, macro coherence, and liter-to-milliliter conversion
- Full Body and selected-split weekly-map scaling across 3/4/5-day routines
- Full Body movement coverage, workout variation, training limits, equipment substitutions and time estimates across 4,800 combinations
- typo-tolerant SYSTEM intent detection, contextual follow-ups, and exercise-form answers
- safe natural-language parsing for habit and custom-quest creation commands
- workout input bounds, finite numeric values and valid custom-exercise ranges

Instrumented Compose and Room tests cover offline onboarding, plan previews and edits, progress across rebuilds, training pauses, schema upgrades, completed-set locking, confirmed exercise removal, reduced-motion quest entry and atomic session creation. See the interface audit for commands and the tested device scope.

## Privacy and safety

ASCEND is local-first and has no advertising, tracking, analytics, camera-based food analysis, or external food lookup API. Google sign-in/cloud save is optional and remains inert until the publisher supplies a Firebase project and the player consents. When Firebase AI Logic is configured, SYSTEM sends the player's message and compact plan context for natural-language replies; local safety responses and the offline chatbot remain available without it. A chosen player photo stays in private local app storage and is not included in progress sync. SYSTEM is not a clinician. Injury answers conservatively surface medical-clearance guidance where appropriate. Nutrition values are estimates, and packaging labels remain authoritative.

## Roadmap

The repository interfaces leave room for opt-in Health Connect import, a verified online food database, encrypted export, alternative themes, richer body measurements, editable programs and wearable support. Social systems, leaderboards and subscriptions remain outside this release.
