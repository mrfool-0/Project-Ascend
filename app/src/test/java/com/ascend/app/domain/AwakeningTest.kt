package com.ascend.app.domain

import com.ascend.app.DashboardState
import com.ascend.app.core.database.*
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.core.notifications.ReminderPolicy
import com.ascend.app.focus.FocusControl
import com.ascend.app.focus.FocusState
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AwakeningTest {
    private val preferences = AppPreferences(onboardingComplete = true)
    private fun slots(hour: Int, p: AppPreferences = preferences, unlocked: Boolean = true,
                      complete: Boolean = false, rest: Boolean = false, paused: Boolean = false,
                      hydrated: Boolean = false, time: String = "MORNING") =
        ReminderPolicy.due(p, hour, unlocked, time, complete, rest, paused, hydrated).map { it.key }

    @Test fun morningRequiresObservedUnlockWithinWindow() {
        assertTrue(slots(6, AppPreferences()).isEmpty())
        assertTrue(slots(4).isEmpty())
        assertTrue(slots(6, unlocked = false).isEmpty())
        assertEquals(listOf("morning"), slots(5))
        assertEquals(listOf("morning"), slots(11))
        assertTrue(slots(12).isEmpty())
        assertTrue(slots(6, preferences.copy(morningNotifications = false)).isEmpty())
    }

    @Test fun workoutWindowFollowsThePlanAndSkipsClearedOrPausedDays() {
        assertEquals(listOf("morning", "workout"), slots(7))
        assertEquals(listOf("morning"), slots(7, rest = true))
        assertTrue(slots(18, time = "EVENING", complete = true).isEmpty())
        assertTrue(slots(18, time = "EVENING", paused = true).isEmpty())
        assertEquals(listOf("workout"), slots(18, time = "EVENING"))
        assertEquals(listOf("workout"), slots(13, time = "AFTERNOON"))
    }

    @Test fun slotsDoNotShareDeduplicationKeysOrRunPastBedtime() {
        val enabled = preferences.copy(waterNotifications = true, walkNotifications = true)
        assertEquals(listOf("morning"), slots(10))
        assertEquals(listOf("morning", "water-10"), slots(10, enabled))
        assertEquals(listOf("water-13"), slots(13, enabled))
        assertTrue(slots(16, enabled, hydrated = true).isEmpty())
        assertEquals(listOf("walk-17"), slots(17, enabled))
        assertTrue(slots(17, enabled, paused = true).isEmpty())
        assertEquals(listOf("evening"), slots(19, enabled.copy(eveningHour = 18)))
        assertTrue(slots(23, enabled.copy(eveningNotifications = false)).isEmpty())
    }

    @Test fun prefilterCannotDiscardAnEligibleSlot() {
        val enabled = preferences.copy(waterNotifications = true, walkNotifications = true)
        for (hour in 0..23) for (time in TrainingTime.entries) for (awake in listOf(true, false))
            assertTrue(ReminderPolicy.possibleKeys(enabled, hour, awake).containsAll(slots(hour, enabled, awake, time = time.name)))
    }

    @Test fun blockOnlySelectedAppsWithLiveConsentAndTime() {
        val state = FocusState(setOf("sample"), true, false, 100, 200, 2)
        assertTrue(state.blocks("sample", 99))
        assertFalse(state.blocks("sample", 100))
        assertFalse(state.blocks("other", 50))
        assertFalse(state.copy(consent = false).blocks("sample", 90))
        assertTrue(state.copy(automatic = true).blocks("sample", 150))
        assertFalse(state.copy(automatic = true).blocks("sample", 200))
    }

    @Test fun missedDaysEscalateAndCleanDayResets() {
        assertEquals(15, FocusControl.missedMinutes(1, 0))
        assertEquals(30, FocusControl.missedMinutes(1, 1))
        assertEquals(45, FocusControl.missedMinutes(2, 1))
        assertEquals(60, FocusControl.missedMinutes(8, 3))
        assertEquals(0, FocusControl.missedMinutes(0, 3))
    }

    @Test fun onlyCountEligibleItemsOnceAndRespectRecovery() {
        val due = setOf("habit", "custom_1", "done")
        val open = listOf("habit", "habit", "custom_1", "new", "daily_discipline")
        assertEquals(3, FocusControl.misses(true, false, false, due, open))
        assertEquals(2, FocusControl.misses(true, true, false, due, open))
        assertEquals(0, FocusControl.misses(false, false, false, due, open))
        assertEquals(0, FocusControl.misses(true, false, true, due, open))
    }

    private val date = LocalDate.of(2026, 12, 26)
    private val player = UserProfileEntity(displayName = "Demo", birthDate = "1990-01-01", heightCm = 170.0,
        currentWeightKg = 70.0, targetWeightKg = 70.0, biologicalSex = "UNSPECIFIED", unitSystem = "METRIC",
        objective = "MUSCLE_GAIN", activityLevel = "SEDENTARY", experience = "BEGINNER", equipment = "BODYWEIGHT",
        dietPreference = "CUSTOM", trainingTime = "MORNING", programStartDate = "2026-12-01", createdAt = 0)
    private val target = NutritionTargetEntity(calories = 2000, proteinGrams = 100, carbohydrateGrams = 200,
        fatGrams = 60, waterMl = 2000, estimatedBmr = 1600, estimatedMaintenance = 2000)
    private fun summary(days: Long, water: Int) = DailySummaryEntity(date.minusDays(days).toString(), 50, 0, 0, water, 0, false, 0)

    @Test fun habitIdeasAdaptToRealLogsAndSkipDuplicates() {
        val state = DashboardState(profile = player, target = target)
        fun ideas(vararg summaries: DailySummaryEntity) = HabitSuggestions.forPlayer(state.copy(dailySummaries = summaries.toList()), emptyList(), date)
        val first = ideas().first()
        assertTrue(first.action.contains("gear"))
        assertEquals(first, ideas(summary(1, 400), summary(2, 0), summary(9, 100), summary(0, 300)).first())
        assertTrue(ideas(summary(1, 400), summary(7, 400)).first().action.contains("bottle"))
        assertFalse(HabitSuggestions.forPlayer(state, listOf(first.action.uppercase()), date).contains(first))
        assertTrue(ideas().any { it.frequency == HabitFrequency.THREE_TIMES_WEEKLY })
    }

    @Test fun pausedTrainingAndInjuryDoNotGenerateWalkSuggestions() {
        assertTrue(HabitSuggestions.forPlayer(DashboardState(), emptyList(), date).isEmpty())
        val state = DashboardState(profile = player.copy(injuries = "ANKLE"))
        assertFalse(HabitSuggestions.forPlayer(state, emptyList(), date).any { it.action.contains("walk") })
        assertFalse(HabitSuggestions.forPlayer(state.copy(profile = player, trainingPaused = true), emptyList(), date).any { it.action.contains("walk") })
    }
}
