package app.receiptai.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * CONTRACT (round 4, Codex): interactive month picker opened by tapping the month title.
 * Calls onPick with the chosen month (the caller closes the sheet), onDismiss when closed without a choice.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
fun MonthPickerSheet(selected: YearMonth, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit) {
    var year by rememberSaveable(selected.year) { mutableIntStateOf(selected.year) }
    val current = YearMonth.now()
    val motion = MaterialTheme.motionScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { year-- }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Предыдущий год")
                }
                AnimatedContent(
                    targetState = year,
                    transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                    label = "Год",
                ) { displayedYear ->
                    Text(displayedYear.toString(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = { year++ }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Следующий год")
                }
            }
            AnimatedContent(
                targetState = year,
                transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "Месяцы",
            ) { displayedYear ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Month.entries.chunked(3).forEach { months ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            months.forEach { month ->
                                val value = YearMonth.of(displayedYear, month)
                                MonthCell(value, value == selected, value == current, Modifier.weight(1f), onPick)
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { onPick(current) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Этот месяц")
            }
        }
    }
}

private val russian = Locale.forLanguageTag("ru")

@Composable
private fun MonthCell(value: YearMonth, picked: Boolean, current: Boolean, modifier: Modifier, onPick: (YearMonth) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = value.month.getDisplayName(TextStyle.FULL_STANDALONE, russian).replaceFirstChar { it.titlecase(russian) }
    Surface(
        onClick = { onPick(value) },
        modifier = modifier.semantics {
            contentDescription = if (current) "$name ${value.year}, текущий месяц" else "$name ${value.year}"
            selected = picked
        },
        shape = MaterialTheme.shapes.medium,
        color = if (picked) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (picked) colors.onPrimaryContainer else colors.onSurface,
        border = if (current) BorderStroke(1.dp, colors.primary) else null,
    ) {
        Box(
            Modifier.heightIn(min = 48.dp).padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                value.month.getDisplayName(TextStyle.SHORT_STANDALONE, russian).replaceFirstChar { it.titlecase(russian) },
                modifier = Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}
