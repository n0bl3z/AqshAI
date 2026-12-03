package app.receiptai.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import app.receiptai.ui.theme.ReceiptAITheme
import app.receiptai.work.Reminders

class MainActivity : ComponentActivity() {

    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.schedule(applicationContext)

        if (savedInstanceState == null) {
            val sharing = intent?.action == Intent.ACTION_SEND
            handleIncomingIntent(intent)
            if (!sharing) appViewModel.checkPendingDraft()
        }

        setContent {
            ReceiptAITheme {
                ReceiptApp(appViewModel = appViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val mime = intent.type
        val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        // Clear action so configuration change does not re-trigger processing
        intent.action = null

        when {
            streamUri != null -> appViewModel.processSharedStream(streamUri, mime)
            !sharedText.isNullOrBlank() -> appViewModel.processSharedText(sharedText, mime)
        }
    }
}
