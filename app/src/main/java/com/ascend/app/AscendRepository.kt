package com.ascend.app

import com.ascend.app.cloud.GoogleProgressService
import com.ascend.app.cloud.SystemActionJson
import androidx.room.withTransaction
import com.ascend.app.core.database.*
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.core.datastore.UserPreferences
import com.ascend.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.Period
import java.time.DayOfWeek
import java.util.UUID

data class OnboardingProfile(
    val name: String,
    val birthDate: LocalDate,
    val heightCm: Double,
    val weightKg: Double,
    val targetWeightKg: Double,
    val sex: BiologicalSex,
    val units: UnitSystem,
    val objective: Objective,
    val activity: ActivityLevel,
    val experience: Experience,
    val equipment: Equipment,
    val diet: DietPreference,
    val trainingTime: TrainingTime,
    val focusAreas: Set<FocusArea>,
    val injuries: Set<InjuryArea>,
    val injuryNotes: String,
    val workoutFrequency: Int,
    val trainingSplit: TrainingSplit,
    val workoutDays: Set<DayOfWeek>,
    val futureVision: String,
    val coreReason: String,
    val minimumPromise: String,
    val googleAccountEmail: String? = null,
    val manualTargets: NutritionCalculation? = null,
    val sessionMinutes: Int = 45,
    val trainingPreferences: TrainingPreferences = TrainingPreferences(),
)

fun OnboardingProfile.plan() = CustomPlanEngine.generate(
    workoutFrequency, workoutDays, focusAreas, injuries, equipment, experience, objective,
    trainingSplit, sessionMinutes, trainingPreferences,
)

data class NutritionTotals(
    val calories: Int = 0, val protein: Int = 0, val carbs: Int = 0, val fat: Int = 0,
    val fiber: Int = 0, val sugar: Int = 0, val saturatedFat: Int = 0, val sodiumMg: Int = 0,
)

data class DashboardState(
    val profile: UserProfileEntity? = null,
    val target: NutritionTargetEntity? = null,
    val nutrition: NutritionTotals = NutritionTotals(),
    val waterMl: Int = 0,
    val habits: List<HabitEntity> = emptyList(),
    val habitCompletions: Set<String> = emptySet(),
    val weights: List<WeightEntryEntity> = emptyList(),
    val level: LevelProgress = LevelEngine.fromLifetimeXp(0),
    val lifetimeXp: Int = 0,
    val streak: StreakResult = StreakResult(0, 0),
    val trainingVolume: Double = 0.0,
    val workoutHistory: List<WorkoutSessionEntity> = emptyList(),
    val dailySummaries: List<DailySummaryEntity> = emptyList(),
    val questCompletions: Set<String> = emptySet(),
    val trainingPaused: Boolean = false,
)

data class WorkoutLaunch(
    val session: WorkoutSessionEntity,
    val template: WorkoutTemplateEntity,
    val exercises: List<WorkoutExerciseDetail>,
    val sets: List<WorkoutSetEntity>,
    val previous: Map<String, String> = emptyMap(),
)

private data class DashboardCore(
    val profile: UserProfileEntity?,
    val target: NutritionTargetEntity?,
    val logs: List<FoodLogWithFood>,
    val habits: List<HabitEntity>,
    val completions: List<HabitCompletionEntity>,
)

private data class DashboardStats(
    val weights: List<WeightEntryEntity>,
    val xp: Int,
    val volume: Double?,
    val workouts: List<WorkoutSessionEntity>,
    val summaries: List<DailySummaryEntity>,
)

class AscendRepository(
    private val database: AscendDatabase,
    val preferences: UserPreferences,
    private val cloudProgress: GoogleProgressService,
    private val conversationModel: Conversation? = null,
) {
    private val dao get() = database.dao()
    val training = TrainingStore(database)
    fun dayOverrides() = dao.observeDayOverrides()
    fun workoutLinks() = dao.observeAllWorkoutExercises()
    fun exerciseCatalog() = dao.observeExercises()
    fun pendingProposal() = dao.observeProposal()
    private val dailySummaryMutex = Mutex()
    private val chatMutex = Mutex()
    private val workoutMutex = Mutex()

    fun preferencesFlow(): Flow<AppPreferences> = preferences.values
    fun foods(): Flow<List<FoodEntity>> = dao.observeFoods()
    fun savedMeals(): Flow<List<SavedMealEntity>> = dao.observeSavedMeals()
    fun foodLogs(date: LocalDate): Flow<List<FoodLogWithFood>> = dao.observeFoodLogs(date.toString())
    fun habits(): Flow<List<HabitEntity>> = dao.observeHabits()
    fun habitCompletions(date: LocalDate): Flow<List<HabitCompletionEntity>> = dao.observeHabitCompletions(date.toString())
    fun weights(): Flow<List<WeightEntryEntity>> = dao.observeWeights()
    fun templates(): Flow<List<WorkoutTemplateEntity>> = dao.observeTemplates()
    fun workoutHistory(): Flow<List<WorkoutSessionEntity>> = dao.observeWorkoutHistory()
    fun achievements(): Flow<List<AchievementEntity>> = dao.observeAchievements()
    fun unlockedAchievements(): Flow<List<UnlockedAchievementEntity>> = dao.observeUnlockedAchievements()
    fun quests(): Flow<List<QuestEntity>> = dao.observeQuests()
    fun questCompletions(date: LocalDate): Flow<List<QuestCompletionEntity>> = dao.observeQuestCompletions(date.toString())
    fun xpLedger(): Flow<List<XpTransactionEntity>> = dao.observeXpLedger()
    fun workoutSets(sessionId: String): Flow<List<WorkoutSetEntity>> = dao.observeWorkoutSets(sessionId)
    fun systemMessages(): Flow<List<SystemMessageEntity>> = dao.observeSystemMessages()

    fun dashboard(today: LocalDate): Flow<DashboardState> {
        val core = combine(
            dao.observeProfile(), dao.observeNutritionTarget(), dao.observeFoodLogs(today.toString()),
            dao.observeHabits(), dao.observeHabitCompletions(today.toString()),
        ) { profile, target, logs, habits, completions -> DashboardCore(profile, target, logs, habits, completions) }
        val stats = combine(
            dao.observeWeights(), dao.observeLifetimeXp(), dao.observeTrainingVolume(),
            dao.observeWorkoutHistory(), dao.observeDailySummaries(),
        ) { weights, xp, volume, workouts, summaries -> DashboardStats(weights, xp, volume, workouts, summaries) }
        val base = combine(core, stats) { coreState, statsState ->
            val totals = coreState.logs.toTotals()
            val scheduledHabits = coreState.habits.filter { it.scheduledOn(today) }
            DashboardState(
                profile = coreState.profile,
                target = coreState.target,
                nutrition = totals,
                waterMl = statsState.summaries.firstOrNull { it.localDate == today.toString() }?.waterMl ?: 0,
                habits = scheduledHabits,
                habitCompletions = coreState.completions.filter { completion -> completion.completed && scheduledHabits.any { it.id == completion.habitId } }.map { it.habitId }.toSet(),
                weights = statsState.weights,
                level = LevelEngine.fromLifetimeXp(statsState.xp),
                lifetimeXp = statsState.xp,
                streak = StreakEngine.calculate(statsState.summaries.filter { it.completionPercent >= 50 }.map { LocalDate.parse(it.localDate) }, today),
                trainingVolume = statsState.volume ?: 0.0,
                workoutHistory = statsState.workouts,
                dailySummaries = statsState.summaries,
            )
        }
        return combine(base, dao.observeQuestCompletions(today.toString()), dao.observeTemplates(), dao.observeDayOverrides()) { state, completions, templates, overrides ->
            val day = TrainingSchedule.resolve(state.profile, templates, overrides, state.workoutHistory, today)
            state.copy(questCompletions = completions.map { it.questId }.toSet(), trainingPaused = day.template?.name == TrainingGuide.PAUSED)
        }
    }

    suspend fun finishOnboarding(input: OnboardingProfile) {
        val age = Period.between(input.birthDate, LocalDate.now()).years
        val estimate = NutritionEngine.calculate(input.weightKg, input.heightCm, age, input.sex, input.activity, input.objective)
        val targets = input.manualTargets ?: estimate
        require(input.name.isNotBlank()) { "Player name is required" }
        require(input.focusAreas.isNotEmpty()) { "Choose at least one focus area" }
        require(input.workoutFrequency in 2..6 && input.workoutDays.size == input.workoutFrequency) { "Workout days must match the selected frequency" }
        require(input.futureVision.isNotBlank() && input.coreReason.isNotBlank() && input.minimumPromise.isNotBlank()) { "Complete the mindset calibration" }
        require(input.targetWeightKg in 25.0..400.0) { "Target weight is outside the supported range" }
        require(NutritionTargetRules.isValid(targets.calories, targets.proteinGrams, targets.carbohydrateGrams, targets.fatGrams, targets.waterMl)) { "Nutrition targets are outside supported ranges or do not align with macro energy" }
        val plan = input.plan()
        database.withTransaction {
            dao.upsertProfile(
                UserProfileEntity(
                    displayName = input.name.trim(), birthDate = input.birthDate.toString(), heightCm = input.heightCm,
                    currentWeightKg = input.weightKg, targetWeightKg = input.targetWeightKg,
                    biologicalSex = input.sex.name, unitSystem = input.units.name, objective = input.objective.name,
                    activityLevel = input.activity.name, experience = input.experience.name, equipment = input.equipment.name,
                    dietPreference = input.diet.name, trainingTime = input.trainingTime.name,
                    focusAreas = FocusRules.normalize(input.focusAreas).joinToString(",") { it.name },
                    injuries = input.injuries.joinToString(",") { it.name }, injuryNotes = input.injuryNotes.trim(),
                    workoutFrequency = input.workoutFrequency, trainingSplit = input.trainingSplit.name,
                    workoutDays = input.workoutDays.sortedBy { it.value }.joinToString(",") { it.value.toString() },
                    futureVision = input.futureVision.trim(), coreReason = input.coreReason.trim(),
                    minimumPromise = input.minimumPromise.trim(), googleAccountEmail = input.googleAccountEmail,
                    programStartDate = LocalDate.now().toString(), createdAt = System.currentTimeMillis(),
                    sessionMinutes = input.sessionMinutes,
                    liftPriority = input.trainingPreferences.priority.name,
                    returning = input.trainingPreferences.returning,
                    avoidedMovements = input.trainingPreferences.avoid.joinToString(",") { it.name },
                    walkMinutes = input.trainingPreferences.walkMinutes,
                ),
            )
            dao.upsertNutritionTarget(
                NutritionTargetEntity(
                    calories = targets.calories, proteinGrams = targets.proteinGrams,
                    carbohydrateGrams = targets.carbohydrateGrams, fatGrams = targets.fatGrams,
                    waterMl = targets.waterMl, estimatedBmr = estimate.bmr,
                    estimatedMaintenance = estimate.maintenanceCalories, manuallyEdited = input.manualTargets != null,
                ),
            )
            dao.insertWeight(WeightEntryEntity(id(), input.weightKg, LocalDate.now().toString(), System.currentTimeMillis(), "Starting weight"))
            training.installPlan(plan, input.equipment)
        }
        seedCoreData()
        dao.insertSystemMessage(
            SystemMessageEntity(
                id(), "SYSTEM",
                if (plan.workouts.all { it.recovery }) "Training is paused. Review your limitations with a clinician before starting. Your other logs are ready."
                else "Your plan is ready. Ask me what to train today, how to change an exercise or how to move a rest day.",
                now(),
            ),
        )
        preferences.completeOnboarding()
        scheduleProgress()
    }

    suspend fun updateNutritionTargets(calories: Int, protein: Int, carbs: Int, fat: Int, waterMl: Int) {
        require(NutritionTargetRules.isValid(calories, protein, carbs, fat, waterMl)) { "Nutrition targets are outside supported ranges or do not align with macro energy" }
        val current = dao.observeNutritionTarget().first() ?: return
        dao.upsertNutritionTarget(current.copy(calories = calories, proteinGrams = protein, carbohydrateGrams = carbs, fatGrams = fat, waterMl = waterMl, manuallyEdited = true))
        refreshDailyState(LocalDate.now())
    }

    suspend fun linkGoogle(activity: android.app.Activity): com.ascend.app.cloud.CloudBackupResult {
        val profile = dao.observeProfile().first() ?: error("Create a player first.")
        val target = dao.observeNutritionTarget().first() ?: error("Nutrition targets unavailable.")
        val user = cloudProgress.authenticate(activity)
        val updated = profile.copy(googleAccountEmail = user.email ?: error("No email returned by Google."))
        // Linking is a local, authenticated action. Cloud availability must not roll it back.
        dao.upsertProfile(updated)
        val backup = com.ascend.app.cloud.confirmBackup {
            cloudProgress.syncProgress(updated, target, dao.observeLifetimeXp().first(), dao.observeDailySummaries().first())
        }
        if (!backup.saved) scheduleProgress()
        return backup
    }

    suspend fun seedCoreData() {
        // Stable IDs let upgrades add newly shipped staples while IGNORE preserves any existing
        // catalog row and never collides with player-created foods (which use unique IDs).
        commonFoods().forEach { dao.insertFoodIfAbsent(it) }
        dao.upsertQuests(defaultQuests(dao.observeProfile().first()?.workoutFrequency ?: 6))
        dao.insertAchievementsIfAbsent(defaultAchievements())
        val interrupted = dao.recentSystemMessages(1).firstOrNull()
        if (interrupted?.role == "PLAYER") {
            dao.insertSystemMessage(
                SystemMessageEntity(
                    id(),
                    "SYSTEM_LOCAL",
                    "The previous response was interrupted. Your message is still in the log; send it again when you are ready.",
                    now(),
                ),
            )
        }
    }

    suspend fun addFood(food: FoodEntity) {
        validateFood(food)
        dao.upsertFood(food)
    }

    suspend fun findFoodByBarcode(barcode: String): FoodEntity? = dao.foodByBarcode(barcode.trim())

    suspend fun sendSystemMessage(message: String, tone: SystemTone, date: LocalDate) = withContext(Dispatchers.Default) {
        chatMutex.withLock { handleTurn(message.trim(), tone, date) }
    }

    private suspend fun handleTurn(clean: String, tone: SystemTone, date: LocalDate) {
        require(clean.length in 1..500) { "Message must be between 1 and 500 characters" }
        val conversation = dao.recentSystemMessages(16).asReversed()
            .filter { now() - it.createdAt in 0L..900_000L && java.time.Instant.ofEpochMilli(it.createdAt)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate() == date }
        val last = conversation.lastOrNull()
        val previous = last?.let { SystemActionJson.decodeFrame(it.followUp) }
        val pending = dao.observeProposal().first()
        val text = clean.lowercase().trim(' ', '.', '!', '?').replace('’', '\'')
        dao.insertSystemMessage(SystemMessageEntity(id(), "PLAYER", clean, now()))
        try {
            val safety = SystemEngine.requiresImmediateSafetyResponse(clean)
            val cancel = text in setOf("cancel", "cancel it", "no", "keep it", "never mind", "nevermind", "forget it", "stop", "don't", "dont", "no thanks")
            val confirm = text in setOf("yes", "confirm", "yes please", "yes do it", "yes, do it", "do it", "save", "save it", "go ahead", "make the change", "okay change it", "confirm change")
            if (!safety && pending != null && (cancel || confirm && last?.role == "SYSTEM_PREVIEW")) {
                confirmSystemProposal(pending.id, confirm)
                return
            }
            // A new topic invalidates the previous confirmation. Never attach an unrelated “yes” to an old card.
            if (pending != null) dao.supersedeProposals()
            val response = if (cancel && (previous?.topic in setOf("food", "treadmill", "scope", "workout", "habit", "weight") || text == "cancel")) {
                SystemReply("Canceled. Nothing was saved.")
            } else routeTurn(clean, tone, date, previous, conversation, safety)
            val preview = response.action.type != SystemActionType.NONE && !safety
            database.withTransaction {
                if (preview) proposeSystemAction(response.action, date)
                val role = when { safety -> "SYSTEM_SAFETY"; preview -> "SYSTEM_PREVIEW"; else -> "SYSTEM_LOCAL" }
                dao.insertSystemMessage(SystemMessageEntity(id(), role, response.message, now(), SystemActionJson.encodeFrame(response.frame)))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            dao.supersedeProposals()
            val message = when (error) {
                is IllegalArgumentException, is IllegalStateException -> error.message?.takeIf { it.length < 200 }
                else -> null
            }
            dao.insertSystemMessage(SystemMessageEntity(id(), "SYSTEM_LOCAL",
                message ?: "I couldn’t finish that request. Try a smaller change or ask for help.", now()))
        }
    }

    private suspend fun routeTurn(
        clean: String, tone: SystemTone, date: LocalDate, previous: DialogFrame?,
        conversation: List<SystemMessageEntity>, safety: Boolean,
    ): SystemReply {
        val profile = dao.observeProfile().first() ?: return SystemReply("Complete player setup to use SYSTEM.")
        val target = dao.observeNutritionTarget().first() ?: return SystemReply("Set your nutrition targets to use SYSTEM.")
        val conversationHistory = conversation.filter { it.role == "PLAYER" }.map { it.message }
        val logs = dao.observeFoodLogs(date.toString()).first()
        val totals = logs.toTotals()
        val summary = dao.dailySummary(date.toString()) ?: emptySummary(date)
        val recentStart = date.minusDays(6)
        val recentSummaries = dao.dailySummariesBetween(recentStart.toString(), date.toString())
        val templates = dao.observeTemplates().first()
        val overrides = dao.observeDayOverrides().first()
        val records = dao.observeWorkoutHistory().first()
        fun day(value: LocalDate) = TrainingSchedule.resolve(profile, templates, overrides, records, value)
        val todayTemplate = day(date).template
        val workout = todayTemplate?.name ?: "RECOVERY PROTOCOL"
        val todayExercises = todayTemplate?.takeUnless { it.isRecovery }?.let { template ->
            dao.templateExercises(template.id).map { detail ->
                SystemExercisePrescription(
                    name = detail.exercise.name,
                    sets = detail.link.targetSets,
                    minReps = detail.link.minReps,
                    maxReps = detail.link.maxReps,
                    durationSeconds = detail.link.durationSeconds,
                )
            }
        }.orEmpty()
        val tomorrowWorkout = day(date.plusDays(1)).template?.name ?: "RECOVERY PROTOCOL"
        val systemContext = SystemContext(
            playerName = profile.displayName,
            objective = Objective.valueOf(profile.objective),
            calorieTarget = target.calories,
            proteinTarget = target.proteinGrams,
            caloriesLogged = totals.calories,
            proteinLogged = totals.protein,
            waterLogged = summary.waterMl,
            waterTarget = target.waterMl,
            streak = StreakEngine.calculate(dao.observeDailySummaries().first().filter { it.completionPercent >= 50 }.map { LocalDate.parse(it.localDate) }, date).current,
            todayWorkout = workout,
            tomorrowWorkout = tomorrowWorkout,
            workoutFrequency = profile.workoutFrequency,
            todayExercises = todayExercises,
            bmr = target.estimatedBmr,
            carbohydrateTarget = target.carbohydrateGrams,
            fatTarget = target.fatGrams,
            weeklySplit = templates
                .filter { it.active && !it.isRecovery }
                .sortedBy { it.rotationIndex }
                .joinToString(" → ") { it.name },
            focusAreas = profile.focusAreas.split(',').mapNotNull { runCatching { FocusArea.valueOf(it) }.getOrNull() }.toSet(),
            injuries = profile.injuries.split(',').mapNotNull { runCatching { InjuryArea.valueOf(it) }.getOrNull() }.toSet(),
            coreReason = profile.coreReason,
            futureVision = profile.futureVision,
            minimumPromise = profile.minimumPromise,
            activeDaysLast7 = recentSummaries.count { it.completionPercent > 0 || it.calories > 0 || it.waterMl > 0 },
            averageCompletionLast7 = (recentSummaries.sumOf { it.completionPercent } / 7.0).toInt(),
            workoutsLast7 = dao.completedTrainingCountBetween(recentStart.toString(), date.toString()),
            recentPlayerMessages = conversationHistory,
            carbsLogged = totals.carbs, fatLogged = totals.fat,
        )
        if (safety) return SystemReply(SystemEngine.respond(clean, systemContext, tone))
        val habits = dao.observeHabits().first()
        val text = clean.lowercase().replace('’', '\'').trim(' ', '.', '?', '!')
        if (text.isBlank()) return SystemReply("I’m here. Tell me what happened today.")
        if (text in setOf("tomorrow", "and tomorrow", "tomorrow's workout", "what about tomorrow", "what do i train tomorrow", "what should i train tomorrow")) {
            val template = day(date.plusDays(1)).template
            val movements = if (template == null || template.isRecovery) "" else dao.templateExercises(template.id).joinToString("\n") { (link, exercise) ->
                val targetText = if (link.durationSeconds > 0) "${link.durationSeconds / 60} min" else "${link.targetSets} × ${link.minReps}–${link.maxReps}"
                "${exercise.name} · $targetText"
            }
            return SystemReply("Tomorrow · $tomorrowWorkout\n$movements".trim())
        }
        if (text in setOf("what's first", "where do i start", "first exercise", "how do i start", "what's my first exercise") && todayExercises.isNotEmpty()) {
            val first = todayExercises.first()
            val dose = if (first.durationSeconds > 0) "${first.durationSeconds / 60} min" else "${first.sets} sets of ${first.minReps}–${first.maxReps} reps"
            return SystemReply("Warm up for about ${TrainingGuide.WARM_UP} minutes. Start with ${first.name} · $dose. ${TrainingGuide.cue(first.name, "")}")
        }
        val mayEdit = SystemCommandParser.mayPropose(text)
        if (mayEdit) {
            val prior = previous?.parts?.firstOrNull()
            val command = when {
                previous?.topic == "scope" && text in setOf("all", "every session", "all sessions", "all of them", "all workouts", "every workout") -> "$prior to all sessions"
                previous?.topic == "habit" && (text in habits.map { it.name.lowercase() } || !text.contains(Regex("""\b(hi|hello|how|what|why|hey|log|workout|food|ate|drank)\b"""))) -> "$prior $clean"
                previous?.topic == "sets" && Regex("""\d{1,2}( sets?)?""").matches(text) -> "set all sessions to ${text.substringBefore(' ')} sets"
                else -> clean
            }
            val swap = SystemCommandParser.parseSwap(command, date)
            if (swap != null) return SystemReply("Here’s the week-only swap. Review both days before confirming.", swap)
            val edit = SystemEditRouter.resolve(command, habits, prior.takeIf { previous?.topic == "treadmill" })
            if (edit != null && edit.frame?.topic != "scope") return edit
            val parsed = SystemCommandParser.parseHabitUpdate(command, habits) ?: SystemCommandParser.parse(command)
            if (parsed != null && SystemEditRouter.permits(command, parsed)) return SystemReply("Review this change before I apply it.", parsed)
            if (Regex("""^(?:please )?(?:add|create|make)(?: a| an| one)? (?:habit|quest)$""").matches(text)) {
                return SystemReply("What should I call it? You can include a daily target, like “read 10 pages”.", frame = DialogFrame("habit", listOf(clean)))
            }
        }
        val repeat = Regex("""^(?:copy|repeat|log|same as) yesterday'?s? (breakfast|lunch|dinner|snacks?)(?: for today)?$""").matchEntire(text)
        val saved = Regex("""^(?:log|add|record) (?:my )?saved meal (.+?)(?: for (breakfast|lunch|dinner|snacks?))?$""").matchEntire(text)
        if (repeat != null || saved != null) {
            val section = repeat?.groupValues?.get(1) ?: saved!!.groupValues[2]
            val meal = when (section) {
                "" -> suggestedMeal()
                "snack" -> MealType.SNACKS
                else -> MealType.valueOf(section.uppercase())
            }
            val items = if (repeat != null) {
                dao.foodLogsForDate(date.minusDays(1).toString()).filter { it.mealType == meal.name }.map { FoodPortion(it.foodId, it.servings) }
            } else {
                val matches = dao.observeSavedMeals().first().filter { it.name.equals(saved!!.groupValues[1], true) }
                val match = matches.singleOrNull() ?: return SystemReply("Which saved meal? Use the exact name shown in Nutrition.")
                dao.savedMealItems(match.id).map { FoodPortion(it.foodId, it.servings) }
            }
            if (items.isEmpty()) return SystemReply("I couldn’t find any items in that meal. Tell me what you had.")
            return SystemReply("Here’s what I can copy to today.", SystemAction(SystemActionType.LOG_INTAKE,
                fromDate = date.toString(), foods = items, meal = meal))
        }
        val completed = dao.observeHabitCompletions(date.toString()).first().filter { it.completed }.map { it.habitId }.toSet()
        val week = (0L..6L).joinToString("\n") {
            val entry = day(WeekRules.monday(date).plusDays(it))
            "${entry.date.dayOfWeek.name.take(3)} · ${entry.template?.name ?: "Unscheduled"}${if (entry.completed) " ✓" else ""}"
        }
        val intake = logs.groupBy { it.log.mealType }.entries.joinToString("\n") { (meal, items) ->
            meal.lowercase().replaceFirstChar(Char::uppercase) + " · " + items.joinToString { row ->
                "${row.food.name} ${(row.food.servingQuantity * row.log.servings).displayAmount()} ${row.food.servingUnit}"
            }
        }
        CoachDialog.answer(clean, previous, systemContext, tone, date, habits.filter { it.scheduledOn(date) },
            completed, intake, week, profile.currentWeightKg)?.let { return it }
        if (mayEdit && (SystemEditRouter.isWorkoutEdit(text) || previous?.topic in setOf("scope", "workout") || Regex("""\b(add|remove|update|edit|change|delete)\b""").containsMatchIn(text))) {
            val plans = templates.filter { it.active && !it.isRecovery }.associateWith { dao.templateExercises(it.id) }
            WorkoutChat.resolve(clean, previous, plans, todayTemplate?.id)?.let { return it }
        }
        val foodChat = FoodChat(dao.observeFoods().first(), date, suggestedMeal())
        if (Regex("""\b(what (?:can|should|could) i eat|(?:give|suggest|recommend) (?:me )?(?:a |some )?(?:high.protein |protein )?(?:meal|snack|food)|(?:lunch|dinner|breakfast|snack|meal) ideas?|i(?:'m| am) hungry)\b""").containsMatchIn(text) ||
            previous?.topic == "food" && previous.lookup && text in setOf("another", "something else", "another idea")) {
            val options = when (profile.dietPreference) {
                "VEGAN" -> listOf("150g tofu and 100g brown rice", "1 cup lentils and 2 rotis")
                "VEGETARIAN" -> listOf("100g paneer and 2 rotis", "150g greek yogurt and a banana")
                "EGGETARIAN" -> listOf("2 eggs and 2 slices of whole wheat bread", "1 cup dal and 2 rotis")
                "NON_VEGETARIAN" -> listOf("100g chicken breast and 150g white rice", "100g salmon and 100g sweet potato")
                else -> listOf("150g tofu and 100g brown rice", "1 cup lentils and 2 rotis")
            }
            val choice = options.firstOrNull { !it.startsWith(previous?.parts?.firstOrNull() ?: "-") } ?: options.last()
            val suggestion = foodChat.respond("macros in $choice", null)
            if (suggestion != null && suggestion.frame?.slot == -1) return suggestion.copy(message = "One option from your food list\n" + suggestion.message)
        }
        foodChat.respond(clean, previous)?.let { return it }
        val local = SystemEngine.respond(clean, systemContext, tone)
        if ((local.startsWith(SystemEngine.CLARIFY) || local.startsWith("I’m missing your meaning")) && !Regex("""\b(add|log|edit|change|swap|ate|drank|remove|delete|move|save|create|record|track|diagnose|medication|sick|ill|fever)\b""").containsMatchIn(text)) {
            conversationModel?.answer(clean, tone, conversation)?.let { return SystemReply(it) }
        }
        return SystemReply(local)
    }

    suspend fun clearSystemMessages() = chatMutex.withLock {
        database.withTransaction { dao.supersedeProposals(); dao.clearSystemMessages() }
    }

    private suspend fun actionFingerprint(action: SystemAction): String {
        val state = listOf(LocalDate.now(), dao.observeProfile().first(), dao.observeTemplates().first(), dao.observeDayOverrides().first(), dao.observeAllWorkoutExercises().first(), dao.observeHabits().first(),
            if (action.type == SystemActionType.LOG_INTAKE) listOf(dao.observeFoodLogs(action.fromDate).first(),
                action.foods.map { dao.foodById(it.id) }, dao.dailySummary(action.fromDate)?.waterMl) else null,
            if (action.type == SystemActionType.COMPLETE_HABIT) dao.observeHabitCompletions(action.fromDate).first() else null,
        ).joinToString("|")
        return java.security.MessageDigest.getInstance("SHA-256").digest(state.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    suspend fun proposeSystemAction(action: SystemAction, date: LocalDate = LocalDate.now()) = database.withTransaction {
        val description = describeAction(action, date)
        dao.supersedeProposals()
        dao.upsertProposal(SystemProposalEntity(id(), SystemActionJson.encode(action), description, actionFingerprint(action), now()))
    }

    private suspend fun describeAction(a: SystemAction, date: LocalDate): String {
        require(a.target.isFinite() && a.target in .1..100_000.0 && a.unit.length in 1..20) { "Invalid target or unit." }
        return when (a.type) {
            SystemActionType.LOG_INTAKE -> {
                require(a.fromDate == date.toString()) { "The day changed. Ask for a fresh food preview." }
                require(a.foods.size <= 10 && a.waterMl in 0..2000 && (a.foods.isNotEmpty() || a.waterMl > 0)) { "Check the amounts and try again." }
                require(a.foods.all { it.servings > 0 && it.servings <= 100 }) { "Check the serving sizes." }
                require((dao.dailySummary(a.fromDate)?.waterMl ?: 0) + a.waterMl <= 10_000) { "This exceeds the daily water logging limit." }
                FoodChat.summary(a, dao.observeFoods().first())
            }
            SystemActionType.LOG_WEIGHT -> {
                require(a.fromDate == date.toString() && a.target in 25.0..400.0) { "Check the date and weight." }
                "Today’s weight · ${a.target.displayAmount()} kg"
            }
            SystemActionType.COMPLETE_HABIT -> {
                val habit = dao.observeHabits().first().singleOrNull { it.id == a.entityId }
                require(a.fromDate == date.toString() && habit != null && habit.scheduledOn(date)) { "This habit isn’t scheduled today." }
                require(dao.observeHabitCompletions(a.fromDate).first().none { it.habitId == a.entityId && it.completed }) { "This habit is already complete." }
                "Today · ${habit.name} · ${habit.target.displayAmount()} ${habit.unit}"
            }
            SystemActionType.REMOVE_HABIT -> {
                val habit = dao.observeHabits().first().singleOrNull { it.id == a.entityId } ?: error("Choose an active habit.")
                "Remove ${habit.name} from active habits and future reminders. Past completions and earned XP stay intact."
            }
            SystemActionType.SET_ALL_STRENGTH_SETS, SystemActionType.ADD_EXERCISE_ALL -> {
                val templates = training.bulkTargets(a)
                require(templates.isNotEmpty()) { "Your protocols already match this request; nothing needs changing." }
                val change = if (a.type == SystemActionType.SET_ALL_STRENGTH_SETS) "Set strength exercises to ${a.sets} sets; keep their rep ranges." else "Add ${a.name} · ${a.durationSeconds / 60} min per session."
                "$change\n${templates.size} protocols: ${templates.joinToString { it.name }}\nRecovery days, started sessions and past logs stay unchanged. Future unstarted sessions use the updated plan."
            }
            SystemActionType.SWAP_DAYS -> {
                val first = LocalDate.parse(a.fromDate); val second = LocalDate.parse(a.toDate)
                WeekRules.validateSwap(first, second, date)
                val before = training.day(first); val after = training.day(second)
                require(!before.completed && !after.completed) { "Completed days are locked." }
                require(before.template != null && after.template != null && before.template.id != after.template.id) { "Choose two days with different protocols." }
                first.toString() + ": " + before.template.name + " → " + after.template.name + "\n" +
                    second + ": " + after.template.name + " → " + before.template.name +
                    "\nThis week only. Walking, mobility and next week stay unchanged. Recorded sessions stay locked."
            }
            SystemActionType.CREATE_HABIT, SystemActionType.CREATE_QUEST, SystemActionType.UPDATE_HABIT -> {
                require(a.name.trim().length in 3..80 && a.frequency != HabitFrequency.CUSTOM) { "A clear name and supported schedule are required." }
                val old = if (a.type == SystemActionType.UPDATE_HABIT) dao.observeHabits().first().find { it.id == a.entityId } ?: error("Choose an existing habit.") else null
                (old?.let { "Update " + it.name + " (" + it.target + " " + it.unit + ") → " } ?: "Create ") +
                    a.name + " · " + a.target + " " + a.unit + " · " + a.frequency.name.replace('_', ' ') + " · " + a.difficulty.name
            }
            SystemActionType.ADD_EXERCISE, SystemActionType.UPDATE_EXERCISE, SystemActionType.REMOVE_EXERCISE -> {
                val template = dao.templateById(a.templateId) ?: error("Choose an existing protocol.")
                require(template.active && !template.isRecovery) { "Choose an active training protocol." }
                val old = if (a.type != SystemActionType.ADD_EXERCISE) dao.templateExercises(a.templateId).find { it.link.id == a.entityId } ?: error("Choose an existing exercise.") else null
                if (a.type != SystemActionType.REMOVE_EXERCISE) require(WorkoutInputRules.isValidExercise(a.name, a.sets, a.minReps, a.maxReps)) { "Invalid exercise prescription." }
                val duration = a.durationSeconds.takeIf { it > 0 } ?: old?.link?.durationSeconds ?: 0
                require(duration == 0 || duration in 60..7200) { "Timed cardio must be 1–120 minutes." }
                template.name + "\n" + when (a.type) {
                    SystemActionType.REMOVE_EXERCISE -> "Remove " + old?.exercise?.name
                    else -> (old?.let { it.exercise.name + " → " } ?: "Add ") + a.name + ": " + if (duration > 0) "${a.sets} × ${duration / 60} min" else "${a.sets} × ${a.minReps}–${a.maxReps} reps"
                } + "\nFuture unstarted sessions only; existing logs stay intact."
            }
            SystemActionType.NONE -> error("No change was requested.")
        }
    }

    suspend fun confirmSystemProposal(proposalId: String, accept: Boolean) = dailySummaryMutex.withLock {
        val changedDailyLog = database.withTransaction {
            val pending = dao.proposalById(proposalId) ?: error("Proposal no longer exists.")
            require(pending.status == "PENDING") { "This proposal has already been handled." }
            val action = SystemActionJson.decode(pending.payload)
            val date = LocalDate.now()
            val receipt = if (!accept) "Canceled. Nothing was saved." else {
                require(now() - pending.createdAt in 0..900_000 && pending.fingerprint == actionFingerprint(action)) {
                    "Your data changed or the preview expired. Ask for a fresh preview."
                }
                describeAction(action, date)
                executeSystemAction(action, date)
            }
            val refresh = accept && action.type in setOf(SystemActionType.LOG_INTAKE, SystemActionType.COMPLETE_HABIT, SystemActionType.LOG_WEIGHT)
            if (refresh) refreshDailyStateLocked(date, sync = false)
            dao.upsertProposal(pending.copy(status = if (accept) "APPLIED" else "CANCELED"))
            dao.insertSystemMessage(SystemMessageEntity(id(), "SYSTEM_ACTION", receipt, now()))
            refresh
        }
        if (changedDailyLog) scheduleProgress()
    }

    private suspend fun executeSystemAction(action: SystemAction, date: LocalDate): String = when (action.type) {
        SystemActionType.LOG_INTAKE -> {
            val snapshot = FoodChat.summary(action, dao.observeFoods().first())
            action.foods.forEach { portion ->
                dao.insertFoodLog(FoodLogEntity(id(), portion.id, action.fromDate, action.meal.name, portion.servings, now()))
            }
            if (action.waterMl > 0) {
                val old = dao.dailySummary(action.fromDate) ?: emptySummary(date)
                dao.upsertDailySummary(old.copy(waterMl = old.waterMl + action.waterMl))
            }
            "Logged in Nutrition.\n$snapshot"
        }
        SystemActionType.LOG_WEIGHT -> {
            writeWeight(action.target, date, "SYSTEM")
            "Recorded ${action.target.displayAmount()} kg in Progress."
        }
        SystemActionType.COMPLETE_HABIT -> {
            val habit = dao.observeHabits().first().single { it.id == action.entityId }
            writeHabitCompletion(habit, true, habit.target, date)
            "Completed ${habit.name} for today."
        }
        SystemActionType.REMOVE_HABIT -> {
            require(dao.archiveHabit(action.entityId) == 1) { "Habit is no longer active." }
            "HABIT REMOVED // Removed from active habits and future reminders. Past completions and earned XP retained."
        }
        SystemActionType.SET_ALL_STRENGTH_SETS, SystemActionType.ADD_EXERCISE_ALL -> {
            val count = training.applyBulk(action)
            "PLAN UPDATED // $count protocols updated. " + (if (action.type == SystemActionType.ADD_EXERCISE_ALL) "${action.name}: ${action.durationSeconds / 60} minutes. " else "${action.sets} sets per strength exercise. ") + "Recovery days and recorded sessions unchanged. Open Training to see the updated plan."
        }
        SystemActionType.CREATE_HABIT -> {
            if (dao.observeHabits().first().any { it.name.equals(action.name, ignoreCase = true) }) {
                "ACTION SKIPPED // HABIT ALREADY EXISTS: ${action.name.uppercase()}"
            } else {
                val type = when (action.unit.lowercase()) {
                    "done" -> HabitType.CHECKBOX
                    "min", "minutes", "hours" -> HabitType.DURATION
                    else -> HabitType.NUMBER
                }
                createHabit(action.name, type, action.target, action.unit, action.difficulty, action.frequency)
                "ACTION COMPLETE // HABIT ADDED: ${action.name.uppercase()} • ${action.target.cleanNumber()} ${action.unit.uppercase()} • ${action.frequency.readable()}"
            }
        }
        SystemActionType.CREATE_QUEST -> {
            if (dao.observeQuests().first().any { it.title.equals(action.name, ignoreCase = true) }) {
                "ACTION SKIPPED // QUEST ALREADY EXISTS: ${action.name.uppercase()}"
            } else {
                createCustomQuest(action.name, action.category, action.rewardXp, action.target, action.unit, action.frequency)
                "ACTION COMPLETE // CUSTOM QUEST ADDED: ${action.name.uppercase()} • ${action.target.cleanNumber()} ${action.unit.uppercase()} • +${action.rewardXp.coerceIn(10, 50)} XP"
            }
        }
        SystemActionType.NONE -> error("No action requested")
        SystemActionType.SWAP_DAYS -> {
            training.swap(LocalDate.parse(action.fromDate), LocalDate.parse(action.toDate))
            "WEEK UPDATED // " + action.fromDate + " ↔ " + action.toDate + ". Next week and your daily habits are unchanged."
        }
        SystemActionType.UPDATE_HABIT -> {
            val habit = dao.observeHabits().first().find { it.id == action.entityId } ?: error("Habit no longer exists.")
            val type = when (action.unit.lowercase()) { "done" -> HabitType.CHECKBOX; "min", "minutes", "hours" -> HabitType.DURATION; else -> HabitType.NUMBER }
            dao.upsertHabit(habit.copy(name = action.name, type = type.name, target = action.target, unit = action.unit, difficulty = action.difficulty.name, frequency = action.frequency.name,
                weekdays = when (action.frequency) { HabitFrequency.WEEKDAYS -> "1,2,3,4,5"; HabitFrequency.THREE_TIMES_WEEKLY -> "1,3,5"; else -> "" },
                timesPerWeek = if (action.frequency == HabitFrequency.THREE_TIMES_WEEKLY) 3 else 7))
            "HABIT UPDATED // " + action.name + ". Existing completion history retained."
        }
        SystemActionType.ADD_EXERCISE, SystemActionType.UPDATE_EXERCISE, SystemActionType.REMOVE_EXERCISE -> {
            training.editExercise(action.templateId, action.entityId.takeIf { action.type != SystemActionType.ADD_EXERCISE }, action.name, action.sets, action.minReps, action.maxReps, action.type == SystemActionType.REMOVE_EXERCISE, action.durationSeconds.takeIf { it > 0 })
            "PROTOCOL UPDATED // Future sessions use the revised plan. Started sessions and past logs are unchanged."
        }
    }

    suspend fun createCustomQuest(
        name: String,
        category: QuestCategory,
        rewardXp: Int,
        target: Double = 1.0,
        unit: String = "done",
        frequency: HabitFrequency = HabitFrequency.EVERY_DAY,
    ) {
        require(name.trim().length in 3..80) { "Quest name must contain 3–80 characters" }
        require(target in .1..100_000.0) { "Quest target is outside the supported range" }
        val cadence = frequency.readable().lowercase()
        dao.upsertQuests(
            listOf(
                QuestEntity(
                    id = "custom_${id()}",
                    title = name.trim().uppercase(),
                    description = "${target.cleanNumber()} ${unit.trim().ifBlank { "done" }} • $cadence • tap when complete",
                    type = QuestType.DAILY.name,
                    category = category.name,
                    target = target,
                    rewardXp = rewardXp.coerceIn(10, 50),
                    frequency = frequency.name,
                ),
            ),
        )
    }

    suspend fun setCustomQuestCompletion(quest: QuestEntity, completed: Boolean, date: LocalDate) {
        require(quest.id.startsWith("custom_") && quest.type == QuestType.DAILY.name) { "Only custom daily quests can be toggled manually" }
        require(QuestStatus.isScheduled(quest, date)) { "This quest is not scheduled for this day." }
        if (completed) {
            dao.insertQuestCompletion(QuestCompletionEntity(id(), quest.id, date.toString(), now()))
            awardXp(XpSourceType.QUEST, quest.id, date, quest.rewardXp.coerceIn(10, 50), quest.title)
        } else {
            dao.deleteQuestCompletion(quest.id, date.toString())
            dao.deleteXp(XpSourceType.QUEST.name, quest.id, date.toString())
        }
        refreshDailyState(date)
    }

    suspend fun createFoodAndLog(
        name: String, servingQuantity: Double, unit: String, calories: Double,
        protein: Double, carbs: Double, fat: Double, servings: Double, meal: MealType, date: LocalDate,
        barcode: String? = null, fiber: Double? = null, sugar: Double? = null,
        saturatedFat: Double? = null, sodiumMg: Double? = null,
    ) {
        val food = FoodEntity(
            id(), name.trim(), servingQuantity, unit.trim(), calories, protein, carbs, fat,
            fiberGrams = fiber, saturatedFatGrams = saturatedFat, sugarGrams = sugar, sodiumMg = sodiumMg,
            barcode = barcode?.trim()?.takeIf(String::isNotBlank), createdAt = now(),
        )
        validateFood(food)
        dao.upsertFood(food)
        logFood(food.id, servings, meal, date)
    }

    suspend fun logFood(foodId: String, servings: Double, meal: MealType, date: LocalDate) {
        require(servings > 0 && servings <= 100)
        dao.insertFoodLog(FoodLogEntity(id(), foodId, date.toString(), meal.name, servings, now()))
        refreshDailyState(date)
    }

    suspend fun deleteFoodLog(log: FoodLogEntity) {
        dao.deleteFoodLog(log)
        refreshDailyState(LocalDate.parse(log.localDate))
    }

    suspend fun copyMeal(sourceDate: LocalDate, meal: MealType, targetDate: LocalDate) {
        dao.foodLogsForDate(sourceDate.toString()).filter { it.mealType == meal.name }.forEach {
            dao.insertFoodLog(it.copy(id = id(), localDate = targetDate.toString(), loggedAt = now()))
        }
        refreshDailyState(targetDate)
    }

    suspend fun saveMeal(name: String, logs: List<FoodLogWithFood>) {
        require(name.isNotBlank() && logs.isNotEmpty())
        val mealId = id()
        dao.upsertSavedMeal(SavedMealEntity(mealId, name.trim(), now()))
        dao.upsertSavedMealItems(logs.groupBy { it.log.foodId }.map { (foodId, values) ->
            SavedMealItemEntity(mealId, foodId, values.sumOf { it.log.servings })
        })
    }

    suspend fun logSavedMeal(mealId: String, meal: MealType, date: LocalDate) {
        val items = dao.savedMealItems(mealId)
        require(items.isNotEmpty()) { "Saved meal has no items" }
        items.forEach { item ->
            if (dao.foodById(item.foodId) != null) {
                dao.insertFoodLog(FoodLogEntity(id(), item.foodId, date.toString(), meal.name, item.servings, now()))
            }
        }
        refreshDailyState(date)
    }

    suspend fun addWater(amountMl: Int, date: LocalDate) {
        require(amountMl in 1..2_000)
        dailySummaryMutex.withLock {
            val old = dao.dailySummary(date.toString()) ?: emptySummary(date)
            dao.upsertDailySummary(old.copy(waterMl = (old.waterMl + amountMl).coerceAtMost(10_000)))
            refreshDailyStateLocked(date)
        }
    }

    suspend fun addWeight(weightKg: Double, date: LocalDate, note: String) = dailySummaryMutex.withLock {
        writeWeight(weightKg, date, note)
        refreshDailyStateLocked(date)
    }

    private suspend fun writeWeight(weightKg: Double, date: LocalDate, note: String) {
        require(weightKg in 25.0..400.0)
        dao.insertWeight(WeightEntryEntity(id(), weightKg, date.toString(), now(), note.trim()))
        awardXp(XpSourceType.WEIGHT, "weight_check_in", date, AscendConfig.WEIGHT_XP, "Body weight recorded")
        val profile = dao.observeProfile().first()
        if (profile != null) dao.upsertProfile(profile.copy(currentWeightKg = weightKg))
    }

    suspend fun createHabit(name: String, type: HabitType, target: Double, unit: String, difficulty: HabitDifficulty, frequency: HabitFrequency = HabitFrequency.EVERY_DAY) {
        require(name.isNotBlank() && target > 0)
        dao.upsertHabit(
            HabitEntity(
                id(), name.trim(), type.name, target, unit.trim(), difficulty.name, frequency.name,
                weekdays = when (frequency) {
                    HabitFrequency.WEEKDAYS -> "1,2,3,4,5"
                    HabitFrequency.THREE_TIMES_WEEKLY -> "1,3,5"
                    else -> ""
                },
                timesPerWeek = if (frequency == HabitFrequency.THREE_TIMES_WEEKLY) 3 else 7,
                createdAt = now(),
            ),
        )
    }

    suspend fun removeHabit(habitId: String) = database.withTransaction {
        require(dao.archiveHabit(habitId) == 1) { "This habit has already been removed." }
        dao.supersedeProposals()
    }

    suspend fun setHabitCompletion(habit: HabitEntity, completed: Boolean, value: Double, date: LocalDate) {
        dailySummaryMutex.withLock {
            writeHabitCompletion(habit, completed, value, date)
            refreshDailyStateLocked(date)
        }
    }

    private suspend fun writeHabitCompletion(habit: HabitEntity, completed: Boolean, value: Double, date: LocalDate) {
        if (completed) {
            dao.upsertHabitCompletion(HabitCompletionEntity(id(), habit.id, date.toString(), value.coerceAtLeast(habit.target), true, now()))
            val used = dao.habitXpForDate(date.toString())
            val requested = HabitDifficulty.valueOf(habit.difficulty).xp
            val award = minOf(requested, (AscendConfig.MAX_HABIT_XP_PER_DAY - used).coerceAtLeast(0))
            if (award > 0) awardXp(XpSourceType.HABIT, habit.id, date, award, habit.name)
        } else {
            dao.deleteHabitCompletion(habit.id, date.toString())
            dao.deleteXp(XpSourceType.HABIT.name, habit.id, date.toString())
        }
    }

    suspend fun startTodayWorkout(date: LocalDate): WorkoutLaunch = workoutMutex.withLock { database.withTransaction {
        val template = training.day(date).template ?: error("Workout program is unavailable")
        require(template.name != TrainingGuide.PAUSED) { "Training paused. Review your limits in Training before starting." }
        dao.latestWorkout(date.toString())?.takeIf { it.completedAt == null }?.let { existing ->
            return@withTransaction launchForSession(existing.id) ?: error("Unable to restore workout")
        }
        require(dao.completedWorkout(date.toString()) == null) { "Today's primary quest is already complete" }
        val exercises = dao.templateExercises(template.id)
        val session = WorkoutSessionEntity(id(), template.id, date.toString(), now())
        val sets = exercises.flatMap { item ->
            (1..item.link.targetSets).map { setNumber ->
                WorkoutSetEntity(id(), session.id, item.exercise.id, setNumber, 0.0, 0, false)
            }
        }
        dao.insertWorkoutWithSets(session, sets)
        WorkoutLaunch(session, template, exercises, sets, training.previousPerformance(date, exercises))
    } }

    suspend fun launchForSession(sessionId: String): WorkoutLaunch? {
        val session = dao.workoutSession(sessionId) ?: return null
        if (session.completedAt == null && training.day(LocalDate.parse(session.localDate)).template?.name == TrainingGuide.PAUSED) return null
        val template = dao.observeTemplates().first().firstOrNull { it.id == session.templateId } ?: return null
        val details = dao.templateExercises(template.id)
        return WorkoutLaunch(session, template, details, dao.observeWorkoutSets(sessionId).first(),
            training.previousPerformance(LocalDate.parse(session.localDate), details))
    }

    suspend fun updateSet(set: WorkoutSetEntity, weightKg: Double, reps: Int, completed: Boolean): Boolean {
        val session = dao.workoutSession(set.sessionId) ?: error("Workout session is unavailable")
        val timed = dao.templateExercises(session.templateId).any { it.exercise.id == set.exerciseId && it.link.durationSeconds > 0 }
        require(if (timed) reps in (if (completed) 1 else 0)..7200 else WorkoutInputRules.isValidSet(weightKg, reps, completed)) { "Use valid repetitions or 1–120 minutes for a timed block." }
        var isPr = false
        if (!timed && completed && !set.completed && weightKg > 0 && reps > 0) {
            val history = dao.completedSets(set.exerciseId).map { PerformanceSet(it.weightKg, it.reps) }
            isPr = history.isNotEmpty() && PersonalRecordEngine.detect(PerformanceSet(weightKg, reps), history).isRecord
        }
        dao.updateWorkoutSet(set.copy(weightKg = if (timed) 0.0 else weightKg, reps = if (timed) 0 else reps, durationSeconds = if (timed) reps else 0, completed = completed, completedAt = if (completed) now() else null))
        val exerciseSets = dao.setsForSessionExercise(set.sessionId, set.exerciseId)
        val exerciseSource = "${session.templateId}:${set.exerciseId}"
        val sourceDate = LocalDate.parse(session.localDate)
        if (exerciseSets.isNotEmpty() && exerciseSets.all { it.completed }) {
            awardXp(XpSourceType.EXERCISE, exerciseSource, sourceDate, 25, "Exercise objective complete")
        } else dao.deleteXp(XpSourceType.EXERCISE.name, exerciseSource, sourceDate.toString())
        if (isPr) awardXp(XpSourceType.PERSONAL_RECORD, set.exerciseId, sourceDate, AscendConfig.PERSONAL_RECORD_XP, "New personal record")
        return isPr
    }

    suspend fun addWorkoutExercise(launch: WorkoutLaunch, name: String, targetSets: Int, minReps: Int, maxReps: Int) {
        training.editExercise(launch.template.id, null, name, targetSets, minReps, maxReps, sessionId = launch.session.id)
    }

    suspend fun removeWorkoutExercise(launch: WorkoutLaunch, detail: WorkoutExerciseDetail) {
        training.editExercise(launch.template.id, detail.link.id, detail.exercise.name,
            detail.link.targetSets, detail.link.minReps, detail.link.maxReps, remove = true, sessionId = launch.session.id)
    }

    suspend fun completeWorkout(launch: WorkoutLaunch) {
        val latestSets = dao.observeWorkoutSets(launch.session.id).first()
        require(launch.template.isRecovery || latestSets.isNotEmpty() && latestSets.all { it.completed }) { "Complete every set before finishing the quest" }
        dao.updateWorkoutSession(launch.session.copy(completedAt = now()))
        val date = LocalDate.parse(launch.session.localDate)
        awardXp(
            XpSourceType.WORKOUT, launch.template.id, date, launch.template.rewardXp,
            if (launch.template.isRecovery) "Recovery protocol complete" else "${launch.template.name} complete",
        )
        refreshDailyState(date)
    }

    suspend fun updateNotification(category: String, enabled: Boolean) = preferences.setNotification(category, enabled)

    private suspend fun refreshDailyState(date: LocalDate) = dailySummaryMutex.withLock {
        refreshDailyStateLocked(date)
    }

    private suspend fun refreshDailyStateLocked(date: LocalDate, sync: Boolean = true) {
        val target = dao.observeNutritionTarget().first() ?: return
        val totals = dao.observeFoodLogs(date.toString()).first().toTotals()
        val habits = dao.observeHabits().first().filter { it.scheduledOn(date) }
        val habitDone = dao.observeHabitCompletions(date.toString()).first().count { completion -> completion.completed && habits.any { it.id == completion.habitId } }
        val workoutDone = dao.completedWorkout(date.toString()) != null
        val old = dao.dailySummary(date.toString()) ?: emptySummary(date)
        val daily = QuestEngine.daily(
            DailyCompletionInput(
                workoutCompleted = workoutDone, restDayCompleted = workoutDone,
                calorieRatio = totals.calories.toDouble() / target.calories,
                proteinRatio = totals.protein.toDouble() / target.proteinGrams,
                hydrationRatio = old.waterMl.toDouble() / target.waterMl,
                habitsPlanned = habits.size, habitsCompleted = habitDone,
            ),
        )
        syncObjectiveXp(XpSourceType.NUTRITION, "calories", date, daily.calories, AscendConfig.CALORIE_XP, "Calorie objective")
        syncObjectiveXp(XpSourceType.NUTRITION, "protein", date, daily.protein, AscendConfig.PROTEIN_XP, "Protein objective")
        syncObjectiveXp(XpSourceType.HYDRATION, "water", date, daily.hydration, AscendConfig.HYDRATION_XP, "Hydration objective")
        syncObjectiveXp(XpSourceType.QUEST, "discipline", date, daily.discipline, 50, "Discipline quest")
        syncObjectiveXp(XpSourceType.PERFECT_DAY, "perfect_day", date, daily.perfectDay, AscendConfig.PERFECT_DAY_XP, "Perfect day")
        val completion = (daily.completionCount * 20).coerceIn(0, 100)
        val xp = dao.observeXpForDate(date.toString()).first()
        dao.upsertDailySummary(
            old.copy(
                completionPercent = completion, calories = totals.calories, proteinGrams = totals.protein,
                habitsCompleted = habitDone, workoutCompleted = workoutDone, xpEarned = xp,
            ),
        )
        evaluateWeeklyQuests(date)
        evaluateAchievements(date)
        val finalXp = dao.observeXpForDate(date.toString()).first()
        if (finalXp != xp) {
            dao.upsertDailySummary(
                old.copy(
                    completionPercent = completion, calories = totals.calories, proteinGrams = totals.protein,
                    habitsCompleted = habitDone, workoutCompleted = workoutDone, xpEarned = finalXp,
                ),
            )
        }
        if (sync) scheduleProgress()
    }

    suspend fun retryPendingBackup() {
        val status = cloudProgress.backupStatus.value
        if (!status.saved) scheduleProgress()
    }

    internal suspend fun scheduleProgress() {
        val email = dao.observeProfile().first()?.googleAccountEmail ?: return
        try {
            cloudProgress.queueProgress(email)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A scheduler failure must never roll back a local action. Retry on app launch.
        }
    }

    suspend fun backupCurrentProgress() {
        val profile = dao.observeProfile().first()?.takeIf { !it.googleAccountEmail.isNullOrBlank() } ?: return
        val target = dao.observeNutritionTarget().first() ?: return
        cloudProgress.syncProgress(profile, target, dao.observeLifetimeXp().first(),
            dao.observeDailySummaries().first(), interactive = false)
    }

    private suspend fun syncObjectiveXp(type: XpSourceType, sourceId: String, date: LocalDate, complete: Boolean, amount: Int, description: String) {
        if (complete) awardXp(type, sourceId, date, amount, description)
        else dao.deleteXp(type.name, sourceId, date.toString())
    }

    private suspend fun awardXp(type: XpSourceType, sourceId: String, date: LocalDate, amount: Int, description: String): Boolean =
        dao.insertXp(XpTransactionEntity(id(), amount, type.name, sourceId, date.toString(), description, now())) != -1L

    private suspend fun evaluateAchievements(date: LocalDate) {
        val workouts = dao.completedWorkoutCount()
        val xp = dao.observeLifetimeXp().first()
        val summaries = dao.observeDailySummaries().first()
        val streak = StreakEngine.calculate(summaries.filter { it.completionPercent >= 50 }.map { LocalDate.parse(it.localDate) }, date)
        val target = dao.observeNutritionTarget().first()
        val proteinDays = if (target == null) 0 else summaries.count { it.proteinGrams >= target.proteinGrams }
        val eligible = mapOf(
            "first_blood" to (workouts >= 1), "week_one" to (streak.longest >= 7),
            "iron_month" to (workouts >= 20), "centurion" to (workouts >= 100),
            "unbroken" to (streak.longest >= 30), "ascendant" to (LevelEngine.fromLifetimeXp(xp).level >= 50),
            "transcendent" to (LevelEngine.fromLifetimeXp(xp).level >= 100),
            "protein_protocol" to (proteinDays >= 7),
        )
        eligible.filterValues { it }.keys.forEach { achievementId ->
            if (dao.unlockAchievement(UnlockedAchievementEntity(achievementId, now())) != -1L) {
                val achievement = dao.observeAchievements().first().firstOrNull { it.id == achievementId }
                if (achievement != null) awardXp(XpSourceType.ACHIEVEMENT, achievement.id, date, achievement.rewardXp, achievement.title)
            }
        }
    }

    private suspend fun evaluateWeeklyQuests(date: LocalDate) {
        val start = date.with(java.time.DayOfWeek.MONDAY)
        val end = minOf(date, start.plusDays(6))
        val summaries = dao.dailySummariesBetween(start.toString(), end.toString())
        val target = dao.observeNutritionTarget().first() ?: return
        val plannedWorkouts = dao.observeTemplates().first().count { it.active && !it.isRecovery }
        val protocolCount = dao.completedTrainingCountBetween(
            start.toString(),
            end.toString(),
        )
        val calorieDays = summaries.count { it.calories.toDouble() / target.calories in .9..1.1 }
        val elapsedDays = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt() + 1
        val adherence = summaries.sumOf { it.completionPercent }.toDouble() / (elapsedDays * 100.0)
        syncObjectiveXp(XpSourceType.QUEST, "weekly_iron", start, plannedWorkouts > 0 && protocolCount >= plannedWorkouts, 400, "Scheduled protocol week")
        syncObjectiveXp(XpSourceType.QUEST, "weekly_nutrition", start, calorieDays >= 5, 250, "Nutrition Control")
        syncObjectiveXp(XpSourceType.QUEST, "weekly_consistency", start, elapsedDays >= 5 && adherence >= .8, 250, "Weekly Consistency")
    }

    private fun commonFoods(): List<FoodEntity> {
        val timestamp = now()
        fun food(
            name: String, quantity: Double, unit: String, calories: Double,
            protein: Double, carbs: Double, fat: Double, fiber: Double? = null,
            barcode: String? = null,
        ) = FoodEntity(
            id = "food_${slug(name)}", name = name, servingQuantity = quantity, servingUnit = unit,
            calories = calories, proteinGrams = protein, carbohydrateGrams = carbs, fatGrams = fat,
            fiberGrams = fiber, barcode = barcode, createdAt = timestamp,
        )
        return listOf(
            food("Apple", 1.0, "medium", 95.0, .5, 25.0, .3, 4.4),
            food("Banana", 1.0, "medium", 105.0, 1.3, 27.0, .4, 3.1),
            food("Orange", 1.0, "medium", 62.0, 1.2, 15.4, .2, 3.1),
            food("Mango", 1.0, "cup", 99.0, 1.4, 24.7, .6, 2.6),
            food("Papaya", 1.0, "cup", 62.0, .7, 15.7, .4, 2.5),
            food("Mixed Berries", 1.0, "cup", 70.0, 1.0, 17.0, .5, 5.0),
            food("Pear", 1.0, "medium", 101.0, .6, 27.0, .3, 5.5),
            food("Grapes", 1.0, "cup", 104.0, 1.1, 27.3, .2, 1.4),
            food("Watermelon", 1.0, "cup", 46.0, .9, 11.5, .2, .6),
            food("Pineapple", 1.0, "cup", 82.0, .9, 21.6, .2, 2.3),
            food("Guava", 1.0, "cup", 112.0, 4.2, 23.6, 1.6, 8.9),
            food("Dates", 2.0, "pieces", 133.0, .9, 36.0, .1, 3.2),
            food("Whole Egg", 1.0, "egg", 72.0, 6.3, .4, 4.8),
            food("Egg Whites", 100.0, "g", 52.0, 10.9, .7, .2),
            food("Chicken Breast Cooked", 100.0, "g", 165.0, 31.0, 0.0, 3.6),
            food("Chicken Thigh Cooked", 100.0, "g", 209.0, 26.0, 0.0, 10.9),
            food("Turkey Breast Cooked", 100.0, "g", 135.0, 29.0, 0.0, 1.8),
            food("Lean Beef Cooked", 100.0, "g", 250.0, 26.0, 0.0, 15.0),
            food("Ground Beef 90% Lean Cooked", 100.0, "g", 217.0, 26.1, 0.0, 11.8),
            food("Beef Steak Sirloin Cooked", 100.0, "g", 244.0, 27.0, 0.0, 14.0),
            food("Pork Loin Cooked", 100.0, "g", 242.0, 27.3, 0.0, 14.0),
            food("Lamb Cooked", 100.0, "g", 294.0, 25.0, 0.0, 21.0),
            food("Salmon Cooked", 100.0, "g", 206.0, 22.0, 0.0, 12.0),
            food("Tuna Canned in Water", 100.0, "g", 116.0, 25.5, 0.0, .8),
            food("White Fish Cooked", 100.0, "g", 128.0, 26.0, 0.0, 2.7),
            food("Shrimp Cooked", 100.0, "g", 99.0, 24.0, .2, .3),
            food("Sardines Canned", 100.0, "g", 208.0, 24.6, 0.0, 11.5),
            food("Paneer", 100.0, "g", 265.0, 18.3, 3.4, 20.8),
            food("Firm Tofu", 100.0, "g", 144.0, 17.3, 2.8, 8.7, 2.3),
            food("Greek Yogurt Plain", 100.0, "g", 97.0, 9.0, 3.9, 5.0),
            food("Cottage Cheese", 100.0, "g", 98.0, 11.1, 3.4, 4.3),
            food("Plain Yogurt", 100.0, "g", 61.0, 3.5, 4.7, 3.3),
            food("Cheddar Cheese", 28.0, "g", 113.0, 7.0, .4, 9.3),
            food("Milk Whole", 250.0, "ml", 149.0, 7.7, 11.7, 8.0),
            food("Milk Low Fat", 250.0, "ml", 105.0, 8.5, 12.0, 2.5),
            food("Whey Protein", 1.0, "scoop", 120.0, 24.0, 3.0, 2.0),
            food("Cooked White Rice", 100.0, "g", 130.0, 2.7, 28.2, .3, .4),
            food("Cooked Brown Rice", 100.0, "g", 123.0, 2.7, 25.6, 1.0, 1.6),
            food("Cooked Quinoa", 1.0, "cup", 222.0, 8.1, 39.4, 3.6, 5.2),
            food("Cooked Couscous", 1.0, "cup", 176.0, 6.0, 36.0, .3, 2.2),
            food("Cooked Barley", 1.0, "cup", 193.0, 3.5, 44.3, .7, 6.0),
            food("Roti Chapati", 1.0, "piece", 120.0, 3.5, 22.0, 2.5, 3.0),
            food("Corn Tortilla", 1.0, "piece", 52.0, 1.4, 10.7, .7, 1.5),
            food("Flour Tortilla", 1.0, "medium", 144.0, 3.8, 24.0, 4.0, 1.4),
            food("Cooked Oats", 1.0, "cup", 154.0, 6.0, 27.0, 3.2, 4.0),
            food("Whole Wheat Bread", 1.0, "slice", 81.0, 4.0, 13.8, 1.1, 1.9),
            food("Cooked Pasta", 100.0, "g", 157.0, 5.8, 30.9, .9, 1.8),
            food("Cooked Rice Noodles", 100.0, "g", 109.0, .9, 24.9, .2, 1.0),
            food("Cooked Egg Noodles", 100.0, "g", 138.0, 4.5, 25.2, 2.1, 1.2),
            food("Boiled Potato", 100.0, "g", 87.0, 1.9, 20.1, .1, 1.8),
            food("Sweet Potato Cooked", 100.0, "g", 90.0, 2.0, 20.7, .2, 3.3),
            food("Dal Cooked", 1.0, "cup", 230.0, 17.9, 39.9, .8, 15.6),
            food("Chana Masala", 1.0, "cup", 280.0, 14.0, 45.0, 6.0, 12.0),
            food("Rajma Curry", 1.0, "cup", 290.0, 15.0, 46.0, 6.0, 13.0),
            food("Cooked Lentils", 1.0, "cup", 230.0, 17.9, 39.9, .8, 15.6),
            food("Cooked Chickpeas", 1.0, "cup", 269.0, 14.5, 45.0, 4.2, 12.5),
            food("Cooked Black Beans", 1.0, "cup", 227.0, 15.2, 40.8, .9, 15.0),
            food("Cooked Kidney Beans", 1.0, "cup", 225.0, 15.3, 40.4, .9, 13.1),
            food("Edamame Cooked", 1.0, "cup", 188.0, 18.5, 13.8, 8.1, 8.1),
            food("Hummus", 2.0, "tbsp", 70.0, 2.0, 6.0, 5.0, 2.0),
            food("Idli", 1.0, "piece", 58.0, 2.0, 12.0, .4, .5),
            food("Plain Dosa", 1.0, "piece", 168.0, 4.0, 29.0, 4.0, 1.0),
            food("Poha", 1.0, "cup", 250.0, 5.0, 45.0, 6.0, 3.0),
            food("Upma", 1.0, "cup", 220.0, 6.0, 38.0, 5.0, 4.0),
            food("Chicken Curry", 1.0, "cup", 300.0, 28.0, 12.0, 16.0, 3.0),
            food("Vegetable Curry", 1.0, "cup", 220.0, 6.0, 28.0, 10.0, 7.0),
            food("Chicken Biryani", 1.0, "cup", 360.0, 20.0, 45.0, 11.0, 3.0),
            food("Vegetable Fried Rice", 1.0, "cup", 290.0, 7.0, 48.0, 8.0, 4.0),
            food("Sushi Salmon Roll", 6.0, "pieces", 250.0, 10.0, 38.0, 7.0, 3.0),
            food("Falafel", 4.0, "pieces", 230.0, 9.0, 24.0, 12.0, 7.0),
            food("Chicken Taco", 1.0, "taco", 210.0, 14.0, 20.0, 8.0, 3.0),
            food("Beef Burger", 1.0, "burger", 540.0, 30.0, 40.0, 29.0, 3.0),
            food("Cheese Pizza", 1.0, "slice", 285.0, 12.0, 36.0, 10.0, 2.5),
            food("Chicken Noodle Soup", 1.0, "cup", 150.0, 8.0, 18.0, 5.0, 2.0),
            food("Cooked Mixed Vegetables", 1.0, "cup", 118.0, 5.0, 24.0, 1.0, 8.0),
            food("Broccoli Cooked", 1.0, "cup", 55.0, 3.7, 11.2, .6, 5.1),
            food("Spinach Cooked", 1.0, "cup", 41.0, 5.3, 6.8, .5, 4.3),
            food("Carrots Cooked", 1.0, "cup", 55.0, 1.2, 12.8, .3, 4.7),
            food("Green Peas Cooked", 1.0, "cup", 134.0, 8.6, 25.0, .4, 8.8),
            food("Corn Cooked", 1.0, "cup", 143.0, 5.4, 31.3, 2.2, 3.6),
            food("Green Beans Cooked", 1.0, "cup", 44.0, 2.4, 10.0, .3, 4.0),
            food("Tomato", 1.0, "medium", 22.0, 1.1, 4.8, .2, 1.5),
            food("Cucumber", 1.0, "cup", 16.0, .7, 3.8, .1, .5),
            food("Mixed Salad", 2.0, "cups", 50.0, 2.0, 10.0, .5, 4.0),
            food("Avocado", .5, "fruit", 120.0, 1.5, 6.4, 11.0, 5.0),
            food("Almonds", 28.0, "g", 164.0, 6.0, 6.1, 14.2, 3.5),
            food("Walnuts", 28.0, "g", 185.0, 4.3, 3.9, 18.5, 1.9),
            food("Cashews", 28.0, "g", 157.0, 5.2, 8.6, 12.4, .9),
            food("Chia Seeds", 2.0, "tbsp", 138.0, 4.7, 11.9, 8.7, 9.8),
            food("Peanut Butter", 2.0, "tbsp", 188.0, 8.0, 7.0, 16.0, 1.9),
            food("Olive Oil", 1.0, "tbsp", 119.0, 0.0, 0.0, 13.5),
            food("Ghee", 1.0, "tsp", 45.0, 0.0, 0.0, 5.0),
            food("Nutella", 100.0, "g", 539.0, 6.3, 57.5, 30.9, 3.4, "3017620422003"),
            food("Oreo Original", 100.0, "g", 480.0, 5.0, 70.0, 20.0, 2.5, "7622210449283"),
            food("Coca-Cola", 500.0, "ml", 210.0, 0.0, 53.0, 0.0, null, "5449000000996"),
            food("Coca-Cola Zero", 500.0, "ml", 1.0, 0.0, 0.0, 0.0, null, "5449000131805"),
            food("Red Bull", 250.0, "ml", 112.0, 0.0, 27.0, 0.0, null, "9002490100070"),
        )
    }

    private fun defaultQuests(plannedWorkouts: Int) = listOf(
        QuestEntity("daily_workout", "PRIMARY QUEST", "Complete today's training or recovery protocol", QuestType.DAILY.name, QuestCategory.TRAINING.name, 1.0, 200),
        QuestEntity("daily_calorie", "NUTRITION QUEST", "Reach 90–110% of your calorie target", QuestType.DAILY.name, QuestCategory.NUTRITION.name, 1.0, 40),
        QuestEntity("daily_protein", "PROTEIN QUEST", "Reach your configured protein target", QuestType.DAILY.name, QuestCategory.NUTRITION.name, 1.0, 40),
        QuestEntity("daily_water", "HYDRATION QUEST", "Reach your hydration target", QuestType.DAILY.name, QuestCategory.HYDRATION.name, 1.0, 30),
        QuestEntity("daily_discipline", "DISCIPLINE QUEST", "Complete 80% of planned habits", QuestType.DAILY.name, QuestCategory.DISCIPLINE.name, .8, 50),
        QuestEntity("weekly_iron", "PROTOCOL WEEK", "Complete all scheduled strength sessions this week", QuestType.WEEKLY.name, QuestCategory.TRAINING.name, plannedWorkouts.toDouble(), 400),
        QuestEntity("weekly_nutrition", "NUTRITION CONTROL", "Hit calorie goal on five days", QuestType.WEEKLY.name, QuestCategory.NUTRITION.name, 5.0, 250),
        QuestEntity("weekly_consistency", "CONSISTENCY", "Average at least 80% across daily core objectives", QuestType.WEEKLY.name, QuestCategory.CONSISTENCY.name, .8, 250),
    )

    private fun defaultAchievements() = listOf(
        AchievementEntity("first_blood", "FIRST BLOOD", "Complete your first workout", "TRAINING", 1, 50),
        AchievementEntity("week_one", "WEEK ONE", "Maintain a seven-day streak", "CONSISTENCY", 7, 100),
        AchievementEntity("iron_month", "IRON MONTH", "Complete 20 workouts", "TRAINING", 20, 200),
        AchievementEntity("centurion", "CENTURION", "Complete 100 workouts", "TRAINING", 100, 500),
        AchievementEntity("protein_protocol", "PROTEIN PROTOCOL", "Reach protein target seven days", "NUTRITION", 7, 150),
        AchievementEntity("unbroken", "UNBROKEN", "Reach a 30-day streak", "CONSISTENCY", 30, 300),
        AchievementEntity("ascendant", "ASCENDANT", "Reach level 50", "LEVEL", 50, 500),
        AchievementEntity("transcendent", "TRANSCENDENT", "Reach level 100", "LEVEL", 100, 1_000),
    )

    private fun List<FoodLogWithFood>.toTotals() = NutritionTotals(
        calories = sumOf { it.food.calories * it.log.servings }.toInt(),
        protein = sumOf { it.food.proteinGrams * it.log.servings }.toInt(),
        carbs = sumOf { it.food.carbohydrateGrams * it.log.servings }.toInt(),
        fat = sumOf { it.food.fatGrams * it.log.servings }.toInt(),
        fiber = sumOf { (it.food.fiberGrams ?: 0.0) * it.log.servings }.toInt(),
        sugar = sumOf { (it.food.sugarGrams ?: 0.0) * it.log.servings }.toInt(),
        saturatedFat = sumOf { (it.food.saturatedFatGrams ?: 0.0) * it.log.servings }.toInt(),
        sodiumMg = sumOf { (it.food.sodiumMg ?: 0.0) * it.log.servings }.toInt(),
    )

    private fun validateFood(food: FoodEntity) {
        require(food.name.isNotBlank())
        require(food.servingQuantity > 0 && food.servingUnit.isNotBlank())
        require(food.calories >= 0 && food.proteinGrams >= 0 && food.carbohydrateGrams >= 0 && food.fatGrams >= 0)
        require(listOfNotNull(food.fiberGrams, food.saturatedFatGrams, food.sugarGrams, food.sodiumMg).all { it >= 0 })
        require(food.proteinGrams * 4 + food.carbohydrateGrams * 4 + food.fatGrams * 9 <= food.calories * 1.5 + 20) { "Macros are not plausible for these calories" }
    }

    private fun emptySummary(date: LocalDate) = DailySummaryEntity(date.toString(), 0, 0, 0, 0, 0, false, 0)
    private fun now() = System.currentTimeMillis()
    private fun id() = UUID.randomUUID().toString()
    private fun slug(value: String) = value.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    private fun HabitEntity.scheduledOn(date: LocalDate): Boolean = when (frequency) {
        HabitFrequency.WEEKDAYS.name -> date.dayOfWeek.value in 1..5
        HabitFrequency.THREE_TIMES_WEEKLY.name, HabitFrequency.CUSTOM.name -> weekdays.split(',').any { it.toIntOrNull() == date.dayOfWeek.value }
        else -> true
    }

    private fun Double.cleanNumber(): String = if (this % 1.0 == 0.0) toInt().toString() else "%.1f".format(this)
    private fun HabitFrequency.readable(): String = when (this) {
        HabitFrequency.EVERY_DAY -> "DAILY"
        HabitFrequency.WEEKDAYS -> "WEEKDAYS"
        HabitFrequency.THREE_TIMES_WEEKLY -> "MON/WED/FRI"
        HabitFrequency.CUSTOM -> "CUSTOM"
    }
}
