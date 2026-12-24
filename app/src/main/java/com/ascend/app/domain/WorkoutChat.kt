package com.ascend.app.domain

import com.ascend.app.core.database.WorkoutExerciseDetail
import com.ascend.app.core.database.WorkoutTemplateEntity

/** Resolve a single editable session. Ambiguous exercise or day names never pick the first result. */
object WorkoutChat {
    private val edit = Regex("""\b(add|include|change|set|edit|update|remove|delete)\b""")
    private val dose = Regex("""\b(\d+)\s*(?:sets?\s*(?:of|x|×)?\s*|[x×]\s*)(\d+)(?:\s*[-–]\s*(\d+))?(?:\s*reps?)?\b""")
    private val count = Regex("""\b(\d+)\s*sets?\b""")
    private val time = Regex("""\b(\d+)\s*(?:min|minute)s?\b""")

    fun resolve(input: String, previous: DialogFrame?, plans: Map<WorkoutTemplateEntity, List<WorkoutExerciseDetail>>, today: String?): SystemReply? {
        val reply = input.lowercase().trim(' ', '.', '!', '?')
        val follow = previous?.topic in setOf("workout", "scope") && !edit.containsMatchIn(reply) &&
            (plans.keys.any { reply.contains(it.name.lowercase()) } || reply == "today" || dose.containsMatchIn(reply) || time.containsMatchIn(reply))
        val text = if (follow) previous?.parts?.firstOrNull().orEmpty().lowercase() + " " + reply else reply
        val verb = edit.find(text) ?: return null
        if (Regex("""\b(habit|quest|all|every|except|each|tomorrow|yesterday)\b""").containsMatchIn(text)) return null
        val add = verb.value in setOf("add", "include")
        val remove = verb.value in setOf("delete", "remove")
        fun mentions(name: String) = Regex("""\b${Regex.escape(name.lowercase())}\b""").containsMatchIn(text)
        val named = plans.keys.filter { mentions(it.name) }
        val matches = plans.filter { (_, items) -> items.any { mentions(it.exercise.name) } }
        // "Today" can qualify food, water or a habit. Require a training signal first.
        if (named.isEmpty() && matches.isEmpty() && !SystemEditRouter.isWorkoutEdit(text) && !dose.containsMatchIn(text)) return null
        val chosen = if (mentions("today")) plans.keys.filter { it.id == today && (named.isEmpty() || it in named) } else named
        if ("treadmill" in text && chosen.isEmpty() && add) return SystemReply("Which workout should receive the treadmill block? Name one or say “all sessions”.", frame = DialogFrame("scope", listOf(text)))
        val plan = chosen.singleOrNull() ?: matches.keys.singleOrNull()?.takeIf { chosen.isEmpty() && !add && "today" !in text }
            ?: return SystemReply("Which workout should change? " + plans.keys.joinToString { it.name }, frame = DialogFrame("workout", listOf(text)))
        val existing = plans.getValue(plan).singleOrNull { mentions(it.exercise.name) }
        if (!add && existing == null) return SystemReply("Use the exercise name as it appears in ${plan.name}. " + plans.getValue(plan).joinToString { it.exercise.name })
        val range = dose.find(text)?.groupValues
        val sets = range?.get(1)?.toIntOrNull() ?: count.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val min = range?.get(2)?.toIntOrNull() ?: existing?.link?.minReps
        val max = range?.get(3)?.toIntOrNull() ?: if (range != null) min else existing?.link?.maxReps
        val minutes = time.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val timed = "treadmill" in text || existing?.link?.durationSeconds?.let { it > 0 } == true
        if (!remove && (if (timed) minutes !in 1..120 else sets !in 1..10 || min == null || max == null)) {
            return SystemReply(if (timed) "How many minutes? Include the unit." else "What sets and reps should I use? Try “3 × 8–12”.",
                frame = DialogFrame("workout", listOf(text)))
        }
        val name = if (!add) existing!!.exercise.name else if (timed) "Treadmill" else text.substringAfter(verb.value)
            .replace(plan.name.lowercase(), "").replace(dose, "").replace(count, "")
            .replace(Regex("""\b(today'?s?|workout|session|exercise|protocol|for|in|to|of|with|my|the|a|an|please|on)\b"""), "")
            .trim(' ', ',', ':').replaceFirstChar(Char::uppercase)
        if (add && (name.length !in 2..80 || name.contains(" and "))) return SystemReply("Give me one exercise and its target, like “add curls 3 × 10 to ${plan.name}”.")
        val type = when { remove -> SystemActionType.REMOVE_EXERCISE; add -> SystemActionType.ADD_EXERCISE; else -> SystemActionType.UPDATE_EXERCISE }
        return SystemReply("Review the change to ${plan.name}.", SystemAction(type, name, entityId = if (add) "" else existing!!.link.id,
            templateId = plan.id, sets = sets ?: 1, minReps = min ?: 1, maxReps = max ?: 1, durationSeconds = (minutes ?: 0) * 60))
    }
}
