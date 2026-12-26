package com.ascend.app.domain

import com.ascend.app.DashboardState
import java.time.LocalDate

data class HabitIdea(val action: String, val reason: String, val frequency: HabitFrequency = HabitFrequency.EVERY_DAY)

/** Only explicit manual logs inform these suggestions. Missing logs are unknowns. */
object HabitSuggestions {
    fun forPlayer(state: DashboardState, existing: List<String>, date: LocalDate): List<HabitIdea> {
        val player = state.profile ?: return emptyList()
        val history = state.dailySummaries.filter {
            it.localDate >= date.minusDays(7).toString() && it.localDate < date.toString()
        }
        val target = state.target
        val ideas = buildList {
            if (target != null && history.count { it.waterMl in 1 until target.waterMl } >= 2)
                add(HabitIdea("Refill my bottle after breakfast", "Your water log ended below your goal on multiple days this week."))
            if (target != null && history.count { it.proteinGrams in 1 until target.proteinGrams } >= 2)
                add(HabitIdea("Plan a protein source at breakfast", "Your recent protein logs were below your target."))
            if (state.trainingPaused) {
                add(HabitIdea("Write a one-line check-in after breakfast", "Keep a routine while training is paused."))
            } else {
                if (player.returning || player.objective == Objective.BUILD_CONSISTENCY.name)
                    add(HabitIdea("Check tomorrow’s plan after dinner", "Make it easier to show up consistently."))
                if (player.trainingTime == TrainingTime.MORNING.name)
                    add(HabitIdea("Lay out training gear before bed", "You train in the morning. Get the setup out of the way."))
                if (player.objective == Objective.MUSCLE_GAIN.name || player.objective == Objective.RECOMPOSITION.name)
                    add(HabitIdea("Review my last sets after lunch", "Use your training log to plan the next session.", HabitFrequency.THREE_TIMES_WEEKLY))
                if (player.activityLevel == ActivityLevel.SEDENTARY.name && player.injuries == "NONE")
                    add(HabitIdea("Take a short walk after lunch", "You described a mostly seated day.", HabitFrequency.WEEKDAYS))
                if (player.trainingTime == TrainingTime.EVENING.name)
                    add(HabitIdea("Set aside training time after lunch", "Protect the evening slot you chose."))
            }
            if (player.objective == Objective.FAT_LOSS.name)
                add(HabitIdea("Plan tomorrow’s lunch after dinner", "A regular planning cue supports your nutrition goal."))
            add(HabitIdea("Set one priority with my morning drink", "Start the day with a single concrete action."))
            add(HabitIdea("Put my phone away before bed", "Give your evening a consistent stopping point."))
        }
        return ideas.filterNot { idea -> existing.any { it.trim().equals(idea.action, ignoreCase = true) } }
    }
}
