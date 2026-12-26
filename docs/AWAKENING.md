# ASCEND 1.13 · The Awakening

## Design decisions

The reference screenshots and [Arise on Google Play](https://play.google.com/store/apps/details?id=com.amindustries.arise) make the next quest and the player's level immediately visible. [Habitica](https://habitica.com/static/faq) separates scheduled actions from longer-term progression. ASCEND uses a single illustrated mission panel per screen. The Home panel shows actual movements and prescriptions, the week strip and one action. Recovery uses the gate landscape. The ledger shows the current template’s reward. Profile keeps XP, badges and history next to the chosen player identity.

Rift, Forge and Veil are original illustrations with different builds and auras. Their selection has no effect on exercise or nutrition calculations. A personal photo is optional and stays local. Two JPEG resources hold the portraits and landscape. [Barlow Condensed](https://github.com/google/fonts/tree/main/ofl/barlowcondensed) sets the display headings. Manrope stays on controls and paragraphs, with JetBrains Mono for values. Cyan edges, asymmetric corners and limited motion carry through setup, quest entry, tabs and the player record. Android reduced motion still applies.

## Access and backup

- [Android permission guidance](https://developer.android.com/training/permissions/requesting) and [notification permission timing](https://developer.android.com/develop/ui/compose/notifications/notification-permission) informed separate, skippable setup choices. The [Health Connect picker](https://developer.android.com/health-and-fitness/health-connect/get-started) requests only chosen read categories. A photo uses the system picker.
- Google sign-in can start on the first screen. Choosing offline leaves the player unlinked even after account authentication. Enabling backup or linking from Profile permits a compact current snapshot of profile metrics, nutrition targets, XP and up to 31 logged days. The former onboarding upload with injury notes, birth date and mindset answers has been retired. No imported Health Connect readings, chat, photos, app list or usage history go into this snapshot. This is a backup, with no automatic restore or multi-device merge.
- [Firestore offline writes](https://firebase.google.com/docs/firestore/manage-data/enable-offline) synchronize after connectivity returns. They cannot recover changes that never reached Firestore. ASCEND now queues a unique [network-constrained job](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work), coalesces edits and reads the latest local snapshot after reconnect. No player data travels in job arguments. The worker checks the linked account before writing, waits for acknowledgement and retries with exponential backoff. Reconnect an expired Google session in Profile. Local records remain authoritative.

## Alerts in local time

The [protected USER_PRESENT intent](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/AndroidManifest.xml) comes from SystemUI under a separate UID on the test device. The dynamic receiver listens only for that protected action and follows [Android receiver visibility guidance](https://developer.android.com/develop/background-work/background-tasks/broadcasts). [Manifest broadcast exemptions](https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions) include boot. ASCEND also checks on foreground entry and via periodic WorkManager work. No usage history, permanent foreground process or exact alarm access is required.

| Alert | Trigger |
| --- | --- |
| Morning | First observed unlocked, interactive phone between 05:00 and noon. Name and planned quest, with special recovery or paused copy |
| Training | Selected training window, skipping completed or paused sessions and redundant alerts just after the morning greeting |
| Completion | Successful local workout or recovery completion, once per session |
| Nutrition | 14:00 |
| Water, optional | 10:00, 13:00, 16:00 and 19:00 if below logged target |
| Walk, optional | 11:00 and 17:00 unless training is paused |
| Evening | Once from the chosen hour, 18:00–23:00, with open tasks or a clear-day result |

The OS can defer broadcasts, jobs or delivery, particularly after process eviction, battery restrictions or force-stop. The morning window is an approximation of waking. A short unlock can be missed. Delivery uses local dates and slot-specific keys. Notifications have a generic public lock-screen version.

## Habits and Focus

[Planning research](https://pubmed.ncbi.nlm.nih.gov/35742582/) and [routine cue research](https://pubmed.ncbi.nlm.nih.gov/42586550/) informed small actions tied to existing routines. Suggestions use training time, goals, return status, activity level and the previous seven days of manual logging. Missing days are unknown. Existing habits are preserved. Players must accept each addition. Escalation is an optional game rule, with no claim that penalties improve health.

[One Sec’s blocking controls](https://tutorials.one-sec.app/en/articles/3311298) informed explicit app selection, visible duration and a stop action. [Package suspension](https://developer.android.com/reference/android/app/admin/DevicePolicyManager) requires privileged management on ordinary devices. ASCEND uses [launcher visibility](https://developer.android.com/training/package-visibility/declaring) and a separately disclosed [Accessibility service](https://developer.android.com/guide/topics/ui/accessibility/service). While a timer is active the service filters window-state events to selected packages and sends Home on a match. Screen content retrieval is disabled. The installed-app list and usage history are never uploaded. No device administrator access, process termination, package hiding or overlay is involved. This is a voluntary interruption. Redirected activities, notifications and some multitasking surfaces may remain accessible.

- Select eligible launcher apps, accept the disclosure and manually enable ASCEND Focus in Android Accessibility. Settings, ASCEND, home, dialer and other essential packages are excluded. Manual timers support 1–525,600 minutes. **End timer** releases immediately. **Disconnect and clear choices** clears local Focus settings.
- The optional rule reviews the previous observed local day once. A missed scheduled workout, each incomplete scheduled habit and each open custom daily quest add 15 minutes each. Each prior consecutive missed day adds 15 minutes. The overall limit is 60 minutes. A clear day resets escalation. Only observed training days count. Rest days, training holds and newly created or unscheduled tasks are exempt. Nutrition, weight, sleep and Health Connect readings never trigger penalties.
- Some [sideloaded apps have restricted settings](https://support.google.com/android/answer/12623953). Android may prevent enabling the service. Google Play distribution requires the [Accessibility API declaration and review](https://support.google.com/googleplay/android-developer/answer/10964491). Keep the separate prominent disclosure. This build has no store approval.

## Verification

Android API 37 emulators, one existing QA installation and one disposable clean install. No live account credentials or actual player data were used. Room schema remains 9.

- Debug build, 95 JVM tests and 53 Android tests. Lint found zero errors and 13 version advisories.
- Exercised first launch, avatar selection, notification permission, Health Connect entry, offline onboarding, Home, ledger, recovery checklist and completion, habit acceptance, profile and settings. Checked morning, recovery, workout completion, bedtime, water and short walk alerts using simulated dates and time zones. Tapping the greeting opened the ledger.
- On a disposable emulator, observed a real sleep/unlock event with ASCEND in the background, including with Focus disconnected. Tested a selected Calendar app, the Home return, early stop and normal launch afterward. A simulated missed workout and habit generated 30 minutes at the next morning unlock. Unit tests cover the cap, exemptions, consent and expiry.
- Verified the connectivity constraint on the actual worker. On an unlinked test profile, disabled the emulator’s Wi-Fi and mobile connection, observed queued work after its delay, then restored connectivity and observed successful execution. This exercises scheduling without uploading data. Reproduce using the instrumentation class `com.ascend.app.AccessTest#backupRequiresConnectivityBeforeExecution` with `-e probeReconnect true` and restore connectivity after 15 seconds. Google account selection and live server acknowledgement remain physical-device checks.

### Phone checklist

1. Update in place with the same signing certificate. Check the existing plan, logs, streak and photos. On a separate new installation try declining all optional permissions and finishing offline.
2. Choose a Google account and enable backup. Check Profile for acknowledgement. Edit a log offline and reconnect. Confirm Profile changes from pending to saved. Verify Health Connect remains separate.
3. Allow reminders, put the phone to sleep and unlock during the morning window. Check for one greeting and the right destination, then finish a workout. Test evening alerts under normal battery management.
4. Choose a nonessential app and a short timer. Check Home return, expiry and early release. Verify Settings remains accessible. Opt in to penalties only if desired, then test disabling and clearing access.
