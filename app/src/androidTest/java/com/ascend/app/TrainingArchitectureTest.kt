package com.ascend.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ascend.app.core.database.*
import com.ascend.app.core.datastore.UserPreferences
import com.ascend.app.cloud.*
import com.ascend.app.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class TrainingArchitectureTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val monday = LocalDate.of(2026, 9, 7)
    private fun profile() = UserProfileEntity(displayName = "TEST", birthDate = "2000-01-01", heightCm = 175.0,
        currentWeightKg = 75.0, targetWeightKg = 75.0, biologicalSex = "MALE", unitSystem = "METRIC",
        objective = "MUSCLE_GAIN", activityLevel = "MODERATE", experience = "BEGINNER", equipment = "DUMBBELLS",
        dietPreference = "BALANCED", trainingTime = "EVENING", focusAreas = "FULL_BODY", programStartDate = monday.toString(), createdAt = 0L)
    private suspend fun seed(db: AscendDatabase) {
        val dao = db.dao()
        dao.upsertProfile(profile())
        dao.upsertTemplates((0..3).map { WorkoutTemplateEntity("p$it", "Protocol $it", it, 100, 30, it == 3) })
        dao.upsertExercises(listOf(ExerciseEntity("row", "Row", "Back", "DUMBBELLS")))
        dao.upsertWorkoutExercises(listOf(WorkoutExerciseEntity("link", "p0", "row", 0, 3, 8, 12)))
    }
    private fun repository(db: AscendDatabase) = AscendRepository(db, UserPreferences(context), GoogleProgressService(context), SystemAiService(context))

    @Test fun savedPlanMatchesPreviewAndProgressionSurvivesRebuildAndReorder() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val dao = db.dao()
            val store = TrainingStore(db)
            val preferences = TrainingPreferences(LiftPriority.STRENGTH, true, setOf(Avoid.OVERHEAD), 10)
            val settings = ProgramSettings(setOf(monday.dayOfWeek, monday.plusDays(2).dayOfWeek, monday.plusDays(4).dayOfWeek),
                setOf(FocusArea.FULL_BODY), TrainingSplit.FULL_BODY, Equipment.DUMBBELLS, Experience.INTERMEDIATE,
                Objective.MUSCLE_GAIN, 45, preferences, setOf(InjuryArea.NONE), "Review in two weeks")
            val preview = settings.preview(profile())
            store.rebuild(settings)
            val saved = requireNotNull(dao.observeProfile().first())
            assertEquals(preferences, saved.trainingPreferences())
            assertEquals("Review in two weeks", saved.injuryNotes)
            val active = dao.observeTemplates().first().filter { it.active }.sortedBy { it.rotationIndex }
            assertEquals(preview.workouts.map { it.estimatedMinutes }, active.map { it.estimatedMinutes })
            active.forEachIndexed { i, template ->
                val rows = dao.templateExercises(template.id)
                assertEquals(preview.workouts[i].exercises, rows.map { (link, exercise) ->
                    PlannedExercise(exercise.name, exercise.muscleGroup, link.targetSets, link.minReps, link.maxReps, link.durationSeconds)
                })
            }
            val template = active.first()
            val (link, exercise) = dao.templateExercises(template.id).first()
            for (week in 1L..2L) {
                val session = WorkoutSessionEntity("s$week", template.id, monday.minusWeeks(week).toString(), 1L, completedAt = 2L)
                dao.insertWorkoutWithSets(session, (1..link.targetSets).map {
                    WorkoutSetEntity("set-$week-$it", session.id, exercise.id, it, 12.5, link.maxReps, true, 2L)
                })
            }
            store.rebuild(settings)
            val rebuilt = dao.observeTemplates().first().single { it.active && it.rotationIndex == 0 }
            val details = dao.templateExercises(rebuilt.id)
            val newId = details.first().exercise.id
            assertNotEquals(exercise.id, newId)
            val last = store.previousPerformance(monday, details)
            assertEquals(setOf(newId), last.keys)
            assertTrue(last.getValue(newId).contains("12.5 kg"))
            assertTrue(last.getValue(newId).contains("Top of range twice"))
            store.editExercise(rebuilt.id, details.first().link.id, exercise.name, 3, 8, 12, position = 1)
            val edited = dao.observeTemplates().first().single { it.active && it.rotationIndex == 0 }
            val moved = dao.templateExercises(edited.id)[1]
            assertEquals(exercise.name, moved.exercise.name)
            assertEquals(3, moved.link.targetSets)
            assertEquals(link.targetSets, dao.templateExercises(template.id).first().link.targetSets)
        } finally { db.close() }
    }

    @Test fun aPausedPlanCannotResumeAnEarlierSessionOrTriggerWorkoutReminders() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val repo = repository(db)
            val current = repo.startTodayWorkout(monday)
            repo.training.rebuild(ProgramSettings(setOf(monday.dayOfWeek, monday.plusDays(3).dayOfWeek),
                setOf(FocusArea.FULL_BODY), TrainingSplit.AUTO, Equipment.BODYWEIGHT, Experience.BEGINNER,
                Objective.GENERAL_HEALTH, 30, limitations = setOf(InjuryArea.CARDIOVASCULAR)))
            val state = repo.dashboard(monday).first()
            assertTrue(state.trainingPaused)
            assertTrue(runCatching { repo.startTodayWorkout(monday) }.isFailure)
            assertNotNull(db.dao().workoutSession(current.session.id))
            val quest = QuestEntity("daily_workout", "Workout", "", "DAILY", "TRAINING", 1.0, 200)
            assertTrue(QuestStatus.pending(state, listOf(quest), monday).isEmpty())
        } finally { db.close() }
    }

    @Test fun inSessionChangesPreservePriorPrescriptionsSetsAndEarnedXp() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val repo = repository(db)
            val dao = db.dao()
            val launch = repo.startTodayWorkout(monday)
            launch.sets.forEach { repo.updateSet(it, 8.0, 10, true) }
            val earned = dao.observeLifetimeXp().first()
            assertTrue(earned > 0)
            repo.addWorkoutExercise(launch, "Hammer curl", 2, 8, 12)
            val edited = requireNotNull(repo.launchForSession(launch.session.id))
            assertNotEquals(launch.template.id, edited.template.id)
            assertEquals(1, dao.templateExercises(launch.template.id).size)
            assertEquals(2, edited.exercises.size)
            assertEquals(3, edited.sets.count { it.completed })
            assertEquals(5, edited.sets.size)
            assertEquals(earned, dao.observeLifetimeXp().first())
            assertTrue(runCatching { repo.addWorkoutExercise(launch, "Old", 1, 8, 10) }.isFailure)
            repo.removeWorkoutExercise(edited, edited.exercises.first())
            val final = requireNotNull(repo.launchForSession(launch.session.id))
            assertEquals("Hammer curl", final.exercises.single().exercise.name)
            assertEquals(2, final.sets.size)
            assertEquals(0, dao.observeLifetimeXp().first())
            assertEquals(2, dao.templateExercises(edited.template.id).size)
            assertTrue(runCatching { repo.removeWorkoutExercise(final, final.exercises.single()) }.isFailure)
        } finally { db.close() }
    }

    @Test fun weekSwapPreservesNextWeekAndTrainingFrequency() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val store = TrainingStore(db)
            store.swap(monday, monday.plusDays(1), monday)
            assertEquals("p3", store.day(monday).template?.id)
            assertEquals("p0", store.day(monday.plusDays(1)).template?.id)
            assertEquals("p0", store.day(monday.plusWeeks(1)).template?.id)
            assertEquals(3, (0L..6L).count { store.day(monday.plusDays(it)).template?.isRecovery == false })
            assertEquals("1,3,5", db.dao().observeProfile().first()?.workoutDays)
        } finally { db.close() }
    }
    @Test fun recordedWorkBlocksSwapAtomically() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            db.dao().insertWorkoutWithSets(WorkoutSessionEntity("s", "p0", monday.toString(), 0L),
                listOf(WorkoutSetEntity("s1", "s", "row", 1, 10.0, 8, false)))
            assertTrue(runCatching { TrainingStore(db).swap(monday, monday.plusDays(1), monday) }.isFailure)
            assertTrue(db.dao().observeDayOverrides().first().isEmpty())
            assertEquals(8, db.dao().observeWorkoutSets("s").first().single().reps)
        } finally { db.close() }
    }
    @Test fun untouchedSessionCanMoveWithoutOrphanedSets() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            db.dao().insertWorkoutWithSets(WorkoutSessionEntity("s", "p0", monday.toString(), 0L),
                listOf(WorkoutSetEntity("s1", "s", "row", 1, 0.0, 0, false)))
            TrainingStore(db).swap(monday, monday.plusDays(1), monday)
            assertNull(db.dao().workoutSession("s"))
            assertTrue(db.dao().observeWorkoutSets("s").first().isEmpty())
        } finally { db.close() }
    }
    @Test fun templateEditPreservesHistoryAndUpdatesEstimate() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            db.dao().insertWorkoutWithSets(WorkoutSessionEntity("s", "p0", monday.toString(), 0L, completedAt = 1L),
                listOf(WorkoutSetEntity("s1", "s", "row", 1, 10.0, 8, true)))
            TrainingStore(db).editExercise("p0", "link", "Supported Row", 5, 10, 15)
            val updated = db.dao().observeTemplates().first().single { it.active && it.rotationIndex == 0 }
            assertNotEquals("p0", updated.id)
            // Warm-up, 45s changeover, five one-minute sets and four 90s rests for a custom movement.
            assertEquals(18, updated.estimatedMinutes)
            assertEquals("Row", db.dao().templateExercises("p0").single().exercise.name)
            assertEquals(3, db.dao().templateExercises("p0").single().link.targetSets)
            assertEquals("p0", db.dao().workoutSession("s")?.templateId)
            assertEquals(1, db.dao().completedTrainingCountBetween(monday.toString(), monday.toString()))
        } finally { db.close() }
    }
    @Test fun proposedHabitRequiresConfirmationAndCannotExecuteTwice() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val repo = repository(db)
            repo.proposeSystemAction(SystemAction(SystemActionType.CREATE_HABIT, "Read ten pages", 10.0, "pages"))
            val proposal = requireNotNull(db.dao().observeProposal().first())
            assertTrue(db.dao().observeHabits().first().isEmpty())
            repo.confirmSystemProposal(proposal.id, true)
            assertEquals("Read ten pages", db.dao().observeHabits().first().single().name)
            assertTrue(runCatching { repo.confirmSystemProposal(proposal.id, true) }.isFailure)
            assertEquals(1, db.dao().observeHabits().first().size)
        } finally { db.close() }
    }
    @Test fun canceledAndStaleProposalsNeverChangeHabits() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val repo = repository(db)
            val action = SystemAction(SystemActionType.CREATE_HABIT, "Evening reading")
            repo.proposeSystemAction(action)
            repo.confirmSystemProposal(requireNotNull(db.dao().observeProposal().first()).id, false)
            assertTrue(db.dao().observeHabits().first().isEmpty())
            repo.proposeSystemAction(action)
            val proposal = requireNotNull(db.dao().observeProposal().first())
            db.dao().upsertProfile(profile().copy(sessionMinutes = 60))
            assertTrue(runCatching { repo.confirmSystemProposal(proposal.id, true) }.isFailure)
            assertTrue(db.dao().observeHabits().first().isEmpty())
        } finally { db.close() }
    }
    @Test fun remindersNameOnlyScheduledUnfinishedObjectives() {
        val quest = QuestEntity("custom_pushups", "100 PUSH-UPS", "100 reps • every day • tap when complete", "DAILY", "TRAINING", 100.0, 25)
        val weekday = quest.copy(id = "custom_weekday", title = "WEEKDAY QUEST", frequency = "WEEKDAYS")
        val state = DashboardState(profile = profile())
        val saturday = monday.plusDays(5)
        assertEquals(listOf("100 PUSH-UPS · 100 reps • every day"), QuestStatus.pending(state, listOf(quest, weekday), saturday))
        assertTrue(QuestStatus.pending(state.copy(questCompletions = setOf(quest.id)), listOf(quest, weekday), saturday).isEmpty())
        assertFalse(QuestStatus.isScheduled(quest.copy(frequency = "THREE_TIMES_WEEKLY"), monday.plusDays(1)))
        assertTrue(QuestStatus.isScheduled(quest.copy(frequency = "THREE_TIMES_WEEKLY"), monday.plusDays(2)))
    }
    @Test fun rebuildKeepsNutritionAndOldCompletedSessions() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
        try {
            seed(db)
            val target = NutritionTargetEntity(calories = 2400, proteinGrams = 150, carbohydrateGrams = 300, fatGrams = 67, waterMl = 2500, estimatedBmr = 1700, estimatedMaintenance = 2400)
            db.dao().upsertNutritionTarget(target)
            db.dao().insertWorkoutWithSets(WorkoutSessionEntity("s", "p0", monday.toString(), 0L, completedAt = 1L), emptyList())
            TrainingStore(db).rebuild(ProgramSettings(setOf(java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.THURSDAY), setOf(FocusArea.FULL_BODY), TrainingSplit.FULL_BODY, Equipment.BODYWEIGHT, Experience.BEGINNER, Objective.GENERAL_HEALTH, 30))
            assertEquals(target, db.dao().observeNutritionTarget().first())
            assertEquals("p0", db.dao().workoutSession("s")?.templateId)
            assertEquals(3, db.dao().observeTemplates().first().count { it.active })
            assertEquals(2, db.dao().observeProfile().first()?.workoutFrequency)
        } finally { db.close() }
    }
}
