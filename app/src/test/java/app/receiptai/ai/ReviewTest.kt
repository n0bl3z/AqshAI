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
        assertEquals("неверный API-ключ (401)", apiErrorText(apiStatusError(401)))
        assertEquals("ошибка связи с API", apiErrorText(java.io.IOException("unexpected request details")))
    }

    @Test
    fun realTesseractOutputOfReceiptPhoto() {
        // Verbatim Tesseract 5 (tessdata_fast rus+eng, PSM 6) output for a blurred phone photo of a receipt.
        val r = parseLocalReceipt(
            """
            Too "Magnum Cash&Carry"
            г. Алматы, ПР. Абая 10
            БИН 123456789012
            КАССОВЫЙ ЧЕК № 4521
            Смена 112 Кассир: Айгерим
            93.12.2026 14:25
            Молоко 3,2% in
            2 x 450,90 = 900,00
            Хлеб Бородинский
            4 x 230,00 = 230,00
            яйцо C1 10wT
            4 x 890,00 = 890,00
            Пакет майка
            1 x 30,00 = 30,00
            ИТОГО: 2 950,00
            Наличными: 3 900,00
            Сдача: 950,00
            НДС 12%: 219,64
            on: 2948571039
            """.trimIndent()
        )
        assertEquals(listOf(90000L, 23000L, 89000L, 3000L), r.items.map { it.sumCents })
        assertEquals(205000L, r.totalCents) // misread "2 950" corrected by the item lines
        assertEquals(listOf(2.0, 1.0, 1.0, 1.0), r.items.map { Math.round(it.qty * 1000) / 1000.0 })
        assertTrue(r.merchant, r.merchant.contains("Magnum"))
    }

    @Test
    fun lowQualityWebPhotoOfDnsReceipt() {
        // Verbatim Tesseract output (PSM 6, bilinear 4x upscale as in the app) for a 250x500 web picture of a DNS receipt.
        val text = javaClass.classLoader!!.getResource("dns_web_photo_ocr.txt").readText()
        val r = parseLocalReceipt(text)
        assertEquals(419900L, r.totalCents) // from the terminal slip line "Сумма (Руб): 4199.00"
        assertTrue(r.items.none { it.sumCents == 0L })
        assertTrue(r.items.none { it.name.startsWith("Сумма") })
        val cal = Calendar.getInstance().apply { timeInMillis = r.dateMillis }
        assertEquals(listOf(2023, Calendar.MAY, 2), listOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)))
    }

    @Test
    fun cleanReceiptHasNoWarning() {
        assertEquals("", parseLocalReceipt("ИП Иванов\nХлеб 1 x 230,00 = 230,00\nИТОГО: 230,00").warning)
        assertTrue(parseLocalReceipt("ИП Иванов\nХлеб 1 x 230,00 = 230,00").warning.isNotEmpty())
    }

    @Test
    fun kaspiTransferScreenshot() {
        // Verbatim Tesseract output (automatic layout pass) of a Kaspi transfer receipt screenshot; ₸ is read as "F".
        val r = parseLocalReceipt(javaClass.classLoader!!.getResource("kaspi_transfer_ocr.txt").readText())
        assertEquals(100_000_000L, r.totalCents)
        assertEquals("Перевод клиенту Kaspi", r.merchant)
        assertEquals(listOf(100_000_000L), r.items.map { it.sumCents })
        assertEquals("KZT", r.currency)
        assertEquals(false, r.isIncome)
        val cal = Calendar.getInstance().apply { timeInMillis = r.dateMillis }
        assertEquals(listOf(2025, Calendar.MARCH, 12, 14), listOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.HOUR_OF_DAY)))
        assertEquals("Переводы", Categorizer().category(r.items[0].name, r.merchant))
    }

    @Test
    fun incomingTransferIsIncome() {
        val r = parseLocalReceipt("Перевод получен\n25 000 ₸\nОтправитель Айгерим С.\nДата и время 01.12.2026 09:15")
        assertTrue(r.isIncome)
        assertEquals(2_500_000L, r.totalCents)
    }

    @Test
    fun kaspiPaymentInKazakhWithLabeledSum() {
        val r = parseLocalReceipt("Төлем сәтті жасалды\nҚызмет Beeline\nСомасы 2 990 ₸\nКүні 03.12.2026 10:00\nОператор Beeline Казахстан")
        assertEquals(299_000L, r.totalCents)
        assertEquals("Beeline Казахстан", r.merchant)
        assertEquals("Связь и интернет", Categorizer().category(r.items[0].name, r.merchant))
    }

    @Test
    fun fiscalReceiptWithUnitWordsAndKzQr() {
        val r = parseLocalReceipt(
            """
            ТОО "Small"
            ФИСКАЛЬНЫЙ ЧЕК
            1. Сүт 2,5% 1л
            2 (Штука) x 520,00 = 1 040,00
            2. Нан ақ
            1 дана x 180,00 = 180,00
            ИТОГО: 1 220,00
            QR:https://consumer.oofd.kz?i=2948571039&f=010100151521&s=1220.00&t=20261203T170247
            """.trimIndent()
        )
        assertEquals(listOf(104000L, 18000L), r.items.map { it.sumCents })
        assertEquals(122000L, r.totalCents)
        assertEquals("", r.warning)
    }

    @Test
    fun unreadableItemsKeepTotalAndWarn() {
        // Tesseract (fast rus+eng) on the 250x500 DNS web photo after Android's bilinear 4x upscale: item lines are noise.
        val r = parseLocalReceipt(javaClass.classLoader!!.getResource("dns_web_photo_bilinear_ocr.txt").readText())
        assertEquals(419900L, r.totalCents)
        assertEquals(listOf(419900L), r.items.map { it.sumCents })
        assertTrue(r.warning.startsWith("Товары не распознаны"))
    }
}
