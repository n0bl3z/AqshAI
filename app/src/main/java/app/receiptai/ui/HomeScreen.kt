package app.receiptai.ui

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.data.AccountBalance
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.CategorySum
import app.receiptai.data.Goal
import app.receiptai.data.Receipt
import app.receiptai.data.Recurring
import app.receiptai.data.Repo
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToLong

private const val HOME_RECENT_RECEIPTS = 8

data class ReceiptRow(
    val receipt: Receipt,
    val topCategory: Category?,
)

data class HomeUiState(
    val month: YearMonth = YearMonth.now(),
    val currency: String = "KZT",
    val totalBalanceCents: Long = 0L,
    val accounts: List<AccountBalance> = emptyList(),
    val incomeCents: Long = 0L,
    val spentCents: Long = 0L,
    val rows: List<ReceiptRow> = emptyList(),
    val budgets: List<CategorySum> = emptyList(),
    val upcomingRecurring: List<Recurring> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val insights: String = "",
    /** False until the first load finishes: avoids flashing "0 ₸" and the empty state on start. */
    val loaded: Boolean = false,
)

private data class HomeLoaded(
    val accounts: List<AccountBalance>,
    val incomeCents: Long,
    val spentCents: Long,
    val rows: List<ReceiptRow>,
    val budgets: List<CategorySum>,
    val upcomingRecurring: List<Recurring>,
    val goals: List<Goal>,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var insightsJob: Job? = null

    fun refresh(month: YearMonth) {
        val (from, to) = Formatters.monthRange(month)
        val currency = Formatters.defaultCurrency(app)

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val accounts = Repo.accounts(app)
            val loaded = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                val inc = dao.incomeSum(from, to)
                val sp = dao.spentSum(from, to)
                val receipts = dao.receipts(from, to)
                val allCategories = dao.categories()
                val catMap = allCategories.associateBy { it.id }
                val mapped = receipts.map { r ->
                    val topCat = dao.items(r.id)
                        .groupBy { it.categoryId }
                        .maxByOrNull { (_, list) -> list.sumOf { it.sumCents } }
                        ?.key
                        ?.let { catMap[it] }
                    ReceiptRow(r, topCat)
                }
                val spentByCat = dao.spentByCategory(from, to).associateBy { it.categoryId }
                val budgets = allCategories
                    .filter { it.limitCents > 0L }
                    .map { c ->
                        spentByCat[c.id] ?: CategorySum(
                            categoryId = c.id,
                            name = c.name,
                            color = c.color,
                            limitCents = c.limitCents,
                            sumCents = 0L,
                        )
                    }
                    .sortedByDescending { it.sumCents.toDouble() / it.limitCents.coerceAtLeast(1L).toDouble() }

                val in7Days = LocalDate.now()
                    .plusDays(8)
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                val upcoming = dao.dueRecurring(in7Days)
                val goals = dao.goals()

                HomeLoaded(
                    accounts = accounts,
                    incomeCents = inc,
                    spentCents = sp,
                    rows = mapped,
                    budgets = budgets,
                    upcomingRecurring = upcoming,
                    goals = goals,
                )
            }
            _state.update {
                it.copy(
                    month = month,
                    currency = currency,
                    totalBalanceCents = loaded.accounts.sumOf { ab -> ab.balanceCents },
                    accounts = loaded.accounts,
                    incomeCents = loaded.incomeCents,
                    spentCents = loaded.spentCents,
                    rows = loaded.rows,
                    budgets = loaded.budgets,
                    upcomingRecurring = loaded.upcomingRecurring,
                    goals = loaded.goals,
                    loaded = true,
                )
            }
        }

        insightsJob?.cancel()
        insightsJob = viewModelScope.launch {
            val tips = try {
                Analyzers.insights(app, from, to).trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ""
            }
            _state.update { it.copy(insights = tips) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    selectedMonth: YearMonth,
    dataVersion: Long,
    onShiftMonth: (Long) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onOpenChat: () -> Unit,
    onScanFirst: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    onOpenAllReceipts: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenAccounts: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(selectedMonth, dataVersion) {
        viewModel.refresh(selectedMonth)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AqshLogo(size = 36.dp)
                        // A clipped "Aqsh…" looks broken: drop the word and keep the logo when it can't fit.
                        var nameFits by remember { mutableStateOf(true) }
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            softWrap = false,
                            onTextLayout = { if (it.hasVisualOverflow) nameFits = false },
                            modifier = Modifier.graphicsLayer { alpha = if (nameFits) 1f else 0f },
                        )
                    }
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
        if (!state.loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator()
            }
            return@Scaffold
        }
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
            item(key = "balance_hero") {
                StaggeredEntrance(index = 0) {
                    BalanceHeroCard(
                        totalBalanceCents = state.totalBalanceCents,
                        accountsCount = state.accounts.size,
                        incomeCents = state.incomeCents,
                        spentCents = state.spentCents,
                        currency = state.currency,
                        onOpenAccounts = onOpenAccounts,
                    )
                }
            }

            if (state.accounts.isNotEmpty()) {
                item(key = "accounts_carousel") {
                    StaggeredEntrance(index = 1) {
                        HomeAccountsCarousel(
                            accounts = state.accounts,
                            onOpenAccounts = onOpenAccounts,
                        )
                    }
                }
            }

            if (state.month == YearMonth.now() && (state.spentCents > 0L || state.incomeCents > 0L)) {
                item(key = "forecast_card") {
                    StaggeredEntrance(index = 2) {
                        ForecastCard(
                            month = state.month,
                            spentCents = state.spentCents,
                            incomeCents = state.incomeCents,
                            currency = state.currency,
                        )
                    }
                }
            }

            if (state.budgets.isNotEmpty()) {
                item(key = "budgets_card") {
                    StaggeredEntrance(index = 3) {
                        BudgetsHomeCard(
                            budgets = state.budgets,
                            currency = state.currency,
                            onClick = onOpenCategories,
                        )
                    }
                }
            }

            if (state.upcomingRecurring.isNotEmpty()) {
                item(key = "upcoming_card") {
                    StaggeredEntrance(index = 4) {
                        UpcomingRecurringCard(
                            items = state.upcomingRecurring,
                            onClick = onOpenRecurring,
                        )
                    }
                }
            }

            item(key = "goals_card") {
                StaggeredEntrance(index = 5) {
                    GoalsHomeCard(
                        goals = state.goals,
                        currency = state.currency,
                        onClick = onOpenGoals,
                    )
                }
            }

            if (state.insights.isNotEmpty()) {
                item(key = "ai_insights") {
                    AiInsightCard(
                        text = state.insights,
                        onClick = onOpenChat,
                    )
                }
            }

            if (state.rows.isEmpty()) {
                item(key = "empty_state") {
                    HomeEmptyState(
                        onScanFirst = onScanFirst,
                        onOpenAllReceipts = onOpenAllReceipts,
                    )
                }
            } else {
                item(key = "receipts_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.section_recent_receipts),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = state.rows.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onOpenAllReceipts) {
                            Text(stringResource(R.string.action_all_short))
                        }
                    }
                }

                item(key = "receipts_list_card") {
                    Card(
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Home is a summary: the latest few receipts, the full month lives in "Все чеки".
                        val recent = state.rows.take(HOME_RECENT_RECEIPTS)
                        Column {
                            recent.forEachIndexed { index, row ->
                                ReceiptListRow(
                                    row = row,
                                    onClick = { onOpenReceipt(row.receipt.id) },
                                )
                                if (index < recent.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                            if (state.rows.size > recent.size) {
                                FilledTonalButton(
                                    onClick = onOpenAllReceipts,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.action_all_receipts_count, state.rows.size))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MonthStepperActions(
    month: YearMonth,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickMonth: () -> Unit,
) {
    // Arrows only when there is room; the month chip alone still opens the picker.
    val conf = LocalConfiguration.current
    val showArrows = conf.screenWidthDp >= 380 && conf.fontScale <= 1.15f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(end = 4.dp),
    ) {
        if (showArrows) {
            TonalRoundIconButton(
                onClick = onPrev,
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.prev_month),
            )
        }
        Surface(
            onClick = onPickMonth,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.widthIn(max = 152.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    text = Formatters.monthTitle(month),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = stringResource(R.string.pick_month),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (showArrows) {
            TonalRoundIconButton(
                onClick = onNext,
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.next_month),
            )
        }
    }
}

@Composable
private fun BalanceHeroCard(
    totalBalanceCents: Long,
    accountsCount: Int,
    incomeCents: Long,
    spentCents: Long,
    currency: String,
    onOpenAccounts: () -> Unit,
) {
    val extras = ReceiptTheme.extraColors

    // Payground-inspired vivid tonal hero card with heavy condensed Roboto Flex Display numeral
    ElevatedCard(
        shape = RoundedCornerShape(34.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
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
                    text = stringResource(R.string.label_total_balance),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onOpenAccounts,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "${stringResource(R.string.section_accounts)} · ${accountsCount.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            AnimatedContent(
                targetState = totalBalanceCents to currency,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "balance_change",
            ) { (balance, cur) ->
                MoneyText(
                    cents = balance,
                    currency = cur,
                    // The one hero moment of the app: as big as the width allows, autoSize steps it down.
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 76.sp, lineHeight = 80.sp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    minFontSize = 28.sp,
                    currencyScale = 0.36f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MetricTile(
                    label = stringResource(R.string.label_income),
                    amountCents = incomeCents,
                    currency = currency,
                    dotColor = extras.income,
                    amountColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.label_spent),
                    amountCents = spentCents,
                    currency = currency,
                    dotColor = extras.expense,
                    amountColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeAccountsCarousel(
    accounts: List<AccountBalance>,
    onOpenAccounts: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.section_accounts),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenAccounts) {
                Text(stringResource(R.string.action_all_short))
            }
        }

        val carouselState = rememberCarouselState { accounts.size }
        HorizontalUncontainedCarousel(
            state = carouselState,
            itemWidth = 228.dp,
            itemSpacing = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp),
        ) { index ->
            val ab = accounts[index]
            val acc = ab.account
            val bg = Color(acc.color)
            val fg = onVividColor(bg)
            val badgeShape = expressiveAccountBadgeShape(acc.id, acc.isDefault)

            Surface(
                onClick = onOpenAccounts,
                shape = RoundedCornerShape(28.dp),
                color = bg,
                contentColor = fg,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .maskClip(RoundedCornerShape(28.dp)),
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(badgeShape)
                                .background(fg.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = Formatters.merchantInitial(acc.bank.ifBlank { acc.name }),
                                style = MaterialTheme.typography.titleMedium,
                                color = fg,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = acc.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = formatAccountSubtitle(acc.bank, acc.cardLast4, accountTypeLabel(acc.type)),
                                style = MaterialTheme.typography.bodySmall,
                                color = fg.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    MoneyText(
                        cents = ab.balanceCents,
                        currency = acc.currency,
                        style = MaterialTheme.typography.displaySmall,
                        color = fg,
                        minFontSize = 18.sp,
                        currencyScale = 0.46f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MetricTile(
    label: String,
    amountCents: Long,
    currency: String,
    dotColor: Color,
    amountColor: Color,
    modifier: Modifier = Modifier,
) {
    // Implicit grouping inside the hero: no nested container, just a marker, an eyebrow and the amount.
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(8.dp))
            EyebrowText(
                text = label,
                color = amountColor,
            )
        }
        Spacer(Modifier.height(4.dp))
        MoneyText(
            cents = amountCents,
            currency = currency,
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
            color = amountColor,
            minFontSize = 13.sp,
            currencyScale = 0.56f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AiInsightCard(
    text: String,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sparkle),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.label_insights),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                AssistChip(
                    onClick = onClick,
                    label = { Text(stringResource(R.string.label_ask_ai_short)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeEmptyState(
    onScanFirst: () -> Unit,
    onOpenAllReceipts: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(MaterialShapes.SoftBurst.toShape())
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            AqshLogo(size = 68.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.empty_receipts_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empty_receipts_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onScanFirst,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.cta_scan_first_receipt))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onOpenAllReceipts) {
            Text(stringResource(R.string.profile_row_all_receipts))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReceiptListRow(
    row: ReceiptRow,
    onClick: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val r = row.receipt
    val merchant = r.merchant.ifBlank { stringResource(R.string.untitled_merchant) }
    val rawCatColor = row.topCategory?.color ?: MaterialTheme.colorScheme.primary.toArgb()
    val readableTint = Formatters.readableCategoryColor(rawCatColor, dark)
    val softBg = Color(rawCatColor).copy(alpha = if (dark) 0.24f else 0.15f)
    val isTransfer = Formatters.isTransferCategory(row.topCategory?.name)
    val avatarShape = if (isTransfer) {
        MaterialShapes.Clover4Leaf.toShape()
    } else {
        expressiveAvatarShape(row.topCategory?.name ?: merchant)
    }

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(avatarShape)
                    .background(softBg),
                contentAlignment = Alignment.Center,
            ) {
                if (isTransfer) {
                    Icon(
                        painter = painterResource(R.drawable.ic_transfer),
                        contentDescription = null,
                        tint = readableTint,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Text(
                        text = Formatters.merchantInitial(merchant),
                        style = MaterialTheme.typography.titleMedium,
                        color = readableTint,
                    )
                }
            }
        },
        headlineContent = {
            Text(
                text = merchant,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = Formatters.formatShortDate(r.dateMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                row.topCategory?.name?.takeIf { it.isNotBlank() }?.let { catName ->
                    Surface(shape = CircleShape, color = softBg) {
                        Text(
                            text = catName,
                            style = MaterialTheme.typography.labelMedium,
                            color = readableTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        trailingContent = {
            Text(
                text = Formatters.formatMoney(r.totalCents, r.currency),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}

@Composable
private fun ForecastCard(
    month: YearMonth,
    spentCents: Long,
    incomeCents: Long,
    currency: String,
) {
    val today = remember { LocalDate.now() }
    val daysPassed = today.dayOfMonth.coerceAtLeast(1)
    val daysInMonth = month.lengthOfMonth().coerceAtLeast(1)
    val daysLeft = (daysInMonth - today.dayOfMonth + 1).coerceAtLeast(1)
    // Estimates are shown in whole currency units: kopecks on a forecast are false precision.
    fun wholeUnits(cents: Double): Long = (cents / 100.0).roundToLong() * 100L
    val avgPerDayCents = wholeUnits(spentCents.toDouble() / daysPassed)
    val forecastCents = wholeUnits(spentCents.toDouble() / daysPassed * daysInMonth)
    val safePerDayCents = if (incomeCents > 0L) {
        wholeUnits((incomeCents - spentCents).coerceAtLeast(0L).toDouble() / daysLeft)
    } else null
    val extras = ReceiptTheme.extraColors

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EyebrowText(text = stringResource(R.string.section_forecast))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_spent_so_far),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    MoneyText(
                        cents = spentCents,
                        currency = currency,
                        style = MaterialTheme.typography.titleLarge,
                        minFontSize = 13.sp,
                        currencyScale = 0.56f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                VerticalDivider(
                    modifier = Modifier
                        .height(34.dp)
                        .padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_avg_per_day),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    MoneyText(
                        cents = avgPerDayCents,
                        currency = currency,
                        style = MaterialTheme.typography.titleLarge,
                        minFontSize = 13.sp,
                        currencyScale = 0.56f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.label_month_end_forecast),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                MoneyText(
                    cents = forecastCents,
                    currency = currency,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (incomeCents > 0L && forecastCents > incomeCents) extras.expense else MaterialTheme.colorScheme.onSurface,
                    minFontSize = 13.sp,
                    currencyScale = 0.6f,
                )
            }
            if (safePerDayCents != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (safePerDayCents == 0L) MaterialTheme.colorScheme.errorContainer else extras.incomeContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            R.string.label_can_spend_per_day,
                            Formatters.formatMoney(safePerDayCents, currency),
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = if (safePerDayCents == 0L) MaterialTheme.colorScheme.onErrorContainer else extras.onIncomeContainer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetsHomeCard(
    budgets: List<CategorySum>,
    currency: String,
    onClick: () -> Unit,
) {
    val extras = ReceiptTheme.extraColors
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.section_budgets),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.title_categories),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (cat in budgets.take(4)) {
                val over = cat.sumCents > cat.limitCents
                val progress = (cat.sumCents.toFloat() / cat.limitCents.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(cat.color)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = cat.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${Formatters.formatMoney(cat.sumCents, currency)} / ${Formatters.formatMoney(cat.limitCents, currency)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (over) extras.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (over) extras.expense else Color(cat.color),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpcomingRecurringCard(
    items: List<Recurring>,
    onClick: () -> Unit,
) {
    val extras = ReceiptTheme.extraColors
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.section_upcoming_payments),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.title_recurring),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (rec in items.take(4)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = rec.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = Formatters.formatShortDate(rec.nextDateMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = (if (rec.isIncome) "+" else "") + Formatters.formatMoney(rec.amountCents, rec.currency),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (rec.isIncome) extras.income else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GoalsHomeCard(
    goals: List<Goal>,
    currency: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_goals_home),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (goals.isEmpty()) {
                        Text(
                            text = stringResource(R.string.home_goals_empty_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.title_goals),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (goal in goals.take(3)) {
                val progress = if (goal.targetCents > 0L) {
                    (goal.savedCents.toFloat() / goal.targetCents.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = goal.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${Formatters.formatMoney(goal.savedCents, currency)} / ${Formatters.formatMoney(goal.targetCents, currency)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        color = Color(goal.color),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
