package com.ascend.app

import androidx.room.withTransaction
import com.ascend.app.core.database.*
import com.ascend.app.domain.*
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID

data class TrainingDay(val date: LocalDate, val template: WorkoutTemplateEntity?, val adjusted: Boolean, val completed: Boolean)

object TrainingSchedule {
    fun resolve(profile: UserProfileEntity?, templates: List<WorkoutTemplateEntity>, overrides: List<WorkoutDayOverrideEntity>, history: List<WorkoutSessionEntity>, date: LocalDate): TrainingDay {
        val session = history.firstOrNull { it.localDate == date.toString() }
        val override = overrides.firstOrNull { it.localDate == date.toString() }
        val days = profile?.workoutDays.orEmpty().split(',').mapNotNull(String::toIntOrNull).filter { it in 1..7 }.map(DayOfWeek::of).toSet()
        val index = if (profile == null) -1 else CustomPlanEngine.templateIndexFor(date, LocalDate.parse(profile.programStartDate), days)
        val planned = templates.find { it.active && it.rotationIndex == index }
        // A new training hold takes precedence over an unfinished session. Keep completed history intact.
        val template = if (planned?.name == TrainingGuide.PAUSED && session?.completedAt == null) planned
            else (session?.templateId ?: override?.templateId)?.let { id -> templates.find { it.id == id } } ?: planned
        return TrainingDay(date, template, override != null, session?.completedAt != null)
    }
}

data class ProgramSettings(
    val days: Set<DayOfWeek>, val focus: Set<FocusArea>, val split: TrainingSplit,
    val equipment: Equipment, val experience: Experience, val objective: Objective, val minutes: Int,
    val preferences: TrainingPreferences? = null,
    val limitations: Set<InjuryArea>? = null,
    val notes: String? = null,
)

fun UserProfileEntity.trainingPreferences() = TrainingPreferences(
    LiftPriority.valueOf(liftPriority), returning,
    avoidedMovements.split(',').filter { it.isNotBlank() }.map(Avoid::valueOf).toSet(), walkMinutes,
)

fun UserProfileEntity.limitations() = injuries.split(',').mapNotNull {
    runCatching { InjuryArea.valueOf(it) }.getOrNull()
}.toSet()

fun ProgramSettings.preview(profile: UserProfileEntity) = CustomPlanEngine.generate(
    days.size, days, focus, limitations ?: profile.limitations(), equipment, experience, objective,
    split, minutes, preferences ?: profile.trainingPreferences(),
)

class TrainingStore(private val database: AscendDatabase) {
    private val dao get() = database.dao()
    suspend fun previousPerformance(date: LocalDate, details: List<WorkoutExerciseDetail>): Map<String, String> = buildMap {
        for ((link, exercise) in details) {
            if (link.durationSeconds > 0) continue
            val history = dao.previousStrengthSets(exercise.name, exercise.equipment, date.toString())
                .groupBy { it.sessionId }.values.take(2)
            val last = history.firstOrNull() ?: continue
            val load = last.first().weightKg
            val consistent = history.size == 2 && history.all { sets ->
                sets.size >= link.targetSets && sets.all { it.weightKg == load && it.reps >= link.maxReps }
            }
            val output = last.joinToString(" · ") {
                if (it.weightKg == 0.0) "${it.reps} reps" else "${it.weightKg.toString().removeSuffix(".0")} kg × ${it.reps}"
            }
            val advice = when {
                consistent && load > 0 -> "Top of range twice. If form felt solid, try the smallest load increase."
                consistent -> "Top of range twice. Consider a harder variation if you feel ready."
                last.any { it.reps < link.minReps } -> "Stay within a controlled range. Reduce load if needed."
                else -> "Repeat with control. Add a rep if it feels comfortable."
            }
            put(exercise.id, "Last time · $output\n$advice")
        }
    }

    suspend fun bulkTargets(action: SystemAction): List<WorkoutTemplateEntity> {
        require(action.type in setOf(SystemActionType.SET_ALL_STRENGTH_SETS, SystemActionType.ADD_EXERCISE_ALL))
        require(action.sets in 1..10) { "Use 1–10 working sets." }
        if (action.type == SystemActionType.ADD_EXERCISE_ALL) {
            require(action.name.trim().length in 2..80)
            require(action.durationSeconds in 60..7200) { "A timed block needs a duration of 1–120 minutes." }
        }
        return dao.observeTemplates().first().filter { template ->
            template.active && !template.isRecovery && dao.templateExercises(template.id).let { details ->
                if (action.type == SystemActionType.ADD_EXERCISE_ALL) details.none { it.exercise.name.equals(action.name.trim(), true) }
                else details.any { it.link.durationSeconds == 0 && it.link.targetSets != action.sets }
            }
        }
    }

    /** One atomic change across the active program, with a single new version per protocol. */
    suspend fun applyBulk(action: SystemAction): Int = database.withTransaction {
        val targets = bulkTargets(action)
        require(targets.isNotEmpty()) { "Your active protocols already match this request." }
        targets.forEach { template ->
            val cloneId = UUID.randomUUID().toString()
            val details = dao.templateExercises(template.id)
            dao.upsertTemplates(listOf(template.copy(active = false), template.copy(id = cloneId)))
            val links = details.map { detail ->
                detail.link.copy(id = UUID.randomUUID().toString(), templateId = cloneId,
                    targetSets = if (action.type == SystemActionType.SET_ALL_STRENGTH_SETS && detail.link.durationSeconds == 0) action.sets else detail.link.targetSets)
            }.toMutableList()
            if (action.type == SystemActionType.ADD_EXERCISE_ALL) {
                val exerciseId = UUID.randomUUID().toString()
                dao.upsertExercises(listOf(ExerciseEntity(exerciseId, action.name.trim(), "Cardio", "CARDIO")))
                links += WorkoutExerciseEntity(UUID.randomUUID().toString(), cloneId, exerciseId, links.size, 1, 1, 1, action.durationSeconds)
            }
            dao.upsertWorkoutExercises(links)
            val minutes = estimate(cloneId)
            dao.upsertTemplates(listOf(template.copy(id = cloneId, estimatedMinutes = minutes)))
            dao.upsertDayOverrides(dao.observeDayOverrides().first().filter { it.localDate >= LocalDate.now().toString() && it.templateId == template.id }.map { it.copy(templateId = cloneId) })
        }
        dao.supersedeProposals()
        targets.size
    }
    suspend fun day(date: LocalDate) = TrainingSchedule.resolve(dao.observeProfile().first(), dao.observeTemplates().first(), dao.observeDayOverrides().first(), dao.observeWorkoutHistory().first(), date)
    suspend fun swap(first: LocalDate, second: LocalDate, today: LocalDate = LocalDate.now()) = database.withTransaction {
        WeekRules.validateSwap(first, second, today)
        val a = day(first).template ?: error("The first day's protocol is missing.")
        val b = day(second).template ?: error("The second day's protocol is missing.")
        require(a.name != TrainingGuide.PAUSED && b.name != TrainingGuide.PAUSED) { "Review your movement limits before moving this session." }
        require(a.id != b.id) { "These days already have the same protocol." }
        listOf(first, second).forEach { date ->
            dao.latestWorkout(date.toString())?.let { session ->
                val sets = dao.observeWorkoutSets(session.id).first()
                require(session.completedAt == null && sets.none { it.completed || it.reps > 0 || it.weightKg > 0 || it.durationSeconds > 0 }) {
                    "A session on $date already has recorded work. Its history cannot be moved."
                }
                dao.deleteWorkoutSession(session.id) // Untouched shells only; never recorded work.
            }
        }
        dao.upsertDayOverrides(listOf(WorkoutDayOverrideEntity(first.toString(), b.id, System.currentTimeMillis()), WorkoutDayOverrideEntity(second.toString(), a.id, System.currentTimeMillis())))
    }
    private suspend fun estimate(templateId: String) = TrainingGuide.minutes(
        dao.templateExercises(templateId).sumOf {
            TrainingGuide.seconds(it.exercise.muscleGroup, it.link.targetSets, it.link.minReps, it.link.durationSeconds)
        }
    )

    internal suspend fun installPlan(plan: CustomPlan, equipment: Equipment) = database.withTransaction {
        dao.archiveTemplates()
        val prefix = UUID.randomUUID().toString()
        plan.workouts.forEachIndexed { index, workout ->
            val templateId = prefix + "_$index"
            dao.upsertTemplates(listOf(WorkoutTemplateEntity(templateId, workout.name, index, if (workout.recovery) AscendConfig.RECOVERY_XP else AscendConfig.WORKOUT_XP, workout.estimatedMinutes, workout.recovery)))
            workout.exercises.forEachIndexed { order, ex ->
                val exerciseId = templateId + "_ex_$order"
                dao.upsertExercises(listOf(ExerciseEntity(exerciseId, ex.name, ex.muscleGroup, equipment.name)))
                dao.upsertWorkoutExercises(listOf(WorkoutExerciseEntity(exerciseId + "_link", templateId, exerciseId, order, ex.sets, ex.minReps, ex.maxReps, ex.durationSeconds)))
            }
        }
        dao.clearFutureOverrides(LocalDate.now().toString())
        dao.supersedeProposals()
    }

    suspend fun rebuild(settings: ProgramSettings) = database.withTransaction {
        val old = dao.observeProfile().first() ?: error("Create your player first.")
        val focus = FocusRules.normalize(settings.focus)
        val preferences = settings.preferences ?: old.trainingPreferences()
        installPlan(settings.preview(old), settings.equipment)
        dao.upsertProfile(old.copy(
            liftPriority = preferences.priority.name, returning = preferences.returning,
            avoidedMovements = preferences.avoid.joinToString(",") { it.name }, walkMinutes = preferences.walkMinutes,
            injuries = settings.limitations?.joinToString(",") { it.name } ?: old.injuries,
            injuryNotes = settings.notes ?: old.injuryNotes,
            workoutFrequency = settings.days.size, workoutDays = settings.days.sortedBy { it.value }.joinToString(",") { it.value.toString() }, focusAreas = focus.joinToString(",") { it.name }, trainingSplit = settings.split.name, equipment = settings.equipment.name, experience = settings.experience.name, objective = settings.objective.name, sessionMinutes = settings.minutes, programStartDate = LocalDate.now().toString()))
    }
    /** Fork a template before editing so historical sessions keep the original prescription. */
    suspend fun editExercise(templateId: String, linkId: String?, name: String, sets: Int, min: Int, max: Int, remove: Boolean = false, durationSeconds: Int? = null, position: Int? = null, group: String? = null, sessionId: String? = null) = database.withTransaction {
        val template = dao.templateById(templateId) ?: error("Protocol no longer exists.")
        val session = sessionId?.let {
            val current = requireNotNull(dao.workoutSession(it)) { "Workout no longer exists." }
            require(current.templateId == templateId && current.completedAt == null && (linkId == null || remove)) {
                "This workout changed. Open it again before editing."
            }
            current
        }
        require((session != null || template.active) && !template.isRecovery) { "Choose an active training protocol." }
        if (!remove) require(WorkoutInputRules.isValidExercise(name, sets, min, max)) { "Use a 2–80 character name, 1–10 sets, and 1–100 reps." }
        val details = dao.templateExercises(templateId)
        require(remove || details.none { it.link.id != linkId && it.exercise.name.equals(name.trim(), true) }) {
            "This exercise is already in the session."
        }
        val duration = durationSeconds ?: details.find { it.link.id == linkId }?.link?.durationSeconds ?: 0
        require(duration == 0 || duration in 60..7200) { "Timed cardio must be 1–120 minutes." }
        require(linkId == null || details.any { it.link.id == linkId }) { "Exercise changed. Reopen the editor." }
        require(!remove || (linkId != null && details.size > 1)) { "Keep at least one exercise in a training protocol." }
        val cloneId = UUID.randomUUID().toString()
        dao.upsertTemplates(listOf(template.copy(active = false), template.copy(id = cloneId)))
        val ordered = details.toMutableList()
        if (position != null && linkId != null && !remove) {
            require(position in details.indices)
            val moved = ordered.removeAt(ordered.indexOfFirst { it.link.id == linkId })
            ordered.add(position, moved)
        }
        var order = 0
        ordered.forEach { detail ->
            if (detail.link.id == linkId && remove) return@forEach
            if (detail.link.id == linkId) {
                val exerciseId = UUID.randomUUID().toString()
                dao.upsertExercises(listOf(detail.exercise.copy(id = exerciseId, name = name.trim(),
                    muscleGroup = group ?: if (name.trim() == detail.exercise.name) detail.exercise.muscleGroup else if (duration > 0) "Cardio" else "Custom")))
                dao.upsertWorkoutExercises(listOf(detail.link.copy(id = UUID.randomUUID().toString(), templateId = cloneId, exerciseId = exerciseId, orderIndex = order++, targetSets = sets, minReps = min, maxReps = max, durationSeconds = duration)))
            } else dao.upsertWorkoutExercises(listOf(detail.link.copy(id = UUID.randomUUID().toString(), templateId = cloneId, orderIndex = order++)))
        }
        if (linkId == null && !remove) {
            val exId = UUID.randomUUID().toString()
            dao.upsertExercises(listOf(ExerciseEntity(exId, name.trim(), group ?: if (duration > 0) "Cardio" else "Custom", "CUSTOM")))
            if (session != null) {
                dao.upsertWorkoutSets((1..sets).map { number ->
                    WorkoutSetEntity(UUID.randomUUID().toString(), session.id, exId, number, 0.0, 0, false)
                })
            }
            dao.upsertWorkoutExercises(listOf(WorkoutExerciseEntity(UUID.randomUUID().toString(), cloneId, exId, order, sets, min, max, duration)))
        }
        if (session != null) {
            // Only the edited, unfinished session follows the new version. Earlier logs keep the old links.
            dao.updateWorkoutSession(session.copy(templateId = cloneId))
            for ((link, ex) in details) {
                val oldKey = "$templateId:${ex.id}"
                if (remove && link.id == linkId) {
                    dao.deleteSessionExerciseSets(session.id, ex.id)
                    dao.deleteXp(XpSourceType.EXERCISE.name, oldKey, session.localDate)
                } else dao.moveExerciseXp(oldKey, "$cloneId:${ex.id}", session.localDate)
            }
        }
        val updated = dao.observeDayOverrides().first().filter { it.localDate >= LocalDate.now().toString() && it.templateId == templateId }.map { it.copy(templateId = cloneId) }
        dao.upsertDayOverrides(updated)
        val minutes = estimate(cloneId)
        dao.upsertTemplates(listOf(template.copy(id = cloneId, estimatedMinutes = minutes)))
        dao.supersedeProposals()
    }
}
