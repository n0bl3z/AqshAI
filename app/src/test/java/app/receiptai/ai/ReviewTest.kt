package app.receiptai.ai

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Coordinator's independent checks, written during review (not by the module author). */
class ReviewTest {
    @Test
    fun magnumReceiptWithOfdQr() {
        val r = parseLocalReceipt(
            """
            ТОО "Magnum Cash&Carry"
            БИН 123456789012
            Кассовый чек № 123
            03.12.2026 14:25
            1. Молоко 3,2% 1л
            2 x 450,00 = 900,00
            2. Хлеб Бородинский
            1 x 230,00 = 230,00
            3. Пакет
            1 x 30,00 = 30,00
            ИТОГО: 1 160,00
            Наличными: 2 000,00
            Сдача: 840,00
            НДС 12%: 124,29
            QR:http://consumer.oofd.kz?i=123&f=456&s=1160.00&t=20261203T142500
            """.trimIndent()
        )
        assertTrue(r.merchant, r.merchant.contains("Magnum"))
        assertEquals(116000L, r.totalCents)
        assertEquals(listOf(90000L, 23000L, 3000L), r.items.map { it.sumCents })
        assertEquals(2.0, r.items[0].qty, 1e-9)
        val cal = Calendar.getInstance().apply { timeInMillis = r.dateMillis }
        assertEquals(listOf(2026, Calendar.DECEMBER, 3), listOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)))
    }

    @Test
    fun totalOnlyWithThousandsSeparator() {
        val r = parseLocalReceipt("ИП Иванов\nИТОГО 12 345,67")
        assertEquals(1234567L, r.totalCents)
        assertEquals(1234567L, r.itemsSum())
    }

    @Test
    fun unitWordsDoNotDragItemsIntoLearnedCategory() {
        // Saved receipts taught "шт" with groceries many times; a medicine must still go to the pharmacy.
        val model = Categorizer(listOf(TokenEvidence("Продукты", "шт", 50), TokenEvidence("Продукты", "сок", 3)))
        assertEquals("Здоровье и аптека", model.category("Парацетамол 500мг 10 шт", "ИП Аптека 1"))
        // A user correction still wins over the seed dictionary.
        val corrected = Categorizer(listOf(TokenEvidence("Кафе и рестораны", "молоко", 1, correction = true)))
        assertEquals("Кафе и рестораны", corrected.category("Молоко овсяное", ""))
    }

    @Test
    fun noHistoryBudgetIsExactAndSpread() {
        val plan = localBudget(333_333L, emptyMap())
        assertEquals(333_333L, plan.values.sum())
        assertTrue(plan.getValue(SAVINGS_CATEGORY) >= 333_333L / 5)
        assertTrue(plan.size >= 6)
    }

    @Test
    fun apiFailuresGiveReadableReasons() {
        assertEquals("сервер не ответил вовремя", apiErrorText(java.net.SocketTimeoutException("Read timed out")))
        assertEquals("нет связи с сервером", apiErrorText(java.net.UnknownHostException("api.openai.com")))
        assertEquals("неверный API-ключ (401)", apiErrorText(java.io.IOException("неверный API-ключ (401)")))
    }
}
