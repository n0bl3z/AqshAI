package app.receiptai.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Card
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
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import app.receiptai.data.MerchantSum
import app.receiptai.ui.theme.ReceiptTheme
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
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
    val initialized: Boolean = false,
    val errorMessage: String? = null,
    val month: YearMonth = YearMonth.now(),
    val period: AnalyticsPeriod = AnalyticsPeriod.MONTH,
    val currency: String = "KZT",
    val categories: List<CategorySum> = emptyList(),
    val totalSpent: Long = 0L,
    val prevTotalSpent: Long = 0L,
    val spentDeltaPct: Int? = null,
    val dailySpending: List<Pair<Int, Double>> = emptyList(),
    val highlightX: Int? = null,
    val peakLabel: String = "",
    val peakAmountCents: Long = 0L,
    val topMerchants: List<MerchantSum> = emptyList(),
    val localInsights: List<String> = emptyList(),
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

        val prevStartMonth = startMonth.minusMonths(period.monthsCount.toLong())
        val prevFrom = prevStartMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val prevTo = from
        val currency = Formatters.defaultCurrency(app)

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val dao = AppDatabase.get(app).dao()
                    val byCat = dao.spentByCategory(from, to)
                    val totalSpent = dao.spentSum(from, to)
                    val prevTotalSpent = dao.spentSum(prevFrom, prevTo)
                    val incomes = dao.incomes(from, to)
                    val incomeByCat = dao.incomeByCategory(from, to)
                    val totalIncome = dao.incomeSum(from, to)
                    val receipts = dao.receipts(from, to)
                    val topMerchants = dao.topMerchants(from, to)

                    val deltaPct = if (prevTotalSpent > 0L) {
                        (((totalSpent - prevTotalSpent) * 100.0) / prevTotalSpent.toDouble()).roundToInt()
                    } else {
                        null
                    }

                    val today = LocalDate.now(zone)
                    var highlightX: Int? = null
                    var peakLabel = ""
                    var peakCents = 0L

                    val seriesPoints: List<Pair<Int, Double>> = if (receipts.isEmpty()) {
                        emptyList()
                    } else if (period == AnalyticsPeriod.MONTH) {
                        val daysInMonth = month.lengthOfMonth()
                        val byDay = LongArray(daysInMonth + 1)
                        for (r in receipts) {
                            val day = Formatters.dayOfMonth(r.dateMillis, zone)
                            if (day in 1..daysInMonth) byDay[day] += r.totalCents
                        }
                        var maxDay = 1
                        var maxVal = 0L
                        for (d in 1..daysInMonth) {
                            if (byDay[d] > maxVal) {
                                maxVal = byDay[d]
                                maxDay = d
                            }
                        }
                        peakCents = maxVal
                        if (maxVal > 0L) {
                            val peakMillis = month.atDay(maxDay).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                            peakLabel = Formatters.formatShortDate(peakMillis, zone)
                        }
                        highlightX = if (month == YearMonth.now(zone) && byDay[today.dayOfMonth] > 0L) {
                            today.dayOfMonth
                        } else if (maxVal > 0L) {
                            maxDay
                        } else {
                            null
                        }
                        (1..daysInMonth).map { d -> d to (byDay[d] / 100.0) }
                    } else {
                        val byMonth = LinkedHashMap<Int, Long>()
                        for (i in 0 until period.monthsCount) {
                            val ym = startMonth.plusMonths(i.toLong())
                            byMonth[ym.monthValue] = 0L
                        }
                        for (r in receipts) {
                            val m = Formatters.localDateFromMillis(r.dateMillis, zone).monthValue
                            byMonth[m] = (byMonth[m] ?: 0L) + r.totalCents
                        }
                        val peakEntry = byMonth.entries.maxByOrNull { it.value }
                        if (peakEntry != null && peakEntry.value > 0L) {
                            highlightX = peakEntry.key
                            peakCents = peakEntry.value
                            peakLabel = shortMonthRu(peakEntry.key)
                        }
                        byMonth.entries.map { (m, cents) -> m to (cents / 100.0) }
                    }

                    // Local deterministic insights (no network call)
                    val insights = buildList {
                        if (deltaPct != null && totalSpent > 0L) {
                            when {
                                deltaPct > 2 -> add(app.getString(R.string.insight_more_than_prev, deltaPct))
                                deltaPct < -2 -> add(app.getString(R.string.insight_less_than_prev, abs(deltaPct)))
                                else -> add(app.getString(R.string.insight_same_as_prev))
                            }
                        }
                        if (receipts.isNotEmpty()) {
                            val byDow = receipts.groupBy { Formatters.localDateFromMillis(it.dateMillis, zone).dayOfWeek }
                                .mapValues { (_, list) -> list.sumOf { it.totalCents } }
                            val peakDow = byDow.entries.maxByOrNull { it.value }
                            if (peakDow != null && peakDow.value > 0L) {
                                add(
                                    app.getString(
                                        R.string.insight_peak_weekday,
                                        weekdayInRu(peakDow.key),
                                        Formatters.formatMoney(peakDow.value, currency),
                                    ),
                                )
                            }
                        }
                        val topCat = byCat.firstOrNull { it.sumCents > 0L }
                        if (topCat != null && totalSpent > 0L) {
                            val pct = ((topCat.sumCents * 100.0) / totalSpent).roundToInt().coerceIn(1, 100)
                            add(app.getString(R.string.insight_top_category, topCat.name, pct))
                        }
                    }

                    AnalyticsUiState(
                        initialized = true,
                        errorMessage = null,
                        month = month,
                        period = period,
                        currency = currency,
                        categories = byCat,
                        totalSpent = totalSpent,
                        prevTotalSpent = prevTotalSpent,
                        spentDeltaPct = deltaPct,
                        dailySpending = seriesPoints,
                        highlightX = highlightX,
                        peakLabel = peakLabel,
                        peakAmountCents = peakCents,
                        topMerchants = topMerchants,
                        localInsights = insights,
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
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        initialized = true,
                        errorMessage = app.getString(R.string.error_load_analytics),
                    )
                }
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

private fun weekdayInRu(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "в понедельник"
    DayOfWeek.TUESDAY -> "во вторник"
    DayOfWeek.WEDNESDAY -> "в среду"
    DayOfWeek.THURSDAY -> "в четверг"
    DayOfWeek.FRIDAY -> "в пятницу"
    DayOfWeek.SATURDAY -> "в субботу"
    DayOfWeek.SUNDAY -> "в воскресенье"
}

private fun shortMonthRu(monthValue: Int): String = when (monthValue) {
    1 -> "Янв"
    2 -> "Фев"
    3 -> "Мар"
    4 -> "Апр"
    5 -> "Май"
    6 -> "Июн"
    7 -> "Июл"
    8 -> "Авг"
    9 -> "Сен"
    10 -> "Окт"
    11 -> "Ноя"
    12 -> "Дек"
    else -> monthValue.toString()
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

    var selectedCategoryId by remember(selectedMonth, state.period) { mutableStateOf<Long?>(null) }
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        if (!state.initialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(modifier = Modifier.size(48.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 140.dp + navBarBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (state.errorMessage != null) {
                    item(key = "error_banner") {
                        Card(
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = state.errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { viewModel.refresh(selectedMonth, state.period) }) {
                                    Text(
                                        text = stringResource(R.string.action_retry),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }
                }

                // Connected ButtonGroup for period selection (expressive-components.png)
                item(key = "period_selector") {
                    ConnectedChoiceGroup(
                        options = AnalyticsPeriod.entries.map { it to it.label },
                        selected = state.period,
                        onSelect = { viewModel.setPeriod(it) },
                    )
                }

                // 1. Expressive Spending Hero + Delta Chip + Income vs Expense bar
                item(key = "spending_hero") {
                    StaggeredEntrance(index = 0) {
                        AnalyticsHeroCard(
                            totalSpent = state.totalSpent,
                            totalIncome = state.totalIncome,
                            deltaPct = state.spentDeltaPct,
                            currency = state.currency,
                        )
                    }
                }

                // 2. Local Insights Card
                if (state.localInsights.isNotEmpty()) {
                    item(key = "local_insights") {
                        StaggeredEntrance(index = 1) {
                            LocalInsightsCard(insights = state.localInsights)
                        }
                    }
                }

                // 3. Interactive Category Breakdown (Thick Donut + Tappable Rows + Wavy/Thick Progress)
                item(key = "spending_card") {
                    StaggeredEntrance(index = 2) {
                        CategorySpendingCard(
                            categories = state.categories,
                            totalSpent = state.totalSpent,
                            period = state.period,
                            currency = state.currency,
                            selectedCategoryId = selectedCategoryId,
                            onSelectCategory = { id ->
                                selectedCategoryId = if (selectedCategoryId == id) null else id
                            },
                        )
                    }
                }

                // 4. Chunky Rounded Daily / Monthly Spending Chart (Vico solid colorScheme fills, no grid clutter)
                if (state.dailySpending.isNotEmpty()) {
                    item(key = "daily_chart") {
                        StaggeredEntrance(index = 3) {
                            DailySpendingCard(
                                dailySpending = state.dailySpending,
                                highlightX = state.highlightX,
                                peakLabel = state.peakLabel,
                                peakAmountCents = state.peakAmountCents,
                                currency = state.currency,
                                isMonthly = state.period == AnalyticsPeriod.MONTH,
                            )
                        }
                    }
                }

                // 5. Top Merchants Card
                if (state.topMerchants.isNotEmpty()) {
                    item(key = "top_merchants") {
                        StaggeredEntrance(index = 4) {
                            TopMerchantsCard(
                                merchants = state.topMerchants,
                                currency = state.currency,
                            )
                        }
                    }
                }

                // 6. AI Income Split CTA
                item(key = "plan_budget_cta") {
                    StaggeredEntrance(index = 5) {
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
                }

                // 7. Incomes by Category
                if (state.incomeByCategory.isNotEmpty()) {
                    item(key = "incomes_by_category") {
                        IncomesByCategoryCard(
                            rows = state.incomeByCategory,
                            totalIncome = state.totalIncome,
                            currency = state.currency,
                        )
                    }
                }

                // 8. Incomes List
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

@Composable
private fun AnalyticsHeroCard(
    totalSpent: Long,
    totalIncome: Long,
    deltaPct: Int?,
    currency: String,
) {
    val cs = MaterialTheme.colorScheme
    val extras = ReceiptTheme.extraColors

    ElevatedCard(
        shape = RoundedCornerShape(34.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = cs.primaryContainer,
            contentColor = cs.onPrimaryContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                EyebrowText(
                    text = stringResource(R.string.label_period_spent),
                    color = cs.onPrimaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                )
                if (deltaPct != null) {
                    val isIncrease = deltaPct > 0
                    val chipBg = if (isIncrease) cs.errorContainer else cs.tertiaryContainer
                    val chipFg = if (isIncrease) cs.onErrorContainer else cs.onTertiaryContainer
                    val arrow = if (isIncrease) "▲" else "▼"
                    val deltaDesc = stringResource(
                        if (isIncrease) R.string.cd_delta_more else R.string.cd_delta_less,
                        abs(deltaPct),
                    )
                    Surface(
                        shape = CircleShape,
                        color = chipBg,
                        contentColor = chipFg,
                        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = deltaDesc },
                    ) {
                        Text(
                            text = "$arrow ${abs(deltaPct)}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            AnimatedContent(
                targetState = totalSpent to currency,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "analytics_hero_spent",
            ) { (spent, cur) ->
                MoneyText(
                    cents = spent,
                    currency = cur,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 76.sp, lineHeight = 80.sp),
                    color = cs.onPrimaryContainer,
                    minFontSize = 28.sp,
                    currencyScale = 0.36f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (totalIncome > 0L || totalSpent > 0L) {
                Spacer(Modifier.height(16.dp))
                val sum = (totalIncome + totalSpent).coerceAtLeast(1L).toFloat()
                val incomeFrac = (totalIncome / sum).coerceIn(0f, 1f)
                val spentFrac = (totalSpent / sum).coerceIn(0f, 1f)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "${stringResource(R.string.label_income)}: ${Formatters.formatMoney(totalIncome, currency)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = cs.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${stringResource(R.string.label_spent)}: ${Formatters.formatMoney(totalSpent, currency)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = cs.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape),
                ) {
                    if (incomeFrac > 0.01f) {
                        Box(
                            modifier = Modifier
                                .weight(incomeFrac)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(cs.primary),
                        )
                    }
                    if (spentFrac > 0.01f) {
                        Box(
                            modifier = Modifier
                                .weight(spentFrac)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(extras.expense),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LocalInsightsCard(insights: List<String>) {
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = cs.tertiaryContainer,
            contentColor = cs.onTertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(cs.tertiary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sparkle),
                        contentDescription = null,
                        tint = cs.onTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                EyebrowText(
                    text = stringResource(R.string.section_analytics_insights),
                    color = cs.onTertiaryContainer,
                )
            }
            for (line in insights) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(cs.tertiary),
                    )
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onTertiaryContainer,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategorySpendingCard(
    categories: List<CategorySum>,
    totalSpent: Long,
    period: AnalyticsPeriod,
    currency: String,
    selectedCategoryId: Long?,
    onSelectCategory: (Long) -> Unit,
) {
    val nonZero = remember(categories) { categories.filter { it.sumCents > 0L } }
    val pieProducer = remember { PieChartModelProducer() }
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    LaunchedEffect(nonZero) {
        if (nonZero.isNotEmpty()) {
            pieProducer.runTransaction {
                pieModel {
                    series(nonZero.map { it.sumCents / 100.0 })
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = surfaceColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    EyebrowText(text = stringResource(R.string.section_spending_by_category))
                    if (nonZero.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.label_tap_category_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (nonZero.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(MaterialShapes.ClamShell.toShape())
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        AqshLogo(size = 44.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.empty_stats_spending),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val denom = if (totalSpent > 0L) totalSpent else nonZero.sumOf { it.sumCents }.coerceAtLeast(1L)
                val selectedCat = nonZero.firstOrNull { it.categoryId == selectedCategoryId }

                val slices = remember(nonZero, selectedCategoryId, surfaceColor) {
                    nonZero.map { cat ->
                        val isSelected = selectedCategoryId == cat.categoryId
                        val alpha = if (selectedCategoryId == null || isSelected) 1f else 0.35f
                        PieChart.Slice(
                            fill = Fill(Color(cat.color).copy(alpha = alpha)),
                            strokeFill = Fill(surfaceColor),
                            strokeThickness = 3.dp,
                            offsetFromCenter = if (isSelected) 8.dp else 0.dp,
                        )
                    }
                }
                val pieChart = rememberPieChart(
                    sliceProvider = PieChart.SliceProvider.series(slices),
                    spacing = if (nonZero.size > 1) 4.dp else 0.dp,
                    innerSize = PieSize.Inner.fixed(138.dp),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PieChartHost(
                        chart = pieChart,
                        modelProducer = pieProducer,
                        modifier = Modifier.size(228.dp),
                    )
                    // Wide 138dp center hole with auto-sized MoneyText so it never overflows into the ring
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(120.dp)
                            .clip(CircleShape)
                            .clickable(enabled = selectedCat != null) {
                                selectedCat?.let { onSelectCategory(it.categoryId) }
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        AnimatedContent(
                            targetState = selectedCat,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "donut_center",
                        ) { cat ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = cat?.name ?: stringResource(R.string.donut_center_spent),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(2.dp))
                                MoneyText(
                                    cents = cat?.sumCents ?: totalSpent,
                                    currency = currency,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    minFontSize = 12.sp,
                                    currencyScale = 0.52f,
                                )
                                if (cat != null) {
                                    val share = ((cat.sumCents * 100.0) / denom).roundToInt().coerceIn(0, 100)
                                    Text(
                                        text = "$share%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (cat in categories) {
                        val isSelected = selectedCategoryId == cat.categoryId
                        CategoryLegendRow(
                            cat = cat,
                            denom = denom,
                            limitScaleMonths = period.monthsCount,
                            currency = currency,
                            selected = isSelected,
                            onClick = { onSelectCategory(cat.categoryId) },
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
    selected: Boolean,
    onClick: () -> Unit,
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
    val rowBg = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f) else Color.Transparent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(rowBg)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                this.selected = selected
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(expressiveAvatarShape(cat.name))
                    .background(Color(cat.color).copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = Formatters.merchantInitial(cat.name),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(cat.color),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = cat.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(
                    text = "$sharePct%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            MoneyText(
                cents = cat.sumCents,
                currency = currency,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                minFontSize = 12.sp,
                currencyScale = 0.72f,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (hasLimit) {
            LinearWavyProgressIndicator(
                progress = { progress },
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            val limitStr = Formatters.formatMoney(scaledLimit, currency)
            Text(
                text = stringResource(
                    if (overLimit) R.string.label_limit_exceeded else R.string.label_limit_progress,
                    limitStr,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (overLimit) extras.expense else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LinearProgressIndicator(
                progress = { progress },
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
            )
        }
    }
}

@Composable
private fun DailySpendingCard(
    dailySpending: List<Pair<Int, Double>>,
    highlightX: Int?,
    peakLabel: String,
    peakAmountCents: Long,
    currency: String,
    isMonthly: Boolean,
) {
    val producer = remember { CartesianChartModelProducer() }
    val cs = MaterialTheme.colorScheme
    val barShape = remember { RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp) }

    // Solid colorScheme fills only (no gradients, per M3 skill)
    val defaultColumn = remember(cs.primary, barShape) {
        LineComponent(fill = Fill(cs.primary), thickness = 14.dp, shape = barShape)
    }
    val highlightColumn = remember(cs.tertiary, barShape) {
        LineComponent(fill = Fill(cs.tertiary), thickness = 16.dp, shape = barShape)
    }
    val columnProvider = remember(defaultColumn, highlightColumn, highlightX) {
        object : ColumnCartesianLayer.ColumnProvider {
            override fun getColumn(
                entry: ColumnCartesianLayerModel.Entry,
                seriesIndex: Int,
                extraStore: ExtraStore,
            ): LineComponent = if (highlightX != null && entry.x.toInt() == highlightX) {
                highlightColumn
            } else {
                defaultColumn
            }

            override fun getWidestSeriesColumn(seriesIndex: Int, extraStore: ExtraStore): LineComponent =
                highlightColumn
        }
    }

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

    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                EyebrowText(
                    text = stringResource(
                        if (isMonthly) R.string.section_daily_spending else R.string.section_monthly_spending,
                    ),
                    modifier = Modifier.weight(1f),
                )
                if (peakLabel.isNotEmpty() && peakAmountCents > 0L) {
                    Surface(
                        shape = CircleShape,
                        color = cs.tertiaryContainer,
                        contentColor = cs.onTertiaryContainer,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.label_peak_day,
                                peakLabel,
                                Formatters.formatMoney(peakAmountCents, currency),
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            ProvideVicoTheme(
                rememberM3VicoTheme(columnCartesianLayerColors = listOf(cs.primary)),
            ) {
                CartesianChartHost(
                    chart = rememberCartesianChart(
                        rememberColumnCartesianLayer(columnProvider = columnProvider, columnCollectionSpacing = 3.dp),
                        startAxis = VerticalAxis.rememberStart(
                            line = null,
                            tick = null,
                            guideline = null,
                            valueFormatter = CartesianValueFormatter { _, v, _ -> Formatters.formatCompactMoney(v) },
                        ),
                        bottomAxis = HorizontalAxis.rememberBottom(
                            line = null,
                            tick = null,
                            guideline = null,
                            valueFormatter = CartesianValueFormatter { _, v, _ ->
                                if (isMonthly) v.toInt().toString() else shortMonthRu(v.toInt())
                            },
                            itemPlacer = remember(isMonthly) {
                                HorizontalAxis.ItemPlacer.aligned(spacing = { if (isMonthly) 5 else 1 })
                            },
                        ),
                    ),
                    modelProducer = producer,
                    // Whole period at once: no horizontal scrolling inside a vertically scrolling screen.
                    scrollState = rememberVicoScrollState(scrollEnabled = false),
                    zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(184.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopMerchantsCard(
    merchants: List<MerchantSum>,
    currency: String,
) {
    val cs = MaterialTheme.colorScheme
    val maxSum = merchants.maxOfOrNull { it.sumCents }?.coerceAtLeast(1L) ?: 1L

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EyebrowText(text = stringResource(R.string.section_top_merchants))
            merchants.forEachIndexed { idx, m ->
                val progress = (m.sumCents.toFloat() / maxSum.toFloat()).coerceIn(0f, 1f)
                val badgeBg = when (idx) {
                    0 -> cs.primaryContainer
                    1 -> cs.secondaryContainer
                    else -> cs.tertiaryContainer
                }
                val badgeFg = when (idx) {
                    0 -> cs.onPrimaryContainer
                    1 -> cs.onSecondaryContainer
                    else -> cs.onTertiaryContainer
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(expressiveAvatarShape(m.merchant))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                color = badgeFg,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = m.merchant,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        MoneyText(
                            cents = m.sumCents,
                            currency = currency,
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                            minFontSize = 12.sp,
                            currencyScale = 0.72f,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (idx == 0) cs.primary else cs.secondary,
                        trackColor = cs.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlanBudgetCard(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = cs.secondaryContainer,
            contentColor = cs.onSecondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(cs.secondary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle),
                    contentDescription = null,
                    tint = cs.onSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_plan_budget),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.action_plan_budget_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSecondaryContainer.copy(alpha = 0.8f),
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

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                    EyebrowText(text = stringResource(R.string.section_incomes))
                    Spacer(Modifier.height(4.dp))
                    MoneyText(
                        cents = totalIncome,
                        currency = currency,
                        style = MaterialTheme.typography.headlineSmall,
                        color = extras.income,
                        minFontSize = 16.sp,
                        currencyScale = 0.52f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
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
                        .padding(horizontal = 20.dp, vertical = 18.dp),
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
                                MoneyText(
                                    cents = inc.amountCents,
                                    currency = currency,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extras.income,
                                    showPlus = true,
                                    minFontSize = 12.sp,
                                    currencyScale = 0.7f,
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

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            EyebrowText(text = stringResource(R.string.section_incomes_by_category))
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
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = extras.onIncomeContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        MoneyText(
                            cents = row.sumCents,
                            currency = currency,
                            style = MaterialTheme.typography.titleSmall,
                            color = extras.income,
                            showPlus = true,
                            minFontSize = 12.sp,
                            currencyScale = 0.7f,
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
                            .height(8.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }
    }
}
