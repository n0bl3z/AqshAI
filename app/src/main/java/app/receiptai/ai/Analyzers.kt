package app.receiptai.ai

import android.content.Context
import androidx.room.withTransaction
import app.receiptai.core.ParsedReceipt
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.data.CategorySum
import app.receiptai.data.ChatMessage
import app.receiptai.data.categorizer
import app.receiptai.data.teach
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object Analyzers {
    /**
     * OCR text (+ optional downscaled JPEG for vision models) -> structured receipt with a category name on every item.
     * Mode from Prefs.AI_MODE; API error/offline falls back to local.
     * Lines starting with "QR:" carry decoded QR payloads (fiscal t=/s= params).
     */
    suspend fun analyze(c: Context, rawText: String, jpeg: ByteArray?, categories: List<String>): ParsedReceipt =
        withContext(Dispatchers.IO) {
            val prefs = Prefs.get(c)
            val model = AppDatabase.get(c).dao().categorizer()
            var apiError: String? = null
            val remote = try {
                requestApiReceipt(prefs, rawText, jpeg, categories, model::category)
            } catch (e: Exception) {
                apiError = apiErrorText(e)
                null
            }
            val receipt = remote ?: parseLocalReceipt(rawText).apply {
                items.forEach { it.category = model.category(it.name, merchant) }
                if (apiError != null) warning = "ИИ через API недоступен: $apiError. Чек разобран локально, проверьте позиции."
            }
            if (receipt.currency.isBlank()) {
                receipt.currency = prefs.getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().ifBlank { Prefs.DEF_CURRENCY }
            }
            receipt
        }

    /** The user moved an item to another category: teach the local model. */
    suspend fun learn(c: Context, itemName: String, category: String): Unit = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        db.withTransaction {
            val dao = db.dao()
            val name = category.trim()
            val canonical = dao.categories().firstOrNull { it.name.equals(name, ignoreCase = true) }?.name ?: name
            dao.teach(itemName, canonical, correction = true)
        }
    }

    /** Suggested split of an income across categories (name -> cents), savings included. */
    suspend fun planBudget(c: Context, incomeCents: Long): Map<String, Long> = withContext(Dispatchers.IO) {
        if (incomeCents <= 0) return@withContext emptyMap()
        val calendar = Calendar.getInstance()
        val to = calendar.timeInMillis
        calendar.add(Calendar.MONTH, -3)
        val from = calendar.timeInMillis
        val history = AppDatabase.get(c).dao().spentByCategory(from, to)
            .filter { it.sumCents > 0 && it.name != SAVINGS_CATEGORY }
        val namesById = history.associate { it.categoryId.toString() to it.name }
        val data = JSONObject().put("income_cents", incomeCents)
            .put("minimum_savings_cents", minimumSavings(incomeCents))
            .put("three_month_spending_cents", JSONObject(history.associate { it.categoryId.toString() to it.sumCents }))
        val response = runCatching { requestJson(Prefs.get(c), budgetPrompt, data.toString()) }.getOrNull()
        response?.let { mapApiBudget(it, incomeCents, namesById) }
            ?: localBudget(incomeCents, history.associate { it.name to it.sumCents })
    }

    /**
     * AI chat about the user's money ("сколько я потратил на такси?", "как сэкономить?").
     * Stores the question and the answer in the chat history and returns the answer.
     * API mode: send aggregates only (no raw receipts); on API failure answer locally and say so. Never throws for API errors.
     */
    suspend fun chat(c: Context, question: String): ChatMessage = TODO("ai worker")

    /** 3-5 short ready-made questions for empty chat / quick chips. */
    fun chatSuggestions(): List<String> = TODO("ai worker")

    /** Short human-readable tips for [from, to): overspent budgets, growth, top merchants. */
    suspend fun insights(c: Context, fromMillis: Long, toMillis: Long): String = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(c)
        val report = db.withTransaction {
            val dao = db.dao()
            val previousFrom = (fromMillis - (toMillis - fromMillis)).coerceAtLeast(0)
            PeriodReport(
                dao.spentByCategory(fromMillis, toMillis),
                dao.spentSum(fromMillis, toMillis),
                dao.spentSum(previousFrom, fromMillis),
                dao.incomeSum(fromMillis, toMillis),
                dao.topMerchants(fromMillis, toMillis),
            )
        }
        val data = JSONObject().put("spent_cents", report.spent)
            .put("previous_spent_cents", report.previousSpent).put("income_cents", report.income)
            .put("categories", JSONArray(report.categories.map(::categoryTotals)))
        val response = runCatching { requestJson(Prefs.get(c), insightsPrompt, data.toString()) }.getOrNull()
        val apiTips = response?.optJSONArray("tips")?.toTips(report.categories.associateBy(CategorySum::categoryId))
        if (apiTips == null) report.localInsights()
        else (apiTips + listOfNotNull(report.merchantInsight())).joinToString("\n")
    }
}

private fun categoryTotals(category: CategorySum): JSONObject = JSONObject()
    .put("category_id", category.categoryId).put("spent_cents", category.sumCents).put("limit_cents", category.limitCents)

private val categoryReference = Regex("""\[category:(\d+)]""")

private fun JSONArray.toTips(categories: Map<Long, CategorySum>): List<String>? {
    if (length() !in 3..4) return null
    return List(length()) { index ->
        val tip = (opt(index) as? String)?.trim()?.takeIf { it.isNotEmpty() && '\n' !in it && '\r' !in it }
            ?: return null
        val names = categoryReference.findAll(tip).associate { match ->
            val id = match.groupValues[1].toLongOrNull() ?: return null
            match.value to (categories[id]?.name ?: return null)
        }
        categoryReference.replace(tip) { names.getValue(it.value) }
    }
}

private val budgetPrompt = """
    Распредели указанный доход по категориям на основе среднемесячных расходов за три месяца.
    Без истории используй правило 50/30/20 для нужд, желаний и накоплений.
    Верни JSON вида {"allocations":{"12":5000,"Накопления":1000}}, где "12" — ID категории.
    При наличии истории используй её ID, без истории используй русские названия категорий.
    Значения — целые числа в минимальных единицах валюты.
    Сумма должна точно совпасть с income_cents, «Накопления» не ниже minimum_savings_cents.
""".trimIndent()

private val insightsPrompt = """
    Кратко проанализируй агрегаты расходов на русском. Упомяни превышение лимитов, долю
    крупнейшей категории, изменение к предыдущему периоду и превышение расходов над доходом.
    Нулевой limit_cents означает, что лимит не задан. Суммы в минимальных единицах валюты.
    Упоминай категории в виде [category:12], где 12 — значение category_id.
    Верни JSON {"tips":["совет", "совет", "совет"]} из 3–4 коротких отдельных строк.
""".trimIndent()
