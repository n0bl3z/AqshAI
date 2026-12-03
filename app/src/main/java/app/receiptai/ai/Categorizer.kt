package app.receiptai.ai

import java.util.Locale
import kotlin.math.ln

internal const val OTHER_CATEGORY = "Прочее"
internal const val SAVINGS_CATEGORY = "Накопления"

private val keywordStems = linkedMapOf(
    "Продукты" to "молок хлеб батон кефир сыр яйц яблок банан сахар круп рис куриц мяс овощ фрукт макарон мука йогурт майонез творог сүт нан жұмыртқа ірімшік айран күріш азық milk bread cheese egg apple banana grocery flour butter",
    "Кафе и рестораны" to "пицц бургер суши капучин латте эспрессо шаурм кофейн ресторан кафе асхана мейрамхана pizza burger sushi coffee cafe restaurant",
    "Транспорт" to "бензин заправ дизел парков автобус метро проезд поезд билет жанармай тұрақ көлік fuel petrol parking bus metro train",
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
    "Переводы" to "перевод аударым",
    "Образование" to "учебник учебн канцтовар обуч тетрад курс оқулық дәптер сабақ textbook education tuition course",
).mapValues { (_, words) -> words.split(' ') }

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

internal fun keywordCategory(tokens: List<String>): String? = keywordStems.mapValues { (_, stems) ->
    tokens.sumOf { token -> stems.filter(token::startsWith).maxOfOrNull(String::length) ?: 0 }
}.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key

internal data class TokenEvidence(val category: String, val token: String, val count: Long, val correction: Boolean = false)

internal class Categorizer(evidence: List<TokenEvidence> = emptyList()) {
    private val corrections = WordModel(evidence.filter(TokenEvidence::correction))
    private val saved = WordModel(evidence.filterNot(TokenEvidence::correction))

    fun category(name: String, merchant: String): String {
        val tokens = words(name)
        corrections.classify(tokens)?.let { return it }

        // Seed keywords beat evidence from saved receipts: those were mostly guessed by this same model.
        keywordCategory(tokens)?.let { return it }
        saved.classify(tokens)?.let { return it }

        val merchantWords = " " + words(merchant).joinToString(" ") + " "
        return merchantHints.entries.firstOrNull { (_, hints) -> hints.any { " $it " in merchantWords } }
            ?.key ?: OTHER_CATEGORY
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

    fun classify(tokens: List<String>): String? {
        val known = tokens.filter(vocabulary::contains)
        return counts.entries.asSequence()
            .filter { (_, countsByToken) -> known.any(countsByToken::containsKey) }
            .maxByOrNull { (category, countsByToken) ->
                // Smoothed multinomial likelihood with a uniform category prior.
                known.sumOf { token ->
                    ln(((countsByToken[token] ?: 0L) + 1.0) / denominators.getValue(category))
                }
            }?.key
    }
}
