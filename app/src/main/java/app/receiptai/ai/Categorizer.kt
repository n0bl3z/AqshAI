package app.receiptai.ai

import java.util.Locale
import kotlin.math.ln

internal const val OTHER_CATEGORY = "Прочее"
internal const val SAVINGS_CATEGORY = "Накопления"

private val keywordStems = linkedMapOf(
    "Продукты" to "продукт магазин рынок супермаркет молок хлеб батон кефир сыр яйц яблок банан сахар круп рис куриц мяс овощ фрукт макарон мука йогурт майонез творог сүт нан жұмыртқа ірімшік айран күріш азық milk bread cheese egg apple banana grocer supermarket market flour butter",
    "Кафе и рестораны" to "кофе чай обед ужин завтрак перекус столов пицц бургер суши капучин латте эспрессо шаурм ресторан кафе асхана мейрамхана түскі таңғы pizza burger sushi coffee cafe restaurant lunch dinner breakfast tea snack takeaway starbucks wolt glovo",
    "Транспорт" to "транспорт автобус метро проезд поезд трамвай көлік bus metro train transit",
    "Такси" to "такси taxi indrive uber maxim",
    "Здоровье и аптека" to "аптек лекарств таблетк парацетам витам ибупроф клиник стоматолог дәріхан дәрі емхана pharma medicine clinic dental",
    "Одежда и обувь" to "одежд обув кроссов футболк джинс куртк носки платье киім аяқкиім шұлық shoes sneaker shirt jeans jacket clothing",
    "Дом и быт" to "мебел салфет моющ порошок посуд швабр полотен жиһаз ыдыс жуғыш detergent furniture towel",
    "Электроника" to "ноутбук телевиз смартфон наушник зарядник процессор клавиат монитор электроник телефонда қуаттағыш құлаққап laptop headphones keyboard smartphone charger",
    "Связь и интернет" to "связь интернет тариф абонент баланс байланыс internet telecom broadband",
    "Развлечения" to "кино театр аттракцион концерт кинотеатр ойын concert cinema theater steam",
    "Красота" to "шампун маникюр помад космет парфюм крем стрижк сусабын иіссу shampoo lipstick perfume haircut beauty",
    "Дети" to "подгуз игруш коляск пелен жөргек ойыншық diaper stroller toy",
    "Животные" to "корм зоомаг ветеринар аквариум питомц жем жануар pet vet aquarium",
    "Подарки" to "подар сувенир букет цветы сыйлық гүл gift souvenir flower",
    "Коммунальные платежи" to "коммун электрич водоснаб отоплен газоснаб квартплат суықжылу жылу electricity utilities heating",
    "Переводы" to "перевод аударым transfer",
    "Образование" to "учебник учебн канцтовар обуч тетрад курс оқулық дәптер сабақ textbook education tuition course",
    "Подписки" to "подписк netflix spotify subscription жазылым",
    "Путешествия" to "путешеств отпуск авиабилет отел гостиниц туризм саяхат сапар travel hotel flight",
    "Спорт" to "спорт фитнес тренажер бассейн gym fitness workout жүзу",
    "Авто" to "автомоб бензин заправ дизел парков шиномонтаж автосервис осаго жанармай тұрақ fuel petrol parking car",
    "Кредиты и долги" to "кредит ипотек долг рассроч займ loan mortgage debt несие қарыз",
    "Налоги и сборы" to "налог пошлин штраф tax customs салық айыппұл",
).mapValues { (_, words) -> words.split(' ') }

private const val OTHER_INCOME = "Прочие доходы"
private val incomeStems = linkedMapOf(
    "Зарплата" to "зарплат оклад аванс преми жалақы еңбекақы salary wage payroll",
    "Подработка" to "подработ фриланс гонорар самозанят freelance fee gig",
    "Переводы" to "перевод аударым transfer",
    "Кэшбэк и бонусы" to "кэшб кешб бонус cashback reward сыйақы",
    "Проценты и вклады" to "процент вклад депозит interest deposit",
    "Подарки" to "подар сыйлық gift",
    "Продажа вещей" to "продаж продал барахолк сатыл resale sold",
).mapValues { (_, words) -> words.split(' ') }

private val aliases = mapOf(
    "Продукты" to listOf("Еда дома", "Бакалея"),
    "Кафе и рестораны" to listOf("Еда вне дома", "Общепит", "Доставка еды"),
    "Транспорт" to listOf("Общественный транспорт", "Поездки"),
    "Дом и быт" to listOf("Для дома", "Бытовые расходы"),
    "Здоровье и аптека" to listOf("Медицина", "Здоровье"),
    "Авто" to listOf("Машина", "Личный транспорт"),
    "Коммунальные платежи" to listOf("ЖКХ", "Коммуналка"),
    "Кредиты и долги" to listOf("Выплаты по долгам"),
    "Прочее" to listOf("Другое"),
    "Зарплата" to listOf("Работа", "Основная работа"),
    "Подработка" to listOf("Дополнительный заработок"),
    "Прочие доходы" to listOf("Другие доходы"),
)

internal fun categoryTaxonomy(isIncome: Boolean): Set<String> =
    if (isIncome) incomeStems.keys + OTHER_INCOME else keywordStems.keys + OTHER_CATEGORY

internal fun validatedCategory(answer: String, existing: List<String>, isIncome: Boolean): String? {
    val normalized = normalizedCategory(answer)
    existing.firstOrNull { normalizedCategory(it) == normalized }?.let { return it }
    val group = categoryTaxonomy(isIncome).firstOrNull { normalizedCategory(it) == normalized }
    return group?.let { existingGroup(it, existing, isIncome) }
}

private fun normalizedCategory(name: String) = name.trim().lowercase(Locale.ROOT).replace('ё', 'е')

private fun existingGroup(group: String, existing: List<String>, isIncome: Boolean): String =
    existing.firstOrNull { normalizedCategory(it) == normalizedCategory(group) }
        ?: existing.firstOrNull { name ->
            aliases[group].orEmpty().any { normalizedCategory(it) == normalizedCategory(name) } ||
                keywordCategory(words(name), isIncome) == group
        } ?: group

private val merchantHints = linkedMapOf(
    "Такси" to listOf("яндекс go", "yandex go", "indrive", "uber", "такси"),
    "Кафе и рестораны" to listOf("glovo", "wolt", "донер", "starbucks", "dodo"),
    "Продукты" to listOf("magnum", "магнум", "small", "галмарт", "galmart", "пятерочка", "перекресток", "арбуз"),
    "Здоровье и аптека" to listOf("аптека", "дәріхана", "europharma", "apteka"),
    "Электроника" to listOf("technodom", "технодом", "sulpak", "сулпак"),
    "Связь и интернет" to listOf("beeline", "билайн", "tele2", "tele 2", "activ", "kcell"),
    "Дом и быт" to listOf("kaspi магазин", "магазин kaspi", "kaspi shop"),
)

private val tokenPattern = Regex("""\p{L}{2,}""")

// Units and packaging appear on every receipt line; learning them would pull all items into one category.
private val stopWords = setOf(
    "шт", "кг", "гр", "мл", "уп", "пак", "упак", "штук", "литр", "кор", "бут", "дана", "pcs", "kg", "ml", "pc",
)

internal fun words(name: String): List<String> = tokenPattern.findAll(name.lowercase(Locale.ROOT).replace('ё', 'е'))
    .map { it.value }.filter { it !in stopWords }.distinct().take(32).toList()

internal fun keywordCategory(tokens: List<String>, isIncome: Boolean = false): String? {
    if (!isIncome) {
        val text = tokens.joinToString(" ")
        if ("яндекс плюс" in text || "yandex plus" in text) return "Подписки"
        if ("доставка еды" in text || "food delivery" in text) return "Кафе и рестораны"
    }
    val stemsByCategory = if (isIncome) incomeStems else keywordStems
    return stemsByCategory.mapValues { (_, stems) ->
        tokens.sumOf { token -> stems.filter(token::startsWith).maxOfOrNull(String::length) ?: 0 }
    }.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key
}

private val categoryStopWords = setOf("для", "это", "прочее", "мое")

internal data class TokenEvidence(val category: String, val token: String, val count: Long, val correction: Boolean = false)

internal class Categorizer(evidence: List<TokenEvidence> = emptyList()) {
    private val corrections = WordModel(evidence.filter(TokenEvidence::correction))
    private val saved = WordModel(evidence.filterNot(TokenEvidence::correction))

    fun category(name: String, merchant: String): String = suggest(name, false, emptyList(), merchant)

    fun suggest(name: String, isIncome: Boolean, existing: List<String>, merchant: String = ""): String {
        val tokens = words(name)
        val incomeLabels = if (isIncome) categoryTaxonomy(true) + existing else emptySet()
        fun eligible(label: String) = !isIncome || label in incomeLabels
        fun group(label: String) = existingGroup(label, existing, isIncome)

        corrections.classify(tokens, ::eligible)?.let { return group(it) }

        // Seed keywords beat evidence from saved receipts: those were mostly guessed by this same model.
        keywordCategory(tokens, isIncome)?.let { return group(it) }
        saved.classify(tokens, ::eligible)?.let { return group(it) }

        existing.firstOrNull { category ->
            words(category).any { part ->
                part !in categoryStopWords && tokens.any { token ->
                    token == part || token.commonPrefixWith(part).length >= maxOf(4, maxOf(token.length, part.length) - 2)
                }
            }
        }?.let { return it }

        if (!isIncome) {
            val merchantWords = " " + words(merchant).joinToString(" ") + " "
            merchantHints.entries.firstOrNull { (_, hints) -> hints.any { " $it " in merchantWords } }
                ?.key?.let { return group(it) }
        }
        return group(if (isIncome) OTHER_INCOME else OTHER_CATEGORY)
    }
}

private class WordModel(evidence: List<TokenEvidence>) {
    private val vocabulary = evidence.mapTo(mutableSetOf(), TokenEvidence::token)
    private val counts = evidence.groupBy(TokenEvidence::category).mapValues { (_, rows) ->
        rows.associate { it.token to it.count }
    }
    private val denominators = counts.mapValues { (_, tokens) ->
        tokens.values.sumOf(Long::toDouble) + vocabulary.size + 1.0
    }

    fun classify(tokens: List<String>, eligible: (String) -> Boolean): String? {
        val known = tokens.filter(vocabulary::contains)
        return counts.entries.asSequence()
            .filter { (category, countsByToken) -> eligible(category) && known.any(countsByToken::containsKey) }
            .maxByOrNull { (category, countsByToken) ->
                // Smoothed multinomial likelihood with a uniform category prior.
                known.sumOf { token ->
                    ln(((countsByToken[token] ?: 0L) + 1.0) / denominators.getValue(category))
                }
            }?.key
    }
}
