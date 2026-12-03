package app.receiptai.ui

import androidx.compose.runtime.Composable
import java.time.YearMonth

/**
 * CONTRACT (round 4, Codex): interactive month picker opened by tapping the month title.
 * Calls onPick with the chosen month (the caller closes the sheet), onDismiss when closed without a choice.
 */
@Composable
fun MonthPickerSheet(selected: YearMonth, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit) {
    TODO("round 4: Codex")
}
