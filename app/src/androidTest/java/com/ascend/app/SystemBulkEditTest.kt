package com.ascend.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.ascend.app.cloud.*
import com.ascend.app.core.database.*
import com.ascend.app.core.datastore.UserPreferences
import com.ascend.app.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SystemBulkEditTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun db() = Room.inMemoryDatabaseBuilder(context, AscendDatabase::class.java).build()
    private fun repo(db: AscendDatabase) = AscendRepository(db, UserPreferences(context), GoogleProgressService(context))
    private suspend fun seed(db: AscendDatabase) {
        val dao = db.dao()
        dao.upsertProfile(UserProfileEntity(displayName = "TEST", birthDate = "2000-01-01", heightCm = 175.0, currentWeightKg = 75.0,
            targetWeightKg = 75.0, biologicalSex = "MALE", unitSystem = "METRIC", objective = "GENERAL_HEALTH", activityLevel = "MODERATE",
            experience = "BEGINNER", equipment = "DUMBBELLS", dietPreference = "BALANCED", trainingTime = "EVENING", programStartDate = LocalDate.now().toString(), createdAt = 0L))
        dao.upsertNutritionTarget(NutritionTargetEntity(calories = 2200, proteinGrams = 140, carbohydrateGrams = 260, fatGrams = 65,
            waterMl = 2500, estimatedBmr = 1700, estimatedMaintenance = 2200, manuallyEdited = false))
        dao.upsertTemplates((0..3).map { WorkoutTemplateEntity("p$it", "Protocol $it", it, 100, 30, it == 3) })
        dao.upsertExercises(listOf(ExerciseEntity("row", "Row", "Back", "DUMBBELLS")))
        dao.upsertWorkoutExercises((0..2).map { WorkoutExerciseEntity("l$it", "p$it", "row", 0, 2, 8, 12) })
    }

    private suspend fun AscendRepository.chat(message: String): String {
        sendSystemMessage(message, SystemTone.DIRECT, LocalDate.now())
        return systemMessages().first().last().message
    }

    @Test fun todayAndBrownRiceAreNotReferencesToTheRowExercise() = runBlocking {
        val db = db()
        try {
            seed(db)
            val user = repo(db)
            user.seedCoreData()
            val dao = db.dao()
            user.chat("add 2 eggs today")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Whole Egg"))
            user.chat("add 100g brown rice for lunch")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Brown Rice"))
            user.chat("My knee is painful, add 2 eggs")
            assertNull(dao.observeProposal().first())
            assertTrue(dao.foodLogsForDate(LocalDate.now().toString()).isEmpty())
        } finally { db.close() }
    }

    @Test fun acceptsTheOfferToCreateAHabitOnAnEmptySchedule() = runBlocking {
        val db = db()
        try {
            seed(db)
            val user = repo(db)
            val dao = db.dao()
            assertTrue(user.chat("My habits").contains("create one"))
            assertTrue(user.chat("yes").contains("What habit"))
            user.chat("read 15 pages")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("read", true))
            assertTrue(dao.observeHabits().first().isEmpty())
        } finally { db.close() }
    }

    @Test fun mealDialogueSurvivesReopeningSupportsCorrectionsAndWritesOnce() = runBlocking {
        val db = db()
        try {
            seed(db)
            val dao = db.dao()
            val user = repo(db)
            user.seedCoreData()
            val today = LocalDate.now()
            assertTrue(user.chat("I had 2 eggs and rice for lunch").contains("Which rice"))
            assertNull(dao.observeProposal().first())
            val resumed = repo(db)
            resumed.chat("150g brown rice")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("150 g"))
            resumed.chat("actually 3 eggs")
            resumed.chat("also add 500ml water")
            val card = requireNotNull(dao.observeProposal().first())
            assertTrue(card.summary.contains("3 egg"))
            assertTrue(card.summary.contains("500 ml"))
            assertTrue(dao.foodLogsForDate(today.toString()).isEmpty())
            assertTrue(resumed.chat("yes").contains("Logged in Nutrition"))
            assertTrue(runCatching { resumed.confirmSystemProposal(card.id, true) }.isFailure)
            resumed.chat("yes")
            val state = resumed.dashboard(today).first()
            assertEquals(500, state.waterMl)
            val rows = dao.foodLogsForDate(today.toString())
            assertEquals(2, rows.size)
            assertTrue(rows.all { it.mealType == "LUNCH" })
            assertEquals(4.5, rows.sumOf { it.servings }, 0.0)
            assertEquals(state.nutrition.calories, dao.dailySummary(today.toString())!!.calories)
            assertTrue(resumed.chat("What did I eat?").contains("Whole Egg"))
            assertTrue(resumed.chat("My macros").contains("${state.nutrition.protein} / 140"))
        } finally { db.close() }
    }

    @Test fun questionsCancelAndTopicChangesCannotAccidentallySaveMeals() = runBlocking {
        val db = db()
        try {
            seed(db)
            val repo = repo(db)
            repo.seedCoreData()
            val dao = db.dao()
            assertTrue(repo.chat("how many calories in 2 eggs?").contains("144 kcal"))
            assertNull(dao.observeProposal().first())
            repo.chat("log that for breakfast")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Breakfast"))
            repo.chat("no")
            repo.chat("I ate an apple")
            assertNotNull(dao.observeProposal().first())
            repo.chat("how are you?")
            repo.chat("yes")
            assertNull(dao.observeProposal().first())
            assertTrue(dao.foodLogsForDate(LocalDate.now().toString()).isEmpty())
            repo.chat("log 2 bananas")
            val old = requireNotNull(dao.observeProposal().first())
            repo.addWater(250, LocalDate.now())
            assertTrue(runCatching { repo.confirmSystemProposal(old.id, true) }.isFailure)
            repo.chat("My shoulder hurts. Log a banana")
            assertNull(dao.observeProposal().first())
            assertTrue(dao.foodLogsForDate(LocalDate.now().toString()).isEmpty())
        } finally { db.close() }
    }

    @Test fun conversationIncludesEmotionalCheckInAndConfirmedWeightHabitAndWorkoutChanges() = runBlocking {
        val db = db()
        try {
            seed(db)
            val user = repo(db)
            val dao = db.dao()
            assertTrue(user.chat("Hi").contains("TEST"))
            assertTrue(user.chat("bad").contains("talk"))
            assertTrue(user.chat("just listen").contains("mind"))
            assertTrue(user.chat("problems at work").contains("pressure"))
            assertNotEquals(user.chat("motivate me"), user.chat("motivate me"))
            user.chat("log weight")
            user.chat("72.5 kg")
            assertTrue(dao.observeWeights().first().isEmpty())
            user.chat("confirm")
            assertEquals(72.5, dao.observeWeights().first().single().weightKg, 0.0)
            user.chat("add a habit")
            user.chat("read 20 pages")
            user.chat("yes")
            val habit = dao.observeHabits().first().single()
            user.chat("mark read done")
            user.chat("confirm")
            assertTrue(dao.habitHistory(habit.id).single().completed)
            user.chat("add hammer curls 3 x 8 to Protocol 0")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Hammer curls"))
            user.chat("confirm")
            val edited = dao.templateForIndex(0)!!
            assertEquals(2, dao.templateExercises(edited.id).size)
            user.chat("add treadmill")
            user.chat("all sessions")
            user.chat("15 minutes")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("15 min"))
        } finally { db.close() }
    }

    @Test fun mealSuggestionsSavedMealsAndRepeatsUseTheCatalogAndRequireConfirmation() = runBlocking {
        val db = db()
        try {
            seed(db)
            val user = repo(db)
            user.seedCoreData()
            val dao = db.dao()
            val date = LocalDate.now()
            assertTrue(user.chat("What should I eat?").contains("Tofu"))
            assertNull(dao.observeProposal().first())
            assertTrue(user.chat("another idea").contains("Lentils"))
            user.chat("log that for lunch")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Lunch"))
            user.chat("cancel")
            val banana = dao.observeFoods().first().single { it.name == "Banana" }
            dao.insertFoodLog(FoodLogEntity("test", banana.id, date.minusDays(1).toString(), "BREAKFAST", 1.5, 1))
            user.chat("repeat yesterday's breakfast")
            assertTrue(dao.foodLogsForDate(date.toString()).isEmpty())
            user.chat("confirm")
            user.saveMeal("Morning snack", dao.observeFoodLogs(date.toString()).first())
            user.chat("log my saved meal Morning snack for dinner")
            assertTrue(requireNotNull(dao.observeProposal().first()).summary.contains("Dinner"))
            user.chat("yes please")
            assertEquals(listOf("BREAKFAST", "DINNER"), dao.foodLogsForDate(date.toString()).map { it.mealType })
        } finally { db.close() }
    }

    @Test fun optionalConversationReceivesRecentTurnsWithoutAuthorityOverLogs() = runBlocking {
        val db = db()
        try {
            seed(db)
            var calls = 0
            val user = AscendRepository(db, UserPreferences(context), GoogleProgressService(context),
                Conversation { _, _, history ->
                    calls++
                    assertTrue(history.any { it.message == "Hello" })
                    "I’m listening. What would make today better?"
                })
            user.chat("Hello")
            assertTrue(user.chat("I was thinking about my weekend").contains("listening"))
            user.chat("I have chest pain")
            user.chat("log 500ml water")
            assertEquals(1, calls)
            assertEquals(0, user.dashboard(LocalDate.now()).first().waterMl)
            assertNotNull(db.dao().observeProposal().first())
        } finally { db.close() }
    }

    @Test fun exactUserRequestPreviewsThenChangesEveryProtocolNotHistory() = runBlocking {
        val db = db()
        try {
            seed(db); val dao = db.dao(); val repo = repo(db)
            dao.insertWorkoutWithSets(WorkoutSessionEntity("history", "p0", "2026-09-01", 0L, 1L), listOf(WorkoutSetEntity("record", "history", "row", 1, 10.0, 8, true)))
            repo.sendSystemMessage("Can you change all my session sets to 3 sets instead of 2 set", SystemTone.DIRECT, LocalDate.now())
            val proposal = requireNotNull(dao.observeProposal().first())
            assertTrue(dao.observeAllWorkoutExercises().first().all { it.targetSets == 2 })
            repo.confirmSystemProposal(proposal.id, true)
            dao.observeTemplates().first().filter { it.active && !it.isRecovery }.forEach { template ->
                assertEquals(3, dao.templateExercises(template.id).single().link.targetSets)
                assertEquals(8, dao.templateExercises(template.id).single().link.minReps)
            }
            assertEquals(2, dao.templateExercises("p0").single().link.targetSets)
            assertEquals(8, dao.observeWorkoutSets("history").first().single().reps)
            assertTrue(dao.templateById("p3")!!.active)
            assertTrue(runCatching { repo.confirmSystemProposal(proposal.id, true) }.isFailure)
        } finally { db.close() }
    }

    @Test fun treadmillClarificationCreatesTimedBlocksAndNeverAHabit() = runBlocking {
        val db = db()
        try {
            seed(db); val dao = db.dao(); val repo = repo(db)
            repo.sendSystemMessage("Add a treadmill session to all my existing sessions", SystemTone.DIRECT, LocalDate.now())
            assertNull(dao.observeProposal().first())
            assertTrue(dao.recentSystemMessages(1).single().message.contains("How many minutes"))
            repo.sendSystemMessage("10 minutes", SystemTone.DIRECT, LocalDate.now())
            val proposal = requireNotNull(dao.observeProposal().first())
            repo.confirmSystemProposal(proposal.id, true)
            dao.observeTemplates().first().filter { it.active && !it.isRecovery }.forEach { template ->
                assertEquals(600, dao.templateExercises(template.id).single { it.exercise.name == "Treadmill" }.link.durationSeconds)
            }
            assertTrue(dao.observeHabits().first().isEmpty())
            assertTrue(dao.templateExercises("p3").isEmpty())
            assertTrue(TrainingStore(db).bulkTargets(SystemAction(SystemActionType.ADD_EXERCISE_ALL, name = "Treadmill", durationSeconds = 600)).isEmpty())
        } finally { db.close() }
    }

    @Test fun timedCardioLoggingDoesNotInventRepsOrWeightAndSurvivesBulkSets() = runBlocking {
        val db = db()
        try {
            seed(db); val dao = db.dao(); val store = TrainingStore(db)
            store.applyBulk(SystemAction(SystemActionType.ADD_EXERCISE_ALL, name = "Treadmill", durationSeconds = 600))
            store.applyBulk(SystemAction(SystemActionType.SET_ALL_STRENGTH_SETS, sets = 3))
            val template = dao.observeTemplates().first().first { it.active && !it.isRecovery }
            val cardio = dao.templateExercises(template.id).single { it.link.durationSeconds > 0 }
            assertEquals(1, cardio.link.targetSets)
            val set = WorkoutSetEntity("timed", "session", cardio.exercise.id, 1, 0.0, 0, false)
            dao.insertWorkoutWithSets(WorkoutSessionEntity("session", template.id, LocalDate.now().toString(), 0L), listOf(set))
            assertFalse(repo(db).updateSet(set, 100.0, 600, true))
            val saved = dao.observeWorkoutSets("session").first().single()
            assertEquals(600, saved.durationSeconds); assertEquals(0, saved.reps); assertEquals(0.0, saved.weightKg, 0.0)
        } finally { db.close() }
    }

    @Test fun removedHabitRetainsHistoryAndDoesNotReseedDefaults() = runBlocking {
        val db = db()
        try {
            seed(db); val repo = repo(db); val dao = db.dao()
            repo.createHabit("Read pages", HabitType.NUMBER, 10.0, "pages", HabitDifficulty.NORMAL)
            val habit = dao.observeHabits().first().single()
            dao.upsertHabitCompletion(HabitCompletionEntity("done", habit.id, "2026-09-01", 10.0, true, 0L))
            repo.sendSystemMessage("Remove the Read pages habit", SystemTone.DIRECT, LocalDate.now())
            val proposal = requireNotNull(dao.observeProposal().first())
            assertEquals(1, dao.observeHabits().first().size)
            repo.confirmSystemProposal(proposal.id, true)
            assertTrue(dao.observeHabits().first().isEmpty())
            assertEquals(1, dao.habitHistory(habit.id).size)
            repo.seedCoreData()
            assertTrue(dao.observeHabits().first().isEmpty())
        } finally { db.close() }
    }

    @Test fun invalidBulkRequestMakesNoPartialChanges() = runBlocking {
        val db = db()
        try {
            seed(db)
            assertTrue(runCatching { TrainingStore(db).applyBulk(SystemAction(SystemActionType.SET_ALL_STRENGTH_SETS, sets = 99)) }.isFailure)
            assertEquals(4, db.dao().observeTemplates().first().size)
            assertTrue(db.dao().observeTemplates().first().all { it.active })
        } finally { db.close() }
    }
}
