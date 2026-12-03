package app.receiptai.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.receiptai.R
import app.receiptai.ai.categoryNames
import app.receiptai.core.ParsedReceipt
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.data.Income
import app.receiptai.data.Period
import app.receiptai.data.Repo
import app.receiptai.data.Source
import app.receiptai.data.categorizer
import app.receiptai.ui.MainActivity
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * CONTRACT (round 5, Codex): background work on WorkManager.
 * schedule: idempotent (unique periodic work, KEEP); call on every app start and after reminder settings change.
 * The daily worker books due [app.receiptai.data.Recurring] rows (receipt or income, then advances nextDateMillis),
 * notifies the day before a payment, sends budget alerts (80% / 100% of a category limit, once per category per month)
 * and the optional evening reminder (Prefs.REMIND_DAILY / REMIND_HOUR).
 */
object Reminders {
    fun schedule(c: Context) {
        val now = ZonedDateTime.now()
        val work = WorkManager.getInstance(c)
        val morning = now.toLocalDate().atTime(8, 0).atZone(now.zone)
        val nextMorning = if (now < morning) morning else morning.plusDays(1)
        work.enqueueUniquePeriodicWork(
            "receiptai-daily", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyReceiptWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, nextMorning)).build(),
        )
        work.enqueueUniqueWork("receiptai-check-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<DailyReceiptWorker>().build())
        scheduleEvening(c, now, replace = true)
    }

    /** Books every due recurring payment now (also called by the UI after adding one dated today). Returns how many were booked. */
    suspend fun bookDue(c: Context): Int = withContext(Dispatchers.IO) {
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val startOfToday = today.boundary(now.zone)
        val endOfToday = today.plusDays(1).boundary(now.zone)
        val db = AppDatabase.get(c)
        val dao = db.dao()
        var booked = 0
        for (candidate in dao.dueRecurring(endOfToday)) {
            booked += db.withTransaction {
                val current = dao.recurringById(candidate.id) ?: return@withTransaction 0
                val cutoff = if (current.autoBook) endOfToday else startOfToday
                if (!current.active || current.nextDateMillis <= 0 || current.nextDateMillis >= cutoff) return@withTransaction 0
                val firstDate = Instant.ofEpochMilli(current.nextDateMillis).atZone(now.zone)
                val anchor = current.anchorDay.takeIf { it in 1..31 } ?: firstDate.dayOfMonth
                val category = if (!current.autoBook || current.category.isNotBlank()) current.category
                    else dao.categorizer().suggest(current.name, current.isIncome, dao.categoryNames(current.isIncome))
                var due = firstDate
                var count = 0
                while (due.toInstant().toEpochMilli() < cutoff) {
                    val dateMillis = due.toInstant().toEpochMilli()
                    if (current.autoBook) {
                        if (current.isIncome) {
                            dao.insert(Income(
                                dateMillis = dateMillis, amountCents = current.amountCents, note = current.name, category = category,
                                accountId = current.accountId,
                            ))
                        } else {
                            val receipt = ParsedReceipt(
                                merchant = current.name, dateMillis = dateMillis, totalCents = current.amountCents, currency = current.currency,
                                items = mutableListOf(ParsedReceipt.Item(current.name, 1.0, current.amountCents, category)),
                                accountId = current.accountId,
                            )
                            Repo.saveReceipt(c, receipt, Source.MANUAL, null)
                        }
                        count++
                    }
                    due = nextRecurringDate(due, current.period, anchor)
                }
                dao.update(current.copy(nextDateMillis = due.toInstant().toEpochMilli(), anchorDay = anchor))
                count
            }
        }
        booked
    }
}

internal fun nextRecurringDate(current: ZonedDateTime, period: String, anchor: Int): ZonedDateTime {
    if (period == Period.WEEK) return current.plusWeeks(1)
    val next = YearMonth.from(current).plusMonths(if (period == Period.YEAR) 12 else 1)
    return next.atDay(minOf(anchor, next.lengthOfMonth())).atTime(current.toLocalTime()).atZone(current.zone)
}

private fun LocalDate.boundary(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()

class DailyReceiptWorker(c: Context, params: WorkerParameters) : CoroutineWorker(c, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Reminders.bookDue(applicationContext)
            val now = ZonedDateTime.now()
            scheduleEvening(applicationContext, now, replace = false)
            notifyUpcoming(applicationContext, now)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

private fun scheduleEvening(c: Context, now: ZonedDateTime, replace: Boolean) {
    val prefs = Prefs.get(c)
    val date = now.toLocalDate()
    val work = WorkManager.getInstance(c)
    val name = "receiptai-evening-$date"
    if (!prefs.getBoolean(Prefs.REMIND_DAILY, false)) {
        if (replace) work.cancelUniqueWork(name)
        return
    }
    if (prefs.getString("evening_notice", null) == date.toString()) return
    val hour = prefs.getInt(Prefs.REMIND_HOUR, Prefs.DEF_REMIND_HOUR).coerceIn(0, 23)
    val target = date.atTime(hour, 0).atZone(now.zone)
    val delay = Duration.between(now, target).coerceAtLeast(Duration.ZERO)
    val request = OneTimeWorkRequestBuilder<EveningReceiptWorker>()
        .setInitialDelay(delay)
        .setInputData(workDataOf("date" to date.toString()))
        .build()
    work.enqueueUniqueWork(name, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
}

class EveningReceiptWorker(c: Context, params: WorkerParameters) : CoroutineWorker(c, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        val prefs = Prefs.get(c)
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val day = today.toString()
        if (inputData.getString("date") != day || !prefs.getBoolean(Prefs.REMIND_DAILY, false) ||
            now.hour < prefs.getInt(Prefs.REMIND_HOUR, Prefs.DEF_REMIND_HOUR).coerceIn(0, 23)) {
            return@withContext Result.success()
        }
        try {
            val dao = AppDatabase.get(c).dao()
            val from = today.boundary(now.zone)
            val to = today.plusDays(1).boundary(now.zone)
            if (dao.receipts(from, to).isEmpty() && dao.incomes(from, to).isEmpty()) {
                postOnce(c, "evening_notice", day, "Запишите расходы", "Сегодня ещё нет записей. Добавьте чек или расход.")
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

private suspend fun notifyUpcoming(c: Context, now: ZonedDateTime) {
    if (!notificationsAllowed(c)) return
    val dao = AppDatabase.get(c).dao()
    val tomorrow = now.toLocalDate().plusDays(1)
    val tomorrowStart = tomorrow.boundary(now.zone)
    dao.dueRecurring(tomorrow.plusDays(1).boundary(now.zone))
        .filter { it.remind && it.nextDateMillis >= tomorrowStart }
        .forEach { postOnce(c, "payment_notice_${it.id}", tomorrow.toString(), "Платёж завтра", it.name) }

    val prefs = Prefs.get(c)
    if (!prefs.getBoolean(Prefs.BUDGET_ALERTS, true)) return
    val month = YearMonth.from(now)
    val from = month.atDay(1).boundary(now.zone)
    val to = month.plusMonths(1).atDay(1).boundary(now.zone)
    for (category in dao.spentByCategory(from, to)) {
        val limit = category.limitCents
        if (limit <= 0) continue
        val key = "budget_notice_${category.categoryId}"
        val stamp = month.toString()
        if (category.sumCents >= limit) {
            if (postOnce(c, "${key}_100", stamp, "Лимит достигнут", category.name)) {
                prefs.edit().putString("${key}_80", stamp).apply()
            }
        } else if (category.sumCents >= limit - limit / 5 && prefs.getString("${key}_100", null) != stamp) {
            postOnce(c, "${key}_80", stamp, "Использовано 80% лимита", category.name)
        }
    }
}

private fun notificationsAllowed(c: Context) = Build.VERSION.SDK_INT < 33 ||
    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private val notificationLock = Any()

private fun postOnce(c: Context, key: String, stamp: String, title: String, text: String): Boolean =
    synchronized(notificationLock) {
        if (!notificationsAllowed(c)) return@synchronized false
        val prefs = Prefs.get(c)
        if (prefs.getString(key, null) == stamp) return@synchronized false
        val manager = c.getSystemService(NotificationManager::class.java)
        val channel = "receiptai-reminders"
        try {
            if (!manager.areNotificationsEnabled()) return@synchronized false
            manager.createNotificationChannel(NotificationChannel(channel, "Напоминания ReceiptAI", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return@synchronized false
            val intent = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(c, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(key, 0, notification)
            prefs.edit().putString(key, stamp).apply()
            true
        } catch (_: SecurityException) {
            false
        }
    }
