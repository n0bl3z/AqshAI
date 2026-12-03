package app.receiptai.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.CategorySum
import app.receiptai.data.Income
import app.receiptai.data.IncomeSum
import app.receiptai.ui.theme.ReceiptTheme
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.compose.pie.PieChart
import com.patrykandpatrick.vico.compose.pie.PieChartHost
import com.patrykandpatrick.vico.compose.pie.PieSize
import com.patrykandpatrick.vico.compose.pie.data.PieChartModelProducer
import com.patrykandpatrick.vico.compose.pie.data.pieModel
import com.patrykandpatrick.vico.compose.pie.rememberPieChart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

enum class AnalyticsPeriod(val monthsCount: Int, val label: String) {
    MONTH(1, "Месяц"),
    QUARTER(3, "3 мес."),
    YEAR(12, "Год"),
}

data class BudgetPlanPreview(
    val incomeCents: Long,
    val allocations: Map<String, Long>,
)

data class AnalyticsUiState(
    val month: YearMonth = YearMonth.now(),
    val period: AnalyticsPeriod = AnalyticsPeriod.MONTH,
    val currency: String = "KZT",
    val categories: List<CategorySum> = emptyList(),
    val totalSpent: Long = 0L,
    val dailySpending: List<Pair<Int, Double>> = emptyList(),
    val incomes: List<Income> = emptyList(),
    val incomeByCategory: List<IncomeSum> = emptyList(),
    val totalIncome: Long = 0L,
    val planningBudget: Boolean = false,
    val planPreview: BudgetPlanPreview? = null,
    val toastMessage: String? = null,
)

class AnalyticsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(AnalyticsUiState())
    val state: StateFlow<AnalyticsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun setPeriod(period: AnalyticsPeriod) {
        _state.update { it.copy(period = period) }
        refresh(_state.value.month, period)
    }

    fun refresh(month: YearMonth, period: AnalyticsPeriod = _state.value.period) {
        val zone = ZoneId.systemDefault()
        val startMonth = month.minusMonths((period.monthsCount - 1).toLong())
        val from = startMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val currency = Formatters.defaultCurrency(app)

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                val byCat = dao.spentByCategory(from, to)
                val totalSpent = dao.spentSum(from, to)
                val incomes = dao.incomes(from, to)
                val incomeByCat = dao.incomeByCategory(from, to)
                val totalIncome = dao.incomeSum(from, to)
                val receipts = dao.receipts(from, to)

                val seriesPoints: List<Pair<Int, Double>> = if (receipts.isEmpty()) {
                    emptyList()
                } else if (period == AnalyticsPeriod.MONTH) {
                    val daysInMonth = month.lengthOfMonth()
                    val byDay = LongArray(daysInMonth + 1)
                    for (r in receipts) {
                        val day = Formatters.dayOfMonth(r.dateMillis)
                        if (day in 1..daysInMonth) byDay[day] += r.totalCents
                    }
                    (1..daysInMonth).map { d -> d to (byDay[d] / 100.0) }
                } else {
                    val byMonth = LinkedHashMap<Int, Long>()
                    for (i in 0 until period.monthsCount) {
                        val ym = startMonth.plusMonths(i.toLong())
                        byMonth[ym.monthValue] = 0L
                    }
                    for (r in receipts) {
                        val m = Formatters.localDateFromMillis(r.dateMillis).monthValue
                        byMonth[m] = (byMonth[m] ?: 0L) + r.totalCents
                    }
                    byMonth.entries.map { (m, cents) -> m to (cents / 100.0) }
                }

                AnalyticsUiState(
                    month = month,
                    period = period,
                    currency = currency,
                    categories = byCat,
                    totalSpent = totalSpent,
                    dailySpending = seriesPoints,
                    incomes = incomes,
                    incomeByCategory = incomeByCat,
                    totalIncome = totalIncome,
                )
            }
            _state.update {
                loaded.copy(
                    planningBudget = it.planningBudget,
                    planPreview = it.planPreview,
                    toastMessage = it.toastMessage,
                )
            }
        }
    }

    fun deleteIncome(income: Income, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().delete(income)
            }
            _state.update { it.copy(toastMessage = app.getString(R.string.toast_income_deleted)) }
            onDone()
        }
    }

    fun runBudgetPlan(incomeCents: Long) {
        _state.update { it.copy(planningBudget = true) }
        viewModelScope.launch {
            try {
                val plan = Analyzers.planBudget(app, incomeCents)
                _state.update {
                    it.copy(
                        planningBudget = false,
                        planPreview = BudgetPlanPreview(incomeCents, plan),
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(planningBudget = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        planningBudget = false,
                        toastMessage = app.getString(R.string.error_plan_budget, reason),
                    )
                }
            }
        }
    }

    fun dismissPlanPreview() {
        _state.update { it.copy(planPreview = null) }
    }

    fun applyPlanLimits(plan: Map<String, Long>, onDone: () -> Unit) {
        _state.update { it.copy(planPreview = null) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                for ((rawName, cents) in plan) {
                    val name = rawName.trim()
                    if (name.isEmpty()) continue
                    val existing = dao.categoryByName(name)
                    if (existing != null) {
                        dao.update(existing.copy(limitCents = cents.coerceAtLeast(0L)))
                    } else {
                        dao.insert(
                            Category(
                                name = name,
                                color = Formatters.pickColorForName(name),
                                limitCents = cents.coerceAtLeast(0L),
                                auto = true,
                            ),
                        )
                    }
                }
            }
            _state.update { it.copy(toastMessage = app.getString(R.string.toast_limits_applied)) }
            onDone()
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnalyticsScreen(
    selectedMonth: YearMonth,
    dataVersion: Long,
    onShiftMonth: (Long) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onAddIncome: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: AnalyticsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showPlanIncomePrompt by remember { mutableStateOf(false) }
    var incomeToDelete by remember { mutableStateOf<Income?>(null) }

    LaunchedEffect(selectedMonth, dataVersion) {
        viewModel.refresh(selectedMonth)
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_analytics),
                        style = MaterialTheme.typography.headlineLarge,
                    )
                },
                actions = {
                    MonthStepperActions(
                        month = selectedMonth,
                        onPrev = { onShiftMonth(-1) },
                        onNext = { onShiftMonth(1) },
                        onPickMonth = onOpenMonthPicker,
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // M3 Expressive ConnectedChoiceGroup for period selection (expressive-components.png)
            item(key = "period_selector") {
                ConnectedChoiceGroup(
                    options = AnalyticsPeriod.entries.map { it to it.label },
                    selected = state.period,
                    onSelect = { viewModel.setPeriod(it) },
                )
            }

            // Spending by category (Vico PieChart donut + legend/budget progress rows)
            item(key = "spending_card") {
                CategorySpendingCard(
                    categories = state.categories,
                    totalSpent = state.totalSpent,
                    period = state.period,
                    currency = state.currency,
                )
            }

            // Daily / period spending chart (Vico CartesianChart column chart)
            if (state.dailySpending.isNotEmpty()) {
                item(key = "daily_chart") {
                    DailySpendingCard(
                        dailySpending = state.dailySpending,
                        isMonthly = state.period == AnalyticsPeriod.MONTH,
                    )
                }
            }

            // AI Income Split CTA
            item(key = "plan_budget_cta") {
                PlanBudgetCard(
                    onClick = {
                        if (state.totalIncome > 0L) {
                            viewModel.runBudgetPlan(state.totalIncome)
                        } else {
                            showPlanIncomePrompt = true
                        }
                    },
                )
            }

            // Incomes by category section
            if (state.incomeByCategory.isNotEmpty()) {
                item(key = "incomes_by_category") {
                    IncomesByCategoryCard(
                        rows = state.incomeByCategory,
                        totalIncome = state.totalIncome,
                        currency = state.currency,
                    )
                }
            }

            // Incomes Section
            item(key = "incomes_card") {
                IncomesSectionCard(
                    incomes = state.incomes,
                    totalIncome = state.totalIncome,
                    currency = state.currency,
                    onAddIncome = onAddIncome,
                    onDeleteIncome = { incomeToDelete = it },
                )
            }
        }
    }

    if (showPlanIncomePrompt) {
        var amountInput by remember { mutableStateOf("") }
        var hasError by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showPlanIncomePrompt = false },
            title = { Text(stringResource(R.string.action_plan_budget)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.dialog_plan_income_prompt), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = {
                            amountInput = it
                            hasError = false
                        },
                        label = { Text(stringResource(R.string.hint_income_amount)) },
                        isError = hasError,
                        supportingText = if (hasError) {
                            { Text(stringResource(R.string.error_amount_positive)) }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlanIncomePrompt = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = Formatters.parseCents(amountInput)
                        if (cents <= 0L) {
                            hasError = true
                        } else {
                            showPlanIncomePrompt = false
                            viewModel.runBudgetPlan(cents)
                        }
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    if (state.planningBudget) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(40.dp))
                    Text(stringResource(R.string.planning_budget), style = MaterialTheme.typography.bodyLarge)
                }
            },
        )
    }

    state.planPreview?.let { preview ->
        val total = preview.incomeCents.coerceAtLeast(1L)
        val lines = preview.allocations.entries
            .sortedByDescending { it.value }
            .joinToString("\n") { (name, cents) ->
                val pct = ((cents * 100.0) / total).roundToInt()
                "• $name: ${Formatters.formatMoney(cents, state.currency)} ($pct%)"
            }
        AlertDialog(
            onDismissRequest = { viewModel.dismissPlanPreview() },
            title = { Text(stringResource(R.string.dialog_plan_title)) },
            text = { Text(lines.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium) },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPlanPreview() }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.applyPlanLimits(preview.allocations, onDataChanged) }) {
                    Text(stringResource(R.string.action_apply_limits))
                }
            },
        )
    }

    incomeToDelete?.let { inc ->
        AlertDialog(
            onDismissRequest = { incomeToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_income_title)) },
            dismissButton = {
                TextButton(onClick = { incomeToDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        incomeToDelete = null
                        viewModel.deleteIncome(inc, onDataChanged)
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
private fun CategorySpendingCard(
    categories: List<CategorySum>,
    totalSpent: Long,
    period: AnalyticsPeriod,
    currency: String,
) {
    val nonZero = remember(categories) { categories.filter { it.sumCents > 0L } }
    val pieProducer = remember { PieChartModelProducer() }

    LaunchedEffect(nonZero) {
        if (nonZero.isNotEmpty()) {
            pieProducer.runTransaction {
                pieModel {
                    series(nonZero.map { it.sumCents / 100.0 })
                }
            }
        }
    }

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(stringResource(R.string.section_spending_by_category), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))

            if (nonZero.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_stats_spending),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                )
            } else {
                val slices = remember(nonZero) {
                    nonZero.map { PieChart.Slice(fill = Fill(Color(it.color))) }
                }
                val pieChart = rememberPieChart(
                    sliceProvider = PieChart.SliceProvider.series(slices),
                    spacing = if (nonZero.size > 1) 2.5.dp else 0.dp,
                    innerSize = PieSize.Inner.fixed(62.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(208.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PieChartHost(
                        chart = pieChart,
                        modelProducer = pieProducer,
                        modifier = Modifier.size(204.dp),
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.donut_center_spent),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = Formatters.formatMoney(totalSpent, currency),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                val denom = if (totalSpent > 0L) totalSpent else nonZero.sumOf { it.sumCents }.coerceAtLeast(1L)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    for (cat in categories) {
                        CategoryLegendRow(
                            cat = cat,
                            denom = denom,
                            limitScaleMonths = period.monthsCount,
                            currency = currency,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryLegendRow(
    cat: CategorySum,
    denom: Long,
    limitScaleMonths: Int,
    currency: String,
) {
    val extras = ReceiptTheme.extraColors
    val sharePct = ((cat.sumCents * 100.0) / denom).roundToInt().coerceIn(0, 100)
    val scaledLimit = cat.limitCents * limitScaleMonths
    val hasLimit = scaledLimit > 0L
    val overLimit = hasLimit && cat.sumCents > scaledLimit
    val progress = if (hasLimit) {
        (cat.sumCents.toFloat() / scaledLimit.toFloat()).coerceIn(0f, 1f)
    } else {
        (cat.sumCents.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
    }
    val barColor = if (overLimit) extras.expense else Color(cat.color)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(expressiveAvatarShape(cat.name))
                    .background(Color(cat.color)),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = cat.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = "$sharePct%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = Formatters.formatMoney(cat.sumCents, currency),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
        )
        if (hasLimit) {
            Spacer(Modifier.height(4.dp))
            val limitStr = Formatters.formatMoney(scaledLimit, currency)
            Text(
                text = stringResource(
                    if (overLimit) R.string.label_limit_exceeded else R.string.label_limit_progress,
                    limitStr,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (overLimit) extras.expense else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DailySpendingCard(
    dailySpending: List<Pair<Int, Double>>,
    isMonthly: Boolean,
) {
    val producer = remember { CartesianChartModelProducer() }
    val primary = MaterialTheme.colorScheme.primary

    LaunchedEffect(dailySpending) {
        if (dailySpending.isNotEmpty()) {
            producer.runTransaction {
                columnModel {
                    series(
                        x = dailySpending.map { it.first },
                        y = dailySpending.map { it.second },
                    )
                }
            }
        }
    }

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = if (isMonthly) stringResource(R.string.section_daily_spending) else "Расходы по месяцам",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(14.dp))
            ProvideVicoTheme(
                rememberM3VicoTheme(columnCartesianLayerColors = listOf(primary)),
            ) {
                CartesianChartHost(
                    chart = rememberCartesianChart(
                        rememberColumnCartesianLayer(),
                        startAxis = VerticalAxis.rememberStart(
                            valueFormatter = CartesianValueFormatter { _, v, _ -> Formatters.formatCompactMoney(v) },
                        ),
                        bottomAxis = HorizontalAxis.rememberBottom(
                            valueFormatter = CartesianValueFormatter { _, v, _ -> v.toInt().toString() },
                        ),
                    ),
                    modelProducer = producer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlanBudgetCard(onClick: () -> Unit) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.tertiary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_plan_budget),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.action_plan_budget_sub),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IncomesSectionCard(
    incomes: List<Income>,
    totalIncome: Long,
    currency: String,
    onAddIncome: () -> Unit,
    onDeleteIncome: (Income) -> Unit,
) {
    val extras = ReceiptTheme.extraColors

    OutlinedCard(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.section_incomes), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = Formatters.formatMoney(totalIncome, currency),
                        style = MaterialTheme.typography.titleLarge,
                        color = extras.income,
                    )
                }
                FilledTonalButton(
                    onClick = onAddIncome,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.action_add_income_short))
                }
            }

            if (incomes.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_stats_incomes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                )
            } else {
                Spacer(Modifier.height(8.dp))
                incomes.forEachIndexed { idx, inc ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialShapes.Clover4Leaf.toShape())
                                    .background(extras.incomeContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_income),
                                    contentDescription = null,
                                    tint = extras.onIncomeContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        headlineContent = {
                            Text(
                                text = inc.note.ifBlank { stringResource(R.string.label_income) },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(Formatters.formatDate(inc.dateMillis))
                                if (inc.category.isNotBlank()) {
                                    Surface(shape = CircleShape, color = extras.incomeContainer) {
                                        Text(
                                            text = inc.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extras.onIncomeContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "+" + Formatters.formatMoney(inc.amountCents, currency),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = extras.income,
                                )
                                IconButton(onClick = { onDeleteIncome(inc) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                    )
                                }
                            }
                        },
                    )
                    if (idx < incomes.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IncomesByCategoryCard(
    rows: List<IncomeSum>,
    totalIncome: Long,
    currency: String,
) {
    val extras = ReceiptTheme.extraColors
    val denom = if (totalIncome > 0L) totalIncome else rows.sumOf { it.sumCents }.coerceAtLeast(1L)

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.section_incomes_by_category),
                style = MaterialTheme.typography.titleMedium,
            )
            for (row in rows) {
                val label = row.category.trim().ifEmpty { stringResource(R.string.label_income_uncategorized) }
                val sharePct = ((row.sumCents * 100.0) / denom).roundToInt().coerceIn(0, 100)
                val progress = (row.sumCents.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                val dotColor = Color(Formatters.pickColorForName(label))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(MaterialShapes.Clover4Leaf.toShape())
                                .background(dotColor),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = CircleShape, color = extras.incomeContainer) {
                            Text(
                                text = "$sharePct%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = extras.onIncomeContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "+" + Formatters.formatMoney(row.sumCents, currency),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            color = extras.income,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        color = extras.income,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}
