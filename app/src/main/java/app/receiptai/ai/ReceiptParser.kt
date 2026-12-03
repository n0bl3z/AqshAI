package app.receiptai.ai

import app.receiptai.core.ParsedReceipt
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import java.net.URLDecoder
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.time.temporal.TemporalQueries
import java.util.Locale

private const val DIGIT = "[0-9OoОо]"
private const val INTEGER = "(?:$DIGIT{1,3}(?: $DIGIT{3})+|$DIGIT+)"
private const val AMOUNT = "$INTEGER(?:\\s*[.,]\\s*$DIGIT{1,2})?"
private const val DECIMAL_AMOUNT = "$INTEGER\\s*[.,]\\s*$DIGIT{1,2}"
private const val CURRENCY = "(?:₸|₽|KZT|RUB|тенге|тг\\.?|руб\\.?)"

private val totalLine = Regex(
    "^(?:ИТОГО(?:\\s+К\\s+ОПЛАТЕ)?|ИТОГ|К\\s+ОПЛАТЕ|TOTAL(?:\\s+DUE)?|БАРЛЫҒЫ|ЖИЫНЫ)(?=\\s|[:=]|$)[\\s:=]*(.*)$",
    RegexOption.IGNORE_CASE,
)
// Bank-terminal slip printed with the receipt: "Сумма (Руб): 4199.00". A fallback total, never an item.
private val slipTotal = Regex("^(?:СУММА|AMOUNT)\\b[^0-9]*?($AMOUNT)\\s*$CURRENCY?$", RegexOption.IGNORE_CASE)
private val amountOnly = Regex("^($AMOUNT)\\s*$CURRENCY?$", RegexOption.IGNORE_CASE)
private val merchantLine = Regex("\\b(?:ТОО|ИП|ООО|АО|LLP)\\b", RegexOption.IGNORE_CASE)
private val serviceLine = Regex(
    """^(?:(?:НДС|ФН|ФД|ФПД?|РНМ|ЗНМ|РН|БИН|ИНН|КПП|ККТ|РНККТ|ККМ|ОФД|ФИО)\b|""" +
        """(?:Кассир|Касса|Смена|Сдача|Оплата|Наличными|Наличные|Картой|Безналичными|Безналичные|""" +
        """Фискальный|Документ|Регистрационный|Заводской|Адрес|Телефон|Сайт|Дата|Время|Спасибо|""" +
        """Скидка|Комиссия|Отправитель|Откуда|Референс|Подытог|Подытоговая|Subtotal|Tax|Cashier|Cash|Change|Payment|Receipt|VAT|""" +
        """Тауар|Кассирі|Қолма-қол|ҚҚС|Төлем)\b|(?:Кассовый\s+чек|Чек|Покупка|Приход|Возврат)\b|""" +
        """(?:Наименование|Наим\.)\s+(?:товара|позиции|количество|цена)|https?://|www\.)""",
    RegexOption.IGNORE_CASE,
)
private val domainLine = Regex("""^\S+\.(?:ru|рф|kz|com|net|org)(?:[/?:#]\S*)?$""", RegexOption.IGNORE_CASE)
private val lineNumber = Regex("""^\d{1,3}[.)]\s+""")
private val labelPrefix = Regex("""^[#*|•:;_!~=\s]+""")
private val ocrSpaces = Regex("""[\p{Zs}\t]+""")
private val hasLetter = Regex("""\p{L}""")
private val realDigit = Regex("[0-9]")
private val quantity = "$DIGIT+(?:\\s*[.,]\\s*$DIGIT{1,6})?"
private val multiplication = Regex(
    "^(?:(.+?)\\s+)?($quantity)\\s*(?:\\(?\\p{L}{1,8}\\.?\\)?\\s*)?[xх×*]\\s*($AMOUNT)\\s*(?:$CURRENCY\\s*)?" +
        "(?:[=]\\s*($AMOUNT)|\\s+($AMOUNT))?\\s*$CURRENCY?$",
    RegexOption.IGNORE_CASE,
)
private val quantityPriceSum = Regex(
    "^(?:([\\p{L}].*?)\\s+)?($quantity)\\s+(?:шт\\.?\\s+|кг\\s+)?($DECIMAL_AMOUNT)\\s*(?:=\\s*|\\s+)($AMOUNT)\\s*$CURRENCY?$",
    RegexOption.IGNORE_CASE,
)
private val namedPrice = Regex(
    "^(.+?)\\s+($DECIMAL_AMOUNT|$INTEGER(?=\\s*$CURRENCY))\\s*$CURRENCY?$",
    RegexOption.IGNORE_CASE,
)
private val printedDate = Regex(
    """(?<!\d)(?:\d{2}\.\d{2}\.(?:\d{4}|\d{2})|\d{4}-\d{2}-\d{2})(?:[ T]+\d{2}:\d{2}(?::\d{2})?)?(?!\d)""",
)
private val receiptDates = mapOf(
    Regex("""\d{2}\.\d{2}\.\d{2}""") to "dd.MM.uu",
    Regex("""\d{2}\.\d{2}\.\d{4}""") to "dd.MM.uuuu",
    Regex("""\d{8}T\d{4}""") to "uuuuMMdd'T'HHmm",
    Regex("""\d{8}T\d{6}""") to "uuuuMMdd'T'HHmmss",
    Regex("""\d{4}-\d{2}-\d{2}""") to "uuuu-MM-dd",
)

internal fun ocrNumber(text: String): BigDecimal? {
    if (!realDigit.containsMatchIn(text) && text.length < 2) return null
    return text.replace(ocrSpaces, "").replace(',', '.')
        .replace(Regex("[OoОо]"), "0").toBigDecimalOrNull()
}

internal fun BigDecimal.toCents(): Long? = try {
    if (signum() < 0 || this > maxMoney) null
    else if (this < halfCent) 0L
    else movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
} catch (_: ArithmeticException) {
    null
}

private val maxMoney = BigDecimal.valueOf(Long.MAX_VALUE, 2)
private val halfCent = BigDecimal("0.005")

internal fun parseReceiptDate(input: String): Long? {
    val text = input.trim().replace(Regex("""[ T]+(?=\d{2}:)"""), "T")
    val day = text.substringBefore('T')
    val time = text.substringAfter('T', "")
    val pattern = receiptDates.entries.firstOrNull { it.key.matches(text) }?.value
        ?: receiptDates.entries.firstOrNull { it.key.matches(day) }?.value?.let { datePattern ->
            val clock = when {
                time.matches(Regex("""\d{2}:\d{2}""")) -> "HH:mm"
                time.matches(Regex("""\d{2}:\d{2}:\d{2}""")) -> "HH:mm:ss"
                time.matches(Regex("""\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?(?:Z|[+-]\d{2}:?\d{2})""")) ->
                    "HH:mm:ss" + (if ('.' in time) ".SSS" else "") + "Z"
                else -> return null
            }
            "$datePattern'T'$clock"
        } ?: return null
    val normalized = if (pattern.endsWith('Z')) {
        text.replace(Regex("""\.(\d{1,3})(?=Z|[+-])""")) { "." + it.groupValues[1].padEnd(3, '0') }
            .replace(Regex("""([+-]\d{2}):(\d{2})$"""), "$1$2")
            .replace(Regex("Z$"), "+0000")
    } else text
    return try {
        val pivot = LocalDateTime.now().minusYears(80)
        val reducedYear = pattern.startsWith("dd.MM.uu") && !pattern.startsWith("dd.MM.uuuu")
        val builder = DateTimeFormatterBuilder()
        if (reducedYear) {
            builder.appendPattern("dd.MM.").appendValueReduced(ChronoField.YEAR, 2, 2, pivot.year)
                .appendPattern(pattern.removePrefix("dd.MM.uu"))
        } else {
            builder.appendPattern(pattern)
        }
        val value = builder.toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT).parse(normalized)
        val parsed = LocalDate.from(value).atTime(value.query(TemporalQueries.localTime()) ?: LocalTime.MIDNIGHT)
        val local = if (reducedYear && parsed.year == pivot.year && parsed < pivot) parsed.plusYears(100) else parsed
        val offset = if (value.isSupported(ChronoField.OFFSET_SECONDS)) ZoneOffset.from(value)
        else ZoneId.systemDefault().rules.getValidOffsets(local).lastOrNull() ?: return null
        local.toInstant(offset).toEpochMilli().takeIf { it > 0 }
    } catch (_: DateTimeException) {
        null
    }
}

// Bank app e-receipts (Kaspi, Halyk, Freedom, Jusan...): status header, one big amount, "label value" rows.
private val bankStatus = Regex(
    "(перевод|платеж|платёж|оплата|покупка|пополнение|аударым|төлем).{0,30}(успешно|совершен|выполнен|проведен|сәтті)" +
        "|перевод получен|поступлени|зачислени",
    RegexOption.IGNORE_CASE,
)
private val incomeStatus = Regex("получен|поступлени|зачислени|түсті", RegexOption.IGNORE_CASE)
private val bankAmount = Regex("^([0-9OoОо][0-9OoОо ]*(?:[.,][0-9]{2})?)\\s*[₸₽FТTт]?\\.?$")
private val bankLabeledAmount = Regex(
    "^(?:Сумма(?:\\s+(?:перевода|платежа|покупки|операции))?|Итого(?:\\s+к\\s+оплате)?|Сомасы)\\s*:?\\s*" +
        "([0-9OoОо][0-9OoОо ]*(?:[.,][0-9]{2})?)\\s*[₸₽FТTт]?\\.?$",
    RegexOption.IGNORE_CASE,
)
private val partyLabels = listOf(
    "получатель", "продавец", "магазин", "компания", "поставщик", "оператор", "услуга", "алушы", "сатушы",
    "тип перевода", "тип платежа", "назначение", // weaker: only when no named counterparty
)
private val kzBankText = Regex("kaspi|halyk|jusan|freedom|астан|алмат|теңге|₸", RegexOption.IGNORE_CASE)

// OCR mixes Latin lookalikes into Cyrillic words ("Tun перевода" = "Тип перевода"); used for label matching only.
private val homoglyphs = mapOf('T' to 'Т', 'u' to 'и', 'n' to 'п', 'a' to 'а', 'o' to 'о', 'e' to 'е', 'p' to 'р',
    'c' to 'с', 'x' to 'х', 'y' to 'у', 'K' to 'К', 'M' to 'М', 'H' to 'Н', 'B' to 'В', 'A' to 'А', 'E' to 'Е',
    'O' to 'О', 'P' to 'Р', 'C' to 'С', 'X' to 'Х')
private fun cyrillic(s: String) = String(CharArray(s.length) { homoglyphs[s[it]] ?: s[it] })

private fun bankKey(s: String) = cyrillic(s.trim().uppercase(Locale.ROOT)).replace(ocrSpaces, " ")

private val bankAliases = mapOf(
    "Kaspi" to listOf("Kaspi.kz", "Kaspi Gold", "Kaspi Bank", "Каспи", "Каспи банк"),
    "Halyk" to listOf("Homebank", "Home Bank", "Halyk Homebank", "Halyk Bank", "Халык", "Халык Банк", "Народный банк", "Народный банк Казахстана"),
    "Freedom" to listOf("Freedom Bank", "Freedom Finance", "Фридом", "Фридом Банк"),
    "Jusan" to listOf("Jusan Bank", "Жусан", "Жусан Банк"),
    "Forte" to listOf("Forte Bank", "ForteBank", "Форте", "Форте Банк"),
    "BCC" to listOf("БЦК", "ЦентрКредит", "Банк ЦентрКредит", "CenterCredit", "Bank CenterCredit"),
    "Home Credit" to listOf("Home Credit Bank", "HomeCredit", "Хоум Кредит", "Хоум Кредит Банк"),
    "Eurasian" to listOf("Eurasian Bank", "Евразийский банк", "Евразийский"),
    "Bereke" to listOf("Bereke Bank", "Береке", "Береке Банк"),
    "RBK" to listOf("Bank RBK", "RBK Bank", "Банк РБК", "РБК"),
    "Altyn" to listOf("Altyn Bank", "AltynBank", "Алтын", "Алтын Банк"),
    "Отбасы" to listOf("Отбасы банк", "Otbasy", "Otbasy Bank"),
    "Сбер" to listOf("Сбербанк", "Sber", "Sberbank"),
    "Т-Банк" to listOf("Т Банк", "T-Bank", "T Bank", "Тинькофф", "Тинькофф Банк", "Tinkoff", "Tinkoff Bank"),
    "ВТБ" to listOf("VTB", "Банк ВТБ", "VTB Bank"),
    "Альфа" to listOf("Альфа-Банк", "Альфа Банк", "Alfa-Bank", "Alfa Bank"),
).flatMap { (bank, aliases) -> (aliases + bank).map { bankKey(it) to bank } }.toMap()

private val bankPattern = Regex(
    """(?<![\p{L}\p{N}])(?:${bankAliases.keys.sortedByDescending(String::length).joinToString("|", transform = Regex::escape)})(?![\p{L}\p{N}])""",
)

internal fun canonicalReceiptBank(value: String): String = bankAliases[bankKey(value)].orEmpty()

private fun banksIn(line: String): List<String> =
    bankPattern.findAll(bankKey(line)).map { bankAliases.getValue(it.value) }.distinct().toList()

private val issuerLabel = Regex(
    """^(?:(?:банк[- ]?)?эмитент|банк (?:карты|плательщика|держателя|клиента)|(?:card )?issuer(?: bank)?)(?!\p{L})\s*[:=\-]?\s*""",
)
private val debitLabel = Regex(
    """^(?:откуда|отправитель|отправлено из|(?:банк|карта|сч[её]т) отправителя|списано с|(?:карта|сч[её]т) списания)(?!\p{L})\s*[:=\-]?\s*""",
)
private val creditLabel = Regex(
    """^(?:куда|зачислено на|получено на|банк получателя|(?:карта|сч[её]т) получателя|на (?:карту|сч[её]т))(?!\p{L})\s*[:=\-]?\s*""",
)
private val payerCardLine = Regex(
    """^(?:номер карты|карта|pan|card(?: number)?|master\s?card|visa|мир)(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)
private val cardMetadata = Regex(
    """(?<!\p{L})(?:терминал|мерчант|номер (?:операции|чека|терминала)|код (?:авторизации|операции)|rrn|terminal|auth(?:orization)?|approval|reference)(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)
private val maskedCard = Regex(
    """(?<![*•●xх×.…])(?:[*•●xх×]++|\.{3,}+|…++)\s*([0-9]{4})(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)
private val wholeCardLast4 = Regex("[0-9]{4}")

internal data class ReceiptCard(val bank: String, val last4: String)

internal fun detectReceiptCard(rawText: String): ReceiptCard = detectReceiptCard(receiptLines(rawText))

private fun detectReceiptCard(lines: List<String>): ReceiptCard {
    val labels = lines.map { cyrillic(it).lowercase(Locale.ROOT) }
    val status = labels.indexOfFirst(bankStatus::containsMatchIn)
    val appReceipt = status >= 0 && lines.none { totalLine.matches(it) }
    val incoming = appReceipt && incomeStatus.containsMatchIn(labels[status])
    val ownLabel = if (incoming) creditLabel else debitLabel
    val otherLabel = if (incoming) debitLabel else creditLabel
    val accountLines = lines.indices.filter { ownLabel.containsMatchIn(labels[it]) }
    val cardLines = lines.indices.filter { index ->
        !otherLabel.containsMatchIn(labels[index]) &&
            (payerCardLine.containsMatchIn(lines[index]) || payerCardLine.containsMatchIn(labels[index]))
    }

    // A terminal's acquiring bank belongs to the merchant. Only an issuer label or the payer's card identifies their bank.
    val issuer = lines.indices.filter { index ->
        issuerLabel.containsMatchIn(labels[index]) || issuerLabel.containsMatchIn(lines[index].lowercase(Locale.ROOT))
    }
    fun labelledBanks(indices: List<Int>): List<String> = indices.flatMap { index ->
        val own = lines[index]
        banksIn(own).ifEmpty { listOfNotNull(lines.getOrNull(index + 1)?.let(::canonicalReceiptBank)?.takeIf(String::isNotEmpty)) }
    }.distinct()

    val headerBank = if (appReceipt) (lines.take(status) +
        lines[status].take(bankStatus.find(labels[status])?.range?.first ?: 0)).mapNotNull { line ->
        // Other fields can name the counterparty or acquirer, even on an app receipt.
        canonicalReceiptBank(line).ifEmpty {
            val header = line.replaceFirst(Regex("""^(?:Квитанция|Чек)\s+""", RegexOption.IGNORE_CASE), "")
            canonicalReceiptBank(header)
        }.takeIf(String::isNotEmpty)
    }.distinct() else emptyList()
    val bank = sequenceOf(labelledBanks(accountLines), labelledBanks(issuer), labelledBanks(cardLines), headerBank)
        .firstOrNull(List<String>::isNotEmpty)?.singleOrNull().orEmpty()

    fun last4(indices: List<Int>): List<String> = indices.mapNotNull { index ->
        val line = lines[index]
        val end = listOfNotNull(cardMetadata.find(line)?.range?.first, cardMetadata.find(labels[index])?.range?.first).minOrNull()
        if (end != null) maskedCard.find(line.take(end))?.groupValues?.get(1)
        else maskedCard.find(line)?.groupValues?.get(1)
            ?: lines.getOrNull(index + 1)?.let { maskedCard.matchEntire(it)?.groupValues?.get(1) }
    }.distinct()
    val standalone = lines.mapIndexedNotNull { index, line ->
        val previous = labels.getOrNull(index - 1).orEmpty()
        val originalPrevious = lines.getOrNull(index - 1).orEmpty()
        if (otherLabel.containsMatchIn(previous) || cardMetadata.containsMatchIn(previous) ||
            cardMetadata.containsMatchIn(originalPrevious)) null
        else maskedCard.matchEntire(line)?.groupValues?.get(1)
    }.distinct()
    val last4 = sequenceOf(last4(accountLines), last4(cardLines), standalone)
        .firstOrNull(List<String>::isNotEmpty)?.singleOrNull().orEmpty()
    return ReceiptCard(bank, last4)
}

internal fun validReceiptCardLast4(value: String): String = value.takeIf(wholeCardLast4::matches).orEmpty()

private fun receiptLines(rawText: String) =
    rawText.lineSequence().map { it.replace(ocrSpaces, " ").trim() }.filter(String::isNotEmpty).toList()

private fun parseBankReceipt(lines: List<String>, result: ParsedReceipt): ParsedReceipt? {
    val statusIndex = lines.indexOfFirst { bankStatus.containsMatchIn(cyrillic(it)) }
    if (statusIndex < 0 || lines.any { totalLine.matchEntire(it) != null }) return null // fiscal receipts have ИТОГО
    val amount = lines.drop(statusIndex + 1).take(4).firstNotNullOfOrNull { bankAmount.matchEntire(it)?.groupValues?.get(1) }
        ?: lines.firstNotNullOfOrNull { bankLabeledAmount.matchEntire(cyrillic(it))?.groupValues?.get(1) }
        ?: return null
    val cents = ocrNumber(amount)?.toCents()?.takeIf { it > 0 } ?: return null

    val values = mutableMapOf<String, String>()
    for ((i, line) in lines.withIndex()) {
        val lower = cyrillic(line).lowercase()
        val label = partyLabels.firstOrNull { lower.startsWith(it) } ?: continue
        var value = line.substring(label.length).trim(' ', ':')
        // A wrapped value continues on the next line, which then starts in lower case ("Перевод" / "клиенту Kaspi").
        val next = lines.getOrNull(i + 1)
        if (value.isNotEmpty() && next != null && next.first().isLowerCase()) value += " " + next
        // Masked names (black boxes) come out as "|" or 2-3 junk letters.
        if (value.count(Char::isLetter) >= 4 && label !in values) values[label] = value
    }
    val status = lines[statusIndex]
    val party = partyLabels.firstNotNullOfOrNull { values[it] } ?: status
    result.merchant = party
    result.items.add(ParsedReceipt.Item(party, sumCents = cents))
    result.totalCents = cents
    result.dateMillis = lines.firstNotNullOfOrNull { printedDate.find(it)?.value?.let(::parseReceiptDate) } ?: 0L
    result.isIncome = incomeStatus.containsMatchIn(cyrillic(status))
    if (result.currency.isEmpty() && kzBankText.containsMatchIn(result.rawText)) result.currency = "KZT"
    return result
}

internal fun parseLocalReceipt(rawText: String): ParsedReceipt {
    val lines = receiptLines(rawText)
    val hasCurrency = { pattern: String -> Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(rawText) }
    val card = detectReceiptCard(lines)
    val result = ParsedReceipt(rawText = rawText, currency = when {
        hasCurrency("""₸|\b(KZT|тенге|тг)\b""") -> "KZT"
        hasCurrency("""₽|\b(RUB|руб)\b""") -> "RUB"
        else -> ""
    }, bank = card.bank, cardLast4 = card.last4)
    parseBankReceipt(lines, result)?.let { return it }
    val merchantIndex = lines.indexOfFirst {
        merchantLine.containsMatchIn(it) && !isService(it.trimStart('|', '*', ' '))
    }
    var pendingName: String? = null
    var pendingTotal = false
    var fiscalTotal: Long? = null
    var slip: Long? = null
    var qrTotal: Long? = null
    var qrDate: Long? = null

    for ((index, rawLine) in lines.withIndex()) {
        if (rawLine.startsWith("QR:", ignoreCase = true)) {
            val params = fiscalParams(rawLine.substringAfter(':'))
            qrTotal = params.firstValue("s", "sum", "total", "amount")?.let(::ocrNumber)?.toCents() ?: qrTotal
            qrDate = params.firstValue("t", "date", "datetime", "receiptdate")?.let(::parseReceiptDate) ?: qrDate
            continue
        }
        val line = labelPrefix.replaceFirst(rawLine, "").trimEnd('|', '*', ' ')
        val date = printedDate.find(line)?.value?.let(::parseReceiptDate)
        if (date != null && result.dateMillis == 0L) result.dateMillis = date
        val slipMatch = slipTotal.matchEntire(line)
        if (slipMatch != null) {
            slip = slip ?: ocrNumber(slipMatch.groupValues[1])?.toCents()
            pendingName = null
            continue
        }
        val total = totalLine.matchEntire(line)
        if (total != null) {
            // OCR often reads the decimal point as "_" or "/": "4199_00".
            val amount = total.groupValues[1].replace(Regex("(?<=[0-9])[_/](?=[0-9OoОо])"), ".")
            fiscalTotal = amountOnly.matchEntire(amount)?.groupValues?.get(1)
                ?.let(::ocrNumber)?.toCents() ?: fiscalTotal
            pendingTotal = total.groupValues[1].isBlank()
            pendingName = null
            continue
        }
        if (pendingTotal) {
            val value = amountOnly.matchEntire(line)?.groupValues?.get(1)?.let(::ocrNumber)?.toCents()
            pendingTotal = false
            if (value != null) {
                fiscalTotal = value
                continue
            }
        }
        if (index == merchantIndex) {
            result.merchant = line
            pendingName = null
            continue
        }
        // After the fiscal total only payment / tax / address lines follow (БЕЗНАЛИЧНЫМИ, НДС, ФП).
        if (isService(line) || date != null || fiscalTotal != null) {
            pendingName = null
            continue
        }
        val itemLine = lineNumber.replaceFirst(line, "")
        val item = parseItem(itemLine, pendingName)
        if (item != null && item.sumCents > 0) {
            result.items.add(item)
            pendingName = null
        } else if (hasLetter.containsMatchIn(itemLine) && ocrNumber(itemLine) == null) {
            if (merchantIndex == -1 && result.merchant.isEmpty()) result.merchant = itemLine
            pendingName = itemLine
        } else {
            pendingName = null
        }
    }
    result.dateMillis = qrDate ?: result.dateMillis
    // Misread "ИТОГ К ОПЛАТЕ" / "БЕЗНАЛИЧНЫМИ" rows repeat the total: two or more such "items" are not goods.
    val printedTotal = qrTotal ?: fiscalTotal ?: slip
    if (printedTotal != null && result.items.count { it.sumCents == printedTotal } >= 2 &&
        result.itemsSum() > printedTotal
    ) result.items.removeAll { it.sumCents == printedTotal }
    val itemsSum = result.itemsSum()
    // One misread digit in the total (0 -> 9) is likelier than every item line being wrong.
    val total = fiscalTotal?.takeUnless { result.items.size >= 2 && oneDigitOff(it, itemsSum) }
    result.totalCents = qrTotal ?: total ?: slip ?: itemsSum
    result.warning = when {
        qrTotal == null && fiscalTotal == null && slip == null ->
            "Итог чека не найден, сумма посчитана по позициям. Проверьте её."
        result.items.isNotEmpty() && abs(itemsSum - result.totalCents) * 100 > result.totalCents ->
            "Позиции не сходятся с итогом: часть строк распознана неуверенно. Проверьте позиции."
        result.items.isEmpty() ->
            "Товары не распознаны, сохранён только итог. Проверьте сумму или добавьте товары вручную."
        else -> ""
    }.let { if (it.isEmpty()) it else "$it Для плохих фото включите ИИ через API в настройках." }
    if (result.items.isEmpty() && result.totalCents > 0) {
        result.items.add(ParsedReceipt.Item(result.merchant.ifBlank { "Покупка" }, sumCents = result.totalCents))
    }
    return result
}

private fun oneDigitOff(a: Long, b: Long): Boolean {
    val x = a.toString()
    val y = b.toString()
    return x.length == y.length && x.indices.count { x[it] != y[it] } == 1
}

private fun isService(line: String): Boolean =
    serviceLine.containsMatchIn(line) || domainLine.matches(line) || line.startsWith("QR:", ignoreCase = true)

private fun parseItem(line: String, pendingName: String?): ParsedReceipt.Item? {
    val row = multiplication.matchEntire(line) ?: quantityPriceSum.matchEntire(line)
    if (row != null) {
        val name = row.groupValues[1].ifBlank { pendingName.orEmpty() }.takeIf(String::isNotBlank) ?: return null
        val qty = ocrNumber(row.groupValues[2]) ?: return null
        val price = ocrNumber(row.groupValues[3]) ?: return null
        val printedSum = row.groupValues.drop(4).firstOrNull(String::isNotBlank)
        val sum = if (printedSum == null) qty * price else ocrNumber(printedSum) ?: return null
        val cents = sum.toCents() ?: return null
        // OCR misreads the quantity (1 -> 4) more often than both price and printed sum: trust sum / price.
        // Only when sum / price is an exact quantity; otherwise the price itself was misread.
        val exactQty = if (price.signum() > 0) sum.divide(price, 3, RoundingMode.HALF_UP) else null
        val realQty = if (printedSum != null && exactQty != null && (qty * price).compareTo(sum) != 0 &&
            (exactQty * price).compareTo(sum) == 0
        ) exactQty else qty
        return ParsedReceipt.Item(name, realQty.toDouble().takeIf { it.isFinite() && it > 0 } ?: 1.0, cents)
    }
    val named = namedPrice.matchEntire(line)
    val name = named?.groupValues?.get(1) ?: pendingName ?: return null
    if (!hasLetter.containsMatchIn(name) || ocrNumber(name) != null) return null
    val amount = named?.groupValues?.get(2) ?: amountOnly.matchEntire(line)?.groupValues?.get(1) ?: return null
    // 9+ digits without a decimal mark is an id (card mask, RRN, terminal), not a price.
    if (amount.count(Char::isDigit) >= 9 && amount.none { it == '.' || it == ',' }) return null
    val cents = ocrNumber(amount)?.toCents() ?: return null
    return ParsedReceipt.Item(name, sumCents = cents)
}

private fun fiscalParams(payload: String): Map<String, String> =
    payload.substringAfter('?').substringBefore('#').split('&', ';').mapNotNull { pair ->
        val parts = pair.trim().split('=', limit = 2)
        if (parts.size != 2) return@mapNotNull null
        try {
            parts[0].lowercase(Locale.ROOT) to URLDecoder.decode(parts[1], "UTF-8")
        } catch (_: IllegalArgumentException) {
            null
        }
    }.toMap()

private fun Map<String, String>.firstValue(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { get(it) }
