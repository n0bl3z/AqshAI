package app.receiptai.core

import android.content.Context
import android.content.SharedPreferences

/** CONTRACT: output of the AI layer, input of the review screen. Money is always in minor units (cents/tiyn). */
data class ParsedReceipt(
    var merchant: String = "",
    var dateMillis: Long = 0,      // 0 = unknown, UI uses "now"
    var totalCents: Long = 0,      // 0 = unknown, UI uses itemsSum()
    var currency: String = "",     // ISO code, "" = Prefs default
    var rawText: String = "",
    val items: MutableList<Item> = mutableListOf(),
    var warning: String = "",      // shown to the user once, e.g. "API failed, parsed locally"
    var isIncome: Boolean = false, // incoming bank transfer: save as Income, not as a receipt
    var bank: String = "",         // bank/app that issued the receipt ("Kaspi", "Halyk"), "" = unknown
    var cardLast4: String = "",    // last 4 digits of the card on a terminal slip, "" = unknown
    var accountId: Long = 0,       // Account.id to book it on, 0 = the default "Общий счёт"
) {
    data class Item(
        var name: String = "",
        var qty: Double = 1.0,
        var sumCents: Long = 0,    // line total
        var category: String = "", // category NAME; may not exist yet -> Repo auto-creates it
    )

    fun itemsSum(): Long = items.sumOf { it.sumCents }
}

/** CONTRACT: settings keys shared by the Settings screen and the AI layer. */
object Prefs {
    const val AI_MODE = "ai_mode"       // MODE_LOCAL | MODE_API
    const val MODE_LOCAL = "local"
    const val MODE_API = "api"
    const val API_URL = "api_url"       // OpenAI-compatible base URL: https://api.openai.com/v1, http://192.168.1.5:11434/v1 (Ollama)...
    const val API_KEY = "api_key"
    const val API_MODEL = "api_model"
    const val API_VISION = "api_vision" // Boolean: send the receipt image to the model
    const val CURRENCY = "currency"     // default ISO code
    const val REMIND_DAILY = "remind_daily"   // Boolean: evening reminder to log the day's expenses
    const val REMIND_HOUR = "remind_hour"     // Int 0..23, default DEF_REMIND_HOUR
    const val BUDGET_ALERTS = "budget_alerts" // Boolean: notify at 80% and 100% of a category limit (default true)
    const val DEF_REMIND_HOUR = 21

    const val DEF_API_URL = "https://api.openai.com/v1"
    const val DEF_API_MODEL = "gpt-4o-mini"
    const val DEF_CURRENCY = "KZT"

    fun get(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("receiptai", Context.MODE_PRIVATE)
}
