package app.receiptai.data

import android.content.Context
import androidx.room.*
import app.receiptai.core.ParsedReceipt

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
    @Query("SELECT * FROM item WHERE receiptId = :receiptId") suspend fun items(receiptId: Long): List<Item>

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

    @Insert suspend fun insert(i: Income): Long
    @Delete suspend fun delete(i: Income)
    @Query("SELECT * FROM income WHERE dateMillis >= :from AND dateMillis < :to ORDER BY dateMillis DESC")
    suspend fun incomes(from: Long, to: Long): List<Income>
    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM income WHERE dateMillis >= :from AND dateMillis < :to")
    suspend fun incomeSum(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(totalCents), 0) FROM receipt WHERE dateMillis >= :from AND dateMillis < :to")
    suspend fun spentSum(from: Long, to: Long): Long
}

@Database(entities = [Category::class, Receipt::class, Item::class, Income::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): ReceiptDao

    companion object {
        @Volatile private var instance: AppDatabase? = null
        fun get(c: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, AppDatabase::class.java, "receiptai.db").build().also { instance = it }
        }
    }
}

/** CONTRACT (stub, implemented by the data/ai worker). */
object Repo {
    /** Creates missing categories by name (auto=true, generated color), stores receipt+items with a fingerprint,
     *  teaches the local categorizer. Returns the new receipt id. */
    suspend fun saveReceipt(c: Context, r: ParsedReceipt, source: String, fileUri: String?): Long = TODO("data worker")

    /** Same receipt saved before (merchant+date+total)? Its id or 0. */
    suspend fun findDuplicate(c: Context, r: ParsedReceipt): Long = TODO("data worker")

    /** A saved receipt back for editing (items carry category names). */
    suspend fun load(c: Context, receiptId: Long): ParsedReceipt = TODO("data worker")

    /** Replace a saved receipt's fields and items after the user edits it. */
    suspend fun updateReceipt(c: Context, receiptId: Long, r: ParsedReceipt): Unit = TODO("data worker")
}
