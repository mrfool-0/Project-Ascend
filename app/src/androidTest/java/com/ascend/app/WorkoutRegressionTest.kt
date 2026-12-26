package com.ascend.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ascend.app.core.database.*
import com.ascend.app.ui.components.QuestLaunchOverlay
import com.ascend.app.ui.screens.WorkoutScreen
import com.ascend.app.ui.screens.TrainingPlanScreen
import com.ascend.app.ui.screens.OnboardingScreen
import com.ascend.app.domain.Avoid
import com.ascend.app.domain.LiftPriority
import com.ascend.app.ui.screens.HabitsScreen
import com.ascend.app.ui.screens.SystemScreen
import com.ascend.app.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class WorkoutRegressionTest {
    @get:Rule val ui = createComposeRule()
    private val template = WorkoutTemplateEntity("qa_template", "Full body A", 0, 150, 40)
    private val session = WorkoutSessionEntity("qa_session", template.id, "2026-09-08", 0L)
    private val exercise = ExerciseEntity("qa_row", "Cable row", "Back", "GYM")
    private val link = WorkoutExerciseEntity("qa_link", template.id, exercise.id, 0, 1, 8, 12)
    private val detail = WorkoutExerciseDetail(link, exercise)
    private val initialSet = WorkoutSetEntity("qa_set", session.id, exercise.id, 1, 0.0, 0, false)
    private val launch = WorkoutLaunch(session, template, listOf(detail), listOf(initialSet))

    @Test fun firstRunBuildsTheRequestedWeekBeforeOptingForOfflineMode() {
        var result: OnboardingProfile? = null
        ui.setContent {
            AscendTheme {
                CompositionLocalProvider(LocalMotionEnabled provides false) {
                    OnboardingScreen { result = it }
                }
            }
        }
        fun next(label: String = "Continue") {
            ui.onNodeWithText(label).performClick()
            ui.waitForIdle()
        }
        capture("setup-start")
        ui.onNodeWithText("Sign in with Google").assertExists()
        next("Begin player creation")
        ui.onNodeWithText("Choose your permissions").assertIsDisplayed()
        capture("setup-access")
        next()
        ui.onNodeWithText("Imperial").performClick()
        ui.onNodeWithText("165.35").assertExists()
        ui.onNodeWithText("Metric").performClick()
        ui.onAllNodes(hasSetTextAction())[0].performTextInput("TEST")
        next()
        next()
        // The system keyboard can outlive the name screen by a frame on a loaded emulator.
        ui.waitUntil(3_000) { ui.onNodeWithText("Full body selected").isDisplayed() }
        ui.onNodeWithText("Full body selected").assertIsDisplayed()
        next()
        next()
        next()
        ui.onNodeWithText("Build a routine").performScrollTo().performClick()
        next()
        ui.onNodeWithText("Dumbbells").performClick()
        ui.onNodeWithText("30 min").performScrollTo().performClick()
        next()
        ui.onNodeWithText("4").performClick()
        next()
        ui.onNodeWithText("Days selected · 4 / 4").assertIsDisplayed()
        next()
        next()
        next()
        listOf("Move with control", "Play longer outdoors", "Walk to the park").forEachIndexed { i, answer ->
            ui.onAllNodes(hasSetTextAction())[i].performScrollTo().performTextInput(answer)
        }
        next()
        next("Generate report")
        ui.onNodeWithText("Your training plan").assertIsDisplayed()
        capture("setup-report")
        ui.onNodeWithText("How to train").performScrollTo().assertIsDisplayed()
        next("Initialize")
        next("Secure progress")
        ui.onNodeWithText("Continue offline").performScrollTo().performClick()
        ui.runOnIdle {
            val profile = requireNotNull(result)
            assertEquals("TEST", profile.name)
            assertEquals(LiftPriority.PRACTICE, profile.trainingPreferences.priority)
            assertEquals(4, profile.workoutDays.size)
            assertEquals(30, profile.sessionMinutes)
            assertTrue(profile.plan().workouts.all { it.estimatedMinutes <= 30 })
        }
    }

    @Test fun programEditorPreviewsBeforeSavingAndPreservesSelectionsAcrossSteps() {
        val profile = UserProfileEntity(displayName = "TEST", birthDate = "2000-01-01", heightCm = 175.0,
            currentWeightKg = 75.0, targetWeightKg = 75.0, biologicalSex = "MALE", unitSystem = "METRIC",
            objective = "MUSCLE_GAIN", activityLevel = "MODERATE", experience = "INTERMEDIATE", equipment = "DUMBBELLS",
            dietPreference = "BALANCED", trainingTime = "EVENING", focusAreas = "FULL_BODY",
            programStartDate = "2026-09-07", createdAt = 0L)
        var saved: ProgramSettings? = null
        ui.setContent { AscendTheme {
            TrainingPlanScreen(profile, emptyList(), listOf(template), listOf(link), listOf(exercise), false,
                {}, {}, { saved = it }, { _, _ -> }, {})
        } }
        ui.onNodeWithText("Customize plan").performScrollTo().performClick()
        ui.onNodeWithText("Lift heavier").performScrollTo().performClick()
        ui.onNodeWithText("Overhead lifts").performScrollTo().performClick()
        ui.onNodeWithText("10 min").performScrollTo().performClick()
        ui.onNodeWithText("Continue").performClick()
        ui.onNodeWithText("Health & limits").assertIsDisplayed()
        ui.onNodeWithText("Continue").performClick()
        ui.onNodeWithText("60 min").performScrollTo().performClick()
        ui.onNodeWithText("Generate preview").performClick()
        ui.onNodeWithText("Review your week").assertIsDisplayed()
        ui.onNodeWithText("How to train").performScrollTo().assertIsDisplayed()
        ui.runOnIdle { assertNull(saved) }
        ui.onNodeWithText("Save plan").performClick()
        ui.runOnIdle {
            val result = requireNotNull(saved)
            assertEquals(60, result.minutes)
            assertEquals(LiftPriority.STRENGTH, result.preferences?.priority)
            assertEquals(setOf(Avoid.OVERHEAD), result.preferences?.avoid)
            assertEquals(10, result.preferences?.walkMinutes)
        }
    }

    @Test fun systemChatPreservesTheNextDraftAndRequiresTappingTheLogPreview() {
        var sent by mutableStateOf("")
        lateinit var clearFocus: () -> Unit
        var working by mutableStateOf(false)
        var confirmed = false
        val preview = SystemProposalEntity("qa", com.ascend.app.cloud.SystemActionJson.encode(
            com.ascend.app.domain.SystemAction(com.ascend.app.domain.SystemActionType.LOG_INTAKE, waterMl = 500)),
            "Water · 500 ml", "fixture", 1)
        var proposal by mutableStateOf<SystemProposalEntity?>(null)
        ui.setContent {
            AscendTheme {
                CompositionLocalProvider(LocalMotionEnabled provides false) {
                    val focus = LocalFocusManager.current
                    clearFocus = { focus.clearFocus() }
                    val turns = buildList {
                        add(SystemMessageEntity("a", "SYSTEM_LOCAL", "What did you have?", 1))
                        if (sent.isNotBlank()) add(SystemMessageEntity("b", "PLAYER", sent, 2))
                        if (proposal != null) add(SystemMessageEntity("c", "SYSTEM_PREVIEW", "Review the amount before I save it.", 3))
                    }
                    Box(Modifier.imePadding()) {
                        SystemScreen(DashboardState(), turns, working, { message, _ -> sent = message; working = true },
                            {}, proposal, false, { id, accept -> confirmed = id == "qa" && accept })
                    }
                }
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("I drank 500 ml water")
        ui.onNode(hasSetTextAction()).performImeAction()
        ui.runOnIdle { assertEquals("I drank 500 ml water", sent) }
        ui.onNode(hasSetTextAction()).performTextInput("Next draft")
        ui.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        ui.runOnIdle { working = false; proposal = preview }
        ui.onNodeWithText("Next draft").assertIsDisplayed()
        ui.onNodeWithText("Confirm log").assertIsEnabled()
        ui.runOnIdle { assertFalse(confirmed); clearFocus() }
        ui.waitUntil(5000) { ui.onAllNodesWithText("My week").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Confirm log").assertIsDisplayed()
        capture("system-confirm-log")
        ui.onNodeWithText("Confirm log").performClick()
        ui.runOnIdle { assertTrue(confirmed) }
    }

    @Test fun aHabitRowHasOneToggleAndAnIndependentRemoveButton() {
        val habit = HabitEntity("habit", "Journal", "CHECKBOX", 1.0, "done", "NORMAL", "EVERY_DAY", createdAt = 0L)
        var checks = 0
        ui.setContent {
            AscendTheme {
                HabitsScreen(DashboardState(habits = listOf(habit)), listOf(habit), { _, checked -> if (checked) checks++ }, {})
            }
        }
        ui.onNodeWithText("Daily · +10 XP").assertIsDisplayed()
        ui.onNode(isToggleable()).assertIsOff().performClick()
        ui.onNodeWithContentDescription("Remove Journal").performClick()
        ui.onNodeWithText("Keep habit").performClick()
        ui.runOnIdle { assertEquals(1, checks) }
    }

    @Test fun habitRemovalWorksEvenOnAnOffDayAndRequiresConfirmation() {
        val habit = HabitEntity("habit", "Treadmill habit", "DURATION", 10.0, "min", "NORMAL", "WEEKDAYS", createdAt = 0L)
        var removed = false
        ui.setContent { AscendTheme { HabitsScreen(DashboardState(), listOf(habit), { _, _ -> }, {}, { removed = true }) } }
        ui.onNodeWithContentDescription("Remove Treadmill habit").performScrollTo().performClick()
        ui.onNodeWithText("Remove habit?").assertIsDisplayed()
        capture("habit-removal")
        ui.onNodeWithText("Keep habit").performClick()
        ui.runOnIdle { assertFalse(removed) }
        ui.onNodeWithContentDescription("Remove Treadmill habit").performClick()
        ui.onNodeWithText("Remove habit", substring = false).performClick()
        ui.runOnIdle { assertTrue(removed) }
    }

    @Test fun treadmillUsesMinutesNotWeightOrRepetitionInputs() {
        var loggedSeconds = 0
        val timedDetail = detail.copy(link = link.copy(durationSeconds = 600), exercise = exercise.copy(name = "Treadmill", muscleGroup = "Cardio"))
        ui.setContent { AscendTheme { WorkoutScreen(launch.copy(exercises = listOf(timedDetail)), listOf(initialSet), {},
            { _, weight, value, done -> assertEquals(0.0, weight, 0.0); if (done) loggedSeconds = value }, {}, {}, {}) } }
        ui.onNodeWithText("KG").assertDoesNotExist()
        ui.onNodeWithText("REPS").assertDoesNotExist()
        ui.onNodeWithText("Minutes completed").performTextInput("10")
        ui.onNodeWithContentDescription("Complete timed cardio").performClick()
        ui.runOnIdle { assertEquals(600, loggedSeconds) }
        capture("treadmill-minutes")
    }

    @Test fun zeroLoadSetIsSavedAndLockedUntilExplicitlyUnlocked() {
        var set by mutableStateOf(initialSet)
        ui.setContent {
            AscendTheme {
                WorkoutScreen(launch, listOf(set), {}, { _, weight, reps, done -> set = set.copy(weightKg = weight, reps = reps, completed = done) }, {}, {}, {})
            }
        }
        ui.onNodeWithContentDescription("Complete set 1").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Set 1 repetitions").performTextInput("12")
        ui.onNodeWithContentDescription("Complete set 1").performClick()
        ui.runOnIdle { assertEquals(0.0, set.weightKg, 0.0); assertEquals(12, set.reps); assertTrue(set.completed) }
        ui.onNodeWithContentDescription("Set 1 weight in kilograms").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Set 1 repetitions").assertIsNotEnabled()
        ui.onNodeWithText("Complete quest").performScrollTo().assertIsEnabled()
        capture("workout-logging")
        ui.onNodeWithContentDescription("Unlock set 1 to edit").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Set 1 repetitions").assertIsEnabled()
    }

    @Test fun exerciseRemovalRequiresConfirmationAndCancelPreservesIt() {
        var removed = false
        val second = WorkoutExerciseDetail(link.copy(id = "curl-link", exerciseId = "curl"), exercise.copy(id = "curl", name = "Curl"))
        ui.setContent { AscendTheme { WorkoutScreen(launch.copy(exercises = listOf(detail, second)), listOf(initialSet),
            {}, { _, _, _, _ -> }, {}, { removed = true }, {}) } }
        ui.onNodeWithContentDescription("Remove Cable row").performClick()
        ui.onNodeWithText("Remove exercise?").assertIsDisplayed()
        ui.onNodeWithText("Keep exercise").performClick()
        ui.runOnIdle { assertFalse(removed) }
        ui.onNodeWithContentDescription("Remove Cable row").performClick()
        ui.onNodeWithText("Remove", substring = false).performClick()
        ui.runOnIdle { assertTrue(removed) }
    }

    @Test fun reducedMotionQuestEntryCompletesWithoutArtificialDelay() {
        var finished by mutableStateOf(false)
        ui.setContent {
            AscendTheme {
                CompositionLocalProvider(LocalMotionEnabled provides false) {
                    if (!finished) QuestLaunchOverlay("Full body A") { finished = true }
                }
            }
        }
        ui.waitForIdle()
        ui.runOnIdle { assertTrue(finished) }
    }

    private fun capture(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
