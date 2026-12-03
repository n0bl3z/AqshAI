package app.receiptai.data

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val sample = BackupData(
        version = 3,
        categories = listOf(BackupCategory(9, "Кафе", 12, 2_00, false)),
        receipts = listOf(BackupReceipt(12, "Кафе \"Зёрна\"", 1L, 155, "RUB", "camera", "ocr", "file:///photo.jpg", "fp")),
        items = listOf(BackupItem(21, 12, "Чай,\nкофе", 1.5, 155, 9)),
        incomes = listOf(BackupIncome(28, 1, 2_00, "Премия", "Зарплата")),
        learnedTokens = listOf(BackupToken("Кафе", "чай", true, 1)),
        chat = listOf(BackupChat(31, true, "Траты?", 1)),
        recurring = listOf(BackupRecurring(44, "Аренда", 100_00, "KZT", false, "", Period.MONTH, 1, true, false, true, 31)),
        goals = listOf(BackupGoal(56, "Дом", 100_00, 155, 0, 10)),
    )

    @Test fun writesBomAndEscapesQuotesCommasAndNewlines() {
        val csv = buildString { writeBackupCsv(this, sample, "KZT", ZoneOffset.UTC) }
        assertEquals(
            "\uFEFFДата,Тип,Категория,Название,Продавец/Примечание,Сумма,Валюта\r\n" +
                "1970-01-01,Расход,Кафе,\"Чай,\nкофе\",\"Кафе \"\"Зёрна\"\"\",1.55,RUB\r\n" +
                "1970-01-01,Доход,Зарплата,,Премия,2.00,KZT\r\n",
            csv,
        )
    }

    @Test fun roundTripsAllTablesAndKeepsIds() {
        val restored = backupJson.decodeFromString<BackupData>(backupJson.encodeToString(sample))
        restored.validate()
        assertEquals(sample, restored)
        assertEquals(31, restored.recurring.single().anchorDay)
    }

    @Test fun rejectsUnknownVersionAndBrokenReferencesBeforeImport() {
        assertThrows(IllegalArgumentException::class.java) { sample.copy(version = 7).validate() }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(receipts = emptyList()).validate() }
    }
}
