package app.receiptai.ai

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptParserTest {
    @Test
    fun dateParsingKeepsStrictDatesAndFractionalOffsets() {
        assertEquals(
            java.time.Instant.parse("2024-02-29T10:15:30.200Z").toEpochMilli(),
            parseReceiptDate("2024-02-29T15:15:30.2+0500"),
        )
        assertEquals(null, parseReceiptDate("2023-02-29"))
        assertEquals(null, parseReceiptDate("2024-02-29T24:00:00Z"))
    }
    @Test
    fun parsesRussianFiscalReceipt() {
        val receipt = parseLocalReceipt("""
            КАССОВЫЙ ЧЕК
            ООО «Агроторг»
            ИНН 7825706086
            03.12.2023 15:30
            Молоко 2,5% 1л   2 x 450,00 = 900,00
            Хлеб 1 *230.00 230.00
            НДС 10% 102,73
            ИТОГ: 1 130,00 ₽
            БЕЗНАЛИЧНЫМИ 1 130,00
            ФД 9812
        """.trimIndent())

        assertEquals("ООО «Агроторг»", receipt.merchant)
        assertEquals("RUB", receipt.currency)
        assertEquals(113000L, receipt.totalCents)
        assertEquals(listOf("Молоко 2,5% 1л", "Хлеб"), receipt.items.map { it.name })
        assertEquals(listOf(90000L, 23000L), receipt.items.map { it.sumCents })
        assertEquals(2.0, receipt.items.first().qty, 0.0)
        assertDate(receipt.dateMillis, 2023, Calendar.DECEMBER, 3, 15, 30)
    }

    @Test
    fun qrOverridesKazakhFiscalReceiptWithMultilineItems() {
        val receipt = parseLocalReceipt("""
            ФИСКАЛЬНЫЙ ЧЕК
            ТОО Magnum Cash & Carry
            БИН 081240001136
            Смена 1
            02.12.23
            1. Айран 1 л
            2 х 450.00 900.00
            2. Нан
            1 шт. 334,50 = 334,50
            Итог: 1 200,00 ₸
            Картой 1 200,00
            QR:https://ofd.example.kz/check?t=20231203T1530&s=1234.50&fn=20
        """.trimIndent())

        assertEquals("ТОО Magnum Cash & Carry", receipt.merchant)
        assertEquals("KZT", receipt.currency)
        assertEquals(123450L, receipt.totalCents)
        assertEquals(listOf("Айран 1 л", "Нан"), receipt.items.map { it.name })
        assertEquals(listOf(90000L, 33450L), receipt.items.map { it.sumCents })
        assertDate(receipt.dateMillis, 2023, Calendar.DECEMBER, 3, 15, 30)
    }

    @Test
    fun keepsPrintedTotalWhenNoisyItemsDisagree() {
        val receipt = parseLocalReceipt("""
            * Small
            Смена № 13
            11.02.24
            | Рис длиннозёрный   1 х 5O0 , OO = 5O0,0O |
            * Сахар    1 234 , 5O
            Итого к оплате:
            1 800 , О0 тг.
            https://ofd.kz/
            Сдача 0,00
        """.trimIndent())

        assertEquals("Small", receipt.merchant)
        assertEquals(listOf("Рис длиннозёрный", "Сахар"), receipt.items.map { it.name })
        assertEquals(173450L, receipt.itemsSum())
        assertEquals(180000L, receipt.totalCents)
        assertDate(receipt.dateMillis, 2024, Calendar.FEBRUARY, 11, 0, 0)
    }

    @Test
    fun makesOneItemForEmailReceiptWithNoItemRows() {
        val receipt = parseLocalReceipt("""
            Wolt
            2024-02-19
            Receipt
            Payment card
            TOTAL 2 210.50 KZT
            https://wolt.com
        """.trimIndent())

        assertEquals("Wolt", receipt.merchant)
        assertEquals(221050L, receipt.totalCents)
        assertEquals("Wolt", receipt.items.single().name)
        assertEquals(221050L, receipt.items.single().sumCents)
        assertDate(receipt.dateMillis, 2024, Calendar.FEBRUARY, 19, 0, 0)
    }

    private fun assertDate(value: Long, year: Int, month: Int, day: Int, hour: Int, minute: Int) {
        val expected = Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute)
        }
        assertEquals(expected.timeInMillis, value)
    }
}
