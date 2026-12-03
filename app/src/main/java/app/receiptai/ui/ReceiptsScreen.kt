package app.receiptai.ui

import androidx.compose.runtime.Composable

/**
 * CONTRACT (round 4, Codex): every saved receipt and manual expense as a gallery, newest first.
 * dataVersion changes whenever data changes (reload); onOpenReceipt opens the receipt editor.
 */
@Composable
fun ReceiptsScreen(dataVersion: Long, onOpenReceipt: (Long) -> Unit, onBack: () -> Unit) {
    TODO("round 4: Codex")
}
