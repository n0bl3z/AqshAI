package app.receiptai.input

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.text.HtmlCompat
import androidx.exifinterface.media.ExifInterface
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.EnumMap
import java.util.Locale

/** CONTRACT: receipt input extractor (image OCR + QR, PDF OCR + QR, plain/HTML e-receipts). */
object TextExtractor {
    class Result(
        val text: String,       // OCR/plain text; decoded QR payloads appended as lines "QR:<payload>"
        val jpeg: ByteArray?,   // downscaled (<=1280px) JPEG of the photo / first PDF page, null for text docs
    )

    private const val MAX_OCR_SIDE = 2000
    private const val MIN_OCR_SIDE = 1600
    private const val MAX_JPEG_SIDE = 1280
    private const val MAX_PDF_PAGES = 5
    private const val MAX_TEXT_BYTES = 512 * 1024
    private const val TESS_LANG = "rus+eng"
    private val TESS_FILES = arrayOf("rus.traineddata", "eng.traineddata")

    private val tessLock = Any()
    private var tessApi: TessBaseAPI? = null

    /** Handles image/(any), application/pdf (PdfRenderer), text/plain, text/html (e-receipts from mail). */
    suspend fun extract(c: Context, uri: Uri, mime: String?): Result = withContext(Dispatchers.IO) {
        val appCtx = c.applicationContext
        val resolvedMime = resolveMime(appCtx, uri, mime)
        when {
            resolvedMime == "application/pdf" -> extractPdf(appCtx, uri)
            resolvedMime.startsWith("text/") -> extractTextDoc(appCtx, uri, resolvedMime)
            else -> extractImage(appCtx, uri)
        }
    }

    private fun resolveMime(c: Context, uri: Uri, mime: String?): String {
        val cleaned = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        if (!cleaned.isNullOrEmpty() && cleaned != "*/*" && cleaned != "application/octet-stream") {
            return cleaned
        }
        val fromResolver = runCatching { c.contentResolver.getType(uri) }.getOrNull()
            ?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        if (!fromResolver.isNullOrEmpty() && fromResolver != "*/*" && fromResolver != "application/octet-stream") {
            return fromResolver
        }
        val path = (uri.lastPathSegment ?: uri.toString()).lowercase(Locale.ROOT)
        return when {
            path.endsWith(".pdf") -> "application/pdf"
            path.endsWith(".html") || path.endsWith(".htm") -> "text/html"
            path.endsWith(".txt") || path.endsWith(".csv") || path.endsWith(".eml") -> "text/plain"
            else -> "image/*"
        }
    }

    private fun extractTextDoc(c: Context, uri: Uri, mime: String): Result {
        val raw = c.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (total < MAX_TEXT_BYTES) {
                val n = input.read(chunk, 0, minOf(chunk.size, MAX_TEXT_BYTES - total))
                if (n <= 0) break
                buf.write(chunk, 0, n)
                total += n
            }
            buf.toString(Charsets.UTF_8.name())
        } ?: ""

        val isHtml = mime.contains("html") ||
            raw.contains("<html", ignoreCase = true) ||
            raw.contains("<!doctype html", ignoreCase = true) ||
            raw.contains("</body>", ignoreCase = true)

        val plain = if (isHtml) {
            HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        } else {
            raw
        }

        val normalized = plain
            .replace("\u00A0", " ")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

        return Result(text = normalized, jpeg = null)
    }

    private fun extractPdf(c: Context, uri: Uri): Result {
        var tempFile: File? = null
        val pfd: ParcelFileDescriptor = runCatching {
            c.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull() ?: run {
            val tmp = File.createTempFile("pdf_ocr_", ".pdf", c.cacheDir)
            tempFile = tmp
            c.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            } ?: error("Не удалось открыть PDF")
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        val textParts = StringBuilder()
        val qrPayloads = LinkedHashSet<String>()
        var firstPageJpeg: ByteArray? = null

        try {
            val renderer = PdfRenderer(pfd)
            try {
                val pages = minOf(renderer.pageCount, MAX_PDF_PAGES)
                for (i in 0 until pages) {
                    val page = renderer.openPage(i)
                    try {
                        val rawW = (page.width * 2).coerceAtLeast(1)
                        val rawH = (page.height * 2).coerceAtLeast(1)
                        val scale = minOf(1f, MAX_OCR_SIDE.toFloat() / maxOf(rawW, rawH).toFloat())
                        val w = (rawW * scale).toInt().coerceAtLeast(1)
                        val h = (rawH * scale).toInt().coerceAtLeast(1)

                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        var gray: Bitmap? = null
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            if (i == 0) {
                                firstPageJpeg = encodeDownscaledJpeg(bmp)
                            }
                            decodeQrCodes(bmp).forEach { qrPayloads.add(it) }

                            gray = toGrayscale(bmp)
                            val pageText = recognizeText(c, gray).trim()
                            if (pageText.isNotEmpty()) {
                                if (textParts.isNotEmpty()) textParts.append('\n')
                                textParts.append(pageText)
                            }
                        } finally {
                            gray?.recycle()
                            bmp.recycle()
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        } finally {
            runCatching { pfd.close() }
            tempFile?.delete()
        }

        return Result(
            text = appendQrLines(textParts.toString(), qrPayloads),
            jpeg = firstPageJpeg,
        )
    }

    private fun extractImage(c: Context, uri: Uri): Result {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Не удалось открыть изображение")

        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) error("Повреждённое изображение")

        var sample = 1
        val maxDim = maxOf(srcW, srcH)
        while (maxDim / (sample * 2) >= MAX_OCR_SIDE) {
            sample *= 2
        }
        // Keep peak allocation safe on 1 GB phones if still very large
        if (maxDim / sample > 2600) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp: Bitmap = c.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: error("Не удалось декодировать изображение")

        try {
            // Downscale precisely if still > MAX_OCR_SIDE
            val curMax = maxOf(bmp.width, bmp.height)
            if (curMax > MAX_OCR_SIDE) {
                val ratio = MAX_OCR_SIDE.toFloat() / curMax.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== bmp) {
                    bmp.recycle()
                    bmp = scaled
                }
            }

            // Small images (screenshots, web pictures) have ~7px letters; Tesseract needs ~20px+. Upscale up to 4x.
            val small = maxOf(bmp.width, bmp.height)
            if (small < MIN_OCR_SIDE) {
                val k = minOf(4f, MAX_OCR_SIDE.toFloat() / small)
                val up = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
                if (up !== bmp) {
                    bmp.recycle()
                    bmp = up
                }
            }

            // Apply EXIF orientation
            val orientation = runCatching {
                c.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            val rotated = applyExifOrientation(bmp, orientation)
            if (rotated !== bmp) {
                bmp.recycle()
                bmp = rotated
            }

            val jpeg = encodeDownscaledJpeg(bmp)
            val qrPayloads = decodeQrCodes(bmp)

            val gray = toGrayscale(bmp)
            val ocrText = try {
                recognizeText(c, gray).trim()
            } finally {
                gray.recycle()
            }

            return Result(
                text = appendQrLines(ocrText, qrPayloads),
                jpeg = jpeg,
            )
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                m.setRotate(180f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.setRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.setRotate(-90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> return src
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun toGrayscale(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun encodeDownscaledJpeg(src: Bitmap): ByteArray {
        val maxDim = maxOf(src.width, src.height)
        val target = if (maxDim > MAX_JPEG_SIDE) {
            val ratio = MAX_JPEG_SIDE.toFloat() / maxDim.toFloat()
            Bitmap.createScaledBitmap(
                src,
                (src.width * ratio).toInt().coerceAtLeast(1),
                (src.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            src
        }
        return try {
            ByteArrayOutputStream().use { out ->
                target.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }
        } finally {
            if (target !== src) target.recycle()
        }
    }

    private fun decodeQrCodes(src: Bitmap): Set<String> {
        val found = LinkedHashSet<String>()
        // Downscale slightly for QR if huge to keep int[] allocation modest on low-RAM phones
        val qrBmp = if (maxOf(src.width, src.height) > 1600) {
            val ratio = 1600f / maxOf(src.width, src.height).toFloat()
            Bitmap.createScaledBitmap(
                src,
                (src.width * ratio).toInt().coerceAtLeast(1),
                (src.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            src
        }

        try {
            tryDecodeQrBitmap(qrBmp)?.let { found.add(it) }
            // Fiscal receipts often have a small QR at the bottom of a tall strip; retry bottom half if missed
            if (found.isEmpty() && qrBmp.height > qrBmp.width * 1.25f) {
                val cropY = (qrBmp.height * 0.55f).toInt()
                val cropH = qrBmp.height - cropY
                if (cropH > 64) {
                    val bottom = Bitmap.createBitmap(qrBmp, 0, cropY, qrBmp.width, cropH)
                    try {
                        tryDecodeQrBitmap(bottom)?.let { found.add(it) }
                    } finally {
                        bottom.recycle()
                    }
                }
            }
        } finally {
            if (qrBmp !== src) qrBmp.recycle()
        }
        return found
    }

    private fun tryDecodeQrBitmap(bmp: Bitmap): String? {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
            put(DecodeHintType.TRY_HARDER, true)
            put(DecodeHintType.CHARACTER_SET, "UTF-8")
        }
        val reader = QRCodeReader()
        runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it.trim() }

        reader.reset()
        return runCatching {
            reader.decode(BinaryBitmap(GlobalHistogramBinarizer(source)), hints).text
        }.getOrNull()?.takeIf { it.isNotBlank() }?.trim()
    }

    private fun appendQrLines(baseText: String, qrPayloads: Set<String>): String {
        if (qrPayloads.isEmpty()) return baseText
        val sb = StringBuilder(baseText)
        for (qr in qrPayloads) {
            val cleanQr = qr.replace('\r', ' ').replace('\n', ' ').trim()
            if (cleanQr.isEmpty()) continue
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append("QR:").append(cleanQr)
        }
        return sb.toString()
    }

    // A total keyword with a number, or a line that is just an amount ("10 000 ₸").
    private val hasAmount = Regex(
        "(ИТОГ|К\\s+ОПЛАТЕ|СУММА|БАРЛЫҒЫ|ЖИЫНЫ|TOTAL)[^\\n\\d]{0,25}\\d|^\\s*\\d[\\d ]{2,}([.,]\\d{2})?\\s*[₸FТTт₽]?\\s*$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
    )

    /**
     * Single-block mode reads paper receipts best, but skips the big amount of app screenshots (Kaspi, banks).
     * Only when no amount was read, retry with automatic layout: costs a second pass only in that case.
     */
    private fun recognizeText(c: Context, bitmap: Bitmap): String = synchronized(tessLock) {
        val api = getOrInitTess(c)
        try {
            api.setImage(bitmap)
            val block = api.utF8Text.orEmpty()
            if (hasAmount.containsMatchIn(block)) return block
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            val auto = api.utF8Text.orEmpty()
            if (hasAmount.containsMatchIn(auto)) auto else block
        } finally {
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            api.clear()
        }
    }

    private fun getOrInitTess(c: Context): TessBaseAPI {
        tessApi?.let { return it }
        ensureTessData(c)
        val api = TessBaseAPI()
        val ok = api.init(c.filesDir.absolutePath, TESS_LANG)
        if (!ok) {
            api.recycle()
            error("Не удалось инициализировать OCR (Tesseract)")
        }
        // A receipt is one column of text: AUTO layout analysis splits it and drops item and total lines.
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
        tessApi = api
        return api
    }

    private fun ensureTessData(c: Context) {
        val dir = File(c.filesDir, "tessdata")
        if (!dir.exists()) dir.mkdirs()
        for (name in TESS_FILES) {
            val target = File(dir, name)
            if (target.exists() && target.length() > 0L) continue
            val tmp = File(dir, "$name.tmp")
            c.assets.open("tessdata/$name").use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
