package app.receiptai.input

import android.content.Context
import android.net.Uri

/** CONTRACT (stub, implemented by the input/UI worker). Switches to Dispatchers.IO itself. */
object TextExtractor {
    class Result(
        val text: String,       // OCR/plain text; decoded QR payloads appended as lines "QR:<payload>"
        val jpeg: ByteArray?,   // downscaled (<=1280px) JPEG of the photo / first PDF page, null for text docs
    )

    /** Handles image/(any), application/pdf (PdfRenderer), text/plain, text/html (e-receipts from mail). */
    suspend fun extract(c: Context, uri: Uri, mime: String?): Result = TODO("input worker")
}
