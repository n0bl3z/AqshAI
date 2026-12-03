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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.data.Account
import app.receiptai.data.AccountBalance
import app.receiptai.data.AccountType
import app.receiptai.data.AppDatabase
import app.receiptai.data.Repo
import app.receiptai.data.Transfer
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class BankPreset(val name: String, val color: Int)

val BANK_PRESETS = listOf(
    BankPreset("Kaspi", 0xFFE53935.toInt()),
    BankPreset("Halyk", 0xFF00897B.toInt()),
    BankPreset("Freedom", 0xFF2E7D32.toInt()),
    BankPreset("Jusan", 0xFFFB8C00.toInt()),
    BankPreset("Forte", 0xFFD81B60.toInt()),
    BankPreset("BCC", 0xFF3949AB.toInt()),
    BankPreset("Home Credit", 0xFF1E88E5.toInt()),
)

data class AccountsUiState(
    val accounts: List<AccountBalance> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val currency: String = "KZT",
    val snackbarMessage: String? = null,
)

class AccountsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(AccountsUiState())
    val state: StateFlow<AccountsUiState> = _state.asStateFlow()

    fun refresh() {
        val currency = Formatters.defaultCurrency(app)
        viewModelScope.launch {
            val accounts = Repo.accounts(app)
            val transfers = withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().transfers()
            }
            _state.update {
                it.copy(
                    accounts = accounts,
                    transfers = transfers,
                    currency = currency,
                )
            }
        }
    }

    fun saveAccount(
        editing: Account?,
        name: String,
        type: String,
        bank: String,
        cardLast4: String,
        currency: String,
        initialCents: Long,
        color: Int,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val cleanCur = currency.trim().uppercase(Locale.ROOT).ifEmpty { Formatters.defaultCurrency(app) }
            val entity = if (editing != null) {
                editing.copy(
                    name = name.trim(),
                    type = type,
                    bank = bank.trim(),
                    cardLast4 = cardLast4.trim(),
                    currency = cleanCur,
                    initialCents = initialCents,
                    color = color,
                )
            } else {
                Account(
                    name = name.trim(),
                    type = type,
                    bank = bank.trim(),
                    cardLast4 = cardLast4.trim(),
                    currency = cleanCur,
                    initialCents = initialCents,
                    color = color,
                    isDefault = false,
                )
            }
            withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                if (editing == null) dao.insert(entity) else dao.update(entity)
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_account_saved)) }
            refresh()
            onDone()
        }
    }

    fun deleteAccount(account: Account, onDone: () -> Unit) {
        if (account.isDefault) return
        viewModelScope.launch {
            Repo.deleteAccount(app, account.id)
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_account_deleted)) }
            refresh()
            onDone()
        }
    }

    fun saveTransfer(
        fromAccountId: Long,
        toAccountId: Long,
        amountCents: Long,
        dateMillis: Long,
        note: String,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().insert(
                    Transfer(
                        fromAccountId = fromAccountId,
                        toAccountId = toAccountId,
                        amountCents = amountCents,
                        dateMillis = dateMillis,
                        note = note.trim(),
                    ),
                )
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_transfer_saved)) }
            refresh()
            onDone()
        }
    }

    fun deleteTransfer(transfer: Transfer, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().delete(transfer)
            }
            _state.update { it.copy(snackbarMessage = app.getString(R.string.toast_transfer_deleted)) }
            refresh()
            onDone()
        }
    }

    fun consumeSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AccountsScreen(
    dataVersion: Long,
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: AccountsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var showTransferSheet by remember { mutableStateOf(false) }
    var accountToDelete by remember { mutableStateOf<Account?>(null) }
    var transferToDelete by remember { mutableStateOf<Transfer?>(null) }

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

    val totalBalance = remember(state.accounts) { state.accounts.sumOf { it.balanceCents } }
    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.account.id } }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_accounts),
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
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Total Balance Hero + Pill Actions (Payground-inspired)
            item(key = "accounts_hero") {
                ElevatedCard(
                    shape = RoundedCornerShape(32.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(22.dp)) {
                        EyebrowText(
                            text = stringResource(R.string.label_total_balance),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        )
                        Spacer(Modifier.height(6.dp))
                        MoneyText(
                            cents = totalBalance,
                            currency = state.currency,
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            minFontSize = 28.sp,
                            currencyScale = 0.36f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(18.dp))
                        val conf = LocalConfiguration.current
                        val roomyButtons = conf.screenWidthDp / conf.fontScale >= 320f
                        // Side by side when there is room, stacked otherwise: same label size either way.
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            maxItemsInEachRow = if (roomyButtons) 2 else 1,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = {
                                    editingAccount = null
                                    showAccountSheet = true
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                if (roomyButtons) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = stringResource(R.string.action_add_account),
                                    maxLines = 1,
                                    softWrap = false,
                                    // Shrink rather than cut an action label at large font / 360dp.
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            FilledTonalButton(
                                onClick = { showTransferSheet = true },
                                enabled = state.accounts.size >= 2,
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                if (roomyButtons) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_transfer),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = stringResource(R.string.action_transfer),
                                    maxLines = 1,
                                    softWrap = false,
                                    // Shrink rather than cut an action label at large font / 360dp.
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Cardfolio-style vivid stacked account cards
            itemsIndexed(state.accounts, key = { _, ab -> "acc_${ab.account.id}" }) { index, ab ->
                StaggeredEntrance(index = index) {
                    CardfolioAccountCard(
                        accountBalance = ab,
                        onEdit = {
                            editingAccount = ab.account
                            showAccountSheet = true
                        },
                        onDelete = if (ab.account.isDefault) null else ({ accountToDelete = ab.account }),
                    )
                }
            }

            // Recent transfers between accounts
            if (state.transfers.isNotEmpty()) {
                item(key = "transfers_header") {
                    Text(
                        text = stringResource(R.string.section_recent_transfers),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }
                item(key = "transfers_card") {
                    Card(
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            state.transfers.take(20).forEachIndexed { idx, transfer ->
                                val fromAcc = accountsById[transfer.fromAccountId]?.account
                                val toAcc = accountsById[transfer.toAccountId]?.account
                                val fromName = fromAcc?.name ?: stringResource(R.string.label_account)
                                val toName = toAcc?.name ?: stringResource(R.string.label_account)
                                val cur = fromAcc?.currency ?: state.currency

                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(MaterialShapes.Clover4Leaf.toShape())
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_transfer),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    },
                                    headlineContent = {
                                        Text(
                                            text = "$fromName → $toName",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    supportingContent = {
                                        val sub = buildString {
                                            append(Formatters.formatDate(transfer.dateMillis))
                                            if (transfer.note.isNotBlank()) append(" · ${transfer.note}")
                                        }
                                        Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = Formatters.formatMoney(transfer.amountCents, cur),
                                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            )
                                            IconButton(onClick = { transferToDelete = transfer }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = stringResource(R.string.action_delete),
                                                )
                                            }
                                        }
                                    },
                                )
                                if (idx < state.transfers.take(20).lastIndex) {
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
        }
    }

    if (showAccountSheet) {
        AccountEditorSheet(
            initial = editingAccount,
            defaultCurrency = state.currency,
            onDismiss = { showAccountSheet = false },
            onSave = { name, type, bank, last4, currency, initialCents, color ->
                showAccountSheet = false
                viewModel.saveAccount(
                    editing = editingAccount,
                    name = name,
                    type = type,
                    bank = bank,
                    cardLast4 = last4,
                    currency = currency,
                    initialCents = initialCents,
                    color = color,
                    onDone = onDataChanged,
                )
            },
        )
    }

    if (showTransferSheet && state.accounts.size >= 2) {
        TransferBottomSheet(
            accounts = state.accounts,
            onDismiss = { showTransferSheet = false },
            onSave = { fromId, toId, cents, dateMillis, note ->
                showTransferSheet = false
                viewModel.saveTransfer(fromId, toId, cents, dateMillis, note, onDataChanged)
            },
        )
    }

    accountToDelete?.let { acc ->
        AlertDialog(
            onDismissRequest = { accountToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_account_title, acc.name)) },
            text = { Text(stringResource(R.string.dialog_delete_account_body)) },
            dismissButton = {
                TextButton(onClick = { accountToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        accountToDelete = null
                        viewModel.deleteAccount(acc, onDataChanged)
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = ReceiptTheme.extraColors.expense)
                }
            },
        )
    }

    transferToDelete?.let { tr ->
        AlertDialog(
            onDismissRequest = { transferToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_transfer_title)) },
            dismissButton = {
                TextButton(onClick = { transferToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        transferToDelete = null
                        viewModel.deleteTransfer(tr, onDataChanged)
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = ReceiptTheme.extraColors.expense)
                }
            },
        )
    }
}

/**
 * Cardfolio-inspired vivid account card with bold oversized watermark typography,
 * scalloped MaterialShape emblem, card last4, and huge display balance.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun CardfolioAccountCard(
    accountBalance: AccountBalance,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val acc = accountBalance.account
    val bg = Color(acc.color)
    val fg = onVividColor(bg)
    val typeLabel = accountTypeLabel(acc.type)
    val badgeShape = expressiveAccountBadgeShape(acc.id, acc.isDefault)

    ElevatedCard(
        onClick = onEdit,
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = bg,
            contentColor = fg,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(badgeShape)
                            .background(fg.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = Formatters.merchantInitial(acc.bank.ifBlank { acc.name }),
                            style = MaterialTheme.typography.titleLarge,
                            color = fg,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        // The badge wraps under the name instead of truncating it.
                        FlowRow(
                            itemVerticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = acc.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (acc.isDefault) {
                                Surface(
                                    shape = CircleShape,
                                    color = fg.copy(alpha = 0.2f),
                                ) {
                                    Text(
                                        text = stringResource(R.string.label_default_account_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = formatAccountSubtitle(acc.bank, acc.cardLast4, typeLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = fg.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                            tint = fg,
                        )
                    }
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = fg,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                MoneyText(
                    cents = accountBalance.balanceCents,
                    currency = acc.currency,
                    style = MaterialTheme.typography.displayMedium,
                    color = fg,
                    minFontSize = 22.sp,
                    currencyScale = 0.44f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Reusable Add/Edit Account ModalBottomSheet (used by both AccountsScreen and the Bank Receipt
 * prompt in ReceiptEditorScreen).
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun AccountEditorSheet(
    initial: Account?,
    defaultCurrency: String,
    prefillBank: String = "",
    prefillLast4: String = "",
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        type: String,
        bank: String,
        cardLast4: String,
        currency: String,
        initialCents: Long,
        color: Int,
    ) -> Unit,
) {
    val startBank = remember(initial, prefillBank) {
        (initial?.bank ?: prefillBank).trim()
    }
    val matchedPreset = remember(startBank) {
        BANK_PRESETS.firstOrNull { it.name.equals(startBank, ignoreCase = true) }
    }
    val initialOtherMode = startBank.isNotEmpty() && matchedPreset == null

    var nameText by remember(initial, prefillBank) {
        val defaultName = when {
            initial != null -> initial.name
            prefillBank.isNotBlank() && prefillLast4.isNotBlank() -> "$prefillBank ••$prefillLast4"
            prefillBank.isNotBlank() -> prefillBank
            else -> ""
        }
        mutableStateOf(defaultName)
    }
    var accountType by remember(initial, prefillBank, prefillLast4) {
        mutableStateOf(
            initial?.type ?: if (prefillBank.isNotBlank() || prefillLast4.isNotBlank()) AccountType.CARD else AccountType.CARD,
        )
    }
    var selectedPresetBank by remember(initial, prefillBank) {
        mutableStateOf(matchedPreset?.name ?: if (initialOtherMode) "__other__" else "")
    }
    var customBankText by remember(initial, prefillBank) {
        mutableStateOf(if (initialOtherMode) startBank else "")
    }
    var last4Text by remember(initial, prefillLast4) {
        mutableStateOf((initial?.cardLast4 ?: prefillLast4).filter(Char::isDigit).take(4))
    }
    var currencyText by remember(initial, defaultCurrency) {
        mutableStateOf(initial?.currency ?: defaultCurrency)
    }
    var initialBalanceText by remember(initial) {
        mutableStateOf(
            if (initial != null && initial.initialCents != 0L) Formatters.formatCentsForInput(initial.initialCents) else "",
        )
    }
    var selectedColor by remember(initial, matchedPreset) {
        mutableIntStateOf(initial?.color ?: matchedPreset?.color ?: Formatters.CATEGORY_COLORS[6])
    }

    var nameError by remember { mutableStateOf(false) }
    var last4Error by remember { mutableStateOf(false) }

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
                text = stringResource(if (initial == null) R.string.sheet_account_new else R.string.sheet_account_edit),
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    nameError = false
                },
                label = { Text(stringResource(R.string.hint_account_name)) },
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(stringResource(R.string.error_name_empty)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.label_account_type),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ConnectedChoiceGroup(
                options = listOf(
                    AccountType.CASH to stringResource(R.string.account_type_cash),
                    AccountType.CARD to stringResource(R.string.account_type_card),
                    AccountType.DEPOSIT to stringResource(R.string.account_type_deposit),
                ),
                selected = accountType,
                onSelect = { accountType = it },
            )

            Text(
                text = stringResource(R.string.label_bank),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (preset in BANK_PRESETS) {
                    val picked = selectedPresetBank.equals(preset.name, ignoreCase = true)
                    FilterChip(
                        selected = picked,
                        onClick = {
                            if (picked) {
                                selectedPresetBank = ""
                            } else {
                                val prevPreset = selectedPresetBank
                                selectedPresetBank = preset.name
                                selectedColor = preset.color
                                if (nameText.isBlank() || nameText.equals(prevPreset, ignoreCase = true)) {
                                    nameText = preset.name
                                    nameError = false
                                }
                            }
                        },
                        label = { Text(preset.name) },
                    )
                }
                FilterChip(
                    selected = selectedPresetBank == "__other__",
                    onClick = {
                        selectedPresetBank = if (selectedPresetBank == "__other__") "" else "__other__"
                    },
                    label = { Text(stringResource(R.string.bank_other)) },
                )
            }

            if (selectedPresetBank == "__other__") {
                OutlinedTextField(
                    value = customBankText,
                    onValueChange = { customBankText = it },
                    label = { Text(stringResource(R.string.hint_bank_custom)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = last4Text,
                onValueChange = { input ->
                    last4Text = input.filter(Char::isDigit).take(4)
                    last4Error = false
                },
                label = { Text(stringResource(R.string.hint_card_last4)) },
                isError = last4Error,
                supportingText = if (last4Error) {
                    { Text(stringResource(R.string.error_card_last4)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = initialBalanceText,
                    onValueChange = { initialBalanceText = it },
                    label = { Text(stringResource(R.string.hint_initial_balance)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.6f),
                )
                OutlinedTextField(
                    value = currencyText,
                    onValueChange = { currencyText = it.uppercase().take(6) },
                    label = { Text(stringResource(R.string.hint_currency)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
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
                    val cleanLast4 = last4Text.trim()
                    when {
                        cleanName.isEmpty() -> nameError = true
                        cleanLast4.isNotEmpty() && cleanLast4.length != 4 -> last4Error = true
                        else -> {
                            val resolvedBank = when (selectedPresetBank) {
                                "__other__" -> customBankText.trim()
                                else -> selectedPresetBank.trim()
                            }
                            val initialCents = Formatters.parseCents(initialBalanceText)
                            onSave(
                                cleanName,
                                accountType,
                                resolvedBank,
                                cleanLast4,
                                currencyText.trim().uppercase(Locale.ROOT).ifEmpty { defaultCurrency },
                                initialCents,
                                selectedColor,
                            )
                        }
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferBottomSheet(
    accounts: List<AccountBalance>,
    onDismiss: () -> Unit,
    onSave: (fromId: Long, toId: Long, amountCents: Long, dateMillis: Long, note: String) -> Unit,
) {
    var fromId by remember(accounts) { mutableLongStateOf(accounts.first().account.id) }
    var toId by remember(accounts) { mutableLongStateOf(accounts.getOrNull(1)?.account?.id ?: accounts.first().account.id) }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var amountError by remember { mutableStateOf(false) }
    var sameAccountError by remember { mutableStateOf(false) }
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
                text = stringResource(R.string.sheet_transfer_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            Text(
                text = stringResource(R.string.label_transfer_from),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AccountSelectorRow(
                accounts = accounts,
                selectedAccountId = fromId,
                onSelect = {
                    fromId = it
                    sameAccountError = false
                },
            )

            Text(
                text = stringResource(R.string.label_transfer_to),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AccountSelectorRow(
                accounts = accounts,
                selectedAccountId = toId,
                onSelect = {
                    toId = it
                    sameAccountError = false
                },
            )

            if (sameAccountError) {
                Text(
                    text = stringResource(R.string.error_transfer_same_account),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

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

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text(stringResource(R.string.hint_transfer_note)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedButton(
                onClick = { showDatePicker = true },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Formatters.formatDate(dateMillis))
            }

            Button(
                onClick = {
                    val cents = Formatters.parseCents(amountText)
                    when {
                        fromId == toId -> sameAccountError = true
                        cents <= 0L -> amountError = true
                        else -> onSave(fromId, toId, cents, dateMillis, noteText)
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(stringResource(R.string.action_transfer))
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = dateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { dateMillis = it }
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
