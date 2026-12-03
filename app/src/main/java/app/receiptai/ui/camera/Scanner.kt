package app.receiptai.ui.camera

import androidx.compose.runtime.Composable
import java.io.File

/**
 * CONTRACT: the "Сканировать чек" action for Compose screens.
 * Returns a launcher; calling it opens Google's ML Kit document scanner (edge detection, perspective fix,
 * import from gallery) or, when Play services can't provide it, the in-app CameraX screen (ScanReceipt).
 * onResult gets a JPEG in filesDir/photos owned by the caller, or null if the user backed out.
 */
@Composable
fun rememberReceiptScanner(onResult: (File?) -> Unit): () -> Unit = { TODO("camera worker") }
