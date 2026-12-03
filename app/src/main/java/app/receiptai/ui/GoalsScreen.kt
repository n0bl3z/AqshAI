package app.receiptai.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.data.AppDatabase
import app.receiptai.data.Goal
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class GoalsUiState(
    val goals: List<Goal> = emptyList(),
    val currency: String = "KZT",
    val snackbarMessage: String? = null,
)

class GoalsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(GoalsUiState())
    val state: StateFlow<GoalsUiState> = _state.asStateFlow()

    fun refresh() {
        val currency = Formatters.defaultCurrency(app)
        viewModelScope.launch {
            val goals = withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().goals()
            }
            _state.update { it.copy(goals = goals, currency = currency) }
        }
    }

    fun saveGoal(
        editingId: Long,
        name: String,
        targetCents: Long,
        savedCents: Long,
        deadlineMillis: Long,
        color: Int,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val goal = Goal(
                id = editingId,
                name = name.trim(),
                targetCents = targetCents.coerceAtLeast(1L),
                savedCents = savedCents.coerceAtLeast(0L),
                deadlineMillis = deadlineMillis.coerceAtLeast(0L),
                color = color,
            )
            withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                if (editingId == 0L) dao.insert(goal) else dao.update(goal)
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_goal_saved)) }
            refresh()
            onDone()
        }
    }

    fun adjustGoalSaved(goal: Goal, deltaCents: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            val updated = goal.copy(savedCents = (goal.savedCents + deltaCents).coerceAtLeast(0L))
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().update(updated)
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_goal_updated)) }
            refresh()
            onDone()
        }
    }

    fun deleteGoal(goal: Goal, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().delete(goal)
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_goal_deleted)) }
            refresh()
            onDone()
        }
    }

    fun consumeSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }
}

internal fun goalMonthlyNeededCents(goal: Goal, today: LocalDate = LocalDate.now()): Long? {
    if (goal.deadlineMillis <= 0L) return null
    val remaining = (goal.targetCents - goal.savedCents).coerceAtLeast(0L)
    if (remaining == 0L) return 0L
    val deadline = Formatters.localDateFromMillis(goal.deadlineMillis)
    val days = ChronoUnit.DAYS.between(today, deadline)
    if (days <= 0L) return null
    val months = (days / 30.4375).coerceAtLeast(1.0)
    // Whole currency units, rounded up so following the advice still reaches the target.
    return kotlin.math.ceil(remaining / months / 100.0).toLong() * 100L
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GoalsScreen(
    dataVersion: Long,
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: GoalsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showEditorSheet by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<Goal?>(null) }
    var adjustTarget by remember { mutableStateOf<Pair<Goal, Boolean>?>(null) } // Goal to isWithdraw
    var goalToDelete by remember { mutableStateOf<Goal?>(null) }

    LaunchedEffect(dataVersion) {
        viewModel.refresh()
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_goals),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 8.dp)) {
                        TonalRoundIconButton(
                            onClick = onBack,
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingGoal = null
                    showEditorSheet = true
                },
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                shape = RoundedCornerShape(22.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.action_add_goal),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.goals.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(MaterialShapes.SoftBurst.toShape())
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.goals_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.goals_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = {
                                editingGoal = null
                                showEditorSheet = true
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_add_goal))
                        }
                    }
                }
            } else {
                items(state.goals, key = { "goal_${it.id}" }) { goal ->
                    GoalCard(
                        goal = goal,
                        currency = state.currency,
                        onDeposit = { adjustTarget = goal to false },
                        onWithdraw = { adjustTarget = goal to true },
                        onEdit = {
                            editingGoal = goal
                            showEditorSheet = true
                        },
                        onDelete = { goalToDelete = goal },
                    )
                }
            }
        }
    }

    if (showEditorSheet) {
        GoalEditorSheet(
            initial = editingGoal,
            onDismiss = { showEditorSheet = false },
            onSave = { name, targetCents, savedCents, deadlineMillis, color ->
                showEditorSheet = false
                viewModel.saveGoal(
                    editingId = editingGoal?.id ?: 0L,
                    name = name,
                    targetCents = targetCents,
                    savedCents = savedCents,
                    deadlineMillis = deadlineMillis,
                    color = color,
                    onDone = onDataChanged,
                )
            },
        )
    }

    adjustTarget?.let { (goal, initialWithdraw) ->
        GoalAdjustSheet(
            goal = goal,
            currency = state.currency,
            initialWithdraw = initialWithdraw,
            onDismiss = { adjustTarget = null },
            onConfirm = { deltaCents ->
                adjustTarget = null
                viewModel.adjustGoalSaved(goal, deltaCents, onDataChanged)
            },
        )
    }

    goalToDelete?.let { goal ->
        AlertDialog(
            onDismissRequest = { goalToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_goal_title, goal.name)) },
            text = { Text(stringResource(R.string.dialog_delete_goal_body)) },
            dismissButton = {
                TextButton(onClick = { goalToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        goalToDelete = null
                        viewModel.deleteGoal(goal, onDataChanged)
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = ReceiptTheme.extraColors.expense)
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GoalCard(
    goal: Goal,
    currency: String,
    onDeposit: () -> Unit,
    onWithdraw: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val extras = ReceiptTheme.extraColors
    val goalColor = Color(goal.color)
    val progress = if (goal.targetCents > 0L) {
        (goal.savedCents.toFloat() / goal.targetCents.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
    val remaining = (goal.targetCents - goal.savedCents).coerceAtLeast(0L)
    val monthlyNeeded = remember(goal) { goalMonthlyNeededCents(goal) }

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(goalColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = goalColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = goal.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (goal.deadlineMillis > 0L) {
                        Text(
                            text = stringResource(R.string.goal_deadline_until, Formatters.formatDate(goal.deadlineMillis)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.action_edit),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MoneyText(
                    cents = goal.savedCents,
                    currency = currency,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    minFontSize = 16.sp,
                    currencyScale = 0.48f,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "/ ${Formatters.formatMoney(goal.targetCents, currency)}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LinearWavyProgressIndicator(
                progress = { progress },
                color = goalColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            when {
                remaining == 0L -> {
                    Text(
                        text = stringResource(R.string.goal_reached),
                        style = MaterialTheme.typography.labelLarge,
                        color = extras.income,
                    )
                }
                goal.deadlineMillis > 0L && monthlyNeeded != null && monthlyNeeded > 0L -> {
                    Text(
                        text = stringResource(
                            R.string.goal_need_per_month,
                            Formatters.formatMoney(monthlyNeeded, currency),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                goal.deadlineMillis > 0L && monthlyNeeded == null -> {
                    Text(
                        text = stringResource(
                            R.string.goal_overdue,
                            Formatters.formatMoney(remaining, currency),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.expense,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = onDeposit,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_goal_deposit))
                }
                OutlinedButton(
                    onClick = onWithdraw,
                    enabled = goal.savedCents > 0L,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_goal_withdraw))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalEditorSheet(
    initial: Goal?,
    onDismiss: () -> Unit,
    onSave: (name: String, targetCents: Long, savedCents: Long, deadlineMillis: Long, color: Int) -> Unit,
) {
    var nameText by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var targetText by remember(initial) {
        mutableStateOf(if (initial != null) Formatters.formatCentsForInput(initial.targetCents) else "")
    }
    var savedText by remember(initial) {
        mutableStateOf(if (initial != null && initial.savedCents > 0L) Formatters.formatCentsForInput(initial.savedCents) else "")
    }
    var deadlineMillis by remember(initial) { mutableLongStateOf(initial?.deadlineMillis ?: 0L) }
    var selectedColor by remember(initial) { mutableIntStateOf(initial?.color ?: Formatters.CATEGORY_COLORS[6]) }

    var nameError by remember { mutableStateOf(false) }
    var targetError by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(if (initial == null) R.string.sheet_goal_new else R.string.sheet_goal_edit),
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    nameError = false
                },
                label = { Text(stringResource(R.string.hint_goal_name)) },
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(stringResource(R.string.error_name_empty)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = targetText,
                onValueChange = {
                    targetText = it
                    targetError = false
                },
                label = { Text(stringResource(R.string.hint_goal_target)) },
                isError = targetError,
                supportingText = if (targetError) {
                    { Text(stringResource(R.string.error_amount_positive)) }
                } else null,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = savedText,
                onValueChange = { savedText = it },
                label = { Text(stringResource(R.string.hint_goal_saved)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.label_goal_deadline),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (deadlineMillis > 0L) Formatters.formatDate(deadlineMillis)
                        else stringResource(R.string.action_pick_deadline),
                    )
                }
                if (deadlineMillis > 0L) {
                    TextButton(onClick = { deadlineMillis = 0L }) {
                        Text(stringResource(R.string.action_clear_deadline))
                    }
                }
            }

            Text(
                text = stringResource(R.string.label_color),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (colorInt in Formatters.CATEGORY_COLORS) {
                    val selected = colorInt == selectedColor
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(colorInt))
                            .then(
                                if (selected) {
                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else Modifier,
                            )
                            .clickable { selectedColor = colorInt },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val cleanName = nameText.trim()
                    val targetCents = Formatters.parseCents(targetText)
                    val savedCents = Formatters.parseCents(savedText).coerceAtLeast(0L)
                    if (cleanName.isEmpty()) {
                        nameError = true
                    } else if (targetCents <= 0L) {
                        targetError = true
                    } else {
                        onSave(cleanName, targetCents, savedCents, deadlineMillis, selectedColor)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }

    if (showDatePicker) {
        val defaultInitial = if (deadlineMillis > 0L) deadlineMillis else System.currentTimeMillis()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = defaultInitial)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { deadlineMillis = it }
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalAdjustSheet(
    goal: Goal,
    currency: String,
    initialWithdraw: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (deltaCents: Long) -> Unit,
) {
    var isWithdraw by remember(goal, initialWithdraw) { mutableStateOf(initialWithdraw) }
    var amountText by remember(goal) { mutableStateOf("") }
    var amountError by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(goal.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(
                    R.string.label_goal_current,
                    Formatters.formatMoney(goal.savedCents, currency),
                    Formatters.formatMoney(goal.targetCents, currency),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ConnectedChoiceGroup(
                options = listOf(
                    false to stringResource(R.string.action_goal_deposit),
                    true to stringResource(R.string.action_goal_withdraw),
                ),
                selected = isWithdraw,
                onSelect = { next ->
                    if (!next || goal.savedCents > 0L) isWithdraw = next
                },
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    amountError = false
                },
                label = { Text(stringResource(R.string.hint_income_amount)) },
                isError = amountError,
                supportingText = if (amountError) {
                    { Text(stringResource(R.string.error_amount_positive)) }
                } else null,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            val presets = listOf(100_000L, 500_000L, 1_000_000L) // 1 000, 5 000, 10 000
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (cents in presets) {
                    AssistChip(
                        onClick = {
                            amountText = Formatters.formatCentsForInput(cents)
                            amountError = false
                        },
                        label = { Text(Formatters.formatMoney(cents, currency)) },
                    )
                }
            }

            Button(
                onClick = {
                    val cents = Formatters.parseCents(amountText)
                    if (cents <= 0L) {
                        amountError = true
                    } else {
                        val delta = if (isWithdraw) -cents else cents
                        onConfirm(delta)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    stringResource(
                        if (isWithdraw) R.string.action_goal_withdraw else R.string.action_goal_deposit,
                    ),
                )
            }
        }
    }
}
