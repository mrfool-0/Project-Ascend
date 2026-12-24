package com.ascend.app.domain

import com.ascend.app.core.database.FoodEntity
import java.time.LocalDate
import kotlin.test.*

class FoodChatTest {
    private fun food(name: String, size: Double, unit: String) = FoodEntity(name, name, size, unit, 100.0, 10.0, 5.0, 5.0, createdAt = 0L)
    private val foods = listOf(food("Whole Egg", 1.0, "egg"), food("Egg Whites", 100.0, "g"),
        food("Banana", 1.0, "medium"), food("Cooked White Rice", 100.0, "g"),
        food("Cooked Brown Rice", 100.0, "g"), food("My smoothie", 250.0, "ml"),
        food("Chicken Breast Cooked", 100.0, "g"), food("Roti Chapati", 1.0, "piece"), food("Dates", 2.0, "pieces"))
    private val chat = FoodChat(foods, LocalDate.now(), MealType.SNACKS)
    private fun send(text: String, previous: SystemReply? = null) = assertNotNull(chat.respond(text, previous?.frame), text)

    @Test fun listOfFoodsAndWaterCanBeRevisedBeforeApproval() {
        val draft = send("I had two boiled eggs, a banana and 0.5 L of water for breakfast")
        assertEquals(listOf(FoodPortion("Whole Egg", 2.0), FoodPortion("Banana", 1.0)), draft.action.foods)
        assertEquals(500, draft.action.waterMl)
        assertEquals(MealType.BREAKFAST, draft.action.meal)
        val fix = send("make it 3 eggs", draft)
        assertEquals(3.0, fix.action.foods.first().servings)
        assertEquals(500, fix.action.waterMl)
        assertEquals(MealType.LUNCH, send("lunch", fix).action.meal)
    }

    @Test fun clarificationKeepsOtherItemsAndAsksForUnits() {
        val start = send("I ate 2 rotis and rice for lunch")
        assertEquals(SystemActionType.NONE, start.action.type)
        assertContains(start.message, "Brown Rice")
        val missing = send("brown", start)
        assertContains(missing.message, "How much")
        val draft = send("150g", missing)
        assertEquals(listOf(FoodPortion("Roti Chapati", 2.0), FoodPortion("Cooked Brown Rice", 1.5)), draft.action.foods)
        assertEquals(MealType.LUNCH, draft.action.meal)
    }

    @Test fun questionIsReadOnlyAndExplicitLogThatUsesPreviousPortion() {
        val answer = send("How much protein in 150g chicken breast?")
        assertEquals(SystemActionType.NONE, answer.action.type)
        assertContains(answer.message, "15 g protein")
        val draft = send("log that for dinner", answer)
        assertEquals(1.5, draft.action.foods.single().servings)
        assertEquals(MealType.DINNER, draft.action.meal)
    }

    @Test fun noFabricatedPortionsOrUnrelatedEdits() {
        listOf("I ate eggs and unknown toast", "I ate a bowl of white rice", "log -5 eggs", "I had 0 bananas",
            "don't log 2 eggs", "I drank 3L water", "if I ate a banana", "log yesterday's breakfast",
            "log 2 eggs and add a habit", "add treadmill to all workouts", "I had a bad day", "what if I log 2 bananas").forEach {
            assertNotEquals(SystemActionType.LOG_INTAKE, chat.respond(it, null)?.action?.type, it)
        }
    }

    @Test fun attachedMealNameAndSecondPortionArePartOfTheSameDraft() {
        val draft = send("Can you add 2 eggs with 150 g chicken breast to my lunch?")
        assertEquals(MealType.LUNCH, draft.action.meal)
        assertEquals(listOf(2.0, 1.5), draft.action.foods.map { it.servings })
    }

    @Test fun fractionalServingsKeepTheWholePartAndNeverInflateAmounts() {
        assertEquals(1.5, send("I ate 1½ bananas").action.foods.single().servings)
        assertEquals(1.25, send("I ate 1 1/4 rotis").action.foods.single().servings)
        assertEquals(750, send("I drank ¾ litre of water").action.waterMl)
        assertEquals(0.5, send("I ate 1/2 banana").action.foods.single().servings)
    }

    @Test fun quantitiesAndCustomCatalogAreRespected() {
        assertEquals(0.5, send("Log 1 date").action.foods.single().servings)
        assertEquals(2.0, send("Log 500ml my smoothie").action.foods.single().servings)
        assertEquals(500, send("500ml", send("log water")).action.waterMl)
        assertEquals(1.0, send("bananna", send("log food")).action.foods.single().servings)
        assertEquals(2.5, send("Log 0.25 kg chicken breast").action.foods.single().servings)
    }
}
