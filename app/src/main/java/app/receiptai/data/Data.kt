package app.receiptai.data

import android.content.Context
import android.graphics.Color
import androidx.room.*
import app.receiptai.ai.Categorizer
import app.receiptai.ai.OTHER_CATEGORY
import app.receiptai.ai.TokenEvidence
import app.receiptai.ai.words
import app.receiptai.core.ParsedReceipt
import app.receiptai.core.Prefs
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// CONTRACT: DB schema. Money in minor units. Owner: data/ai worker (may ADD fields/entities/queries, not rename).

@Entity(tableName = "category", indices = [Index(value = ["name"], unique = true)])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,               // ARGB
    val limitCents: Long = 0,     // monthly budget, 0 = none
    val auto: Boolean = false,    // created by AI, not by the user
)

@Entity(tableName = "receipt", indices = [Index("fingerprint")])
data class Receipt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val dateMillis: Long,
    val totalCents: Long,
    val currency: String,
    val source: String,           // Source.*
    val rawText: String,
    val fileUri: String?,         // original photo/pdf
    val fingerprint: String,      // duplicate detection
    @ColumnInfo(defaultValue = "0") val accountId: Long = 0, // Account.id, 0 = default account
)

object Source {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val DOCUMENT = "document"
    const val SHARE = "share"
    const val MANUAL = "manual"
}

@Entity(
    tableName = "item",
    foreignKeys = [ForeignKey(entity = Receipt::class, parentColumns = ["id"], childColumns = ["receiptId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("receiptId"), Index("categoryId")],
)
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val receiptId: Long,
    val name: String,
    val qty: Double,
    val sumCents: Long,
    val categoryId: Long,
)

@Entity(tableName = "income")
data class Income(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateMillis: Long,
    val amountCents: Long,
    val note: String = "",
    @ColumnInfo(defaultValue = "") val category: String = "", // income category name ("Зарплата"), "" = none
    @ColumnInfo(defaultValue = "0") val accountId: Long = 0,  // Account.id, 0 = default account
)

/** Regular payment / subscription / salary, booked automatically on [nextDateMillis] by the daily worker. */
@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val currency: String,
    val isIncome: Boolean = false,
    val category: String = "",        // category name, "" = let the categorizer choose
    val period: String = Period.MONTH,
    val nextDateMillis: Long,
    val autoBook: Boolean = true,     // create the receipt/income on the due date (false = only remind)
    val remind: Boolean = true,       // notify the day before
    val active: Boolean = true,
    @ColumnInfo(defaultValue = "0") val anchorDay: Int = 0, // day of month to keep (31 -> 28 Feb -> 31 Mar), 0 = from nextDateMillis
    @ColumnInfo(defaultValue = "0") val accountId: Long = 0, // Account.id, 0 = default account
)

/** Money account: cash, a card or a bank app balance. Rows with accountId = 0 belong to the default account. */
@Entity(tableName = "account")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,                 // "Kaspi Gold", "Наличные"
    val type: String = AccountType.CARD,
    val bank: String = "",            // matched against ParsedReceipt.bank, case-insensitive
    val cardLast4: String = "",       // matched against ParsedReceipt.cardLast4
    val currency: String,
    val initialCents: Long = 0,       // balance when the account was added
    val color: Int,
    val isDefault: Boolean = false,   // the single "Общий счёт"
    val archived: Boolean = false,
)

object AccountType {
    const val CASH = "cash"
    const val CARD = "card"
    const val DEPOSIT = "deposit"
}

/** Money moved between two accounts: neither an expense nor an income. */
@Entity(tableName = "transfer")
data class Transfer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromAccountId: Long,
    val toAccountId: Long,
    val amountCents: Long,
    val dateMillis: Long,
    val note: String = "",
)

/** Account with its current balance. Not a table. */
data class AccountBalance(@Embedded val account: Account, val balanceCents: Long)

object Period {
    const val WEEK = "week"
    const val MONTH = "month"
    const val YEAR = "year"
}

/** Savings goal. */
@Entity(tableName = "goal")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetCents: Long,
    val savedCents: Long = 0,
    val deadlineMillis: Long = 0,     // 0 = no deadline
    val color: Int,
)

/** Row of an "income per category" report. Not a table. */
data class IncomeSum(val category: String, val sumCents: Long)

@Entity(tableName = "learned_token", primaryKeys = ["category", "token", "correction"])
data class LearnedToken(val category: String, val token: String, val correction: Boolean, val count: Long = 1)

data class MerchantSum(val merchant: String, val sumCents: Long)

data class ReceiptSummary(val merchant: String, val dateMillis: Long, val totalCents: Long)

/** One line of the AI chat history. */
@Entity(tableName = "chat")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromUser: Boolean,
    val text: String,
    val timeMillis: Long = System.currentTimeMillis(),
)

/** Row of a "spent per category" report. Not a table. */
data class CategorySum(val categoryId: Long, val name: String, val color: Int, val limitCents: Long, val sumCents: Long)

/** CONTRACT: UI reads through these. */
@Dao
interface ReceiptDao {
    @Insert suspend fun insert(r: Receipt): Long
    @Update suspend fun update(r: Receipt)
    @Delete suspend fun delete(r: Receipt)
    @Query("SELECT * FROM receipt WHERE id = :id") suspend fun receipt(id: Long): Receipt?
    @Query("SELECT * FROM receipt WHERE dateMillis >= :from AND dateMillis < :to ORDER BY dateMillis DESC")
    suspend fun receipts(from: Long, to: Long): List<Receipt>
    @Query("SELECT * FROM receipt WHERE fingerprint = :fp LIMIT 1") suspend fun byFingerprint(fp: String): Receipt?

    @Insert suspend fun insertItems(items: List<Item>)
    @Update suspend fun update(i: Item)
    @Query("DELETE FROM item WHERE receiptId = :receiptId") suspend fun deleteItems(receiptId: Long)
    @Query("SELECT * FROM item WHERE receiptId = :receiptId ORDER BY id") suspend fun items(receiptId: Long): List<Item>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(c: Category): Long
    @Update suspend fun update(c: Category)
    @Delete suspend fun delete(c: Category)
    @Query("SELECT * FROM category ORDER BY name") suspend fun categories(): List<Category>
    @Query("SELECT * FROM category WHERE name = :name COLLATE NOCASE LIMIT 1") suspend fun categoryByName(name: String): Category?
    @Query("SELECT COUNT(*) FROM item WHERE categoryId = :id") suspend fun itemCount(id: Long): Int
    @Query("UPDATE item SET categoryId = :to WHERE categoryId = :from") suspend fun moveItems(from: Long, to: Long)

    @Query(
        "SELECT c.id AS categoryId, c.name, c.color, c.limitCents, SUM(i.sumCents) AS sumCents " +
            "FROM item i JOIN receipt r ON r.id = i.receiptId JOIN category c ON c.id = i.categoryId " +
            "WHERE r.dateMillis >= :from AND r.dateMillis < :to GROUP BY c.id ORDER BY sumCents DESC"
    )
    suspend fun spentByCategory(from: Long, to: Long): List<CategorySum>

    @Query("SELECT category, SUM(amountCents) AS sumCents FROM income WHERE dateMillis >= :from AND dateMillis < :to GROUP BY category ORDER BY sumCents DESC")
    suspend fun incomeByCategory(from: Long, to: Long): List<IncomeSum>
    @Query("SELECT * FROM receipt ORDER BY dateMillis DESC, id DESC") suspend fun allReceipts(): List<Receipt>
    @Query("SELECT * FROM income ORDER BY dateMillis DESC, id DESC") suspend fun allIncomes(): List<Income>
    @Query("SELECT * FROM item") suspend fun allItems(): List<Item>
    @Update suspend fun update(i: Income)

    @Insert suspend fun insert(r: Recurring): Long
    @Update suspend fun update(r: Recurring)
    @Delete suspend fun delete(r: Recurring)
    @Query("SELECT * FROM recurring ORDER BY nextDateMillis") suspend fun recurring(): List<Recurring>
    @Query("SELECT * FROM recurring WHERE id = :id") suspend fun recurringById(id: Long): Recurring?
    @Query("SELECT * FROM recurring WHERE active = 1 AND nextDateMillis < :before ORDER BY nextDateMillis")
    suspend fun dueRecurring(before: Long): List<Recurring>

    @Insert suspend fun insert(g: Goal): Long
    @Update suspend fun update(g: Goal)
    @Delete suspend fun delete(g: Goal)
    @Query("SELECT * FROM goal ORDER BY id") suspend fun goals(): List<Goal>

    @Insert suspend fun insert(a: Account): Long
    @Update suspend fun update(a: Account)
    @Query("SELECT * FROM account ORDER BY isDefault DESC, name") suspend fun accounts(): List<Account>
    @Query("SELECT * FROM account WHERE isDefault = 1 LIMIT 1") suspend fun defaultAccount(): Account?
    // shortcut: balances add amounts of every currency together; per-currency balances when multi-currency accounts matter.
    @Query(
        "SELECT a.*, a.initialCents" +
            " + COALESCE((SELECT SUM(i.amountCents) FROM income i WHERE i.accountId = a.id OR (a.isDefault = 1 AND i.accountId = 0)), 0)" +
            " - COALESCE((SELECT SUM(r.totalCents) FROM receipt r WHERE r.accountId = a.id OR (a.isDefault = 1 AND r.accountId = 0)), 0)" +
            " + COALESCE((SELECT SUM(t.amountCents) FROM transfer t WHERE t.toAccountId = a.id), 0)" +
            " - COALESCE((SELECT SUM(t.amountCents) FROM transfer t WHERE t.fromAccountId = a.id), 0) AS balanceCents" +
            " FROM account a WHERE a.archived = 0 ORDER BY a.isDefault DESC, a.name"
    )
    suspend fun accountBalances(): List<AccountBalance>
    @Query("UPDATE receipt SET accountId = 0 WHERE accountId = :id") suspend fun receiptsToDefault(id: Long)
    @Query("UPDATE income SET accountId = 0 WHERE accountId = :id") suspend fun incomesToDefault(id: Long)
    @Query("UPDATE recurring SET accountId = 0 WHERE accountId = :id") suspend fun recurringToDefault(id: Long)
    @Query("DELETE FROM transfer WHERE fromAccountId = :id OR toAccountId = :id") suspend fun deleteTransfers(id: Long)
    @Query("DELETE FROM account WHERE id = :id AND isDefault = 0") suspend fun deleteAccount(id: Long)
    @Query("SELECT * FROM transfer ORDER BY dateMillis DESC, id DESC") suspend fun transfers(): List<Transfer>
    @Insert suspend fun insert(t: Transfer): Long
    @Delete suspend fun delete(t: Transfer)

    // Backup restore runs inside withTransaction, where RoomDatabase.clearAllTables() is not allowed. Children first.
    @Query("DELETE FROM item") suspend fun deleteAllItems()
    @Query("DELETE FROM receipt") suspend fun deleteAllReceipts()
    @Query("DELETE FROM category") suspend fun deleteAllCategories()
    @Query("DELETE FROM income") suspend fun deleteAllIncomes()
    @Query("DELETE FROM learned_token") suspend fun deleteAllLearnedTokens()
    @Query("DELETE FROM chat") suspend fun deleteAllChat()
    @Query("DELETE FROM recurring") suspend fun deleteAllRecurring()
    @Query("DELETE FROM goal") suspend fun deleteAllGoals()
    @Query("DELETE FROM account") suspend fun deleteAllAccounts()
    @Query("DELETE FROM transfer") suspend fun deleteAllTransfers()

    @Insert suspend fun insert(i: Income): Long
    @Delete suspend fun delete(i: Income)
    @Query("SELECT * FROM income WHERE dateMillis >= :from AND dateMillis < :to ORDER BY dateMillis DESC")
    suspend fun incomes(from: Long, to: Long): List<Income>
    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM income WHERE dateMillis >= :from AND dateMillis < :to")
    suspend fun incomeSum(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(totalCents), 0) FROM receipt WHERE dateMillis >= :from AND dateMillis < :to")
    suspend fun spentSum(from: Long, to: Long): Long

    @Query(
        "SELECT TRIM(merchant) AS merchant, SUM(totalCents) AS sumCents FROM receipt " +
            "WHERE dateMillis >= :from AND dateMillis < :to AND TRIM(merchant) != '' " +
            "GROUP BY TRIM(merchant) COLLATE NOCASE ORDER BY sumCents DESC, merchant LIMIT 3"
    )
    suspend fun topMerchants(from: Long, to: Long): List<MerchantSum>

    @Insert suspend fun insert(m: ChatMessage): Long
    @Query("SELECT * FROM chat ORDER BY id") suspend fun chat(): List<ChatMessage>
    @Query("DELETE FROM chat") suspend fun clearChat()
    @Query("SELECT * FROM chat ORDER BY id DESC LIMIT 10")
    suspend fun recentChat(): List<ChatMessage>
    @Query("SELECT merchant, dateMillis, totalCents FROM receipt ORDER BY dateMillis DESC, id DESC LIMIT 5")
    suspend fun recentReceiptSummaries(): List<ReceiptSummary>

    @Query("SELECT * FROM learned_token ORDER BY category, token")
    suspend fun learnedTokens(): List<LearnedToken>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertToken(token: LearnedToken): Long

    @Query("UPDATE learned_token SET count = count + 1 WHERE category = :category AND token = :token AND correction = :correction")
    suspend fun incrementToken(category: String, token: String, correction: Boolean): Int

    // Learned evidence is keyed by category NAME: keep it in sync, or a deleted/renamed category is re-created.
    @Query("UPDATE OR IGNORE learned_token SET category = :to WHERE category = :from COLLATE NOCASE")
    suspend fun moveLearned(from: String, to: String)
    @Query("DELETE FROM learned_token WHERE category = :name COLLATE NOCASE")
    suspend fun deleteLearned(name: String)
}

// Installed builds are on v1: never drop user data, migrate.
private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `chat` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`fromUser` INTEGER NOT NULL, `text` TEXT NOT NULL, `timeMillis` INTEGER NOT NULL)"
        )
    }
}

// v3 adds income.category, recurring, goal: Room generates the migration from the exported schemas (no data loss).
@Database(
    entities = [Category::class, Receipt::class, Item::class, Income::class, LearnedToken::class, ChatMessage::class,
        Recurring::class, Goal::class, Account::class, Transfer::class],
    version = 4, exportSchema = true,
    autoMigrations = [AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): ReceiptDao

    companion object {
        @Volatile private var instance: AppDatabase? = null
        fun get(c: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, AppDatabase::class.java, "receiptai.db")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}

object Repo {
    /** Creates missing categories by name (auto=true, generated color), stores receipt+items with a fingerprint,
     *  teaches the local categorizer. Returns the new receipt id. */
    suspend fun saveReceipt(c: Context, r: ParsedReceipt, source: String, fileUri: String?): Long =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.get(c)
            db.withTransaction {
                val dao = db.dao()
                val receipt = storedReceipt(c, r, source, fileUri)
                val id = dao.insert(receipt)
                val items = dao.storeItems(id, r)
                for ((item, category) in items) dao.teach(item.name, category, correction = false)
                id
            }
        }

    /** Same receipt saved before (merchant+date+total)? Its id or 0. */
    suspend fun findDuplicate(c: Context, r: ParsedReceipt): Long = withContext(Dispatchers.IO) {
        val fp = fingerprint(r.merchant, r.effectiveDate(), r.effectiveTotal())
        AppDatabase.get(c).dao().byFingerprint(fp)?.id ?: 0L
    }

    /** A saved receipt back for editing (items carry category names). */
    suspend fun load(c: Context, receiptId: Long): ParsedReceipt = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        db.withTransaction {
            val dao = db.dao()
            val receipt = dao.receipt(receiptId) ?: return@withTransaction ParsedReceipt()
            val categories = dao.categories().associateBy(Category::id)
            ParsedReceipt(
                merchant = receipt.merchant,
                dateMillis = receipt.dateMillis,
                totalCents = receipt.totalCents,
                currency = receipt.currency,
                rawText = receipt.rawText,
                accountId = receipt.accountId,
                items = dao.items(receiptId).mapTo(mutableListOf()) {
                    ParsedReceipt.Item(it.name, it.qty, it.sumCents, categories[it.categoryId]?.name.orEmpty())
                },
            )
        }
    }

    /** Accounts with balances; creates the default "Общий счёт" on first use. */
    suspend fun accounts(c: Context): List<AccountBalance> = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        db.withTransaction {
            val dao = db.dao()
            if (dao.defaultAccount() == null) dao.insert(Account(
                name = DEFAULT_ACCOUNT, type = AccountType.CASH, isDefault = true, color = categoryColor(emptyList()),
                currency = Prefs.get(c).getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().ifBlank { Prefs.DEF_CURRENCY },
            ))
            dao.accountBalances()
        }
    }

    /** Account for a scanned bank receipt: same card digits first, then same bank. null = ask the user (add it or use the default). */
    suspend fun findAccount(c: Context, bank: String, cardLast4: String): Account? = withContext(Dispatchers.IO) {
        val all = AppDatabase.get(c).dao().accounts().filterNot(Account::archived)
        all.firstOrNull { cardLast4.isNotBlank() && it.cardLast4 == cardLast4 }
            // Same bank only when the digits cannot contradict: another Kaspi card is not this account.
            ?: all.firstOrNull {
                bank.isNotBlank() && it.bank.equals(bank.trim(), ignoreCase = true) &&
                    (cardLast4.isBlank() || it.cardLast4.isBlank())
            }
    }

    /** Deletes a non-default account: its receipts, incomes and recurring payments move to the default account, its transfers go. */
    suspend fun deleteAccount(c: Context, id: Long): Unit = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        db.withTransaction {
            val dao = db.dao()
            if (dao.defaultAccount()?.id == id) return@withTransaction
            dao.receiptsToDefault(id); dao.incomesToDefault(id); dao.recurringToDefault(id)
            dao.deleteTransfers(id); dao.deleteAccount(id)
        }
    }

    /** Replace a saved receipt's fields and items after the user edits it. */
    suspend fun updateReceipt(c: Context, receiptId: Long, r: ParsedReceipt): Unit = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        db.withTransaction {
            val dao = db.dao()
            val old = dao.receipt(receiptId) ?: return@withTransaction
            dao.update(storedReceipt(c, r, old.source, old.fileUri, old.dateMillis).copy(id = receiptId))
            dao.deleteItems(receiptId)
            dao.storeItems(receiptId, r)
        }
    }
}

internal suspend fun ReceiptDao.teach(name: String, category: String, correction: Boolean) {
    if (category.isBlank()) return
    for (token in words(name)) {
        if (incrementToken(category, token, correction) == 0) {
            insertToken(LearnedToken(category, token, correction))
        }
    }
}

internal suspend fun ReceiptDao.categorizer(): Categorizer = Categorizer(
    learnedTokens().map { TokenEvidence(it.category, it.token, it.count, it.correction) },
)

private fun storedReceipt(
    c: Context,
    receipt: ParsedReceipt,
    source: String,
    fileUri: String?,
    previousDate: Long = 0L,
): Receipt {
    val date = receipt.effectiveDate(previousDate)
    val total = receipt.effectiveTotal()
    return Receipt(
        merchant = receipt.merchant.trim(),
        dateMillis = date,
        totalCents = total,
        currency = receipt.currency.trim().uppercase(Locale.ROOT).ifEmpty {
            Prefs.get(c).getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().ifBlank { Prefs.DEF_CURRENCY }
        },
        source = source,
        rawText = receipt.rawText,
        fileUri = fileUri,
        fingerprint = fingerprint(receipt.merchant, date, total),
        accountId = receipt.accountId,
    )
}

private fun ParsedReceipt.effectiveDate(previousDate: Long = 0L): Long =
    dateMillis.takeIf { it > 0 } ?: previousDate.takeIf { it > 0 } ?: System.currentTimeMillis()

private fun ParsedReceipt.effectiveTotal(): Long = totalCents.takeUnless { it == 0L } ?: itemsSum()

private fun fingerprint(merchant: String, date: Long, total: Long): String {
    val normalized = merchant.lowercase(Locale.ROOT).replace('ё', 'е')
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
    val day = Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    return "$normalized|$day|$total"
}

private suspend fun ReceiptDao.storeItems(id: Long, receipt: ParsedReceipt): List<Pair<Item, String>> {
    val existing = categories().toMutableList()
    val model = if (receipt.items.any { it.category.isBlank() }) categorizer() else null
    val items = receipt.items.map { item ->
        val name = item.category.trim().ifEmpty { checkNotNull(model).category(item.name, receipt.merchant) }
        val category = existing.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: run {
            val new = Category(name = name, color = categoryColor(existing), auto = true)
            new.copy(id = insert(new)).also(existing::add)
        }
        Item(receiptId = id, name = item.name, qty = item.qty, sumCents = item.sumCents, categoryId = category.id) to category.name
    }
    // OCR often misses lines: book the unexplained part of the total so per-category stats add up to spending.
    val gap = receipt.effectiveTotal() - items.sumOf { it.first.sumCents }
    val rest = if (gap <= 0) emptyList() else {
        val other = existing.firstOrNull { it.name.equals(OTHER_CATEGORY, ignoreCase = true) }
            ?: Category(name = OTHER_CATEGORY, color = categoryColor(existing), auto = true).let { it.copy(id = insert(it)) }
        listOf(Item(receiptId = id, name = UNITEMIZED, qty = 1.0, sumCents = gap, categoryId = other.id))
    }
    insertItems(items.map { it.first } + rest)
    return items // the filler line is not taught to the categorizer
}

internal const val UNITEMIZED = "Без расшифровки"
const val DEFAULT_ACCOUNT = "Общий счёт"

private val palette = listOf(
    0xff2e7d32, 0xff1565c0, 0xffad5700, 0xff7b1fa2, 0xff00796b, 0xffc62828,
    0xff455a64, 0xff6d4c41, 0xffad1457, 0xff283593, 0xff598000, 0xff006782,
    0xff755400, 0xff923c3f, 0xff4b6888, 0xff572b82, 0xff136f4a,
).map(Long::toInt)

private fun categoryColor(categories: List<Category>): Int {
    val used = categories.mapTo(mutableSetOf(), Category::color)
    return palette.firstOrNull { it !in used } ?: generateSequence(categories.size) { it + 1 }
        .map { Color.HSVToColor(floatArrayOf(((it * 137.508) % 360).toFloat(), .62f, .66f)) }
        .first { it !in used }
}
