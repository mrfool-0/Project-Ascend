# SYSTEM and interface changes in 1.11.0

## Conversation and actions

SYSTEM can answer questions about current totals, list the week, suggest a meal, check in after a rough day and prepare edits to the player’s records. The local app handles these requests even on phones without a language model. Open conversation is more limited on those phones. The parser works in English and cannot reliably interpret every phrase.

**A meal in four turns**

1. Say “I had two eggs and rice for lunch”. SYSTEM asks which rice you meant.
2. Reply “150 g brown rice”. The preview includes the eggs and the selected rice.
3. Say “actually 3 eggs” and then “also add 500 ml water”. The corrected preview includes all three items.
4. Check the portions and tap **Confirm log**. Check Nutrition to see the meal and water. Tap **Cancel log** instead to discard both.

Asking for the macros in a food gives an estimate without saving. Use “log that” to create a preview. Portions follow the built-in and custom food catalog. Use the unit shown for that food or a number of servings. If a food is missing, add it to Nutrition first. Each preview supports up to ten items for one meal today. The app asks for clarification when several foods match.

## Design and implementation

- [Dialogflow’s parameter collection guide](https://docs.cloud.google.com/dialogflow/cx/docs/concept/parameter) informed how the app remembers missing details across turns. ASCEND implements this locally in Kotlin and Room. The latest reply stores a small follow-up record so the player can reopen chat. Only messages from the last 15 minutes of the same local day supply context.
- [ML Kit’s on-device APIs](https://developers.google.com/ml-kit/genai/) and [model availability states](https://developers.google.com/ml-kit/genai/prompt/android/get-started) informed the optional conversation path. The app makes no model download request and bundles no model weights. On Android 12 or newer, it can use Gemini Nano if the device reports it available. This path has a 3.5-second time limit and receives the current message, selected tone and up to six recent messages. Its only output is text. Ordinary commands, record lookups and recognized safety concerns use local code.
- [ML Kit’s privacy notice](https://developers.google.com/ml-kit/terms) describes local input processing and API usage and performance metrics sent to Google. Optional Google progress sync is separate. It excludes chat history.
- [Android’s Compose samples](https://github.com/android/compose-samples), [animation guidance](https://developer.android.com/develop/ui/compose/animation/quick-guide) and [keyboard guidance](https://developer.android.com/develop/ui/compose/system/keyboard-animations) informed the chat layout. The keyboard leaves room for replies, new messages reserve their full height while typing, and the player can draft another message while waiting. Android’s reduced-motion setting skips the typewriter and decorative reveals.
- [Hevy’s training consistency views](https://www.hevyapp.com/features/gym-progress/) informed the single-week strip. ASCEND’s original mountain illustration uses Compose drawing primitives. The daily quest, current day and completed sessions share one card.

## Data integrity

A preview expires after 15 minutes. Confirmation rechecks its status, date and relevant records. Changing the subject discards the previous proposal. A meal, water, daily totals and confirmation receipt are written together. A second confirmation cannot duplicate the entry. The app queues any enabled progress sync after the local write. Schema 9 keeps earlier messages and adds an empty follow-up field to them.

## Verification

Run the build from the repository root with a configured Android SDK and JDK.

```sh
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.ascend.app.test/androidx.test.runner.AndroidJUnitRunner
```

All 77 unit tests and 44 Android tests passed on the development build. Android tests ran on an API 37 emulator. Lint reported zero errors and 13 tool or dependency version warnings.

The development APK measured 30,412,270 bytes, down from 31,611,674 bytes for the local 1.10.0 development build. The dependency report confirmed that Firebase AI Logic was absent. The emulator tests use a substitute conversation provider for the optional model path. Live Gemini Nano inference still needs a compatible physical phone.
