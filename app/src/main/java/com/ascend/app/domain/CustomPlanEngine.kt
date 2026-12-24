package com.ascend.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class PlannedExercise(
    val name: String,
    val muscleGroup: String,
    val sets: Int,
    val minReps: Int,
    val maxReps: Int,
    val durationSeconds: Int = 0,
)

data class PlannedWorkout(
    val name: String,
    val estimatedMinutes: Int,
    val exercises: List<PlannedExercise>,
    val recovery: Boolean = false,
)

data class CustomPlan(
    val title: String,
    val workouts: List<PlannedWorkout>,
    val weeklyDays: List<DayOfWeek>,
    val safetyNotes: List<String>,
)

object CustomPlanEngine {
    fun generate(
        frequency: Int,
        workoutDays: Set<DayOfWeek>,
        focusAreas: Set<FocusArea>,
        injuries: Set<InjuryArea>,
        equipment: Equipment,
        experience: Experience,
        objective: Objective = Objective.GENERAL_HEALTH,
        trainingSplit: TrainingSplit = TrainingSplit.AUTO,
        sessionMinutes: Int = 45,
        preferences: TrainingPreferences = TrainingPreferences(),
    ): CustomPlan {
        require(frequency in 2..6)
        require(workoutDays.size == frequency)
        require(sessionMinutes in 30..90)
        val focus = FocusRules.normalize(focusAreas)
        require(focus.isNotEmpty())
        val days = workoutDays.sortedBy { it.value }
        val priority = preferences.effective(objective)
        val full = FocusArea.FULL_BODY in focus
        val split = when {
            frequency == 2 && trainingSplit == TrainingSplit.PUSH_PULL_LEGS -> TrainingSplit.FULL_BODY
            trainingSplit != TrainingSplit.AUTO -> trainingSplit
            frequency <= 2 || (full && frequency == 3) -> TrainingSplit.FULL_BODY
            frequency == 4 -> TrainingSplit.UPPER_LOWER
            else -> TrainingSplit.AUTO
        }
        val base = weeklyArchitecture(frequency, split)
        val gentle = experience == Experience.BEGINNER || preferences.returning || priority == LiftPriority.PRACTICE
        val paused = InjuryArea.CARDIOVASCULAR in injuries || InjuryArea.OTHER in injuries
        val walk = if (injuries.any { it != InjuryArea.NONE }) 0 else preferences.walkMinutes
        val targets = focus.map { if (it == FocusArea.CORE) "Core" else it.name.lowercase().replaceFirstChar(Char::uppercase) }
        val notes = linkedSetOf<String>()
        if (paused) notes += "Medical clearance needed. Review your limits with a clinician before starting a program. Training is paused."
        else if (injuries.any { it != InjuryArea.NONE }) notes += "Some movements and finishers were left out. Check the entire plan with a clinician before starting. Notes are for your reference only."
        if (trainingSplit == TrainingSplit.PUSH_PULL_LEGS && frequency == 2) notes += "Two days use full body so neither day skips a major movement pattern."
        if (frequency >= 5) notes += "This schedule uses lower per-session volume. Add rest if recovery falls behind."
        if (preferences.returning) notes += "Returning after a break limits working sets to two. Review this setting after two comfortable weeks."
        if (equipment == Equipment.BODYWEIGHT) notes += "Prone back work trains control. Loaded pulling needs suitable equipment."
        if (split == TrainingSplit.FULL_BODY && days.any { it.plus(1) in days }) notes += "Consecutive full-body days use lighter volume on the second day. Space sessions apart when possible."
        val sessions = base.mapIndexed { index, name ->
            if (paused) return@mapIndexed PlannedWorkout(TrainingGuide.PAUSED, 0, emptyList(), recovery = true)
            val consecutive = split == TrainingSplit.FULL_BODY && days[index].minus(1) in days
            val limit = when {
                consecutive -> 1
                gentle || frequency >= 5 -> 2
                priority == LiftPriority.GROWTH -> 4
                else -> 3
            }
            val variant = base.take(index).count { it.substringBefore(' ') == name.substringBefore(' ') }
            val pool = exercisesFor(name, equipment, 1, variant)
            val upper = !name.startsWith("LOWER") && !name.startsWith("LEGS")
            val lower = !name.startsWith("UPPER") && !name.startsWith("PUSH") && !name.startsWith("PULL")
            val eligible = targets.filter { group ->
                when (group) {
                    "Glutes", "Legs" -> lower
                    "Chest", "Shoulders" -> upper && !name.startsWith("PULL")
                    "Back" -> upper && !name.startsWith("PUSH")
                    "Arms" -> upper
                    "Core" -> true
                    else -> false
                }
            }
            val extras = eligible.mapNotNull { group ->
                val area = FocusArea.valueOf(group.uppercase())
                if (area == FocusArea.ARMS && name.startsWith("PUSH")) null
                else focusExercise(area, equipment, 1)
            }
            fun adjust(move: PlannedExercise) = if (!gentle) move else when (move.name) {
                    "Barbell Bench Press" -> move.copy(name = "Machine Chest Press")
                    "Barbell Squat" -> move.copy(name = "Leg Press")
                    "Bulgarian Split Squat" -> move.copy(name = "Supported Split Squat")
                    "Pike Push-up" -> move.copy(name = "Kneeling Push-up", muscleGroup = "Chest")
                    "Diamond Push-up" -> move.copy(name = "Self-resisted Biceps Curl")
                    "Single-leg Hip Hinge" -> move.copy(name = "Glute Bridge", muscleGroup = "Glutes")
                    else -> move
                }
            val candidates = (pool + extras).map(::adjust)
            val available = candidates.filter { TrainingGuide.allows(it, injuries, preferences.avoid) }
            // Try a compatible variant before dropping an entire pattern, e.g. a row in place of a pulldown.
            val substitutes = (candidates.map { it.muscleGroup } - available.map { it.muscleGroup }.toSet())
                .distinct().mapNotNull { group ->
                    if (group == "Arms" && (name.startsWith("PUSH") || name.startsWith("PULL"))) null
                    else alternatives(group, equipment, injuries, preferences.avoid)
                        .map(::adjust).firstOrNull { TrainingGuide.allows(it, injuries, preferences.avoid) }
                }
            val allowed = (available + substitutes).distinctBy { it.name }
            if (allowed.isEmpty()) {
                notes += "No matching movements for $name. Review your exclusions and equipment before training."
                return@mapIndexed PlannedWorkout(TrainingGuide.PAUSED, 0, emptyList(), recovery = true)
            }
            // Retain one of each primary pattern before allocating accessories or extra sets.
            val anchors = allowed.filter { it.muscleGroup in TrainingGuide.mainGroups || (it.muscleGroup == "Shoulders" && it.name.contains("Press")) }
                .distinctBy { if (it.muscleGroup == "Glutes") "Hamstrings" else it.muscleGroup }
                .sortedByDescending { it.muscleGroup in eligible }
            val accessories = if (full && priority == LiftPriority.PRACTICE) {
                val emphasis = listOf("Core", "Shoulders", "Arms")[index % 3]
                allowed.sortedByDescending { it.muscleGroup == emphasis }
            } else allowed
            val ordered = (anchors + extras.map(::adjust).filter { it in allowed } + accessories).distinctBy { it.name }
            val count = when { // Cap the number of movements independently of set count.
                priority == LiftPriority.PRACTICE -> if (upper && lower) 5 else 4
                gentle && !full -> 5
                else -> 7
            }
            val budget = (sessionMinutes - TrainingGuide.WARM_UP) * 60
            val chosen = mutableListOf<PlannedExercise>()
            var remaining = budget
            val reserve = minOf(walk * 60, (budget - minOf(count, ordered.size) * 105).coerceAtLeast(0) / 60 * 60)
            for (ex in ordered.take(count)) {
                val heavy = priority == LiftPriority.STRENGTH && !gentle && ex in anchors && equipment != Equipment.BODYWEIGHT &&
                    ex.name.contains(Regex("Press|Squat|Deadlift|Row|Pulldown|Hip Thrust")) && !ex.name.contains("Split")
                val item = when {
                    heavy -> ex.copy(minReps = 5, maxReps = 8)
                    ex in anchors && ex.minReps < 8 -> ex.copy(minReps = 8, maxReps = 12)
                    else -> ex
                }
                if (TrainingGuide.cost(item) > remaining - reserve) break
                chosen += item
                remaining -= TrainingGuide.cost(item)
            }
            for (round in 2..limit) {
                for (i in chosen.indices.sortedByDescending { chosen[it].muscleGroup in eligible }) {
                    val old = chosen[i]
                    if (round > 2 && old.muscleGroup !in TrainingGuide.mainGroups && old.muscleGroup !in eligible) continue
                    if (round > 3 && (old.muscleGroup !in eligible && !full || experience != Experience.ADVANCED && i >= 2)) continue
                    val next = old.copy(sets = round)
                    val extra = TrainingGuide.cost(next) - TrainingGuide.cost(old)
                    if (extra > remaining - reserve) continue
                    chosen[i] = next
                    remaining -= extra
                }
            }
            if (reserve > 0) chosen += PlannedExercise("Easy walk", "Cardio", 1, 1, 1, reserve)
            if (reserve < walk * 60) notes += "Walking time was shortened to fit your session limit."
            PlannedWorkout(name, TrainingGuide.minutes(chosen.sumOf(TrainingGuide::cost)), chosen)
        }
        val training = sessions.filterNot { it.recovery }
        if (training.isNotEmpty()) {
            notes += when {
                preferences.returning -> "Start light and repeat the lower end of your rep range until it feels comfortable."
                gentle -> "Practice each movement with easy loads. Complete the lower rep target first."
                priority == LiftPriority.STRENGTH -> "Start with the main lifts. Use longer rests for heavy sets, and keep the last reps controlled."
                priority == LiftPriority.GROWTH -> "Extra working sets go to your priorities when time allows. Keep a stable load as you build reps."
                else -> "Use a load you can repeat with control. Main movements come first, then smaller muscle groups."
            }
            val coverage = training.flatMap { it.exercises }.map { it.muscleGroup }.toSet()
            val regions = if (full) listOf("Chest", "Back", "Legs", "Core", "Shoulders", "Arms", "Glutes") else targets
            val includesGlutes = training.any { workout ->
                workout.exercises.any { ex -> listOf("Deadlift", "Squat", "Hinge").any(ex.name::contains) }
            }
            val missing = regions.filterNot { it in coverage || (it == "Glutes" && includesGlutes) }
            if (missing.isNotEmpty()) notes += "No direct work scheduled for ${missing.joinToString()}. Review time, split and movement limits."
            if (equipment == Equipment.HOME_GYM) notes += "The home plan assumes dumbbells and floor space. Choose bodyweight if you have no weights."
            if (training.size < 4 && split in setOf(TrainingSplit.UPPER_LOWER, TrainingSplit.PUSH_PULL_LEGS))
                notes += "Some regions train only once this week. Choose full body for more frequent practice."
            notes += "Start with six minutes of easy movement and light practice sets. Leave 2–3 good reps in reserve. Stop if you feel pain."
            notes += "Add reps within the range first. After two controlled sessions at the top of every set, try the smallest load increase or a harder variation."
        }
        return CustomPlan(
            title = if (training.isEmpty()) "Training paused" else "${training.size}-day · ${if (split == TrainingSplit.AUTO) base.joinToString(" / ") else split.displayName}",
            workouts = sessions + PlannedWorkout(if (paused) TrainingGuide.PAUSED else "RECOVERY PROTOCOL", if (paused) 0 else 20, emptyList(), recovery = true),
            weeklyDays = days, safetyNotes = notes.toList(),
        )
    }

    fun weeklyArchitecture(frequency: Int, trainingSplit: TrainingSplit): List<String> {
        require(frequency in 2..6)
        return when (trainingSplit) {
            TrainingSplit.FULL_BODY -> (0 until frequency).map { "FULL BODY ${('A'.code + it).toChar()}" }
            TrainingSplit.UPPER_LOWER -> (0 until frequency).map { index ->
                val cycle = index / 2
                "${if (index % 2 == 0) "UPPER" else "LOWER"} ${('A'.code + cycle).toChar()}"
            }
            TrainingSplit.PUSH_PULL_LEGS -> when (frequency) {
                2 -> listOf("FULL BODY A", "FULL BODY B")
                3 -> listOf("PUSH", "PULL", "LEGS")
                4 -> listOf("PUSH", "PULL", "LEGS", "FULL BODY")
                5 -> listOf("PUSH", "PULL", "LEGS", "UPPER", "LOWER")
                else -> listOf("PUSH A", "PULL A", "LEGS A", "PUSH B", "PULL B", "LEGS B")
            }
            TrainingSplit.AUTO -> when (frequency) {
                2 -> listOf("FULL BODY A", "FULL BODY B")
                3 -> listOf("UPPER", "LOWER", "FULL BODY")
                4 -> listOf("UPPER A", "LOWER A", "UPPER B", "LOWER B")
                5 -> listOf("PUSH", "PULL", "LEGS", "UPPER", "LOWER")
                else -> listOf("PUSH A", "PULL A", "LEGS A", "PUSH B", "PULL B", "LEGS B")
            }
        }
    }

    fun templateIndexFor(date: LocalDate, programStart: LocalDate, scheduledDays: Set<DayOfWeek>): Int {
        val days = scheduledDays.sortedBy { it.value }
        if (days.isEmpty()) return 0
        val position = days.indexOf(date.dayOfWeek)
        if (position == -1) return days.size
        val startWeek = programStart.minusDays((programStart.dayOfWeek.value - 1).toLong())
        val dateWeek = date.minusDays((date.dayOfWeek.value - 1).toLong())
        val week = ChronoUnit.WEEKS.between(startWeek, dateWeek).toInt()
        return Math.floorMod(week * days.size + position, days.size)
    }

    fun alternatives(group: String, equipment: Equipment, injuries: Set<InjuryArea>, avoid: Set<Avoid>): List<PlannedExercise> =
        (0..2).flatMap { variant ->
            listOf("FULL BODY", "UPPER", "LOWER", "PULL", "PUSH").flatMap { exercisesFor(it, equipment, 1, variant) }
        }.distinctBy { it.name }.filter {
            (it.muscleGroup == group || (group in setOf("Hamstrings", "Glutes") && it.muscleGroup in setOf("Hamstrings", "Glutes"))) &&
                TrainingGuide.allows(it, injuries, avoid)
        }

    private fun exercisesFor(name: String, equipment: Equipment, sets: Int, variant: Int): List<PlannedExercise> {
        val accessorySets = minOf(sets, 3)
        val pushPrimary = movementVariant(
            variant,
            gym = listOf("Barbell Bench Press", "Seated Overhead Press", "Incline Dumbbell Press"),
            bodyweight = listOf("Push-up", "Pike Push-up", "Tempo Push-up"),
            dumbbell = listOf("Dumbbell Floor Press", "Dumbbell Shoulder Press", "Neutral-grip Floor Press"),
            equipment = equipment,
            group = if (variant % 3 == 1) "Shoulders" else "Chest",
            sets = sets,
            min = 6,
            max = 12,
        )
        val pushSecondary = movementVariant(
            variant + 1,
            gym = listOf("Machine Chest Press", "Dumbbell Bench Press", "Chest Press"),
            bodyweight = listOf("Incline Push-up", "Kneeling Push-up", "Close-grip Push-up"),
            dumbbell = listOf("Neutral-grip Floor Press", "Dumbbell Floor Press", "Dumbbell Squeeze Press"),
            equipment = equipment,
            group = "Chest",
            sets = sets,
            min = 8,
            max = 12,
        )
        val pullPrimary = movementVariant(
            variant,
            gym = listOf("Lat Pulldown", "Chest Supported Row", "Seated Cable Row"),
            bodyweight = listOf("Prone W Raise", "Prone Y-T-W", "Reverse Snow Angel"),
            dumbbell = listOf("One-arm Dumbbell Row", "Bent-over Dumbbell Row", "Dumbbell Pullover"),
            equipment = equipment,
            group = "Back",
            sets = sets,
            min = 8,
            max = 12,
        )
        val pullSecondary = movementVariant(
            variant + 1,
            gym = listOf("Machine Row", "Neutral-grip Pulldown", "Face Pull"),
            bodyweight = listOf("Reverse Snow Angel", "Prone W Raise", "Superman Row"),
            dumbbell = listOf("Dumbbell Row", "Rear Delt Fly", "Dumbbell High Row"),
            equipment = equipment,
            group = "Back",
            sets = accessorySets,
            min = 10,
            max = 15,
        )
        val kneeDominant = movementVariant(
            variant,
            gym = listOf("Barbell Squat", "Leg Press", "Bulgarian Split Squat"),
            bodyweight = listOf("Tempo Squat", "Reverse Lunge", "Split Squat"),
            dumbbell = listOf("Goblet Squat", "Dumbbell Reverse Lunge", "Dumbbell Split Squat"),
            equipment = equipment,
            group = "Legs",
            sets = sets,
            min = 6,
            max = 12,
        )
        val hipDominant = movementVariant(
            variant,
            gym = listOf("Romanian Deadlift", "Hip Thrust", "Leg Curl"),
            bodyweight = listOf("Single-leg Hip Hinge", "Glute Bridge", "Heel Walkout"),
            dumbbell = listOf("Dumbbell Romanian Deadlift", "Dumbbell Glute Bridge", "Dumbbell Hip Hinge"),
            equipment = equipment,
            group = if (variant % 3 == 1) "Glutes" else "Hamstrings",
            sets = sets,
            min = 8,
            max = 12,
        )
        val calf = move("Standing Calf Raise", "Single-leg Calf Raise", "Dumbbell Calf Raise", equipment, "Calves", accessorySets, 12, 20)
        val shoulderAccessory = move("Cable Lateral Raise", "Prone Y Raise", "Dumbbell Lateral Raise", equipment, "Shoulders", accessorySets, 12, 20)
        val armAccessory = movementVariant(
            variant,
            gym = listOf("Triceps Pushdown", "Cable Curl", "Rope Hammer Curl"),
            bodyweight = listOf("Diamond Push-up", "Self-resisted Biceps Curl", "Close-grip Push-up"),
            dumbbell = listOf("Dumbbell Triceps Extension", "Dumbbell Curl", "Hammer Curl"),
            equipment = equipment,
            group = "Arms",
            sets = accessorySets,
            min = 10,
            max = 15,
        )
        val core = listOf(
            PlannedExercise("Dead Bug", "Core", accessorySets, 8, 12),
            PlannedExercise("Heel Tap", "Core", accessorySets, 10, 20),
            PlannedExercise("Bird Dog", "Core", accessorySets, 8, 12),
        )[Math.floorMod(variant, 3)]

        return when {
            name.startsWith("PUSH") -> listOf(pushPrimary, pushSecondary, shoulderAccessory, move("Triceps Pushdown", "Close-grip Push-up", "Dumbbell Triceps Extension", equipment, "Arms", 1, 10, 15), core)
            name.startsWith("PULL") -> listOf(pullPrimary, pullSecondary, move("Cable Curl", "Self-resisted Biceps Curl", "Hammer Curl", equipment, "Arms", 1, 10, 15), core)
            name.startsWith("LEGS") || name.startsWith("LOWER") -> listOf(kneeDominant, hipDominant, calf, core)
            name.startsWith("UPPER") -> listOf(pushPrimary, pullPrimary, pushSecondary, pullSecondary, shoulderAccessory, armAccessory, core)
            else -> listOf(if (pushPrimary.muscleGroup == "Chest") pushPrimary else pushSecondary, pullPrimary, kneeDominant, hipDominant, core, shoulderAccessory, armAccessory)
        }
    }

    private fun movementVariant(
        variant: Int,
        gym: List<String>,
        bodyweight: List<String>,
        dumbbell: List<String>,
        equipment: Equipment,
        group: String,
        sets: Int,
        min: Int,
        max: Int,
    ): PlannedExercise {
        require(gym.size == bodyweight.size && gym.size == dumbbell.size && gym.isNotEmpty())
        val index = Math.floorMod(variant, gym.size)
        return move(gym[index], bodyweight[index], dumbbell[index], equipment, group, sets, min, max)
    }

    private fun focusExercise(selectedFocus: FocusArea, equipment: Equipment, focusSets: Int): PlannedExercise? = when (selectedFocus) {
            FocusArea.FULL_BODY -> null
            FocusArea.GLUTES -> move("Hip Thrust", "Glute Bridge", "Dumbbell Glute Bridge", equipment, "Glutes", focusSets, 8, 15)
            FocusArea.CHEST -> move("Chest Fly", "Wide Push-up", "Dumbbell Fly", equipment, "Chest", focusSets, 10, 15)
            FocusArea.BACK -> move("Machine Row", "Superman Row", "Dumbbell Pullover", equipment, "Back", focusSets, 10, 15)
            FocusArea.SHOULDERS -> move("Machine Lateral Raise", "Prone Y Raise", "Dumbbell Lateral Raise", equipment, "Shoulders", focusSets, 12, 20)
            FocusArea.ARMS -> move("Cable Curl", "Close-grip Push-up", "Hammer Curl", equipment, "Arms", focusSets, 10, 15)
            FocusArea.CORE -> PlannedExercise("Heel Tap", "Core", focusSets, 10, 20)
            FocusArea.LEGS -> move("Leg Extension", "Reverse Lunge", "Dumbbell Split Squat", equipment, "Legs", focusSets, 10, 15)
            FocusArea.ENDURANCE, FocusArea.MOBILITY -> null
        }

    private fun move(gym: String, bodyweight: String, dumbbell: String, equipment: Equipment, group: String, sets: Int, min: Int, max: Int) =
        PlannedExercise(
            when (equipment) {
                Equipment.FULL_GYM -> gym
                Equipment.HOME_GYM -> dumbbell
                Equipment.DUMBBELLS -> dumbbell
                Equipment.BODYWEIGHT -> bodyweight
            },
            group, sets, min, max,
        )
}
