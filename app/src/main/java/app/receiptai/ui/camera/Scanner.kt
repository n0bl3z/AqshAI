package app.receiptai.ui.camera

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * CONTRACT: the "Сканировать чек" action for Compose screens.
 * Returns a launcher; calling it opens Google's ML Kit document scanner (edge detection, perspective fix,
 * import from gallery) or, when Play services can't provide it, the in-app CameraX screen (ScanReceipt).
 * onResult gets a JPEG in filesDir/photos owned by the caller, or null if the user backed out.
 */
@Composable
fun rememberReceiptScanner(onResult: (File?) -> Unit): () -> Unit {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val deliver by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    val fallback = rememberLauncherForActivityResult(ScanReceipt()) {
        scanning = false
        deliver(it)
    }
    val document = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        if (result.data?.hasExtra(StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION) == true) {
            fallback.launch(Unit)
        } else if (result.resultCode == Activity.RESULT_CANCELED) {
            scanning = false
            deliver(null)
        } else {
            val page = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.firstOrNull()
            if (result.resultCode != Activity.RESULT_OK || page == null) {
                fallback.launch(Unit)
            } else scope.launch {
                var pending: File? = null
                try {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            newScanFile(context).also { file ->
                                pending = file
                                val bytes = context.contentResolver.openInputStream(page.imageUri)?.use { input ->
                                    file.outputStream().use { output -> input.copyTo(output) }
                                }
                                if (bytes == null || bytes == 0L) throw IOException()
                            }
                        }.getOrNull()
                    }
                    if (saved == null) {
                        fallback.launch(Unit)
                    } else {
                        pending = null
                        scanning = false
                        deliver(saved)
                    }
                } finally {
                    pending?.delete()
                }
            }
        }
    }
    return {
        if (!scanning) {
            scanning = true
            scope.launch {
                val request = activity?.let { runCatching { documentScanner.getStartScanIntent(it) }.getOrNull() }
                val sender = request?.let {
                    withContext(Dispatchers.IO) {
                        runCatching { Tasks.await(it) }.getOrNull()
                    }
                }
                if (sender == null) fallback.launch(Unit)
                else {
                    try {
                        document.launch(IntentSenderRequest.Builder(sender).build())
                    } catch (_: ActivityNotFoundException) {
                        fallback.launch(Unit)
                    } catch (_: SecurityException) {
                        fallback.launch(Unit)
                    }
                }
            }
        }
    }
}

private val documentScanner by lazy {
    GmsDocumentScanning.getClient(GmsDocumentScannerOptions.Builder()
        .setGalleryImportAllowed(true)
        .setPageLimit(1)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .build())
}

internal fun newScanFile(context: Context): File {
    val directory = File(context.filesDir, "photos").apply { mkdirs() }
    val file = File(directory, "scan_${System.currentTimeMillis()}.jpg")
    if (!file.createNewFile()) throw IOException()
    return file
}
