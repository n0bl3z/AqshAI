package app.receiptai.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import app.receiptai.data.Backup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/** Debug builds only: replaces all data with `files/demo.json` (a normal JSON backup). */
class DemoSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = File(context.filesDir, "demo.json")
                val n = Backup.importJson(context, Uri.fromFile(file))
                Log.i("DemoSeed", "imported $n records")
            } catch (e: Exception) {
                Log.e("DemoSeed", "import failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}
