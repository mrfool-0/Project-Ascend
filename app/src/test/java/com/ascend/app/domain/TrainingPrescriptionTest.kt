package com.ascend.app.domain

import java.time.DayOfWeek
import kotlin.test.*

class TrainingPrescriptionTest {
    private val days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
    private fun generate(
        prefs: TrainingPreferences, equipment: Equipment = Equipment.FULL_GYM,
        injuries: Set<InjuryArea> = emptySet(), minutes: Int = 60,
    ) = CustomPlanEngine.generate(3, days, setOf(FocusArea.FULL_BODY), injuries, equipment,
        Experience.ADVANCED, Objective.GENERAL_HEALTH, TrainingSplit.AUTO, minutes, prefs)

    @Test fun timeCapsHoldAcrossDaysSplitsAndEquipment() {
        for (n in 2..6) for (split in TrainingSplit.entries) for (gear in Equipment.entries)
            for (experience in Experience.entries) for (minutes in listOf(30,45,60,75,90)) for (priority in LiftPriority.entries) {
                val plan = CustomPlanEngine.generate(n, DayOfWeek.entries.take(n).toSet(),
                    setOf(FocusArea.FULL_BODY), emptySet(), gear, experience,
                    Objective.MUSCLE_GAIN, split, minutes, TrainingPreferences(priority, walkMinutes = 15))
                assertEquals(n, plan.workouts.count { !it.recovery })
                plan.workouts.filterNot { it.recovery }.forEach { workout ->
                    assertTrue(workout.estimatedMinutes <= minutes)
                    assertEquals(workout.estimatedMinutes, TrainingGuide.minutes(workout.exercises.sumOf(TrainingGuide::cost)))
                    assertTrue(workout.exercises.any { it.durationSeconds == 0 })
                    assertEquals(workout.exercises.size, workout.exercises.distinctBy { it.name }.size)
                    assertTrue(workout.exercises.last().durationSeconds in 60..900)
                }
            }
    }

    @Test fun breakAndTrainingGoalChangePrescription() {
        val strength = TrainingPreferences(LiftPriority.STRENGTH)
        fun work(p: TrainingPreferences) = generate(p).workouts.flatMap { it.exercises }
        assertTrue(work(strength).any { it.minReps == 5 && TrainingGuide.restSeconds(it.muscleGroup, it.minReps) == 180 })
        assertTrue(work(strength.copy(returning = true)).all { it.sets <= 2 && it.minReps >= 8 })
        assertTrue(work(TrainingPreferences(LiftPriority.GROWTH)).sumOf { it.sets } >
            work(TrainingPreferences(LiftPriority.PRACTICE)).sumOf { it.sets })
    }

    @Test fun compoundLimitsDoNotReintroduceConflictingEquipmentOrExercises() {
        val preferences = TrainingPreferences(avoid = setOf(Avoid.OVERHEAD, Avoid.FLOOR), walkMinutes = 10)
        val work = generate(preferences, Equipment.DUMBBELLS, setOf(InjuryArea.KNEE, InjuryArea.LOWER_BACK))
            .workouts.flatMap { it.exercises }
        assertTrue(work.isNotEmpty())
        assertTrue(work.none { Regex("floor|overhead|squat|lunge|hinge|deadlift|bridge|press|machine|cable|walk|bird dog", RegexOption.IGNORE_CASE).containsMatchIn(it.name) })
        assertTrue(generate(preferences, injuries = setOf(InjuryArea.OTHER)).workouts.all { it.recovery && it.exercises.isEmpty() })
    }

    @Test fun movementPreferencesFindAvailableAlternativesAcrossTheWeek() {
        val plan = generate(TrainingPreferences(avoid = setOf(Avoid.OVERHEAD)))
        plan.workouts.filterNot { it.recovery }.forEach { day ->
            assertTrue(day.exercises.any { it.muscleGroup == "Back" })
            assertTrue(day.exercises.none { it.name.contains("Pulldown") })
        }
        val constrained = generate(TrainingPreferences(avoid = setOf(Avoid.HINGE, Avoid.FLOOR)), Equipment.DUMBBELLS)
        assertTrue(constrained.workouts.flatMap { it.exercises }.none {
            Regex("deadlift|hinge|row|floor|bridge|heel tap|pullover", RegexOption.IGNORE_CASE).containsMatchIn(it.name)
        })
        assertTrue(constrained.safetyNotes.any { it.contains("No direct work") })
    }

    @Test fun focusDoesNotLeakIntoUnrelatedSessions() {
        val plan = CustomPlanEngine.generate(3, days, setOf(FocusArea.BACK, FocusArea.GLUTES), emptySet(),
            Equipment.FULL_GYM, Experience.INTERMEDIATE, trainingSplit = TrainingSplit.PUSH_PULL_LEGS)
        assertTrue(plan.workouts[0].exercises.none { it.muscleGroup in setOf("Back","Glutes") })
        assertTrue(plan.workouts[1].exercises.none { it.muscleGroup == "Glutes" })
        assertTrue(plan.workouts[2].exercises.none { it.muscleGroup == "Back" })
        assertTrue(plan.workouts[2].exercises.any { it.muscleGroup == "Glutes" })
    }
}
