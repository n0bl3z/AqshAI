package app.receiptai.ui

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import app.receiptai.data.Receipt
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
import java.time.YearMonth

data class ReceiptRow(
    val receipt: Receipt,
    val topCategory: Category?,
)

data class HomeUiState(
    val month: YearMonth = YearMonth.now(),
    val currency: String = "KZT",
    val incomeCents: Long = 0L,
    val spentCents: Long = 0L,
    val rows: List<ReceiptRow> = emptyList(),
    val insights: String = "",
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
            val (income, spent, rows) = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                val inc = dao.incomeSum(from, to)
                val sp = dao.spentSum(from, to)
                val receipts = dao.receipts(from, to)
                val catMap = dao.categories().associateBy { it.id }
                val mapped = receipts.map { r ->
                    val topCat = dao.items(r.id)
                        .groupBy { it.categoryId }
                        .maxByOrNull { (_, list) -> list.sumOf { it.sumCents } }
                        ?.key
                        ?.let { catMap[it] }
                    ReceiptRow(r, topCat)
                }
                Triple(inc, sp, mapped)
            }
            _state.update {
                it.copy(
                    month = month,
                    currency = currency,
                    incomeCents = income,
                    spentCents = spent,
                    rows = rows,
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

@Composable
fun HomeScreen(
    selectedMonth: YearMonth,
    dataVersion: Long,
    onShiftMonth: (Long) -> Unit,
    onOpenChat: () -> Unit,
    onScanFirst: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(selectedMonth, dataVersion) {
        viewModel.refresh(selectedMonth)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "month_pill") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MonthSwitcherPill(
                    month = selectedMonth,
                    onPrev = { onShiftMonth(-1) },
                    onNext = { onShiftMonth(1) },
                )
            }
        }

        item(key = "balance_hero") {
            BalanceHeroCard(
                incomeCents = state.incomeCents,
                spentCents = state.spentCents,
                currency = state.currency,
            )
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
                HomeEmptyState(onScanFirst = onScanFirst)
            }
        } else {
            item(key = "receipts_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.section_recent_receipts),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = state.rows.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            items(state.rows, key = { it.receipt.id }) { row ->
                ReceiptListCard(
                    row = row,
                    onClick = { onOpenReceipt(row.receipt.id) },
                )
            }
        }
    }
}

@Composable
fun MonthSwitcherPill(
    month: YearMonth,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ReceiptTheme.extraColors.outlineSubtle),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = onPrev) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = stringResource(R.string.prev_month),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = Formatters.monthTitle(month),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = 128.dp)
                    .padding(horizontal = 4.dp),
            )
            IconButton(onClick = onNext) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = stringResource(R.string.next_month),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun BalanceHeroCard(
    incomeCents: Long,
    spentCents: Long,
    currency: String,
) {
    val balance = incomeCents - spentCents
    val extras = ReceiptTheme.extraColors

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extras.outlineSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.label_balance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            AnimatedContent(
                targetState = Formatters.formatMoney(balance, currency),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "balance_change",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.displaySmall,
                    color = if (balance < 0L) extras.spentRed else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MetricBox(
                    label = stringResource(R.string.label_income),
                    amount = Formatters.formatMoney(incomeCents, currency),
                    dotColor = extras.incomeGreen,
                    amountColor = extras.incomeGreen,
                    modifier = Modifier.weight(1f),
                )
                MetricBox(
                    label = stringResource(R.string.label_spent),
                    amount = Formatters.formatMoney(spentCents, currency),
                    dotColor = extras.spentRed,
                    amountColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    amount: String,
    dotColor: Color,
    amountColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = amount,
                style = MaterialTheme.typography.titleLarge,
                color = amountColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AiInsightCard(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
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
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.label_ask_ai_short),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun HomeEmptyState(onScanFirst: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_empty_receipt),
            contentDescription = null,
            modifier = Modifier.size(112.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.empty_receipts_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empty_receipts_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onScanFirst,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.cta_scan_first_receipt))
        }
    }
}

@Composable
private fun ReceiptListCard(
    row: ReceiptRow,
    onClick: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val r = row.receipt
    val merchant = r.merchant.ifBlank { stringResource(R.string.untitled_merchant) }
    val rawCatColor = row.topCategory?.color ?: MaterialTheme.colorScheme.primary.toArgb()
    val readableTint = Formatters.readableCategoryColor(rawCatColor, dark)
    val softBg = Color(rawCatColor).copy(alpha = if (dark) 0.22f else 0.14f)
    val isTransfer = Formatters.isTransferCategory(row.topCategory?.name)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ReceiptTheme.extraColors.outlineSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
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
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = merchant,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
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
                        Surface(
                            shape = CircleShape,
                            color = softBg,
                        ) {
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
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = Formatters.formatMoney(r.totalCents, r.currency),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
