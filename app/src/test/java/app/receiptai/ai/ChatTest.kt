package app.receiptai.ai

import app.receiptai.data.CategorySum
import app.receiptai.data.MerchantSum
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTest {
    private val now = date(2026, Calendar.DECEMBER, 4).apply { set(Calendar.HOUR_OF_DAY, 13) }
    private val categories = listOf("Такси", "Продукты", "Моя собака", "Кафе и рестораны")
    private val report = PeriodReport(
        listOf(
            CategorySum(1, "Продукты", 0, 50_00, 60_00),
            CategorySum(2, "Такси", 0, 20_00, 15_00),
            CategorySum(3, "Аптека", 0, 10_00, 0),
        ),
        spent = 75_00, previousSpent = 70_00, income = 100_00,
        merchants = listOf(MerchantSum("Магазин А", 60_00)),
    )

    @Test fun namedMonthUsesCalendarBoundaries() {
        val period = chatPeriod("Сколько я потратил в ноябре?", now)
        assertEquals(date(2026, Calendar.NOVEMBER, 1).timeInMillis, period.from)
        assertEquals(date(2026, Calendar.DECEMBER, 1).timeInMillis, period.to)
        assertEquals("ноябрь 2026 г.", period.label)
    }

    @Test fun namedMonthResolvesMostRecentOccurrenceUnlessYearIsExplicit() {
        val january = date(2026, Calendar.JANUARY, 20)
        assertEquals("ноябрь 2025 г.", chatPeriod("Расходы в ноябре", january).label)
        assertEquals("ноябрь 2024 г.", chatPeriod("Расходы в ноябре 2024", january).label)
    }

    @Test fun previousMonthAcrossYearBoundary() {
        val january = date(2026, Calendar.JANUARY, 31)
        assertEquals("декабрь 2025 г.", chatPeriod("Расходы в прошлом месяце", january).label)
        assertEquals("декабрь 2025 г.", chatPeriod("Расходы в предыдущем месяце", january).label)
    }

    @Test fun todayStartsAtMidnightAndEndsAtNextMidnight() {
        val period = chatPeriod("Сколько потратил сегодня?", now)
        assertEquals(date(2026, Calendar.DECEMBER, 4).timeInMillis, period.from)
        assertEquals(date(2026, Calendar.DECEMBER, 5).timeInMillis, period.to)
        assertEquals("вчера", previousChatPeriod(period, now).label)
    }

    @Test fun currentWeekStartsOnMondayEvenAcrossMonthBoundary() {
        val question = "Сколько я потратил на этой неделе?"
        val period = chatPeriod(question, now)
        assertEquals(date(2026, Calendar.NOVEMBER, 30).timeInMillis, period.from)
        assertEquals(date(2026, Calendar.DECEMBER, 7).timeInMillis, period.to)
        assertEquals(ChatIntent.TOTAL, chatIntent(question, matchChatCategory(question, categories)))
    }

    @Test fun matchesCategoryNamesWithRussianInflection() {
        assertEquals("Такси", matchChatCategory("Сколько на такси?", categories))
        assertEquals("Продукты", matchChatCategory("Сколько ушло на продуктов?", categories))
        assertEquals("Моя собака", matchChatCategory("Сколько ушло на мою собаку?", categories))
        assertEquals("Кафе и рестораны", matchChatCategory("Расходы на кафе и рестораны", categories))
    }

    @Test fun categoryKeywordsReuseReceiptCategorizer() {
        assertEquals("Такси", matchChatCategory("Сколько ушло на Uber?", categories))
        assertEquals("Продукты", matchChatCategory("Сколько потратил на молоко в ноябре?", categories))
        assertNull(matchChatCategory("Сколько потратил в ноябре?", categories))
    }

    @Test fun totalCategoryAndUnknownCategoryAnswers() {
        assertTrue(answer("Сколько потрачено в этом месяце?").contains("75,00 KZT"))
        assertTrue(answer("Сколько потратил на такси?").contains("15,00 KZT"))
        assertTrue(answer("Сколько потратил на неизвестное?").contains("Категорию не удалось определить"))
    }

    @Test fun balanceBudgetAndIncomeUseMinorUnitsAndCurrency() {
        assertTrue(answer("Какой у меня остаток?").contains("25,00 KZT"))
        assertTrue(answer("Сколько я заработал?").contains("100,00 KZT"))
        assertTrue(answer("Остаток лимита на такси?").contains("осталось 5,00 KZT"))
        val budgets = answer("Какие лимиты?")
        assertTrue(budgets.contains("превышение 10,00 KZT"))
        assertTrue(budgets.contains("Аптека: 0,00 KZT из 10,00 KZT"))
    }

    @Test fun comparisonUsesCurrentAndPreviousCalendarMonths() {
        val question = "Сравни траты с прошлым месяцем"
        assertEquals("декабрь 2026 г.", chatPeriod(question, now).label)
        assertTrue(answer(question).contains("за ноябрь 2026 г. — 70,00 KZT"))
        assertTrue(answer(question).contains("выросли на 5,00 KZT"))
    }

    @Test fun topCategoriesMerchantsSavingsAndHelp() {
        assertTrue(answer("На что ушло больше всего?").contains("Продукты"))
        assertTrue(answer("Какие топ-магазины?").contains("Магазин А (60,00 KZT)"))
        assertTrue(answer("Как сэкономить?").contains("Сверх лимита: Продукты (+10,00 KZT)"))
        assertTrue(answer("Привет").contains("Могу подсказать"))
    }

    private fun answer(question: String): String {
        val category = matchChatCategory(question, categories)
        val period = chatPeriod(question, now)
        return localChatAnswer(chatIntent(question, category), category, period, report, previousChatPeriod(period, now), "KZT")
    }

    private fun date(year: Int, month: Int, day: Int): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Almaty")).apply {
            clear()
            set(year, month, day)
        }
}
