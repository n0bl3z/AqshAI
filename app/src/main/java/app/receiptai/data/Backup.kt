package app.receiptai.data

import android.content.Context
import android.net.Uri

/** CONTRACT (round 5, Codex): export and backup. All functions switch to Dispatchers.IO themselves. */
object Backup {
    /** Every expense item and income as CSV (date, type, category, name/merchant, amount, currency), UTF-8 with BOM for Excel. */
    suspend fun exportCsv(c: Context, uri: Uri): Unit = TODO("round 5: Codex")

    /** Full backup of all tables as JSON (receipt files are not included). */
    suspend fun exportJson(c: Context, uri: Uri): Unit = TODO("round 5: Codex")

    /** Restores a backup made by [exportJson], replacing current data in one transaction. Returns the number of receipts restored. */
    suspend fun importJson(c: Context, uri: Uri): Int = TODO("round 5: Codex")
}
