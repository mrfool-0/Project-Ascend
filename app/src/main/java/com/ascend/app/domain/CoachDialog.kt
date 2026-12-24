package com.ascend.app.domain

import com.ascend.app.core.database.HabitEntity
import java.time.LocalDate

/** Local questions, social turns and follow-ups. A frame is data, never permission to write. */
object CoachDialog {
    private val greetings = Regex("""^(?:hi+|hello+|hey+|heyy|yo|sup|good (?:morning|evening|afternoon))(?: there| system| bro| buddy| coach)?$""")
    private val weight = Regex("""^(?:(?:please )?(?:log|track|record|add) (?:my )?(?:(?:body )?weight(?: is| at| of)? )?|(?:my )?(?:body )?weight(?: is| today| today is)? |i (?:weigh|weighed in at) )(\d+(?:\.\d+)?)\s*(kg|kgs|kilograms?|lbs?|pounds?)?(?: today)?$""")
    private val habitDone = Regex("""^(?:mark|check off|i (?:did|completed|finished)|complete|finished|done with) (?:my |the )?(?:habit )?(.+?)(?: habit)?(?: as)?(?: done| complete| completed)?(?: today)?$""")

    fun answer(
        input: String, previous: DialogFrame?, context: SystemContext, tone: SystemTone, date: LocalDate,
        habits: List<HabitEntity>, completed: Set<String>, foodsToday: String, week: String, currentKg: Double,
    ): SystemReply? {
        val text = input.lowercase().trim(' ', '.', '?', '!').replace('’', '\'').replace(Regex("""\s+"""), " ")
        fun reply(message: String, topic: String = "conversation") = SystemReply(message, frame = DialogFrame(topic))
        fun voice(ally: String, command: String, ruthless: String) = when (tone) {
            SystemTone.SUPPORTIVE -> ally
            SystemTone.DIRECT -> command
            SystemTone.RUTHLESS -> ruthless
        }
        fun mentions(pattern: String) = Regex("""\b(?:$pattern)\b""").containsMatchIn(text)
        val history = context.recentPlayerMessages
        val name = context.playerName
        val next = context.todayExercises.firstOrNull()?.name ?: "your next small step"
        val yes = text in setOf("yeah", "yes", "sure", "ok", "okay", "please", "go on", "tell me", "yep")
        val weightInput = if (previous?.topic == "weight" && Regex("""\d+(?:\.\d+)?\s*(kg|lb|lbs)?""").matches(text)) "i weigh $text" else text
        weight.matchEntire(weightInput)?.let {
            val units = it.groupValues[2]
            if (units.isBlank()) return reply("Include the unit too. How much did you weigh in kg or lb?", "weight")
            val value = it.groupValues[1].toDouble() * if (units.startsWith("l") || units.startsWith("p")) .45359237 else 1.0
            if (value !in 25.0..400.0) return reply("Please check that weight and unit. ASCEND accepts 25–400 kg.", "weight")
            return SystemReply("Check your weigh-in before I save it.", SystemAction(SystemActionType.LOG_WEIGHT, target = value, unit = "kg", fromDate = date.toString()))
        }
        if (text in setOf("log weight", "log my weight", "weigh in", "record weight")) return reply("What do you weigh today, in kg or lb?", "weight")
        if (mentions("my weight|how much do i weigh|current weight") && !mentions("goal|lose|gain|log|add")) return reply("Your latest recorded weight is ${currentKg.displayAmount()} kg. Say “log weight” to update it.")
        if (mentions("what did i eat|what have i eaten|what (?:did i|have i) (?:log|logged)|food log|show (?:my )?(?:meals|food)|what i ate|meals today|what did i have")) {
            return reply(if (foodsToday.isBlank()) "No food logged today yet. Tell me what you had and how much." else
                "$foodsToday\nToday · ${context.caloriesLogged} kcal · ${context.proteinLogged} g protein", "totals")
        }
        if (mentions("calories|protein|water|fat|carbs") && mentions("eaten|consumed|did i have|have i had|did i eat|so far|have i logged|have i drunk|did i drink") && !mentions("in|for")) {
            return reply("Today you’ve logged ${context.caloriesLogged} kcal, ${context.proteinLogged} g protein, ${context.carbsLogged} g carbs, ${context.fatLogged} g fat and ${context.waterLogged} ml water.", "totals")
        }
        if (mentions("macros|how much (?:is )?left|what(?:'s| is) left|remaining targets|calories left|how much more|how many left|what remains|what about (?:my )?(?:protein|water|calories)|carbs|fat remaining") &&
            !mentions("in|for|log|add|eat|had|ate|drank")) {
            fun line(label: String, value: Int, goal: Int, unit: String) =
                "$label  $value / $goal $unit · " + if (value <= goal) "${goal - value} left" else "${value - goal} over"
            return reply(listOf(
                line("Energy", context.caloriesLogged, context.calorieTarget, "kcal"),
                line("Protein", context.proteinLogged, context.proteinTarget, "g"),
                line("Carbs", context.carbsLogged, context.carbohydrateTarget, "g"),
                line("Fat", context.fatLogged, context.fatTarget, "g"),
                line("Water", context.waterLogged, context.waterTarget, "ml")
            ).joinToString("\n"), "totals")
        }
        if (mentions("my week|show (?:me )?(?:my )?week|weekly (?:plan|split|map|schedule)|this week|when (?:do i|should i) train|which days|my schedule") && !mentions("change|add|move|swap|switch|progress|how many|did i")) return reply(week, "schedule")
        if (previous?.topic == "offerHabit" && yes) return SystemReply("What habit should we build? Include a target, like “read 10 pages”.", frame = DialogFrame("habit", listOf("Add a habit")))
        if (mentions("my habits|list habits|show habits|which habits|habits today") && !mentions("add|change|remove|delete|create|update|complete|mark")) {
            if (habits.isEmpty()) return reply("No habits scheduled for today. Want to create one?", "offerHabit")
            return reply(habits.joinToString("\n") { (if (it.id in completed) "Done · " else "Open · ") + it.name } +
                    "\nSay “mark [habit name] done” to check one off.", "habits")
        }
        if (SystemCommandParser.mayPropose(text) && !mentions("yesterday|tomorrow|last week")) {
            val match = habitDone.matchEntire(text)
            if (match != null || previous?.topic == "completeHabit") {
                val query = match?.groupValues?.get(1) ?: text
                val habit = habits.singleOrNull { it.name.equals(query, true) }
                    ?: habits.filter { query.length >= 3 && it.name.contains(query, true) }.singleOrNull()
                if (habit != null) {
                    if (habit.id in completed) return reply("${habit.name} is already complete today.")
                    return SystemReply("Mark ${habit.name} complete for today?", SystemAction(SystemActionType.COMPLETE_HABIT, name = habit.name, entityId = habit.id, fromDate = date.toString()))
                }
                if ("habit" in text) return reply("Which scheduled habit? " + habits.joinToString { it.name }, "completeHabit")
            }
        }
        if (mentions("what can you do|what do you do|how do i use you|help|commands|examples|how to log food|how do i log food") && !mentions("me|pain")) return reply(
            "Tell me what happened in your own words.\n“I had two eggs and a banana.”\n“Log 500 ml of water.”\n“Add a reading habit.”\n“What should I train?”\n“Swap today and tomorrow.”\nOr tell me what’s getting in your way.")
        if (text in setOf("good morning", "good evening", "good afternoon", "hi there", "hello there", "hi buddy", "hey coach", "hey man")) return reply("Hey $name. How are you feeling today?", "checkIn")
        if (mentions("how are you|how's it going|how do you feel|how are u|what's up|whats up|how you doing|can we talk|just talk|i (?:just )?want to (?:talk|chat)|are you there|can you hear me|can we chat")) {
            return reply("I’m here, $name. How’s your day going so far?", "checkIn")
        }
        if (greetings.matches(text)) return reply(voice("Hey $name. How are you feeling today?", "Hey $name. How’s your day going?", "I’m here, $name. What’s the one thing you want to tackle today?"), "checkIn")
        if (text in setOf("thanks", "thank you", "ty", "thanks bro", "thx", "thank u", "thank you so much")) return reply("Anytime, $name. I’m here when you need me.")
        if (text in setOf("bye", "goodbye", "good night", "see you")) return reply("See you, $name. We can pick this up next time.")
        if (mentions("my focus areas|what am i training for|what(?:'s| is) my (?:goal|objective|focus)") && !mentions("change|edit|add|update")) {
            val focus = context.focusAreas.joinToString { it.name.lowercase().replace('_', ' ') }
            return reply("Your goal is ${context.objective.name.lowercase().replace('_', ' ')}. " +
                (if (focus.isBlank()) "" else "Focus · $focus. ") + "Your plan has ${context.workoutFrequency} training days per week.")
        }
        if (text in setOf("who am i", "what's my name", "do you know me", "what is my name", "do you remember me")) return reply("You’re $name. You chose ${context.objective.name.lowercase().replace('_',' ')} and planned ${context.workoutFrequency} days of training a week.")
        if (mentions("(?:bad|long|difficult|stressful|crappy|shitty|tough) day|day was (?:bad|tough|awful)|day sucked|bad mood|not doing well|feeling down|not (?:so )?good|not great|rough day|terrible day|hard day|awful|sad|stressed|i'm down|feeling low|lonely|not feeling good|depressed|upset|anxious|break ?up|broke up|heartbroken|dumped") || previous?.topic == "checkIn" && text in setOf("bad", "rough", "terrible", "meh")) {
            val start = when {
                mentions("break ?up|broke up|heartbroken|dumped") -> "A breakup can turn an ordinary day upside down, $name. You don’t owe anyone a big performance today."
                mentions("not feeling good") -> "I’m sorry you’re feeling off. If you’re sick, rest and skip hard training."
                else -> "That sounds like a heavy day, $name."
            }
            if (!mentions("motivate|motivation|push me")) return reply("$start Do you want to talk about what happened, or would a small next step help?", "listen")
            return reply("$start Pick one thing you control for the next five minutes. ${context.minimumPromise.ifBlank { "Reach out to someone you trust." }} Then tell me how that felt.", "motivate")
        }
        if (previous?.topic == "listen" && (yes || mentions("talk|listen|vent|talking|tell you"))) return reply("I’m listening. What part of it is still on your mind?", "vent")
        if (previous?.topic in setOf("listen", "vent") && !mentions("workout|food|protein|log|add|show|habit|calories|next step|small|plan|motivat\\w*|push|train|help") && text.length > 4) {
            val focus = when {
                mentions("work|boss|office|job|exam|school") -> "It sounds like that pressure followed you home. What would you like to leave behind for tonight?"
                mentions("miss|relationship|she|him|her|ex") -> "Missing someone can be painful. What do you wish you could say to them?"
                else -> "I hear you. What would make the next hour a little easier?"
            }
            return reply(focus, "vent")
        }
        if (mentions("tired|exhausted|fatigued|no energy|low energy|drained|burnt out|burned out|no sleep|didn't sleep") && !mentions("sick|fever")) return reply(
            "Low energy changes the plan. If you’re unwell or exhausted, rest. Is it lack of sleep, physical fatigue, or just getting started?", "energy")
        if (previous?.topic == "energy" && mentions("sleep|physical|fatigue|body")) return reply("Take the pressure off today. Prioritize rest. If you want to move a session, tell me which two days to swap.")
        if (previous?.topic == "checkIn" && mentions("good|fine|great|amazing|awesome|okay|pretty well|well|happy") && !mentions("log|ate|had|drank|workout|not|add|motivate")) return reply("Glad to hear it. Do you want to see today’s training or check your nutrition?", "choices")
        if (previous?.topic == "choices" && mentions("nutrition|food|meals")) return reply("You’ve logged ${context.caloriesLogged} of ${context.calorieTarget} kcal and ${context.proteinLogged} of ${context.proteinTarget} g protein. What did you eat most recently?", "food")
        if (mentions("motivat\\w*|push me|don't (?:want to|feel like)|dont feel like|no drive|lazy|procrastinat\\w*|hype me|pep talk|can't get started") ||
            previous?.topic in setOf("energy","listen","vent","motivate") && ((yes && previous?.topic != "motivate") || mentions("start|started|small|next step|again|more|another|push|plan"))) {
            if (context.todayWorkout == TrainingGuide.PAUSED) return reply("Your training is paused. Respect that limit. Today’s win can be planning a meal or checking in with someone you trust.")
            val goal = context.futureVision.ifBlank { context.coreReason }.take(100)
            val anchor = if (goal.isBlank()) "" else "You told me what matters to you — “$goal”. "
            val task = if (context.todayExercises.isEmpty()) "Take a minute to plan your next training day." else "If you feel well, put your shoes on, warm up and try one easy set of $next."
            val lead = voice("You can have a hard day and still take one small step.", "Start smaller. Make the first move easy enough to do now.", "Listen up, $name. Waiting for the perfect mood is costing you time.")
            val variant = history.count { Regex("""motivat|hype|push me|again|another|more""").containsMatchIn(it.lowercase()) } % 3
            return reply(when (variant) {
                1 -> "You’ve trained ${context.workoutsLast7} times in the last seven days. ${anchor}What’s the real obstacle right now — time, energy or getting started?"
                2 -> "Your fallback was “${context.minimumPromise.ifBlank { "one small step" }.take(100)}”. Give yourself permission to keep it simple. What can you do in the next two minutes?"
                else -> "$lead $anchor$task Then reassess. Want a smaller option?"
            }, "motivate")
        }
        if (previous?.topic == "motivate" && (yes || mentions("smaller|easier|simpler"))) return reply("Set a two-minute timer. Prepare your space and get ready. When it rings, decide whether you feel up to doing more.", "choices")
        if (previous?.topic == "motivate" && mentions("time|busy|minutes")) return reply("Protect one short window for your minimum commitment. ${context.minimumPromise.ifBlank { "Choose a task you can finish in five minutes." }}")
        if (text in setOf("ok", "okay", "cool", "got it", "sure", "yes", "no", "nope", "alright", "fine", "done")) return reply("Got it. What would you like to do next?")
        return null
    }
}
