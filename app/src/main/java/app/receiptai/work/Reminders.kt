package app.receiptai.work

import android.content.Context

/**
 * CONTRACT (round 5, Codex): background work on WorkManager.
 * schedule: idempotent (unique periodic work, KEEP); call on every app start and after reminder settings change.
 * The daily worker books due [app.receiptai.data.Recurring] rows (receipt or income, then advances nextDateMillis),
 * notifies the day before a payment, sends budget alerts (80% / 100% of a category limit, once per category per month)
 * and the optional evening reminder (Prefs.REMIND_DAILY / REMIND_HOUR).
 */
object Reminders {
    fun schedule(c: Context) {
        TODO("round 5: Codex")
    }

    /** Books every due recurring payment now (also called by the UI after adding one dated today). Returns how many were booked. */
    suspend fun bookDue(c: Context): Int = TODO("round 5: Codex")
}
