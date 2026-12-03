package app.receiptai.ai

import android.content.Context
import app.receiptai.core.ParsedReceipt

/** CONTRACT (stub, implemented by the data/ai worker). Suspend funs switch to Dispatchers.IO themselves. */
object Analyzers {
    /**
     * OCR text (+ optional downscaled JPEG for vision models) -> structured receipt with a category name on every item.
     * Mode from Prefs.AI_MODE; API error/offline falls back to local.
     * Lines starting with "QR:" carry decoded QR payloads (fiscal t=/s= params).
     */
    suspend fun analyze(c: Context, rawText: String, jpeg: ByteArray?, categories: List<String>): ParsedReceipt = TODO("ai worker")

    /** The user moved an item to another category: teach the local model. */
    suspend fun learn(c: Context, itemName: String, category: String): Unit = TODO("ai worker")

    /** Suggested split of an income across categories (name -> cents), savings included. */
    suspend fun planBudget(c: Context, incomeCents: Long): Map<String, Long> = TODO("ai worker")

    /** Short human-readable tips for [from, to): overspent budgets, growth, top merchants. */
    suspend fun insights(c: Context, fromMillis: Long, toMillis: Long): String = TODO("ai worker")
}
