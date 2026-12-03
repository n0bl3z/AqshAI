package app.receiptai.ui

import android.animation.ValueAnimator
import android.app.DatePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.core.ParsedReceipt
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.data.Income
import app.receiptai.data.Source
import app.receiptai.databinding.DialogIncomeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
            items.put(JSONObject().put("name", i.name).put("qty", i.qty).put("sum", i.sumCents).put("category", i.category))
        }
        val json = JSONObject().put("merchant", r.merchant).put("date", r.dateMillis).put("total", r.totalCents)
            .put("currency", r.currency).put("raw", r.rawText).put("warning", r.warning).put("items", items)
            .put("source", source).put("fileUri", fileUri ?: JSONObject.NULL)
        val tmp = File(c.filesDir, "draft.json.tmp")
        tmp.writeText(json.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file(c))) { tmp.copyTo(file(c), overwrite = true); tmp.delete() }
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
            ParsedReceipt(j.optString("merchant"), j.optLong("date"), j.optLong("total"), j.optString("currency"),
                j.optString("raw"), items, j.optString("warning")),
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

    suspend fun loadPreviewBitmap(c: Context, uriString: String?, maxSide: Int = 1024): Bitmap? =
        withContext(Dispatchers.IO) {
            if (uriString.isNullOrBlank()) return@withContext null
            val uri = Uri.parse(uriString)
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
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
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

object Formatters {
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
        val idx = abs(name.lowercase(Locale.ROOT).hashCode()) % CATEGORY_COLORS.size
        return CATEGORY_COLORS[idx]
    }

    fun monthTitle(year: Int, month0: Int): String {
        val m = month0.coerceIn(0, 11)
        return "${MONTHS_RU[m]} $year"
    }

    fun monthRange(year: Int, month0: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month0)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val from = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        return from to cal.timeInMillis
    }

    fun formatDate(millis: Long): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(ts))
    }

    fun formatShortDate(millis: Long): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return SimpleDateFormat("d MMM", Locale("ru")).format(Date(ts)).trimEnd('.')
    }

    fun formatTime(millis: Long): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return SimpleDateFormat("HH:mm", Locale("ru")).format(Date(ts))
    }

    fun merchantInitial(merchant: String): String {
        val ch = merchant.trim().firstOrNull { it.isLetterOrDigit() } ?: '?'
        return ch.uppercaseChar().toString()
    }

    fun softTint(color: Int, alpha: Int = 34): Int = ColorUtils.setAlphaComponent(color, alpha)

    /** Ensures category text/initials maintain readable contrast on both light and dark cards. */
    fun readableCategoryTextColor(c: Context, color: Int): Int {
        val isNight = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val lum = ColorUtils.calculateLuminance(color)
        return when {
            isNight && lum < 0.25 -> ColorUtils.blendARGB(color, Color.WHITE, 0.45f)
            !isNight && lum > 0.45 -> ColorUtils.blendARGB(color, Color.BLACK, 0.35f)
            else -> color
        }
    }

    fun tintRoundedBg(view: View, color: Int, radiusDp: Float) {
        val radiusPx = radiusDp * view.resources.displayMetrics.density
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
        }
    }

    fun areAnimationsEnabled(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            runCatching {
                Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
            }.getOrDefault(true)
        }

    fun animateSubtleTextChange(view: View) {
        if (!areAnimationsEnabled(view.context)) return
        view.animate().cancel()
        view.alpha = 0.35f
        view.translationY = 4f * view.resources.displayMetrics.density
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .start()
    }

    fun defaultCurrency(c: Context): String {
        val v = Prefs.get(c).getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty().trim()
        return if (v.isEmpty()) Prefs.DEF_CURRENCY else v
    }

    fun formatMoney(cents: Long, currency: String): String {
        val symbols = DecimalFormatSymbols(Locale("ru")).apply {
            groupingSeparator = ' '
            decimalSeparator = ','
        }
        val pattern = if (abs(cents) % 100L == 0L) "#,##0" else "#,##0.00"
        val num = DecimalFormat(pattern, symbols).format(cents / 100.0)
        val cur = currency.trim()
        return if (cur.isEmpty()) num else "$num $cur"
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

    fun tintDot(view: View, color: Int) {
        val bg = view.background?.mutate()
        if (bg is GradientDrawable) {
            bg.setColor(color)
            view.background = bg
        } else {
            view.setBackgroundColor(color)
        }
    }

    fun showAddIncomeDialog(activity: AppCompatActivity, defaultDateMillis: Long, onSaved: () -> Unit) {
        val b = DialogIncomeBinding.inflate(LayoutInflater.from(activity))
        var selectedDate = defaultDateMillis
        b.btnIncomeDate.text = formatDate(selectedDate)
        b.btnIncomeDate.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = selectedDate }
            DatePickerDialog(
                activity,
                { _, y, m, d ->
                    cal.set(y, m, d)
                    selectedDate = cal.timeInMillis
                    b.btnIncomeDate.text = formatDate(selectedDate)
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH),
            ).show()
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.dialog_income_title)
            .setView(b.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val cents = parseCents(b.inputIncomeAmount.text?.toString())
                if (cents <= 0L) {
                    b.inputIncomeAmount.error = activity.getString(R.string.error_amount_positive)
                    return@setOnClickListener
                }
                val note = b.inputIncomeNote.text?.toString().orEmpty().trim()
                activity.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        AppDatabase.get(activity).dao().insert(
                            Income(dateMillis = selectedDate, amountCents = cents, note = note)
                        )
                    }
                    Toast.makeText(activity, R.string.toast_income_saved, Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    onSaved()
                }
            }
        }
        dialog.show()
    }
}
