package app.receiptai.ai

import app.receiptai.data.CategorySum
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters.previousOrSame
import java.util.Locale

internal data class ChatPeriod(val from: Long, val to: Long, val label: String, val days: Int = 0)

private val months = listOf(
    "январь" to "январ[ьяе]", "февраль" to "феврал[ьяе]", "март" to "март[ае]?",
    "апрель" to "апрел[ьяе]", "май" to "ма[йяе]", "июнь" to "июн[ьяе]",
    "июль" to "июл[ьяе]", "август" to "август[ае]?", "сентябрь" to "сентябр[ьяе]",
    "октябрь" to "октябр[ьяе]", "ноябрь" to "ноябр[ьяе]", "декабрь" to "декабр[ьяе]",
)
private val namedMonth = Regex("""(?<!\p{L})(${months.joinToString("|") { it.second }})(?:\s+([12]\d{3}))?(?![\p{L}\d])""")
private val previousMonth = Regex("""(?<!\p{L})(?:прошл|предыдущ)(?:ый|ий|ом|ем|ого|его) месяц\p{L}*""")
private val comparison = Regex("""сравн|разниц|больше ли|меньше ли|больше.{0,24}чем|меньше.{0,24}чем|чем в прошл""")

internal fun monthPeriod(now: ZonedDateTime, offset: Int = 0): ChatPeriod =
    YearMonth.from(now).plusMonths(offset.toLong()).period(now.zone)

internal fun chatPeriod(question: String, now: ZonedDateTime): ChatPeriod {
    val text = question.normalized()
    val today = now.toLocalDate()
    if ("сегодня" in text) return today.days(now.zone, 1, "сегодня")
    if ("на этой неделе" in text || "за эту неделю" in text) {
        return today.with(previousOrSame(DayOfWeek.MONDAY)).days(now.zone, 7, "эту неделю")
    }
    namedMonth.find(text)?.let { match ->
        val month = months.indexOfFirst { Regex(it.second).matches(match.groupValues[1]) } + 1
        val year = match.groupValues[2].toIntOrNull() ?: (if (month > now.monthValue) now.year - 1 else now.year)
        return YearMonth.of(year, month).period(now.zone)
    }
    return monthPeriod(now, if (previousMonth.containsMatchIn(text) && !comparison.containsMatchIn(text)) -1 else 0)
}

private fun YearMonth.period(zone: ZoneId): ChatPeriod = ChatPeriod(
    atDay(1).millis(zone),
    plusMonths(1).atDay(1).millis(zone),
    "${months[monthValue - 1].first} $year г.",
)

private fun LocalDate.days(zone: ZoneId, count: Int, label: String) =
    ChatPeriod(millis(zone), plusDays(count.toLong()).millis(zone), label, count)

private fun LocalDate.millis(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()

internal fun previousChatPeriod(period: ChatPeriod, now: ZonedDateTime): ChatPeriod {
    val start = Instant.ofEpochMilli(period.from).atZone(now.zone)
    if (period.days == 0) return monthPeriod(start, -1)
    val label = if (period.days == 1) "вчера" else "прошлую неделю"
    return start.toLocalDate().minusDays(period.days.toLong()).days(now.zone, period.days, label)
}

private fun String.normalized() = lowercase(Locale.ROOT).replace('ё', 'е')

private val categoryTarget = Regex("""(?<!\p{L})(?:на|по категори\p{L}*)\s+(.+)""")

internal fun matchChatCategory(question: String, names: List<String>): String? {
    val text = question.normalized()
    val target = categoryTarget.find(text)?.groupValues?.get(1) ?: text
    val tokens = words(target)
    val modifiers = setOf("для", "или", "мой", "моя", "мое", "мои")
    val namesByTokens = names.associateWith { words(it).filterNot(modifiers::contains) }
    return namesByTokens.entries
        .filter { (_, parts) ->
            parts.isNotEmpty() && parts.all { part ->
                tokens.any { token ->
                    token == part || part.commonPrefixWith(token).length >= maxOf(3, maxOf(part.length, token.length) - 2)
                }
            }
        }
        .maxByOrNull { (_, parts) -> parts.sumOf(String::length) }?.key
        ?: keywordCategory(tokens)
}

internal enum class ChatIntent { TOTAL, CATEGORY, BIGGEST, MERCHANTS, INCOME, BALANCE, BUDGET, COMPARE, SAVE, HELP }

internal fun chatIntent(question: String, category: String?): ChatIntent {
    val text = question.normalized()
    return when {
        "сэконом" in text || "экономи" in text || "сократить расход" in text -> ChatIntent.SAVE
        "лимит" in text || "бюджет" in text || "перерасход" in text -> ChatIntent.BUDGET
        "остат" in text || "остал" in text || "баланс" in text -> ChatIntent.BALANCE
        comparison.containsMatchIn(text) -> ChatIntent.COMPARE
        "мерчант" in text || "где больше" in text ||
            ("магазин" in text && (category == null || "топ" in text || "в каких" in text || "больше всего" in text)) ->
            ChatIntent.MERCHANTS
        "больше всего" in text || "крупнейш" in text || "самая дорогая категори" in text -> ChatIntent.BIGGEST
        "доход" in text || "заработ" in text -> ChatIntent.INCOME
        "трат" in text || "расход" in text || "ушло" in text || "купил" in text || "сколько" in text ->
            if (category != null || categoryTarget.containsMatchIn(text) && !isPeriodTarget(text)) ChatIntent.CATEGORY
            else ChatIntent.TOTAL
        else -> ChatIntent.HELP
    }
}

private fun isPeriodTarget(text: String): Boolean {
    val target = categoryTarget.find(text)?.groupValues?.get(1) ?: return false
    return target.startsWith("этой неделе")
}

internal fun localChatAnswer(
    intent: ChatIntent,
    category: String?,
    period: ChatPeriod,
    report: PeriodReport,
    previous: ChatPeriod,
    currency: String,
): String {
    fun money(cents: Long) = "${BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')} $currency"
    val label = "За ${period.label}"
    val biggest = report.categories.maxByOrNull(CategorySum::sumCents)?.takeIf { it.sumCents > 0 }
    return when (intent) {
        ChatIntent.TOTAL -> "$label потрачено ${money(report.spent)}."
        ChatIntent.CATEGORY -> {
            if (category == null) "Категорию не удалось определить. Укажите её название, например «Такси»."
            else {
                val spent = report.categories.firstOrNull { it.name.equals(category, ignoreCase = true) }?.sumCents ?: 0L
                "$label на «$category» потрачено ${money(spent)}."
            }
        }
        ChatIntent.BIGGEST -> biggest?.let { "$label больше всего потрачено на «${it.name}» — ${money(it.sumCents)}." }
            ?: "$label нет расходов по категориям."
        ChatIntent.MERCHANTS -> report.merchantInsight(::money)?.let { "$label. $it" }
            ?: "$label нет расходов с названием магазина."
        ChatIntent.INCOME -> "$label записано доходов на ${money(report.income)}."
        ChatIntent.BALANCE -> "$label остаток по записям — ${money(report.income - report.spent)} " +
            "(доходы ${money(report.income)}, расходы ${money(report.spent)})."
        ChatIntent.BUDGET -> {
            val budgets = report.categories.filter { it.limitCents > 0 && (category == null || it.name.equals(category, true)) }
            if (budgets.isEmpty()) {
                if (category == null) "Месячные лимиты пока не заданы."
                else "Для категории «$category» месячный лимит не задан."
            } else budgets.joinToString("\n", prefix = "$label:\n") {
                val status = if (it.sumCents > it.limitCents) "превышение ${money(it.sumCents - it.limitCents)}"
                else "осталось ${money(it.limitCents - it.sumCents)}"
                "${it.name}: ${money(it.sumCents)} из ${money(it.limitCents)}, $status."
            }
        }
        ChatIntent.COMPARE -> {
            val difference = report.spent - report.previousSpent
            val change = when {
                difference > 0 -> "Расходы выросли на ${money(difference)}."
                difference < 0 -> "Расходы снизились на ${money(-difference)}."
                else -> "Расходы не изменились."
            }
            "$label потрачено ${money(report.spent)}, за ${previous.label} — ${money(report.previousSpent)}. $change"
        }
        ChatIntent.SAVE -> {
            if (biggest == null) "$label мало данных для совета. Добавьте чеки, чтобы увидеть основные расходы."
            else "$label:\n${report.localInsights(::money)}\n" +
                "Начните с категории «${biggest.name}»: проверьте, какие покупки можно отложить или заменить более доступными."
        }
        ChatIntent.HELP -> "Могу подсказать расходы за период и по категории, доходы, остаток, крупнейшие категории и магазины, " +
            "состояние лимитов и идеи для экономии. Например: «Сколько я потратил на такси в прошлом месяце?»"
    }
}
