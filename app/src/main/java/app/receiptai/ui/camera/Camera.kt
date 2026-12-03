package app.receiptai.ui.camera

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/**
 * CONTRACT: in-app receipt scanner. Launch with `registerForActivityResult(ScanReceipt())`.
 * Result: a JPEG in filesDir/photos (the caller owns it), or null if the user backed out.
 */
class ScanReceipt : ActivityResultContract<Unit, File?>() {
    override fun createIntent(context: Context, input: Unit) = Intent(context, CameraActivity::class.java)

    override fun parseResult(resultCode: Int, intent: Intent?): File? =
        intent?.getStringExtra(CameraActivity.EXTRA_PHOTO_PATH)
            ?.takeIf { resultCode == Activity.RESULT_OK }?.let(::File)?.takeIf { it.length() > 0 }
}

/** Stub: the camera worker builds the CameraX screen. */
class CameraActivity : AppCompatActivity() {
    companion object { const val EXTRA_PHOTO_PATH = "photo_path" }
}
