package app.receiptai.data

import java.time.ZoneOffset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val sample = BackupData(
        version = 2,
        categories = listOf(BackupCategory(9, "Кафе", 12, 2_00, false)),
        receipts = listOf(BackupReceipt(12, "Кафе \"Зёрна\"", 1L, 155, "RUB", "camera", "ocr", "file:///photo.jpg", "fp", 61)),
        items = listOf(BackupItem(21, 12, "Чай,\nкофе", 1.5, 155, 9)),
        incomes = listOf(BackupIncome(28, 1, 2_00, "Премия", "Зарплата")),
        learnedTokens = listOf(BackupToken("Кафе", "чай", true, 1)),
        chat = listOf(BackupChat(31, true, "Траты?", 1)),
        recurring = listOf(BackupRecurring(44, "Аренда", 100_00, "KZT", false, "", Period.MONTH, 1, true, false, true, 31, 61)),
        goals = listOf(BackupGoal(56, "Дом", 100_00, 155, 0, 10)),
        accounts = listOf(
            BackupAccount(61, "Карта, основная", AccountType.CARD, "ВТБ", "0809", "RUB", 2000, 12, false, false),
            BackupAccount(62, "Общий счёт", AccountType.CASH, "", "", "KZT", 0, 12, true, false),
        ),
        transfers = listOf(BackupTransfer(72, 61, 62, 300, 1, "На общий счёт")),
    )

    @Test fun writesBomAndEscapesQuotesCommasAndNewlines() {
        val csv = buildString { writeBackupCsv(this, sample, "KZT", ZoneOffset.UTC) }
        assertEquals(
            "\uFEFFДата,Тип,Категория,Название,Продавец/Примечание,Сумма,Валюта,Счёт\r\n" +
                "1970-01-01,Расход,Кафе,\"Чай,\nкофе\",\"Кафе \"\"Зёрна\"\"\",1.55,RUB,\"Карта, основная\"\r\n" +
                "1970-01-01,Доход,Зарплата,,Премия,2.00,KZT,Общий счёт\r\n",
            csv,
        )
    }

    @Test fun versionTwoRoundTripsAllTablesAndKeepsAccountIds() {
        val v2 = sample.copy(incomes = sample.incomes.map { it.copy(accountId = 62) })
        val restored = backupJson.decodeFromString<BackupData>(backupJson.encodeToString(v2))
        restored.validate()
        assertEquals(v2, restored)
        assertEquals(31, restored.recurring.single().anchorDay)
        assertEquals(61L, restored.receipts.single().entity(null).accountId)
        assertEquals(62L, restored.incomes.single().entity().accountId)
        assertEquals(61L, restored.recurring.single().entity().accountId)
        assertEquals(62L, restored.transfers.single().entity().toAccountId)
    }

    @Test fun readsVersionOneAndPreviouslyShippedVersionThreeWithoutAccountFields() {
        val v2 = backupJson.parseToJsonElement(backupJson.encodeToString(sample)).jsonObject
        for (version in listOf(1, 3)) {
            val legacy = v2.toMutableMap().apply {
                this["version"] = JsonPrimitive(version)
                remove("accounts")
                remove("transfers")
                for (table in listOf("receipts", "incomes", "recurring")) {
                    this[table] = buildJsonArray {
                        v2.getValue(table).jsonArray.forEach { add(JsonObject(it.jsonObject - "accountId")) }
                    }
                }
            }
            val restored = backupJson.decodeFromString<BackupData>(JsonObject(legacy).toString())
            restored.validate()
            assertEquals(0L, restored.receipts.single().entity(null).accountId)
            assertEquals(0L, restored.incomes.single().entity().accountId)
            assertEquals(0L, restored.recurring.single().entity().accountId)
            assertEquals(emptyList<BackupAccount>(), restored.accounts)
            assertEquals(emptyList<BackupTransfer>(), restored.transfers)
        }
    }

    @Test fun rejectsUnknownVersionAndBrokenReferencesBeforeImport() {
        assertThrows(IllegalArgumentException::class.java) { sample.copy(version = 7).validate() }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(receipts = emptyList()).validate() }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(accounts = emptyList()).validate() }
    }
}
