package com.ascend.app.cloud

import com.ascend.app.domain.*
import org.json.JSONObject
import org.json.JSONArray

object SystemActionJson {
    fun encode(a: SystemAction): String = JSONObject().apply {
        put("type", a.type.name); put("name", a.name); put("target", a.target); put("unit", a.unit)
        put("frequency", a.frequency.name); put("difficulty", a.difficulty.name); put("category", a.category.name); put("reward", a.rewardXp)
        put("entity", a.entityId); put("template", a.templateId); put("from", a.fromDate); put("to", a.toDate)
        put("sets", a.sets); put("min", a.minReps); put("max", a.maxReps)
        put("duration", a.durationSeconds)
        put("meal", a.meal.name)
        put("water", a.waterMl)
        put("foods", JSONArray().also { list ->
            a.foods.forEach { list.put(JSONObject().put("id", it.id).put("servings", it.servings)) }
        })
    }.toString()
    fun decode(value: String): SystemAction = JSONObject(value).let {
        SystemAction(SystemActionType.valueOf(it.getString("type")), it.getString("name"), it.getDouble("target"), it.getString("unit"),
            HabitFrequency.valueOf(it.getString("frequency")), HabitDifficulty.valueOf(it.getString("difficulty")),
            QuestCategory.valueOf(it.getString("category")), it.getInt("reward"), it.getString("entity"), it.getString("template"),
            it.getString("from"), it.getString("to"), it.getInt("sets"), it.getInt("min"), it.getInt("max"), it.optInt("duration", 0),
            foods = it.optJSONArray("foods")?.let { array ->
                List(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    FoodPortion(item.getString("id"), item.getDouble("servings"))
                }
            }.orEmpty(), waterMl = it.optInt("water"), meal = MealType.valueOf(it.optString("meal", "SNACKS")))
    }

    fun encodeFrame(frame: DialogFrame?) = frame?.let {
        JSONObject().put("topic", it.topic).put("parts", JSONArray(it.parts)).put("slot", it.slot)
            .put("meal", it.meal?.name).put("lookup", it.lookup).toString()
    }.orEmpty()

    fun decodeFrame(value: String): DialogFrame? {
        if (value.isBlank()) return null
        return runCatching {
            val data = JSONObject(value)
            val parts = data.getJSONArray("parts")
            DialogFrame(data.getString("topic"), List(parts.length()) { parts.getString(it) }, data.getInt("slot"),
                data.optString("meal").takeIf(String::isNotBlank)?.let(MealType::valueOf), data.getBoolean("lookup"))
        }.getOrNull()
    }
}
