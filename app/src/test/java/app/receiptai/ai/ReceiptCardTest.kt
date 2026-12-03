package app.receiptai.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptCardTest {
    @Test fun readsKaspiFromTheBankAppFixture() {
        val receipt = parseLocalReceipt(fixture("kaspi_transfer_ocr.txt"))
        assertEquals("Kaspi", receipt.bank)
        assertEquals("", receipt.cardLast4)
    }

    @Test fun dnsFixturesDoNotGuessTheMissingDigitOrTakeAnotherNumber() {
        for (file in listOf("dns_web_photo_ocr.txt", "dns_web_photo_bilinear_ocr.txt")) {
            val receipt = parseLocalReceipt(fixture(file))
            assertEquals(file, "", receipt.bank)
            assertEquals(file, "", receipt.cardLast4)
        }
    }

    @Test fun readsHalykAndFreedomFromBankAppHeaders() {
        val halyk = parseLocalReceipt("""
            Нalyk Homebank
            Оплата успешно выполнена
            5 000 ₸
            Продавец: Магазин
            Карта списания: **** 0809
        """.trimIndent())
        assertEquals("Halyk", halyk.bank)
        assertEquals("0809", halyk.cardLast4)

        val freedom = parseLocalReceipt("""
            Квитанция Freedom Bank
            Перевод получен
            12 000 ₸
            Банк отправителя: ВТБ
            Карта отправителя: **** 9999
            Зачислено на Freedom Card *4321
        """.trimIndent())
        assertEquals("Freedom", freedom.bank)
        assertEquals("4321", freedom.cardLast4)
        val senderOnly = "Freedom Bank\nПеревод получен\n12 000 ₸\nКарта отправителя: ****9999"
        assertEquals(ReceiptCard("Freedom", ""), detectReceiptCard(senderOnly))
    }

    @Test fun usesIssuerAndNeverAcquirerOnAFiscalSlip() {
        val base = "ООО Магазин\nИТОГО 650.00\nБанк-эквайер: Сбербанк\nТерминал: 55550809\n"
        val card = "Кaрта: (E1) ************0809"
        val receipt = parseLocalReceipt(base + "Бaнк-эмитeнт: Тинькофф\n" + card)
        assertEquals("Т-Банк", receipt.bank)
        assertEquals("0809", receipt.cardLast4)
        assertEquals("", parseLocalReceipt(base + card).bank)
    }

    @Test fun readsFourDigitsOnlyAfterAMaskAndOutsideMetadata() {
        for (line in listOf("**** 0809", "*0809", "Карта: (E1) ************0809", "MASTERCARD ****0809", "VISA ...0809", "Карта: …0809")) {
            assertEquals(line, "0809", detectReceiptCard(line).last4)
        }
        val unrelated = """
            ТОО Супермаркет
            ИТОГО 513.00
            RRN: ****0809
            Терминал: ...0809
            Код авторизации:
            *0809
            Карта получателя: ****1234
            Карта: **** 08097
            VISA RRN: ****0809
        """.trimIndent()
        assertEquals(ReceiptCard("", ""), detectReceiptCard(unrelated))
        assertEquals(ReceiptCard("", ""), detectReceiptCard("ТОО Магазин\nХлеб 80.00\nИТОГО 80.00"))
    }

    @Test fun normalizesRussianAndKazakhBankAliases() {
        val samples = mapOf(
            "Каспи банк" to "Kaspi", "Homebank" to "Halyk", "Freedom Finance" to "Freedom", "Жусан Банк" to "Jusan",
            "ForteBank" to "Forte", "Банк ЦентрКредит" to "BCC", "Хоум Кредит Банк" to "Home Credit",
            "Евразийский банк" to "Eurasian", "Береке" to "Bereke", "Bank RBK" to "RBK",
            "Алтын Банк" to "Altyn", "Otbasy Bank" to "Отбасы", "Сбербанк" to "Сбер",
            "Тинькофф" to "Т-Банк", "VTB Bank" to "ВТБ", "Альфа-Банк" to "Альфа",
        )
        samples.forEach { (alias, bank) -> assertEquals(alias, bank, canonicalReceiptBank(alias)) }
        assertEquals("", canonicalReceiptBank("Супермаркет Forte"))
    }

    @Test fun validatesApiFieldsAndFillsTheirMissingPartsLocally() {
        val src = "Эмитент: ВТБ\nVISA ...0809"
        fun map(fields: String) = requireNotNull(mapApiReceipt(
            parseCompletionJson("""{"merchant":"Магазин","total":1,"items":[],$fields}"""), src, Categorizer()::category,
        ))

        val api = map(""""bank":"Банк ЦентрКредит","card_last4":"0012"""")
        assertEquals("BCC", api.bank)
        assertEquals("0012", api.cardLast4)
        val fallback = map(""""bank":"Неизвестный Банк","card_last4":"123456"""")
        assertEquals("ВТБ", fallback.bank)
        assertEquals("0809", fallback.cardLast4)
        val partial = map(""""bank":"Альфа-Банк","card_last4":809""")
        assertEquals("Альфа", partial.bank)
        assertEquals("0809", partial.cardLast4)
    }

    private fun fixture(name: String): String = requireNotNull(javaClass.classLoader?.getResource(name)).readText()
}
