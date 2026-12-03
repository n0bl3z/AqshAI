package app.receiptai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.receiptai.R
import app.receiptai.data.AppDatabase
import app.receiptai.data.Receipt
import app.receiptai.data.Source
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * CONTRACT (round 4, Codex): every saved receipt and manual expense as a gallery, newest first.
 * dataVersion changes whenever data changes (reload); onOpenReceipt opens the receipt editor.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ReceiptsScreen(dataVersion: Long, onOpenReceipt: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val factory = remember(context) {
        viewModelFactory { initializer { ReceiptsViewModel(context.applicationContext) } }
    }
    val model: ReceiptsViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(dataVersion) { model.load() }
    var filter by rememberSaveable { mutableStateOf(ReceiptFilter.ALL) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val gridState = rememberLazyGridState()
    val fallbackCurrency = Formatters.defaultCurrency(context)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "Все чеки",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 8.dp)) {
                        TonalRoundIconButton(
                            onClick = onBack,
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    Box(modifier = Modifier.padding(end = 8.dp)) {
                        TonalRoundIconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen && query.isNotEmpty()) {
                                    query = ""
                                    gridState.requestScrollToItem(0)
                                }
                            },
                            imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchOpen) "Закрыть поиск" else "Поиск по продавцу",
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        gridState.requestScrollToItem(0)
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
                    label = { Text("Название продавца") },
                    singleLine = true,
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReceiptFilter.entries.forEach {
                    FilterChip(
                        selected = filter == it,
                        onClick = {
                            if (filter != it) {
                                filter = it
                                gridState.requestScrollToItem(0)
                            }
                        },
                        label = { Text(it.label) },
                    )
                }
            }
            when (val result = state) {
                GalleryState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                GalleryState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Не удалось загрузить чеки")
                        TextButton(onClick = model::load) { Text("Повторить") }
                    }
                }
                is GalleryState.Ready -> {
                    val groups = remember(result.receipts, filter, query, fallbackCurrency) {
                        groupReceipts(result.receipts, filter, query, fallbackCurrency)
                    }
                    if (groups.isEmpty()) {
                        GalleryEmpty(hasReceipts = result.receipts.isNotEmpty())
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(160.dp),
                            state = gridState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            groups.forEach { group ->
                                stickyHeader(key = group.month.toString(), contentType = "month") {
                                    val amounts = group.totals.entries.joinToString(" + ") { (currency, amount) ->
                                        Formatters.formatMoney(amount, currency)
                                    }
                                    Text(
                                        "${Formatters.monthTitle(group.month)} · ${receiptCount(group.receipts.size)} · $amounts",
                                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                                            .padding(vertical = 8.dp).semantics { heading() },
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                items(group.receipts, key = { it.receipt.id }, contentType = { "receipt" }) {
                                    GalleryCard(it, fallbackCurrency, onOpenReceipt)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private class ReceiptsViewModel(private val context: Context) : ViewModel() {
    private val mutableState = MutableStateFlow<GalleryState>(GalleryState.Loading)
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (mutableState.value == GalleryState.Error) mutableState.value = GalleryState.Loading
            mutableState.value = try {
                val items = withContext(Dispatchers.IO) {
                    AppDatabase.get(context).dao().receipts(0, Long.MAX_VALUE).map {
                        GalleryReceipt(it, ReceiptFiles.isImageUri(context, it.fileUri))
                    }
                }
                GalleryState.Ready(items)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                GalleryState.Error
            }
        }
    }
}

private sealed interface GalleryState {
    data object Loading : GalleryState
    data object Error : GalleryState
    data class Ready(val receipts: List<GalleryReceipt>) : GalleryState
}

internal enum class ReceiptFilter(val label: String) { ALL("Все"), PHOTO("С фото"), MANUAL("Вручную") }

internal data class GalleryReceipt(val receipt: Receipt, val hasPhoto: Boolean)

internal data class ReceiptMonth(
    val month: YearMonth,
    val receipts: List<GalleryReceipt>,
    val totals: Map<String, Long>,
)

internal fun groupReceipts(
    entries: List<GalleryReceipt>,
    filter: ReceiptFilter,
    query: String,
    fallbackCurrency: String,
    zone: ZoneId = ZoneId.systemDefault(),
): List<ReceiptMonth> {
    val search = query.trim()
    return entries.asSequence()
        .filter {
            when (filter) {
                ReceiptFilter.ALL -> true
                ReceiptFilter.PHOTO -> it.hasPhoto
                ReceiptFilter.MANUAL -> it.receipt.source == Source.MANUAL
            }
        }
        .filter { it.receipt.merchant.contains(search, ignoreCase = true) }
        .sortedWith(compareByDescending<GalleryReceipt> { it.receipt.dateMillis }.thenByDescending { it.receipt.id })
        .groupBy { YearMonth.from(Instant.ofEpochMilli(it.receipt.dateMillis).atZone(zone)) }
        .map { (month, receipts) ->
            val totals = receipts.groupingBy { it.receipt.currency.ifBlank { fallbackCurrency } }
                .fold(0L) { total, entry -> total + entry.receipt.totalCents }
            ReceiptMonth(month, receipts, totals)
        }
}

internal fun receiptCount(count: Int): String {
    val word = when {
        count % 100 in 11..14 -> "чеков"
        count % 10 == 1 -> "чек"
        count % 10 in 2..4 -> "чека"
        else -> "чеков"
    }
    return "$count $word"
}

@Composable
private fun GalleryEmpty(hasReceipts: Boolean) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (hasReceipts) "Чеки не найдены" else "Пока нет чеков", style = MaterialTheme.typography.titleMedium)
            Text(
                if (hasReceipts) "Измените запрос или фильтр." else "Добавьте чек или расход через кнопку «+» на главном экране.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GalleryCard(entry: GalleryReceipt, fallbackCurrency: String, onOpenReceipt: (Long) -> Unit) {
    val receipt = entry.receipt
    val merchant = receipt.merchant.ifBlank { "Без названия" }
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = { onOpenReceipt(receipt.id) },
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val photoMask = expressivePhotoShape(receipt.id)
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(colors.surfaceContainerHighest)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (receipt.source == Source.MANUAL && receipt.fileUri.isNullOrBlank()) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(expressiveAvatarShape(merchant))
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Formatters.merchantInitial(receipt.merchant), color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleLarge)
                }
            } else {
                Icon(
                    painterResource(if (entry.hasPhoto) R.drawable.ic_photo else R.drawable.ic_document),
                    contentDescription = if (entry.hasPhoto) null else "Чек",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
            }
            if (entry.hasPhoto) {
                AsyncImage(
                    model = receipt.fileUri?.toUri(),
                    contentDescription = "Фото чека",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(photoMask),
                )
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(merchant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Formatters.formatDate(receipt.dateMillis), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            MoneyText(
                cents = receipt.totalCents,
                currency = receipt.currency.ifBlank { fallbackCurrency },
                style = MaterialTheme.typography.titleMedium,
                color = colors.primary,
                minFontSize = 13.sp,
                currencyScale = 0.62f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
