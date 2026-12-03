package app.receiptai.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.receiptai.core.Prefs
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

private const val BACKUP_VERSION = 2
private const val DEFAULT_ACCOUNT_NAME = "Общий счёт"

/** CONTRACT (round 5, Codex): export and backup. All functions switch to Dispatchers.IO themselves. */
@OptIn(ExperimentalSerializationApi::class)
object Backup {
    suspend fun exportCsv(c: Context, uri: Uri): Unit = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        val snapshot = db.withTransaction {
            val dao = db.dao()
            BackupData(BACKUP_VERSION, dao.categories().map(::BackupCategory), dao.allReceipts().map(::BackupReceipt),
                dao.allItems().map(::BackupItem), dao.allIncomes().map(::BackupIncome),
                accounts = dao.accounts().map(::BackupAccount))
        }
        val currency = Prefs.get(c).getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().ifBlank { Prefs.DEF_CURRENCY }
        val stream = c.contentResolver.openOutputStream(uri, "wt") ?: error("Не удалось открыть файл для экспорта")
        stream.bufferedWriter(Charsets.UTF_8).use { writeBackupCsv(it, snapshot, currency, ZoneId.systemDefault()) }
    }

    /** Full backup of all tables as JSON (receipt files are not included). */
    suspend fun exportJson(c: Context, uri: Uri): Unit = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        val snapshot = db.withTransaction {
            val dao = db.dao()
            BackupData(
                BACKUP_VERSION, dao.categories().map(::BackupCategory), dao.allReceipts().map(::BackupReceipt),
                dao.allItems().map(::BackupItem), dao.allIncomes().map(::BackupIncome),
                dao.learnedTokens().map(::BackupToken), dao.chat().map(::BackupChat),
                dao.recurring().map(::BackupRecurring), dao.goals().map(::BackupGoal),
                dao.accounts().map(::BackupAccount), dao.transfers().map(::BackupTransfer),
            )
        }
        val stream = c.contentResolver.openOutputStream(uri, "wt") ?: error("Не удалось открыть файл для экспорта")
        stream.buffered().use { backupJson.encodeToStream(snapshot, it) }
    }

    /** Replaces current data in one transaction and returns the number of receipts restored. */
    suspend fun importJson(c: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val stream = c.contentResolver.openInputStream(uri) ?: error("Не удалось открыть резервную копию")
        val backup = stream.buffered().use { backupJson.decodeFromStream<BackupData>(it) }
        backup.validate()
        val db = AppDatabase.get(c)
        val receipts = backup.receipts.map { it.entity(existingAttachment(c, it.fileUri)) }
        db.withTransaction {
            val dao = db.dao()
            dao.deleteAllItems(); dao.deleteAllReceipts(); dao.deleteAllCategories(); dao.deleteAllIncomes()
            dao.deleteAllLearnedTokens(); dao.deleteAllChat(); dao.deleteAllRecurring(); dao.deleteAllGoals()
            dao.deleteAllTransfers()
            dao.deleteAllAccounts()
            backup.accounts.forEach { dao.insert(it.entity()) }
            backup.categories.forEach { check(dao.insert(it.entity()) != -1L) }
            receipts.forEach { dao.insert(it) }
            dao.insertItems(backup.items.map(BackupItem::entity))
            backup.incomes.forEach { dao.insert(it.entity()) }
            backup.learnedTokens.forEach { check(dao.insertToken(it.entity()) != -1L) }
            backup.chat.forEach { dao.insert(it.entity()) }
            backup.recurring.forEach { dao.insert(it.entity()) }
            backup.goals.forEach { dao.insert(it.entity()) }
            backup.transfers.forEach { dao.insert(it.entity()) }
        }
        receipts.size
    }
}

internal val backupJson = Json { encodeDefaults = true }

private fun existingAttachment(c: Context, value: String?): String? {
    val uri = value?.let(Uri::parse)?.takeIf { it.scheme == "file" } ?: return null
    val path = uri.path ?: return null
    return runCatching {
        val file = File(path).canonicalFile
        val root = c.filesDir.canonicalFile
        val owned = listOf("photos", "receipts").any { file.path.startsWith(File(root, it).path + File.separator) }
        if (owned && file.isFile) Uri.fromFile(file).toString() else null
    }.getOrNull()
}

internal fun writeBackupCsv(out: Appendable, data: BackupData, defaultCurrency: String, zone: ZoneId) {
    fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()
    fun amount(cents: Long) = BigDecimal.valueOf(cents, 2).toPlainString()
    val accounts = data.accounts.associateBy(BackupAccount::id)
    fun accountName(id: Long) = accounts[id]?.name ?: DEFAULT_ACCOUNT_NAME

    out.append('\uFEFF')
    out.csvRow("Дата", "Тип", "Категория", "Название", "Продавец/Примечание", "Сумма", "Валюта", "Счёт")
    val receipts = data.receipts.associateBy(BackupReceipt::id)
    val categories = data.categories.associateBy(BackupCategory::id)
    data.items.forEach { item ->
        val receipt = receipts.getValue(item.receiptId)
        out.csvRow(date(receipt.dateMillis), "Расход", categories.getValue(item.categoryId).name,
            item.name, receipt.merchant, amount(item.sumCents), receipt.currency.ifBlank { defaultCurrency },
            accountName(receipt.accountId))
    }
    data.incomes.forEach { income ->
        val currency = accounts[income.accountId]?.currency?.ifBlank { defaultCurrency } ?: defaultCurrency
        out.csvRow(date(income.dateMillis), "Доход", income.category, "", income.note, amount(income.amountCents),
            currency, accountName(income.accountId))
    }
}

private fun Appendable.csvRow(vararg values: String) {
    values.forEachIndexed { index, value ->
        if (index > 0) append(',')
        if (value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            append('"').append(value.replace("\"", "\"\"")).append('"')
        } else append(value)
    }
    append("\r\n")
}

@Serializable
internal data class BackupData(
    val version: Int,
    val categories: List<BackupCategory>,
    val receipts: List<BackupReceipt>,
    val items: List<BackupItem>,
    val incomes: List<BackupIncome>,
    @Required val learnedTokens: List<BackupToken> = emptyList(),
    @Required val chat: List<BackupChat> = emptyList(),
    @Required val recurring: List<BackupRecurring> = emptyList(),
    @Required val goals: List<BackupGoal> = emptyList(),
    val accounts: List<BackupAccount> = emptyList(),
    val transfers: List<BackupTransfer> = emptyList(),
) {
    fun validate() {
        // The previous release wrote the Room schema version (3) before the backup format had its own version.
        require(version in 1..3) { "Эта версия резервной копии не поддерживается" }
        val categoryIds = checkedIds(categories.map(BackupCategory::id))
        val receiptIds = checkedIds(receipts.map(BackupReceipt::id))
        val accountIds = checkedIds(accounts.map(BackupAccount::id))
        checkedIds(transfers.map(BackupTransfer::id))
        checkedIds(items.map(BackupItem::id))
        checkedIds(incomes.map(BackupIncome::id))
        checkedIds(chat.map(BackupChat::id))
        checkedIds(recurring.map(BackupRecurring::id))
        checkedIds(goals.map(BackupGoal::id))
        fun knownAccount(id: Long) = id == 0L || id in accountIds
        require((version == BACKUP_VERSION || accounts.isEmpty() && transfers.isEmpty()) &&
            accounts.count(BackupAccount::isDefault) <= 1 &&
            receipts.all { knownAccount(it.accountId) } && incomes.all { knownAccount(it.accountId) } &&
            recurring.all { knownAccount(it.accountId) } &&
            transfers.all { it.fromAccountId in accountIds && it.toAccountId in accountIds && it.fromAccountId != it.toAccountId }
        ) { "В резервной копии есть неизвестные счета или неверные переводы" }
        require(categories.map(BackupCategory::name).distinct().size == categories.size &&
            learnedTokens.map { Triple(it.category, it.token, it.correction) }.distinct().size == learnedTokens.size &&
            items.all { it.receiptId in receiptIds && it.categoryId in categoryIds && it.qty.isFinite() } &&
            recurring.all { it.anchorDay in 0..31 && it.nextDateMillis > 0 &&
                it.period in setOf(Period.WEEK, Period.MONTH, Period.YEAR) }
        ) { "В резервной копии повреждены связи или повторяются записи" }
    }

    private fun checkedIds(ids: List<Long>): Set<Long> =
        ids.toSet().also { unique ->
            require(unique.size == ids.size && unique.all { it > 0 && it < Long.MAX_VALUE }) {
                "В резервной копии есть недопустимые идентификаторы"
            }
        }
}

@Serializable
internal data class BackupCategory(val id: Long, val name: String, val color: Int, val limitCents: Long, val auto: Boolean) {
    constructor(c: Category) : this(c.id, c.name, c.color, c.limitCents, c.auto)
    fun entity() = Category(id, name, color, limitCents, auto)
}

@Serializable
internal data class BackupReceipt(
    val id: Long, val merchant: String, val dateMillis: Long, val totalCents: Long, val currency: String,
    val source: String, val rawText: String, val fileUri: String?, val fingerprint: String,
    val accountId: Long = 0,
) {
    constructor(r: Receipt) : this(
        r.id, r.merchant, r.dateMillis, r.totalCents, r.currency, r.source, r.rawText, r.fileUri, r.fingerprint, r.accountId,
    )
    fun entity(attachment: String?) = Receipt(id, merchant, dateMillis, totalCents, currency, source, rawText, attachment, fingerprint, accountId)
}

@Serializable
internal data class BackupItem(val id: Long, val receiptId: Long, val name: String, val qty: Double, val sumCents: Long, val categoryId: Long) {
    constructor(i: Item) : this(i.id, i.receiptId, i.name, i.qty, i.sumCents, i.categoryId)
    fun entity() = Item(id, receiptId, name, qty, sumCents, categoryId)
}

@Serializable
internal data class BackupIncome(
    val id: Long, val dateMillis: Long, val amountCents: Long, val note: String, val category: String, val accountId: Long = 0,
) {
    constructor(i: Income) : this(i.id, i.dateMillis, i.amountCents, i.note, i.category, i.accountId)
    fun entity() = Income(id, dateMillis, amountCents, note, category, accountId)
}

@Serializable
internal data class BackupToken(val category: String, val token: String, val correction: Boolean, val count: Long) {
    constructor(t: LearnedToken) : this(t.category, t.token, t.correction, t.count)
    fun entity() = LearnedToken(category, token, correction, count)
}

@Serializable
internal data class BackupChat(val id: Long, val fromUser: Boolean, val text: String, val timeMillis: Long) {
    constructor(m: ChatMessage) : this(m.id, m.fromUser, m.text, m.timeMillis)
    fun entity() = ChatMessage(id, fromUser, text, timeMillis)
}

@Serializable
internal data class BackupRecurring(
    val id: Long, val name: String, val amountCents: Long, val currency: String, val isIncome: Boolean,
    val category: String, val period: String, val nextDateMillis: Long, val autoBook: Boolean, val remind: Boolean, val active: Boolean,
    val anchorDay: Int = 0,
    val accountId: Long = 0,
) {
    constructor(r: Recurring) : this(r.id, r.name, r.amountCents, r.currency, r.isIncome, r.category, r.period,
        r.nextDateMillis, r.autoBook, r.remind, r.active, r.anchorDay, r.accountId)
    fun entity() = Recurring(id, name, amountCents, currency, isIncome, category, period, nextDateMillis,
        autoBook, remind, active, anchorDay = anchorDay, accountId = accountId)
}

@Serializable
internal data class BackupAccount(
    val id: Long, val name: String, val type: String, val bank: String, val cardLast4: String,
    val currency: String, val initialCents: Long, val color: Int, val isDefault: Boolean, val archived: Boolean,
) {
    constructor(a: Account) : this(a.id, a.name, a.type, a.bank, a.cardLast4, a.currency, a.initialCents, a.color, a.isDefault, a.archived)
    fun entity() = Account(id, name, type, bank, cardLast4, currency, initialCents, color, isDefault, archived)
}

@Serializable
internal data class BackupTransfer(
    val id: Long, val fromAccountId: Long, val toAccountId: Long, val amountCents: Long, val dateMillis: Long, val note: String,
) {
    constructor(t: Transfer) : this(t.id, t.fromAccountId, t.toAccountId, t.amountCents, t.dateMillis, t.note)
    fun entity() = Transfer(id, fromAccountId, toAccountId, amountCents, dateMillis, note)
}

@Serializable
internal data class BackupGoal(val id: Long, val name: String, val targetCents: Long, val savedCents: Long, val deadlineMillis: Long, val color: Int) {
    constructor(g: Goal) : this(g.id, g.name, g.targetCents, g.savedCents, g.deadlineMillis, g.color)
    fun entity() = Goal(id, name, targetCents, savedCents, deadlineMillis, color)
}
