package com.ascend.app.domain

import com.ascend.app.core.database.FoodEntity
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

fun suggestedMeal(hour: Int = LocalTime.now().hour) = when (hour) {
    in 4..10 -> MealType.BREAKFAST
    in 11..15 -> MealType.LUNCH
    in 16..21 -> MealType.DINNER
    else -> MealType.SNACKS
}

internal fun Double.displayAmount(): String =
    "%.2f".format(Locale.ROOT, this).trimEnd('0').trimEnd('.')

/** Interpret portions against actual catalog units. No assumed weight for a bowl, cup or glass. */
class FoodChat(private val foods: List<FoodEntity>, private val date: LocalDate, private val defaultMeal: MealType) {
    private val catalog by lazy { foods.associateWith { tokens(it.name) } }

    fun respond(message: String, previous: DialogFrame?): SystemReply? {
        val text = normalize(message)
        val prior = previous?.takeIf { it.topic == "food" }
        val meals = mealWord.findAll(text).map { meal(it.value) }.distinct().toList()
        if (meals.size > 1 && record.containsMatchIn(text)) return SystemReply("Let’s log one meal at a time. What did you have for the first one?")
        val meal = meals.firstOrNull()
        val body = text.replace(Regex("""\bmy (?=breakfast|lunch|dinner|snacks?|food|meal)"""), "").replace(Regex("""\bto (?:my )?(?=breakfast|lunch|dinner|snacks?)"""), "").replace(mealWord, " ").replace(Regex("""\b(for|as|at|today|please)\b"""), " ")
            .replace(spaces, " ").trim(' ', ':', ',')
        val isQuery = query.containsMatchIn(text) || query.containsMatchIn(body)
        val isRecord = record.containsMatchIn(body)
        val isFood = isQuery || isRecord || (meal != null && text.startsWith(meal.name.lowercase().removeSuffix("s")))
        if ((isFood || prior != null) && otherDate.containsMatchIn(text)) return SystemReply("I can log meals for today. I haven’t saved anything.")
        if (!isQuery && !SystemCommandParser.mayPropose(text) && !text.startsWith("how much protein") && !text.startsWith("how many calories")) return null
        if (prior != null && prior.parts.isNotEmpty() && prior.slot == -1 && body in setOf("how many calories", "calories", "protein", "how much protein", "show macros", "nutrients", "what are the macros")) {
            return resolve(prior.copy(lookup = true))
        }
        if (prior != null && prior.parts.isNotEmpty() && (body.isBlank() && meal != null || body in setOf("log it", "log that", "log this", "add it", "save it", "log them"))) {
            return resolve(prior.copy(meal = meal ?: prior.meal, lookup = false))
        }
        if (prior != null && prior.parts.isNotEmpty()) {
            val correction = edit.find(body)
            val extra = append.find(body)
            val update = body.removePrefix("actually ").removePrefix("no ").removePrefix("instead ")
            if (extra != null && !nonFood.containsMatchIn(body)) {
                return resolve(prior.copy(parts = prior.parts + split(body.removePrefix(extra.value)), meal = meal ?: prior.meal, lookup = false))
            }
            if (correction != null || prior.slot in prior.parts.indices && !isFood && isAnswer(update)) {
                val answer = if (correction == null) update else body.removePrefix(correction.value).trim()
                if (answer.isEmpty()) return SystemReply("What should I change?", frame = prior)
                val old = prior.parts.toMutableList()
                val index = if (prior.slot in old.indices) prior.slot else if (old.size == 1) 0 else {
                    val hits = old.indices.filter { i -> tokens(portion(old[i]).name).intersect(tokens(portion(answer).name)).isNotEmpty() }
                    hits.singleOrNull() ?: return SystemReply("Which food should change? Include its name and quantity.", frame = prior)
                }
                val original = portion(old[index])
                val revised = portion(answer)
                val matches = matches(original.name)
                val option = if (matches.size > 1) answer.removePrefix("option ").toIntOrNull()?.let { matches.getOrNull(it - 1) } else null
                val picked = option ?: matches.filter { tokens(it.name).containsAll(tokens(revised.name)) }.singleOrNull()
                    ?.takeIf { revised.name.isNotBlank() && matches.size > 1 }
                val quantity = if (picked != null && option != null) original.amount else revised.amount ?: original.amount
                val unit = revised.unit.ifBlank { original.unit }
                val food = picked?.name ?: revised.name.ifBlank { original.name.removePrefix("bowl of ").removePrefix("glass of ") }
                old[index] = listOfNotNull(quantity?.displayAmount(), unit, food).joinToString(" ").trim()
                return resolve(prior.copy(parts = old, meal = meal ?: prior.meal))
            }
        }
        if (nonFood.containsMatchIn(text)) return null
        if (Regex("""^(?:log|add|record|track)(?: a| some)?(?: food| meal| water)?$""").matches(body)) {
            val water = "water" in body
            return SystemReply(if (water) "How much water did you drink? Use ml or liters." else "What did you have? Include portions, like “2 eggs and a banana for breakfast”.",
                frame = DialogFrame("food", if (water) listOf("water") else emptyList(), 0, meal ?: defaultMeal))
        }
        val replying = prior != null && prior.parts.isEmpty() && isAnswer(body)
        val whatAbout = prior != null && body.startsWith("what about ")
        if (!isFood && !replying && !whatAbout && !amountAtStart.containsMatchIn(body)) return null
        val content = (if (isQuery) text.replace(query, "").replace(mealWord, "") else body).replace(record, "").removePrefix("what about ")
            .replace(Regex("""^(?:food|meal|that i ate|that i had)\b\s*[:\-]?\s*"""), "").trim(' ', ':', ',')
        if (content.isBlank() || content in setOf("it", "that", "them", "this")) return null
        val parts = split(content)
        if (!isFood && !replying && !whatAbout && parts.none { val name = portion(it).name; name == "water" || matches(name).isNotEmpty() }) return null
        return resolve(DialogFrame("food", parts, meal = meal ?: prior?.meal?.takeIf { replying } ?: defaultMeal, lookup = isQuery || whatAbout))
    }

    private fun resolve(frame: DialogFrame): SystemReply {
        if (frame.parts.size !in 1..10 || frame.parts.sumOf { it.length } > 600) return SystemReply("Please send up to ten foods in one meal.")
        val servings = mutableListOf<FoodPortion>()
        var water = 0
        frame.parts.forEachIndexed { i, raw ->
            val item = portion(raw)
            fun ask(question: String) = SystemReply(question, frame = frame.copy(slot = i))
            val amount = item.amount
            if (raw.startsWith("-")) return ask("Use a positive amount for this food.")
            if (amount != null && (!amount.isFinite() || amount <= 0 || amount > 100_000)) return ask("What positive quantity did you have?")
            if (item.name == "water" || item.name == "plain water") {
                if (amount == null || item.unit != "ml") return ask("How much water? Give the volume in ml or liters.")
                if (amount !in 1.0..2000.0 || water + amount > 2000) return ask("A single entry supports 1–2,000 ml of water. What amount should I record?")
                water += amount.roundToInt()
                return@forEachIndexed
            }
            val options = matches(item.name.removePrefix("bowl of ").removePrefix("glass of "))
            if (options.size == 1 && (item.name.startsWith("bowl of ") || item.name.startsWith("glass of "))) {
                val unit = options.single().servingUnit
                return ask("I don’t know the size of that container. How much did you have in $unit?")
            }
            if (options.isEmpty()) return ask("I couldn't match “$raw”. Give me the food name and portion, or add the food in Nutrition first.")
            if (options.size > 1) return ask("Which ${item.name} did you mean?\n" + options.take(6).mapIndexed { n, food ->
                "${n + 1}. ${food.name} · ${food.servingQuantity.displayAmount()} ${food.servingUnit}"
            }.joinToString("\n"))
            val food = options.single()
            val base = singular(food.servingUnit.lowercase())
            val countable = base in setOf("medium", "piece", "egg", "burger", "taco", "slice", "scoop")
            val quantity = when {
                item.unit == "serving" && amount != null -> amount
                amount != null && (item.unit == base || item.unit == "piece" && countable) -> amount / food.servingQuantity
                item.unit.isEmpty() && countable -> (amount ?: 1.0) / food.servingQuantity
                item.unit.isEmpty() && amount == null && frame.lookup -> 1.0
                else -> return ask("How much ${food.name}? Use ${food.servingUnit} or servings. One serving is ${food.servingQuantity.displayAmount()} ${food.servingUnit}.")
            }
            if (quantity <= 0 || quantity > 100) return ask("Check the portion for ${food.name}. It must be above zero and at most 100 servings.")
            servings += FoodPortion(food.id, quantity)
        }
        val intake = SystemAction(SystemActionType.LOG_INTAKE, fromDate = date.toString(), foods = servings,
            waterMl = water, meal = frame.meal ?: defaultMeal)
        val next = frame.copy(slot = -1)
        return if (frame.lookup) SystemReply(summary(intake, foods, lookup = true) + "\nSay “log that” to record it.", frame = next)
            else SystemReply(if (servings.isEmpty()) "Review the amount before I save it." else "Review the portions or tell me what to change.", intake, next)
    }

    private fun matches(name: String): List<FoodEntity> {
        val key = tokens(name)
        if (key.isEmpty()) return emptyList()
        val exact = catalog.filterValues { it == key }.keys
        if (exact.isNotEmpty()) return exact.toList()
        if (key == setOf("egg")) return foods.filter { it.name.equals("Whole Egg", true) }
        val subset = catalog.filterValues { it.containsAll(key) }.keys
        if (subset.isNotEmpty()) return subset.toList()
        // Only allow a unique close spelling of an entire name. The preview always prints the canonical food.
        return catalog.filterValues { it.size == key.size && key.all { token ->
            it.any { word -> word == token || token.length >= 5 && word.length >= 5 && SystemEngine.editDistance(token, word) <= 1 }
        } }.keys.toList()
    }

    private data class Portion(val amount: Double?, val unit: String, val name: String)
    private fun portion(input: String): Portion {
        var rest = normalize(input)
        val number = amountAtStart.find(rest)?.value
        var amount = number?.toDoubleOrNull()
        if (number != null) rest = rest.removePrefix(number).trimStart()
        val measure = if (amount != null) units.find(rest)?.value else null
        if (measure != null) rest = rest.removePrefix(measure).trimStart()
        val unit = when (val value = singular(measure.orEmpty())) {
            "gram", "g" -> "g"
            "kg", "kilogram" -> { amount = amount?.times(1000); "g" }
            "l", "liter", "litre" -> { amount = amount?.times(1000); "ml" }
            "milliliter", "millilitre" -> "ml"
            "tablespoon" -> "tbsp"
            else -> value
        }
        return Portion(amount, unit, rest.removePrefix("of ").trim())
    }

    private fun tokens(text: String) = text.lowercase().replace('-', ' ').split(spaces).map(::singular)
        .filterNot { it in setOf("", "a", "an", "of", "some", "cooked", "medium", "boiled", "hard", "soft", "plain", "fresh") }
        .map { when (it) { "chapati", "chapatti", "phulka" -> "roti"; "yoghurt", "curd" -> "yogurt"; "daal", "dhal" -> "dal"; else -> it } }.toSet()

    private fun normalize(value: String) = value.lowercase().replace('’', '\'').trim().trimEnd('.', '!', '?')
        .replace(Regex("""(?<![\d.])(?:(\d+)(?:\s+|(?=[½¼¾])))?(½|¼|¾|1/2|1/4|3/4)(?!\d)""")) {
            val decimal = when (it.groupValues[2]) {
                "½", "1/2" -> ".5"
                "¼", "1/4" -> ".25"
                else -> ".75"
            }
            it.groupValues[1].ifEmpty { "0" } + decimal
        }
        .replace(Regex("""\bhalf (?:a|an) """), "0.5 ")
        .replace(Regex("""\b(one|two|three|four|five|six|seven|eight|nine|ten|half)\b""")) {
            if (it.value == "half") "0.5" else (words.indexOf(it.value) + 1).toString()
        }.replace(Regex("""\b(?:an?|one) (?=(?:cup|slice|scoop|piece|serving|glass|bowl|litre|liter)\b)"""), "1 ")
        .replace(spaces, " ").trim()

    private fun split(text: String) = text.split(separator).map { it.trim() }
    private fun isAnswer(text: String) = text.isNotEmpty() && !nonFood.containsMatchIn(text) &&
        !Regex("""^(hi|hey|hello|thanks|what|why|how|can|do|will|no|yes|cancel|help|i|tell|show)\b""").containsMatchIn(text)
    private fun singular(s: String) = if (s.endsWith("ss")) s else s.removeSuffix("s")
    private fun meal(s: String) = if (s.startsWith("snack")) MealType.SNACKS else MealType.valueOf(s.uppercase())

    companion object {
        private val words = "one two three four five six seven eight nine ten".split(" ")
        private val spaces = Regex("""\s+""")
        private val mealWord = Regex("""\b(breakfast|lunch|dinner|snacks?)\b""")
        private val separator = Regex("""\s*(?:,\s*(?:and\s+)?|\band\b|\bplus\b|\bwith\s+(?=\d)|[+&])\s*""")
        private val amountAtStart = Regex("""^(?:\d+(?:\.\d+)?|\.\d+)""")
        private val units = Regex("""^(kilograms?|kg|grams?|g|millilit(?:er|re)s?|ml|lit(?:er|re)s?|l|pieces?|cups?|slices?|scoops?|servings?|tbsp|tablespoons?)\b""")
        private val otherDate = Regex("""\b(yesterday|tomorrow|last night|last week|ago|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b|\d{4}-\d\d-\d\d""")
        private val record = Regex("""^(?:(?:hey |ok )?system[, ]+)?(?:(?:can|could|would) you |please |i want to |i'd like to )?(?:(?:i )?(?:just |already )?(?:ate|had|drank|consumed|finished eating|have eaten|have had|have just eaten|just had)|(?:log|track|record|add|save)(?: that i (?:ate|had|drank))?)\b\s*""")
        private val query = Regex("""^(?:(?:how many |how much |what are the |what is the )?(?:calories|protein|carbs|fat|kcal|macros|nutrition|nutrients)(?: and (?:protein|calories))? (?:are )?(?:in|for)|what(?:'s| is) in)\s+""")
        private val edit = Regex("""^(?:actually|change (?:that|it) to|make (?:it|that)|i meant|no,? make (?:it|that))\s+""")
        private val append = Regex("""^(?:also add|add another|and|plus)\s+""")
        private val nonFood = Regex("""\b(habit|habits|quest|quests|workout|workouts|session|sessions|treadmill|exercise|exercises|sets|reps|training|gym|weight|kg body|breakup|bad day|rough day|terrible day|motivation|sleep|pain)\b""")

        fun summary(action: SystemAction, foods: List<FoodEntity>, lookup: Boolean = false): String = buildString {
            val catalog = foods.associateBy { it.id }
            val rows = action.foods.map { requireNotNull(catalog[it.id]) { "Food is no longer available." } to it.servings }
            if (rows.isNotEmpty()) {
                if (!lookup) appendLine(action.meal.name.lowercase().replaceFirstChar(Char::uppercase) + " · today")
                rows.forEach { (food, count) ->
                    val amount = food.servingQuantity * count
                    val unit = if (amount > 1 && food.servingUnit in setOf("egg", "cup", "slice", "scoop", "piece")) food.servingUnit + "s" else food.servingUnit
                    appendLine("${food.name} · ${amount.displayAmount()} $unit")
                }
                append("${rows.sumOf { it.first.calories * it.second }.toInt()} kcal")
                append(" · ${rows.sumOf { it.first.proteinGrams * it.second }.displayAmount()} g protein")
                append(" · ${rows.sumOf { it.first.carbohydrateGrams * it.second }.displayAmount()} g carbs")
                append(" · ${rows.sumOf { it.first.fatGrams * it.second }.displayAmount()} g fat")
                if (action.waterMl > 0) appendLine()
            }
            if (action.waterMl > 0) append("Water · ${action.waterMl} ml")
        }
    }
}
