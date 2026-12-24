package com.ascend.app.domain

/** Preferences are separate from the nutrition objective. */
enum class LiftPriority(val label: String) {
    AUTO("Follow my goal"), STRENGTH("Lift heavier"), GROWTH("Build muscle"), PRACTICE("Build a routine")
}

enum class Avoid(val label: String) {
    OVERHEAD("Overhead lifts"), KNEE_BEND("Squats & lunges"), HINGE("Hip hinges"),
    SINGLE_LEG("Single-leg work"), FLOOR("Floor exercises")
}

data class TrainingPreferences(
    val priority: LiftPriority = LiftPriority.AUTO,
    val returning: Boolean = false,
    val avoid: Set<Avoid> = emptySet(),
    val walkMinutes: Int = 0,
) : java.io.Serializable {
    init { require(walkMinutes in listOf(0, 5, 10, 15)) }

    fun effective(objective: Objective) = when {
        priority != LiftPriority.AUTO -> priority
        objective == Objective.MUSCLE_GAIN -> LiftPriority.GROWTH
        objective == Objective.BUILD_CONSISTENCY -> LiftPriority.PRACTICE
        else -> LiftPriority.AUTO
    }
}

object TrainingGuide {
    const val PAUSED = "TRAINING PAUSED"
    val mainGroups = setOf("Chest", "Back", "Legs", "Hamstrings", "Glutes")
    fun restSeconds(group: String, minReps: Int) = when {
        minReps <= 6 && (group in mainGroups || group == "Shoulders") -> 180
        group in mainGroups -> 120
        else -> 90
    }

    // Budget one minute per working set, resting only between sets, and a changeover per movement.
    fun seconds(group: String, sets: Int, minReps: Int, timed: Int = 0): Int =
        if (timed > 0) timed * sets else 45 + 60 * sets + restSeconds(group, minReps) * (sets - 1)

    const val WARM_UP = 6
    fun minutes(seconds: Int) = WARM_UP + (seconds + 59) / 60
    fun cost(ex: PlannedExercise) = seconds(ex.muscleGroup, ex.sets, ex.minReps, ex.durationSeconds)

    fun cue(name: String, group: String): String = when {
        name.contains("Dead Bug") || name.contains("Heel Tap") -> "Keep your ribs down. Alternate sides without arching your back."
        name.contains("Bird Dog") -> "Reach opposite arm and leg away. Keep your hips level."
        name.contains("Lunge") || name.contains("Split Squat") -> "Keep the front foot planted. Lower under control and match reps on both sides."
        name.contains("Calf") -> "Rise evenly onto the balls of your feet, pause, then lower slowly."
        name.contains("Hip Thrust") || name.contains("Bridge") -> "Drive through your feet. Stop when shoulders, hips and knees line up."
        name.contains("Deadlift") || name.contains("Hinge") -> "Soften your knees, push your hips back and keep your spine steady."
        name.contains("Leg Curl") -> "Keep your hips steady and control the return."
        name.contains("Push-up") -> "Keep a straight line through your trunk. Lower chest and hips together."
        name.contains("Press") && group != "Legs" -> "Keep wrists stacked over elbows. Lower with control."
        name.contains("Prone") || name.contains("Snow Angel") || name.contains("Superman") -> "Keep your neck relaxed and lift the arms without arching your lower back."
        name.contains("Pulldown") -> "Pull your elbows toward your sides without leaning back."
        name.contains("Row", ignoreCase = true) -> "Lead with your elbows and keep your torso still."
        name.contains("Squat") || name.contains("Leg Press") -> "Keep your whole foot planted and let your knees track over your toes."
        name.contains("Lateral Raise") -> "Use a light load. Lift without shrugging or swinging."
        group == "Arms" -> "Keep your elbows steady and control both directions."
        else -> "Work through a comfortable range. End the set when control slips."
    }

    fun allows(ex: PlannedExercise, injuries: Set<InjuryArea>, avoid: Set<Avoid>): Boolean {
        val name = ex.name.lowercase()
        fun has(vararg terms: String) = terms.any(name::contains)
        if (InjuryArea.CARDIOVASCULAR in injuries || InjuryArea.OTHER in injuries) return false
        if (Avoid.OVERHEAD in avoid && has("overhead","shoulder press","pike","prone y","snow angel","pullover","pulldown","triceps extension")) return false
        if (Avoid.KNEE_BEND in avoid && has("squat","lunge","leg press")) return false
        if (Avoid.HINGE in avoid && has("deadlift","hinge","bent-over","dumbbell row","rear delt fly","high row")) return false
        if (Avoid.SINGLE_LEG in avoid && has("single-leg","split squat","lunge")) return false
        if (Avoid.FLOOR in avoid && has("floor","push-up","prone","snow angel","superman","bridge","dead bug","heel tap","bird dog","plank","sliding","walkout","squeeze press","dumbbell fly","pullover","dumbbell leg curl","hip thrust")) return false
        if (InjuryArea.KNEE in injuries && (ex.muscleGroup in setOf("Legs","Hamstrings","Glutes","Calves") || has("kneeling","bird dog"))) return false
        if (InjuryArea.ANKLE in injuries && (ex.muscleGroup in setOf("Legs","Glutes","Calves","Hamstrings") || has("push-up"))) return false
        if (InjuryArea.HIP in injuries && ex.muscleGroup in setOf("Legs","Hamstrings","Glutes","Core")) return false
        if (InjuryArea.LOWER_BACK in injuries && has("deadlift","hinge","bent-over","squat","lunge","superman","prone","thrust","row","rear delt fly","leg press","overhead")) return false
        if (InjuryArea.SHOULDER in injuries && (ex.muscleGroup in setOf("Chest","Shoulders","Arms","Back") || has("bird dog","barbell","dumbbell","goblet"))) return false
        if (InjuryArea.WRIST in injuries && (ex.muscleGroup in setOf("Chest","Shoulders","Arms","Back") || has("bird dog","barbell","dumbbell","goblet","deadlift"))) return false
        return true
    }
}
