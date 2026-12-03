package app.receiptai.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import app.receiptai.R
import app.receiptai.core.ParsedReceipt
import app.receiptai.core.Prefs
import app.receiptai.data.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Unsaved new receipt kept on disk: survives rotation, process death and an app restart. */
object DraftStore {
    class Draft(val receipt: ParsedReceipt, val source: String, val fileUri: String?)

    private fun file(c: Context) = File(c.filesDir, "draft.json")

    fun exists(c: Context): Boolean = file(c).exists()

    fun save(c: Context, r: ParsedReceipt, source: String, fileUri: String?) {
        val items = JSONArray()
        for (i in r.items) {
            items.put(
                JSONObject()
                    .put("name", i.name)
                    .put("qty", i.qty)
                    .put("sum", i.sumCents)
                    .put("category", i.category),
            )
        }
        val json = JSONObject()
            .put("merchant", r.merchant)
            .put("date", r.dateMillis)
            .put("total", r.totalCents)
            .put("currency", r.currency)
            .put("raw", r.rawText)
            .put("warning", r.warning)
            .put("isIncome", r.isIncome)
            .put("bank", r.bank)
            .put("cardLast4", r.cardLast4)
            .put("accountId", r.accountId)
            .put("items", items)
            .put("source", source)
            .put("fileUri", fileUri ?: JSONObject.NULL)
        val tmp = File(c.filesDir, "draft.json.tmp")
        tmp.writeText(json.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file(c))) {
            tmp.copyTo(file(c), overwrite = true)
            tmp.delete()
        }
    }

    /** null when there is no draft or it is unreadable (a broken draft must not crash the app). */
    fun load(c: Context): Draft? = try {
        val j = JSONObject(file(c).readText(Charsets.UTF_8))
        val arr = j.getJSONArray("items")
        val items = MutableList(arr.length()) {
            val o = arr.getJSONObject(it)
            ParsedReceipt.Item(o.optString("name"), o.optDouble("qty", 1.0), o.optLong("sum"), o.optString("category"))
        }
        Draft(
            ParsedReceipt(
                merchant = j.optString("merchant"),
                dateMillis = j.optLong("date"),
                totalCents = j.optLong("total"),
                currency = j.optString("currency"),
                rawText = j.optString("raw"),
                items = items,
                warning = j.optString("warning"),
                isIncome = j.optBoolean("isIncome", false),
                bank = j.optString("bank"),
                cardLast4 = j.optString("cardLast4"),
                accountId = j.optLong("accountId", 0L),
            ),
            j.optString("source", Source.MANUAL),
            if (j.isNull("fileUri")) null else j.optString("fileUri"),
        )
    } catch (_: Exception) {
        null
    }

    fun clear(c: Context) {
        file(c).delete()
    }
}

object ReceiptFiles {
    /** Deletes a receipt file only if it lives in our own filesDir (never a user's original). */
    fun deleteOwned(c: Context, uri: String?) {
        val path = uri?.let(Uri::parse)?.takeIf { it.scheme == "file" }?.path ?: return
        val file = File(path)
        if (file.canonicalPath.startsWith(c.filesDir.canonicalPath + File.separator)) file.delete()
    }

    suspend fun copyToReceipts(c: Context, uri: Uri, mime: String?): Uri = withContext(Dispatchers.IO) {
        val dir = File(c.filesDir, "receipts").apply { mkdirs() }
        val ext = guessExtension(c, uri, mime)
        val dest = File(dir, "receipt_${System.currentTimeMillis()}.$ext")
        c.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: error(c.getString(R.string.error_open_file))
        Uri.fromFile(dest)
    }

    suspend fun saveTextToReceipts(c: Context, text: String, mime: String?): Uri = withContext(Dispatchers.IO) {
        val dir = File(c.filesDir, "receipts").apply { mkdirs() }
        val ext = if (mime?.contains("html", ignoreCase = true) == true) "html" else "txt"
        val dest = File(dir, "share_${System.currentTimeMillis()}.$ext")
        dest.writeText(text, Charsets.UTF_8)
        Uri.fromFile(dest)
    }

    fun isPdfUri(c: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = uriString.toUri()
        val pathLower = (uri.lastPathSegment ?: uriString).lowercase(Locale.ROOT)
        val mime = runCatching { c.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        return mime == "application/pdf" || pathLower.endsWith(".pdf")
    }

    fun isImageUri(c: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = uriString.toUri()
        val pathLower = (uri.lastPathSegment ?: uriString).lowercase(Locale.ROOT)
        val mime = runCatching { c.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        if (mime.startsWith("text/") || pathLower.endsWith(".txt") || pathLower.endsWith(".html") || pathLower.endsWith(".htm")) {
            return false
        }
        if (isPdfUri(c, uriString)) return false
        return mime.startsWith("image/") ||
            pathLower.endsWith(".jpg") || pathLower.endsWith(".jpeg") ||
            pathLower.endsWith(".png") || pathLower.endsWith(".webp") ||
            uri.scheme == "file"
    }

    /** Kept for PDF rendering (PdfRenderer) and unmerged CameraActivity compatibility. */
    suspend fun loadPreviewBitmap(c: Context, uriString: String?, maxSide: Int = 1024): Bitmap? =
        withContext(Dispatchers.IO) {
            if (uriString.isNullOrBlank()) return@withContext null
            val uri = uriString.toUri()
            val pathLower = (uri.lastPathSegment ?: uriString).lowercase(Locale.ROOT)
            val mime = runCatching { c.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase(Locale.ROOT)
            if (mime.startsWith("text/") || pathLower.endsWith(".txt") || pathLower.endsWith(".html") || pathLower.endsWith(".htm")) {
                return@withContext null
            }
            if (mime == "application/pdf" || pathLower.endsWith(".pdf")) {
                return@withContext renderPdfPreview(c, uri, maxSide)
            }
            decodeImagePreview(c, uri, maxSide)
        }

    private fun decodeImagePreview(c: Context, uri: Uri, maxSide: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = c.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val orientation = runCatching {
                c.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
                else -> return bmp
            }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rotated !== bmp) bmp.recycle()
            rotated
        }.getOrNull()
    }

    private fun renderPdfPreview(c: Context, uri: Uri, maxSide: Int): Bitmap? {
        return runCatching {
            val pfd: ParcelFileDescriptor = c.contentResolver.openFileDescriptor(uri, "r") ?: return null
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    if (renderer.pageCount <= 0) return null
                    val page = renderer.openPage(0)
                    try {
                        val scale = minOf(2f, maxSide.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1).toFloat())
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = createBitmap(w, h)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        page.close()
                    }
                } finally {
                    renderer.close()
                }
            } finally {
                pfd.close()
            }
        }.getOrNull()
    }

    private fun guessExtension(c: Context, uri: Uri, mime: String?): String {
        val m = (mime ?: runCatching { c.contentResolver.getType(uri) }.getOrNull()).orEmpty().lowercase(Locale.ROOT)
        return when {
            m.contains("pdf") -> "pdf"
            m.contains("html") -> "html"
            m.startsWith("text/") -> "txt"
            m.contains("png") -> "png"
            m.contains("webp") -> "webp"
            m.startsWith("image/") -> "jpg"
            else -> {
                val seg = uri.lastPathSegment.orEmpty().lowercase(Locale.ROOT)
                when {
                    seg.endsWith(".pdf") -> "pdf"
                    seg.endsWith(".html") || seg.endsWith(".htm") -> "html"
                    seg.endsWith(".txt") -> "txt"
                    seg.endsWith(".png") -> "png"
                    else -> "jpg"
                }
            }
        }
    }
}

/** Modern java.time + DecimalFormat formatting helpers (no Calendar / SimpleDateFormat). */
object Formatters {
    private val RU_LOCALE: Locale = Locale.forLanguageTag("ru")
    private val DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE)
    private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", RU_LOCALE)
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", RU_LOCALE)

    private val MONTHS_RU = arrayOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
    )

    val CATEGORY_COLORS = intArrayOf(
        0xFFE53935.toInt(), // red
        0xFFD81B60.toInt(), // pink
        0xFF8E24AA.toInt(), // purple
        0xFF3949AB.toInt(), // indigo
        0xFF1E88E5.toInt(), // blue
        0xFF00ACC1.toInt(), // cyan
        0xFF00897B.toInt(), // teal
        0xFF43A047.toInt(), // green
        0xFFC0CA33.toInt(), // lime
        0xFFFB8C00.toInt(), // orange
        0xFF6D4C41.toInt(), // brown
        0xFF757575.toInt(), // grey
    )

    fun pickColorForName(name: String): Int {
        if (name.equals("Переводы", ignoreCase = true)) return 0xFF00897B.toInt()
        val idx = abs(name.lowercase(Locale.ROOT).hashCode()) % CATEGORY_COLORS.size
        return CATEGORY_COLORS[idx]
    }

    fun monthTitle(ym: YearMonth): String = "${MONTHS_RU[ym.monthValue - 1]} ${ym.year}"

    fun monthRange(ym: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val from = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }

    fun defaultDateInMonth(ym: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Long {
        val nowYm = YearMonth.now(zone)
        return if (ym == nowYm) {
            System.currentTimeMillis()
        } else {
            ym.atDay(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        }
    }

    fun dayOfMonth(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
        Instant.ofEpochMilli(millis).atZone(zone).dayOfMonth

    fun formatDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().format(DATE_FMT)
    }

    fun formatShortDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().format(SHORT_DATE_FMT).trimEnd('.')
    }

    fun formatTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return Instant.ofEpochMilli(ts).atZone(zone).toLocalTime().format(TIME_FMT)
    }

    fun localDateFromMillis(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(if (millis > 0L) millis else System.currentTimeMillis()).atZone(zone).toLocalDate()

    fun defaultCurrency(c: Context): String {
        val v = Prefs.get(c).getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().trim()
        return if (v.isEmpty()) Prefs.DEF_CURRENCY else v
    }

    fun currencySymbol(currency: String): String = when (currency.trim().uppercase(Locale.ROOT)) {
        "KZT" -> "₸"
        "RUB" -> "₽"
        "USD" -> "$"
        "EUR" -> "€"
        "UAH" -> "₴"
        "GBP" -> "£"
        "TRY" -> "₺"
        else -> currency.trim().uppercase(Locale.ROOT)
    }

    /** Returns (formattedNumber, displayCurrencySymbol) for rich multi-weight MoneyText rendering. */
    fun splitMoneyParts(cents: Long, currency: String, showPlus: Boolean = false): Pair<String, String> {
        val symbols = DecimalFormatSymbols(RU_LOCALE).apply {
            groupingSeparator = ' '
            decimalSeparator = ','
        }
        val pattern = if (abs(cents) % 100L == 0L) "#,##0" else "#,##0.00"
        val rawNum = DecimalFormat(pattern, symbols).format(cents / 100.0)
        val num = if (showPlus && cents > 0L) "+$rawNum" else rawNum
        return num to currencySymbol(currency)
    }

    fun formatMoney(cents: Long, currency: String): String {
        val (num, cur) = splitMoneyParts(cents, currency)
        return if (cur.isEmpty()) num else "$num $cur"
    }

    fun formatCompactMoney(amount: Double): String {
        val symbols = DecimalFormatSymbols(RU_LOCALE).apply {
            groupingSeparator = ' '
            decimalSeparator = ','
        }
        return when {
            abs(amount) >= 1_000_000 -> DecimalFormat("#,##0.#", symbols).format(amount / 1_000_000) + "M"
            abs(amount) >= 1_000 -> DecimalFormat("#,##0.#", symbols).format(amount / 1_000) + "k"
            else -> DecimalFormat("#,##0", symbols).format(amount)
        }
    }

    fun formatCentsForInput(cents: Long, emptyIfZero: Boolean = false): String {
        if (cents == 0L && emptyIfZero) return ""
        return if (abs(cents) % 100L == 0L) {
            (cents / 100L).toString()
        } else {
            String.format(Locale.US, "%.2f", cents / 100.0)
        }
    }

    fun parseCents(text: String?): Long {
        val cleaned = text.orEmpty()
            .replace("\u00A0", "")
            .replace(" ", "")
            .replace(',', '.')
            .trim()
        if (cleaned.isEmpty()) return 0L
        val v = cleaned.toDoubleOrNull() ?: return 0L
        return (v * 100.0).roundToLong()
    }

    fun formatQtyForInput(qty: Double): String {
        val rounded = qty.roundToLong()
        return if (abs(qty - rounded) < 1e-6) rounded.toString() else String.format(Locale.US, "%.2f", qty)
    }

    fun merchantInitial(merchant: String): String {
        val ch = merchant.trim().firstOrNull { it.isLetterOrDigit() } ?: '?'
        return ch.uppercaseChar().toString()
    }

    fun readableCategoryColor(colorInt: Int, darkTheme: Boolean): ComposeColor {
        val base = ComposeColor(colorInt)
        val lum = base.luminance()
        return when {
            darkTheme && lum < 0.25f -> lerp(base, ComposeColor.White, 0.45f)
            !darkTheme && lum > 0.45f -> lerp(base, ComposeColor.Black, 0.35f)
            else -> base
        }
    }

    fun isTransferCategory(name: String?): Boolean =
        name?.trim().equals("Переводы", ignoreCase = true)

    fun mergeIncomeCategories(existing: List<String>, defaults: List<String>): List<String> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        for (raw in existing + defaults) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            val key = clean.lowercase(Locale.ROOT)
            if (seen.add(key)) result.add(clean)
        }
        return result
    }
}
