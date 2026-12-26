package com.ascend.app.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ascend.app.healthconnect.HealthMetric
import com.ascend.app.healthconnect.StepGoal
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ascendDataStore by preferencesDataStore("ascend_preferences")

data class AppPreferences(
    val onboardingComplete: Boolean = false,
    val morningNotifications: Boolean = true,
    val workoutNotifications: Boolean = true,
    val nutritionNotifications: Boolean = true,
    val eveningNotifications: Boolean = true,
    val waterNotifications: Boolean = false,
    val walkNotifications: Boolean = false,
    val eveningHour: Int = 21,
    val avatar: Int = 0,
    val mealSections: Set<String> = setOf("BREAKFAST", "LUNCH", "DINNER", "SNACKS"),
    val theme: String = "VOID",
    val calorieTolerancePercent: Int = 10,
    val healthRequested: Set<HealthMetric> = emptySet(),
    val stepGoal: Int = StepGoal.DEFAULT,
    val profileImagePath: String? = null,
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val onboarding = booleanPreferencesKey("onboarding_complete")
        val morning = booleanPreferencesKey("notification_morning")
        val workout = booleanPreferencesKey("notification_workout")
        val nutrition = booleanPreferencesKey("notification_nutrition")
        val evening = booleanPreferencesKey("notification_evening")
        val water = booleanPreferencesKey("notification_water")
        val walk = booleanPreferencesKey("notification_walk")
        val eveningHour = intPreferencesKey("evening_hour")
        val avatar = intPreferencesKey("avatar")
        val mealSections = stringPreferencesKey("meal_sections")
        val theme = stringPreferencesKey("theme")
        val tolerance = intPreferencesKey("calorie_tolerance")
        val healthRequested = stringSetPreferencesKey("health_requested")
        val stepGoal = intPreferencesKey("step_goal")
        val profileImage = stringPreferencesKey("profile_image_path")
    }

    val values: Flow<AppPreferences> = context.ascendDataStore.data.map { preferences ->
        AppPreferences(
            onboardingComplete = preferences[Keys.onboarding] ?: false,
            morningNotifications = preferences[Keys.morning] ?: true,
            workoutNotifications = preferences[Keys.workout] ?: true,
            nutritionNotifications = preferences[Keys.nutrition] ?: true,
            eveningNotifications = preferences[Keys.evening] ?: true,
            waterNotifications = preferences[Keys.water] ?: false,
            walkNotifications = preferences[Keys.walk] ?: false,
            eveningHour = preferences[Keys.eveningHour] ?: 21,
            avatar = preferences[Keys.avatar] ?: 0,
            mealSections = preferences[Keys.mealSections]?.split(',')?.filter(String::isNotBlank)?.toSet()
                ?: setOf("BREAKFAST", "LUNCH", "DINNER", "SNACKS"),
            theme = preferences[Keys.theme] ?: "VOID",
            calorieTolerancePercent = preferences[Keys.tolerance] ?: 10,
            healthRequested = HealthMetric.entries.filterTo(mutableSetOf()) { it.name in preferences[Keys.healthRequested].orEmpty() },
            stepGoal = preferences[Keys.stepGoal]?.takeIf { it in StepGoal.RANGE } ?: StepGoal.DEFAULT,
            profileImagePath = preferences[Keys.profileImage],
        )
    }

    suspend fun completeOnboarding() = context.ascendDataStore.edit { it[Keys.onboarding] = true }

    suspend fun setNotification(category: String, enabled: Boolean) = context.ascendDataStore.edit {
        when (category) {
            "morning" -> it[Keys.morning] = enabled
            "workout" -> it[Keys.workout] = enabled
            "nutrition" -> it[Keys.nutrition] = enabled
            "evening" -> it[Keys.evening] = enabled
            "water" -> it[Keys.water] = enabled
            "walk" -> it[Keys.walk] = enabled
        }
    }

    suspend fun setEveningHour(hour: Int) = context.ascendDataStore.edit { it[Keys.eveningHour] = hour.coerceIn(18, 23) }

    suspend fun setAvatar(choice: Int) = context.ascendDataStore.edit { it[Keys.avatar] = choice.coerceIn(0, 2) }

    suspend fun setMealSections(sections: Set<String>) = context.ascendDataStore.edit {
        it[Keys.mealSections] = sections.joinToString(",")
    }

    suspend fun setCalorieTolerance(percent: Int) = context.ascendDataStore.edit {
        it[Keys.tolerance] = percent.coerceIn(5, 20)
    }

    // Only the goal and previously requested categories persist. Android remains the authority for access.
    suspend fun noteHealthRequest(metrics: Set<HealthMetric>) = context.ascendDataStore.edit {
        it[Keys.healthRequested] = it[Keys.healthRequested].orEmpty() + metrics.map { metric -> metric.name }
    }

    suspend fun setStepGoal(goal: Int) = context.ascendDataStore.edit {
        require(goal in StepGoal.RANGE)
        it[Keys.stepGoal] = goal
    }

    suspend fun setProfileImage(path: String?) = context.ascendDataStore.edit {
        if (path == null) it.remove(Keys.profileImage) else it[Keys.profileImage] = path
    }
}
