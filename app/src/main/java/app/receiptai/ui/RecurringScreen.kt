package app.receiptai.ui

import android.app.Application
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.data.AccountBalance
import app.receiptai.data.AppDatabase
import app.receiptai.data.Period
import app.receiptai.data.Recurring
import app.receiptai.data.Repo
import app.receiptai.ui.theme.ReceiptTheme
import app.receiptai.work.Reminders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToLong

data class RecurringUiState(
    val items: List<Recurring> = emptyList(),
    val accounts: List<AccountBalance> = emptyList(),
    val defaultAccountId: Long = 0L,
    val currency: String = "KZT",
    val expenseCategories: List<String> = emptyList(),
    val incomeCategories: List<String> = emptyList(),
    val saving: Boolean = false,
    val snackbarMessage: String? = null,
)

class RecurringViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(RecurringUiState())
    val state: StateFlow<RecurringUiState> = _state.asStateFlow()

    fun refresh() {
        val currency = Formatters.defaultCurrency(app)
        val incomeDefaults = listOf(
            app.getString(R.string.income_cat_salary),
            app.getString(R.string.income_cat_side),
            app.getString(R.string.income_cat_transfers),
            app.getString(R.string.income_cat_cashback),
        )
        viewModelScope.launch {
            val accounts = Repo.accounts(app)
            val (items, expCats, incCats) = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                val rec = dao.recurring()
                val exp = dao.categories().map { it.name }
                val incExisting = dao.allIncomes().map { it.category } + rec.filter { it.isIncome }.map { it.category }
                Triple(rec, exp, Formatters.mergeIncomeCategories(incExisting, incomeDefaults))
            }
            val resolvedAcc = LastUsedAccount.resolve(app, accounts)
            _state.update {
                it.copy(
                    items = items,
                    accounts = accounts,
                    defaultAccountId = resolvedAcc,
                    currency = currency,
                    expenseCategories = expCats,
                    incomeCategories = incCats,
                )
            }
        }
    }

    fun saveRecurring(
        editingId: Long,
        name: String,
        amountCents: Long,
        isIncome: Boolean,
        category: String,
        period: String,
        nextDateMillis: Long,
        autoBook: Boolean,
        remind: Boolean,
        accountId: Long,
        onSaved: () -> Unit,
    ) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val cleanName = name.trim()
                val resolvedCategory = category.trim().ifEmpty {
                    Analyzers.categorize(app, cleanName, isIncome = isIncome).trim()
                }
                if (accountId > 0L) LastUsedAccount.set(app, accountId)
                val entry = Recurring(
                    id = editingId,
                    name = cleanName,
                    amountCents = amountCents,
                    currency = Formatters.defaultCurrency(app),
                    isIncome = isIncome,
                    category = resolvedCategory,
                    period = period,
                    nextDateMillis = nextDateMillis,
                    autoBook = autoBook,
                    remind = remind,
                    active = true,
                    accountId = accountId,
                )
                withContext(Dispatchers.IO) {
                    val dao = AppDatabase.get(app).dao()
                    if (editingId == 0L) dao.insert(entry) else dao.update(entry)
                }
                val targetDate = Formatters.localDateFromMillis(nextDateMillis)
                if (!targetDate.isAfter(LocalDate.now())) {
                    try {
                        Reminders.bookDue(app)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // Ignore unmerged stub or booking error; entry itself is saved.
                    }
                }
                val message = if (resolvedCategory.isNotEmpty()) {
                    app.getString(R.string.toast_saved_in_category, resolvedCategory)
                } else {
                    app.getString(R.string.toast_recurring_saved)
                }
                _state.update { it.copy(saving = false, snackbarMessage = message) }
                refresh()
                onSaved()
            } catch (e: CancellationException) {
                _state.update { it.copy(saving = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        saving = false,
                        snackbarMessage = app.getString(R.string.error_data_operation, reason),
                    )
                }
            }
        }
    }

    fun deleteRecurring(item: Recurring, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().delete(item)
            }
            refresh()
            onDone()
        }
    }

    fun restoreRecurring(item: Recurring, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().insert(item.copy(id = 0L))
            }
            refresh()
            onDone()
        }
    }

    fun consumeSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }
}

internal fun recurringMonthlyCents(item: Recurring): Long = when (item.period) {
    Period.WEEK -> (item.amountCents * 52.0 / 12.0).roundToLong()
    Period.YEAR -> (item.amountCents / 12.0).roundToLong()
    else -> item.amountCents
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecurringScreen(
    dataVersion: Long,
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: RecurringViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showEditorSheet by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<Recurring?>(null) }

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

    val expenses = remember(state.items) { state.items.filter { !it.isIncome } }
    val incomes = remember(state.items) { state.items.filter { it.isIncome } }
    val monthlyExpenses = remember(expenses) { expenses.filter { it.active }.sumOf(::recurringMonthlyCents) }
    val monthlyIncomes = remember(incomes) { incomes.filter { it.active }.sumOf(::recurringMonthlyCents) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_recurring),
                        style = MaterialTheme.typography.headlineLarge,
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
                    editingItem = null
                    showEditorSheet = true
                },
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                shape = RoundedCornerShape(22.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.action_add_recurring),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.items.isEmpty()) {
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
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.recurring_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.recurring_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = {
                                editingItem = null
                                showEditorSheet = true
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_add_recurring))
                        }
                    }
                }
            } else {
                item(key = "summary") {
                    val extras = ReceiptTheme.extraColors
                    ElevatedCard(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = stringResource(R.string.recurring_expenses_group),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.recurring_monthly_total,
                                            Formatters.formatMoney(monthlyExpenses, state.currency),
                                        ),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = stringResource(R.string.recurring_incomes_group),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.recurring_monthly_total,
                                            Formatters.formatMoney(monthlyIncomes, state.currency),
                                        ),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = extras.income,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (expenses.isNotEmpty()) {
                    item(key = "header_expenses") {
                        RecurringGroupHeader(
                            title = stringResource(R.string.recurring_expenses_group),
                            monthlyTotal = Formatters.formatMoney(monthlyExpenses, state.currency),
                        )
                    }
                    items(expenses, key = { "rec_${it.id}" }) { item ->
                        SwipeableRecurringCard(
                            item = item,
                            onEdit = {
                                editingItem = item
                                showEditorSheet = true
                            },
                            onDelete = {
                                viewModel.deleteRecurring(item, onDataChanged)
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val res = snackbarHostState.showSnackbar(
                                        message = resources.getString(R.string.toast_recurring_deleted, item.name),
                                        actionLabel = resources.getString(R.string.action_undo),
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        viewModel.restoreRecurring(item, onDataChanged)
                                    }
                                }
                            },
                        )
                    }
                }

                if (incomes.isNotEmpty()) {
                    item(key = "header_incomes") {
                        RecurringGroupHeader(
                            title = stringResource(R.string.recurring_incomes_group),
                            monthlyTotal = Formatters.formatMoney(monthlyIncomes, state.currency),
                        )
                    }
                    items(incomes, key = { "rec_${it.id}" }) { item ->
                        SwipeableRecurringCard(
                            item = item,
                            onEdit = {
                                editingItem = item
                                showEditorSheet = true
                            },
                            onDelete = {
                                viewModel.deleteRecurring(item, onDataChanged)
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val res = snackbarHostState.showSnackbar(
                                        message = resources.getString(R.string.toast_recurring_deleted, item.name),
                                        actionLabel = resources.getString(R.string.action_undo),
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        viewModel.restoreRecurring(item, onDataChanged)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showEditorSheet) {
        RecurringEditorSheet(
            initial = editingItem,
            accounts = state.accounts,
            defaultAccountId = state.defaultAccountId,
            expenseCategories = state.expenseCategories,
            incomeCategories = state.incomeCategories,
            saving = state.saving,
            onDismiss = { if (!state.saving) showEditorSheet = false },
            onSave = { name, amountCents, isIncome, category, period, nextDateMillis, autoBook, remind, accountId ->
                viewModel.saveRecurring(
                    editingId = editingItem?.id ?: 0L,
                    name = name,
                    amountCents = amountCents,
                    isIncome = isIncome,
                    category = category,
                    period = period,
                    nextDateMillis = nextDateMillis,
                    autoBook = autoBook,
                    remind = remind,
                    accountId = accountId,
                    onSaved = {
                        showEditorSheet = false
                        onDataChanged()
                    },
                )
            },
        )
    }
}

@Composable
private fun RecurringGroupHeader(
    title: String,
    monthlyTotal: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.recurring_monthly_total, monthlyTotal),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SwipeableRecurringCard(
    item: Recurring,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState()

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onDelete()
        },
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        val extras = ReceiptTheme.extraColors
        val periodLabel = when (item.period) {
            Period.WEEK -> stringResource(R.string.recurring_period_week_adj)
            Period.YEAR -> stringResource(R.string.recurring_period_year_adj)
            else -> stringResource(R.string.recurring_period_month_adj)
        }
        OutlinedCard(
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(if (item.isIncome) MaterialShapes.Clover4Leaf.toShape() else MaterialShapes.Cookie6Sided.toShape())
                        .background(
                            if (item.isIncome) extras.incomeContainer else MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = if (item.isIncome) extras.onIncomeContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${stringResource(R.string.recurring_next_date, Formatters.formatDate(item.nextDateMillis))} · $periodLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.category.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = item.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (item.autoBook) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_auto_book),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (item.remind) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = stringResource(R.string.badge_remind),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = (if (item.isIncome) "+" else "") + Formatters.formatMoney(item.amountCents, item.currency),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (item.isIncome) extras.income else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun RecurringEditorSheet(
    initial: Recurring?,
    accounts: List<AccountBalance>,
    defaultAccountId: Long,
    expenseCategories: List<String>,
    incomeCategories: List<String>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        amountCents: Long,
        isIncome: Boolean,
        category: String,
        period: String,
        nextDateMillis: Long,
        autoBook: Boolean,
        remind: Boolean,
        accountId: Long,
    ) -> Unit,
) {
    var isIncome by remember(initial) { mutableStateOf(initial?.isIncome ?: false) }
    var nameText by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var amountText by remember(initial) {
        mutableStateOf(if (initial != null) Formatters.formatCentsForInput(initial.amountCents) else "")
    }
    var selectedCategory by remember(initial) { mutableStateOf(initial?.category ?: "") }
    var selectedAccountId by remember(initial, defaultAccountId) {
        mutableLongStateOf(initial?.accountId?.takeIf { it > 0L } ?: defaultAccountId)
    }
    var period by remember(initial) { mutableStateOf(initial?.period ?: Period.MONTH) }
    var nextDateMillis by remember(initial) {
        mutableLongStateOf(initial?.nextDateMillis ?: System.currentTimeMillis())
    }
    var autoBook by remember(initial) { mutableStateOf(initial?.autoBook ?: true) }
    var remind by remember(initial) { mutableStateOf(initial?.remind ?: true) }

    var nameError by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    val availableCategories = if (isIncome) incomeCategories else expenseCategories

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
                text = stringResource(if (initial == null) R.string.sheet_recurring_new else R.string.sheet_recurring_edit),
                style = MaterialTheme.typography.headlineSmall,
            )

            ConnectedChoiceGroup(
                options = listOf(
                    false to stringResource(R.string.label_spent),
                    true to stringResource(R.string.label_income),
                ),
                selected = isIncome,
                onSelect = { next ->
                    if (isIncome != next) {
                        isIncome = next
                        selectedCategory = ""
                    }
                },
                enabled = !saving,
            )

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    nameError = false
                },
                label = { Text(stringResource(R.string.hint_recurring_name)) },
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(stringResource(R.string.error_name_empty)) }
                } else null,
                singleLine = true,
                enabled = !saving,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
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
                enabled = !saving,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (accounts.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.label_account),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AccountSelectorRow(
                    accounts = accounts,
                    selectedAccountId = selectedAccountId,
                    onSelect = { selectedAccountId = it },
                    enabled = !saving,
                )
            }

            Text(
                text = stringResource(R.string.hint_item_category),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = selectedCategory.isEmpty(),
                    onClick = { selectedCategory = "" },
                    enabled = !saving,
                    label = { Text(stringResource(R.string.label_category_auto)) },
                )
                for (cat in availableCategories) {
                    FilterChip(
                        selected = selectedCategory.equals(cat, ignoreCase = true),
                        onClick = { selectedCategory = cat },
                        enabled = !saving,
                        label = { Text(cat) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.label_period),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ConnectedChoiceGroup(
                options = listOf(
                    Period.WEEK to stringResource(R.string.recurring_period_week),
                    Period.MONTH to stringResource(R.string.recurring_period_month),
                    Period.YEAR to stringResource(R.string.recurring_period_year),
                ),
                selected = period,
                onSelect = { period = it },
                enabled = !saving,
            )

            OutlinedButton(
                onClick = { showDatePicker = true },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${stringResource(R.string.label_first_date)}: ${Formatters.formatDate(nextDateMillis)}")
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.switch_auto_book),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = autoBook,
                    onCheckedChange = { autoBook = it },
                    enabled = !saving,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.switch_remind_day_before),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = remind,
                    onCheckedChange = { remind = it },
                    enabled = !saving,
                )
            }

            Button(
                onClick = {
                    val cleanName = nameText.trim()
                    val cents = Formatters.parseCents(amountText)
                    if (cleanName.isEmpty()) {
                        nameError = true
                    } else if (cents <= 0L) {
                        amountError = true
                    } else {
                        onSave(cleanName, cents, isIncome, selectedCategory, period, nextDateMillis, autoBook, remind, selectedAccountId)
                    }
                },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.categorizing_short))
                } else {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = nextDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { nextDateMillis = it }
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
