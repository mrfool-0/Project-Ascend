package com.ascend.app.core.notifications

import com.ascend.app.core.datastore.AppPreferences

data class ReminderSlot(val category: String, val key: String = category)

object ReminderPolicy {
    fun possibleKeys(p: AppPreferences, hour: Int, unlocked: Boolean) =
        listOf("MORNING", "AFTERNOON", "EVENING", "CUSTOM").flatMap { time ->
            due(p, hour, unlocked, time, completed = false, recovery = false, paused = false, hydrated = false)
        }.map { it.key }.toSet()

    fun due(p: AppPreferences, hour: Int, unlocked: Boolean, trainingTime: String, completed: Boolean,
            recovery: Boolean, paused: Boolean, hydrated: Boolean): List<ReminderSlot> = buildList {
        if (!p.onboardingComplete) return@buildList
        val training = when (trainingTime) {
            "MORNING" -> 7
            "AFTERNOON" -> 13
            "EVENING" -> 18
            else -> 17
        }
        if (hour in 5..11 && unlocked && p.morningNotifications) add(ReminderSlot("morning"))
        if (hour >= p.eveningHour) {
            if (p.eveningNotifications) add(ReminderSlot("evening"))
            return@buildList
        }
        if (!completed && !paused && p.workoutNotifications && hour == training && (!recovery || !p.morningNotifications))
            add(ReminderSlot("workout"))
        if (hour == 14 && p.nutritionNotifications) add(ReminderSlot("nutrition"))
        if (hour in listOf(10, 13, 16, 19) && p.waterNotifications && !hydrated)
            add(ReminderSlot("water", "water-$hour"))
        if (hour in listOf(11, 17) && p.walkNotifications && !paused)
            add(ReminderSlot("walk", "walk-$hour"))
    }
}
