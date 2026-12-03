package app.receiptai.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BroadCategoryTest {
    private val model = Categorizer()

    @Test fun mealsAndDrinksShareOneBroadCategory() {
        for (text in listOf("кофе", "обед", "Капучино Starbucks", "доставка еды", "түскі ас", "lunch")) {
            assertEquals(text, "Кафе и рестораны", model.suggest(text, false, emptyList()))
        }
    }

    @Test fun keepsExistingSynonymsAndMatchesCustomNameStems() {
        assertEquals("Кафе", model.suggest("кофе", false, listOf("Кафе")))
        assertEquals("Еда вне дома", model.suggest("обед", false, listOf("Еда вне дома")))
        assertEquals("Ёлочные украшения", model.suggest("покупка елочных гирлянд", false, listOf("Ёлочные украшения")))
    }

    @Test fun generalizesIncomeAndExpenseDescriptions() {
        assertEquals("Зарплата", model.suggest("зарплата за ноябрь", true, emptyList()))
        assertEquals("Кэшбэк и бонусы", model.suggest("кэшбэк kaspi", true, emptyList()))
        assertEquals("Авто", model.suggest("бензин", false, emptyList()))
        assertEquals("Подписки", model.suggest("Яндекс плюс", false, emptyList()))
        assertEquals("Прочее", model.suggest("непонятно", false, emptyList()))
        assertEquals("Прочие доходы", model.suggest("непонятно", true, emptyList()))
    }

    @Test fun correctionTakesPrecedenceOverKeywordAndSavedEvidence() {
        val corrected = Categorizer(listOf(
            TokenEvidence("Продукты", "кофе", 10),
            TokenEvidence("Гости", "кофе", 1, correction = true),
        ))
        assertEquals("Гости", corrected.suggest("кофе", false, listOf("Гости")))
    }

    @Test fun validatesApiAgainstTaxonomyAndExistingLabels() {
        assertNull(validatedCategory("Кофе", emptyList(), false))
        assertEquals("Кафе", validatedCategory("Кафе и рестораны", listOf("Кафе"), false))
        assertEquals("Кэшбэк и бонусы", validatedCategory(" кэшбэк и бонусы ", emptyList(), true))
    }

    @Test fun rejectsItemLevelApiReceiptCategoriesInFavorOfLocalSuggestion() {
        val payload = parseCompletionJson("""{"merchant":"Кафе","total":3,"items":[
            {"name":"Капучино","qty":1,"sum":3,"category":"Кофе"}]}""")
        val result = requireNotNull(mapApiReceipt(payload, "", model::category))
        assertEquals("Кафе и рестораны", result.items.single().category)
    }
}
