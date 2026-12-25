# Health Connect · ASCEND 1.12

## Audit and design decisions

In 1.11 the gateway always returned unavailable and null. The settings row was hardcoded, the preference had no reader, and the manifest and build contained neither permissions nor the SDK. There was no sync path to repair by flipping a setting.

Home and Profile open the same dashboard without adding a fifth tab. The main view uses one luminous step dial, a faceted summit insignia and a trail of daily bars. The dial tracks the player's chosen goal. Reaching the goal lights the dial in green without awarding workout XP or changing the training plan. Missing measurements must never look like missed quests.

- [Garmin Connect](https://support.garmin.com/en-AU/?faq=35qboQSvKC2WpKkTaDaRP7) and [Google Health’s focus metrics](https://support.google.com/product-documentation/answer/17081467?hl=en) suggest a single focal metric above compact secondary cards.
- [Samsung Health steps](https://www.samsung.com/ca/support/mobile-devices/view-your-step-count-in-samsung-health/) highlights source differences. Show provider and sync state next to readings and explain how to manage sources.
- [Apple activity goals](https://www.apple.com/watch/close-your-rings/) and [Bungie’s objective progression](https://help.bungie.net/hc/en-us/articles/19985032189972-Guardian-Ranks) informed a clear finish line and current progress. All art is original. The [adaptive icon guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) calls for a centered mark, independent layers and a themed silhouette.

## Android constraints

- [Client setup](https://developer.android.com/health-and-fitness/health-connect/get-started) and [Jetpack releases](https://developer.android.com/jetpack/androidx/releases/health-connect) support the stable 1.1.0 client. ASCEND runs on API 26+. Health Connect needs API 28+, an installed provider through Android 13, or the system module on Android 14+. Check SDK availability and real grants on return. Supply both privacy entry points.
- [Supported data types](https://developer.android.com/health-and-fitness/health-connect/data-types) and [aggregation](https://developer.android.com/health-and-fitness/health-connect/aggregate-data) support a minimal set of independently granted reads. Ask for steps first and make the other metrics optional. Use provider aggregates without filtering origins. Health Connect resolves overlapping activity and sleep based on source priority. For vitals and weight report averages, never sums or a fabricated latest measurement.
- [Time semantics](https://developer.android.com/health-and-fitness/health-connect/data-format) favor calendar periods in local time. Read today up to now and the preceding 29 dates. Split overnight activity and sleep at the civil date boundary. Leave empty buckets missing.
- [Reading records and on-device steps](https://developer.android.com/health-and-fitness/health-connect/read-data) explains the standard 30-day lookback, extra background permission and phone step support on Android 14 with SDK extension 20+. Keep reads foreground-only. Health Connect or a connected source records the data. No route, sensor, background, extended history or write permission is needed.

## What shipped

**Entry and consent.** Home → Health Connect and Profile → Explore both open the same screen. Profile also has a Health Connect permissions link in account settings. Android controls each grant. The picker preselects only steps on first connection. Requested categories recorded in DataStore explain denials, never authorize reads. The goal defaults to 10,000 for continuity with ASCEND’s walking concept and is editable from 100 to 100,000. This is an app setting, not a health recommendation.

**Refresh and storage.** While Home, Profile or Health Connect is resumed, the app reads on entry, on return from Android settings, every five minutes, on a detected clock or zone change and on manual refresh. The dashboard shows the local time of the last successful query in the foreground session. A query has a 15-second timeout. A failed refresh hides readings and offers retry. Access is checked before and after reading. Leaving these screens or leaving the foreground clears the in-memory results. No Health Connect readings go to Room, the manual log, Google progress, SYSTEM, a background worker or another server. Room remains at schema 9. The old unused preference does not enable access.

**Data rules.** Each refresh replaces the daily map with Health Connect's calendar-period aggregates. The aggregate request has no origin filter. Activity and sleep use provider priority where supported. Vitals and weight report provider averages across available measurements. They may reflect more than one tracker. No per-source values are added together. The user can change data priorities in Health Connect. Sleep is duration within a calendar date, not the full night attributed to the morning. Active energy excludes resting expenditure. No total-burn estimate is derived or added to food. Only the nine displayed read permissions are declared. The app omits body composition, HRV and blood oxygen to keep the initial permission scope narrow.

**History.** A reported zero is a reading. A missing bucket has no value. Gaps are never filled by interpolating between measurements. Averages use recorded days including partial today. The week-to-week comparison requires two complete, recorded seven-day windows excluding today. Goal-hit counts compare history to the currently selected goal. The daily step quest has no XP side effects. Tapping a card opens its 7/30-day chart and list of dated values. Returning keeps the dashboard scroll position.

**Identity.** The adaptive launcher uses an angular ice peak above a violet crystal, a separate navy background and a monochrome mask. The same mark appears in setup and default player avatars. The step dial animates once on entry and respects reduced motion.

## Verification

- The debug package is version 1.12.0, code 15, signed with the existing development certificate. Clean debug build, Android test APK and lint succeeded. Lint reported zero errors and 13 existing version advisories.
- 86 JVM tests passed. Coverage includes unsupported and install-required providers, zero versus missing values, no reads without grants, changing grants, sparse history, repeated refresh, cancellation, retry, daylight saving and zone changes.
- All 50 instrumentation tests passed on an Android 17/API 37 emulator, including the existing database migration, training, SYSTEM, authentication-boundary and nutrition tests. All six Health Connect screen and manifest tests also passed on an Android 8/API 26 emulator. API 26 onboarding, the Home shortcut, the unavailable screen and retry were exercised directly.
- On an API 37 emulator, the Android permission sheet opened from Home. Its privacy link opened ASCEND’s notice. Denying, granting just two of three selected metrics, viewing empty results, opening Android settings and revoking both grants returned the expected states. The launcher and Android app info displayed the new mark. Android 8 app info also rendered it.
- **Synthetic provider test.** A separate, disposable Android 17 emulator used two temporary QA apps to populate the actual Android Health Connect provider. Neither writer is included in ASCEND. Both sources supplied 7,428 steps for the same interval. The dashboard showed 7,428 once. Two omitted dates produced 28 of 30 recorded days. The other fixtures yielded 5.65 km, 420 active kcal, 45 exercise minutes, 14 floors, 78 bpm average, 58 bpm resting and 72.5 kg. A sleep interval from 21:00 to 02:40 yielded 2 h 40 min on the current date. Manual refresh, an edited 7,000-step goal, the completion state, relaunch, the Profile shortcut and drilldowns were checked.
- Compose tests check chart descriptions, 1.5× text at 320 dp, scrolling, error recovery and goal validation. Primary and secondary text against both primary card colors exceeded 8:1 by luminance calculation. Synthetic previews, the empty state, privacy and permission screens and launcher captures are kept locally in `outputs/qa-v1.12.0/`.

### Reproduce the automated checks

```sh
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$SERIAL" shell am instrument -w com.ascend.app.test/androidx.test.runner.AndroidJUnitRunner
```

## Physical phone checklist and limits

No physical phone or wearable, standalone Android 9–13 provider, device-specific battery behavior or themed launcher tint was verified. Sensor availability, source sync delays and priority handling vary by device. ASCEND is a reader. It does not operate a second pedometer. It cannot supply measurements absent from the provider.

1. Install the matching-signed update over the previous build. Keep the original installation and check your profile, training history, meals and habits.
2. Open Health Connect on the phone. On Android 9–13 install or update the standalone provider. Confirm the chosen phone or watch source actually shows a step entry there.
3. In ASCEND choose just Steps. Review the privacy link, deny once, then grant access through Review access or Android settings. Check the sync time. Walk, wait for the source to sync, refresh and compare the count with Health Connect.
4. Select only other metrics you want to share. Check source units, an overnight sleep interval and a day when the watch was off. For a phone and watch recording the same walk, compare with the provider’s prioritized total.
5. Set a goal, inspect both ranges, return from a metric and restart. Check that the goal persists. Test with large text, TalkBack, reduced motion and themed icons.
6. Revoke a category, then all categories. Reopen the app and check the readings disappear. Confirm manual weight and workout records are unchanged.
