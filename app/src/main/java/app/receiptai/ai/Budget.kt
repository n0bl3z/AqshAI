package app.receiptai.ai

import app.receiptai.data.CategorySum
import app.receiptai.data.MerchantSum
import java.math.BigDecimal
import java.util.Locale
import java.text.DecimalFormatSymbols
import java.text.DecimalFormat
import java.math.BigInteger
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun minimumSavings(income: Long): Long = income / 10 + if (income % 10 == 0L) 0 else 1

internal fun localBudget(incomeCents: Long, spending: Map<String, Long>): Map<String, Long> {
    if (incomeCents <= 0) return emptyMap()
    val history = spending.filter { (name, amount) -> name != SAVINGS_CATEGORY && name.isNotBlank() && amount > 0 }
    val savings: Long
    val weights: Map<String, Long>
    if (history.isEmpty()) {
        savings = incomeCents / 5 + if (incomeCents % 5 == 0L) 0 else 1
        // 50/30/20: needs 50, wants 30 (savings 20 above)
        weights = linkedMapOf(
            "Продукты" to 25, "Коммунальные платежи" to 10, "Транспорт" to 10, "Связь и интернет" to 5,
            "Кафе и рестораны" to 10, "Развлечения" to 10, "Одежда и обувь" to 10,
        )
    } else {
        savings = minimumSavings(incomeCents)
        // Dividing each three-month total by three leaves the proportions unchanged.
        weights = history
    }
    val available = BigInteger.valueOf(incomeCents - savings)
    val totalWeight = weights.values.fold(BigInteger.ZERO) { total, weight -> total + BigInteger.valueOf(weight) }
    val shares = weights.mapValues { (_, weight) ->
        (available * BigInteger.valueOf(weight)).divideAndRemainder(totalWeight)
    }
    val plan = shares.mapValuesTo(linkedMapOf()) { (_, share) -> share[0].toLong() }
    val remaining = available.toLong() - plan.values.sum()
    shares.entries.sortedByDescending { it.value[1] }.take(remaining.toInt()).forEach { (name, _) ->
        plan[name] = plan.getValue(name) + 1
    }
    plan[SAVINGS_CATEGORY] = savings
    return plan.filterValues { it > 0 }
}

internal fun mapApiBudget(
    json: JsonObject,
    incomeCents: Long,
    namesById: Map<String, String> = emptyMap(),
): Map<String, Long>? {
    val allocations = json["allocations"] as? JsonObject ?: return null
    val plan = linkedMapOf<String, Long>()
    var remaining = incomeCents
    for ((key, value) in allocations) {
        val label = key.trim()
        val name = if (label == SAVINGS_CATEGORY || namesById.isEmpty()) label else namesById[label] ?: return null
        val amount = (value as? JsonPrimitive)?.content?.toLongOrNull() ?: return null
        if (name.isBlank() || amount < 0 || amount > remaining || name in plan) return null
        plan[name] = amount
        remaining -= amount
    }
    if (remaining != 0L || (plan[SAVINGS_CATEGORY] ?: 0L) < minimumSavings(incomeCents)) return null
    return plan.filterValues { it > 0 }
}

internal data class PeriodReport(
    val categories: List<CategorySum>,
    val spent: Long,
    val previousSpent: Long,
    val income: Long,
    val merchants: List<MerchantSum>,
) {
    fun localInsights(formatMoney: (Long) -> String = ::money): String {
        val overLimits = categories.filter { it.limitCents > 0 && it.sumCents > it.limitCents }
        val top = categories.maxByOrNull(CategorySum::sumCents)?.takeIf { it.sumCents > 0 }
        val categorized = categories.sumOf { it.sumCents.toDouble() }
        return listOfNotNull(
            if (overLimits.isEmpty()) "Превышений установленных лимитов нет."
            else "Сверх лимита: " + overLimits.take(3).joinToString(", ") { "${it.name} (+${formatMoney(it.sumCents - it.limitCents)})" } + ".",
            if (top == null || categorized <= 0) "За период нет расходов по категориям."
            else "Больше всего потрачено на «${top.name}» — ${percent(top.sumCents.toDouble() / categorized)} расходов по категориям.",
            when {
                previousSpent <= 0 && spent > 0 -> "В предыдущем периоде расходов не было. За этот период потрачено ${formatMoney(spent)}."
                previousSpent <= 0 -> "В обоих периодах нет расходов."
                spent == previousSpent -> "Расходы на уровне предыдущего периода."
                spent > previousSpent -> "Расходы выросли на ${percent(spent.toDouble() / previousSpent - 1)} к предыдущему периоду."
                else -> "Расходы снизились на ${percent(1 - spent.toDouble() / previousSpent)} к предыдущему периоду."
            },
            merchantInsight(formatMoney),
            if (spent > income) "Расходы выше учтённых доходов на ${formatMoney(spent - income)}." else null,
        ).joinToString("\n")
    }

    fun merchantInsight(formatMoney: (Long) -> String = ::money): String? = merchants.takeIf { it.isNotEmpty() }?.joinToString(
        separator = ", ",
        prefix = "Больше всего потрачено в магазинах: ",
        postfix = ".",
    ) { "${it.merchant} (${formatMoney(it.sumCents)})" }
}

/** "4 389" / "4 389,50": grouped with a narrow no-break space, kopecks only when present. */
private fun money(cents: Long): String {
    val symbols = DecimalFormatSymbols(Locale.ROOT).apply { groupingSeparator = '\u202F'; decimalSeparator = ',' }
    return DecimalFormat(if (cents % 100 == 0L) "#,##0" else "#,##0.00", symbols).format(BigDecimal.valueOf(cents, 2))
}

private fun percent(fraction: Double): String = "${(100 * fraction).roundToLong()}%"
