package app.receiptai.ai

import app.receiptai.data.CategorySum
import app.receiptai.data.MerchantSum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerLogicTest {
    @Test
    fun categorizesUsingStemsAndMerchantHints() {
        val model = Categorizer()
        assertEquals("Продукты", model.category("Молоко 1 л", "Яндекс Go"))
        assertEquals("Здоровье и аптека", model.category("Дәріханадағы дәрі", ""))
        assertEquals("Электроника", model.category("Laptop stand", ""))
        assertEquals("Кафе и рестораны", model.category("Заказ №123", "Wolt"))
        assertEquals(OTHER_CATEGORY, model.category("Неизвестная позиция", ""))
    }

    @Test
    fun learnedCorrectionsOutweighSavedLabelsAndSeedStems() {
        val baseline = Categorizer(listOf(TokenEvidence("Питомник", "сено", 3)))
        assertEquals("Питомник", baseline.category("Сено", ""))
        val model = Categorizer(listOf(
            TokenEvidence("Продукты", "молоко", 30),
            TokenEvidence("Животные", "молоко", 2, correction = true),
            TokenEvidence("Животные", "котят", 2, correction = true),
            TokenEvidence("Подарки", "букет", 3, correction = true),
        ))
        assertEquals("Животные", model.category("Молоко для котят", "Magnum"))
        assertEquals("Животные", model.category("Молоко", ""))
        assertEquals("Подарки", model.category("Букет", ""))
    }

    @Test
    fun mapsApiJsonWithExactMoneyAndLocalCategoryFallback() {
        val json = parseCompletionJson("""
            ```json
            {
              "merchant":" Small ", "date":"2024-02-18T12:15:00+05:00", "total":"1234,505", "currency":"kzt",
              "items":[
                {"name":"Молоко","qty":2,"sum":900.00,"category":""},
                {"name":"Хлеб","qty":"0.5","sum":"334,50","category":"Выпечка"}
              ]
            }
            ```
        """.trimIndent())
        val result = checkNotNull(mapApiReceipt(json, "original OCR", Categorizer()::category, listOf("Выпечка")))

        assertEquals("Small", result.merchant)
        assertEquals("KZT", result.currency)
        assertEquals("original OCR", result.rawText)
        assertEquals(123451L, result.totalCents)
        assertEquals(1708240500000L, result.dateMillis)
        assertEquals(listOf(90000L, 33450L), result.items.map { it.sumCents })
        assertEquals(listOf("Продукты", "Выпечка"), result.items.map { it.category })
        assertEquals(0.5, result.items[1].qty, 0.0)
    }

    @Test
    fun rejectsMalformedApiMoneyAndQuantity() {
        val json = parseCompletionJson("""{"merchant":"Small","total":"1e999","items":[]}""")
        assertNull(mapApiReceipt(json, "", Categorizer()::category))
        val badQuantity = parseCompletionJson("""{"merchant":"Small","total":1,"items":[{"name":"X","qty":-1,"sum":1}]}""")
        assertNull(mapApiReceipt(badQuantity, "", Categorizer()::category))
    }

    @Test
    fun budgetsSumExactlyIncludingSmallAndLargeIncomes() {
        assertEquals(mapOf("Продукты" to 2500L, "Коммунальные платежи" to 1000L, "Транспорт" to 1000L, "Связь и интернет" to 500L, "Кафе и рестораны" to 1000L, "Развлечения" to 1000L, "Одежда и обувь" to 1000L, SAVINGS_CATEGORY to 2000L),
            localBudget(10000, emptyMap()))
        val spending = mapOf("Продукты" to Long.MAX_VALUE, "Транспорт" to Long.MAX_VALUE / 3)
        for (income in listOf(1L, 7L, 9L, 101L, 10001L, Long.MAX_VALUE)) {
            for (history in listOf(emptyMap(), spending)) {
                val budget = localBudget(income, history)
                assertEquals(income, budget.values.sum())
                assertTrue(budget.getValue(SAVINGS_CATEGORY) >= minimumSavings(income))
            }
        }
        assertEquals(mapOf("Продукты" to 68L, "Транспорт" to 22L, SAVINGS_CATEGORY to 10L),
            localBudget(100, mapOf("Продукты" to 3L, "Транспорт" to 1L)))
    }

    @Test
    fun rejectsApiPlansWithUnallocatedIncomeOrInsufficientSavings() {
        assertNull(mapApiBudget(parseCompletionJson("""{"allocations":{"Продукты":85,"Накопления":10}}"""), 100))
        assertNull(mapApiBudget(parseCompletionJson("""{"allocations":{"Продукты":91,"Накопления":9}}"""), 100))
        val plan = parseCompletionJson("""{"allocations":{"12":90,"Накопления":10}}""")
        assertEquals(mapOf("Продукты" to 90L, SAVINGS_CATEGORY to 10L),
            mapApiBudget(plan, 100, mapOf("12" to "Продукты")))
        assertNull(mapApiBudget(plan, 100, mapOf("13" to "Продукты")))
    }

    @Test
    fun insightsReportLimitsShareGrowthMerchantsAndIncome() {
        val report = PeriodReport(
            listOf(CategorySum(1, "Продукты", 0, 4000, 6000), CategorySum(2, "Дом и быт", 0, 0, 4000)),
            spent = 10000, previousSpent = 5000, income = 9000, merchants = listOf(MerchantSum("Magnum", 6000)),
        )
        val lines = report.localInsights().lines()
        assertEquals(5, lines.size)
        assertTrue(lines[0].contains("Продукты (+20,00)"))
        assertTrue(lines[1].contains("60%"))
        assertTrue(lines[2].contains("100%"))
        assertTrue(lines[3].contains("Magnum"))
        assertTrue(lines[4].contains("10,00"))
    }
}
