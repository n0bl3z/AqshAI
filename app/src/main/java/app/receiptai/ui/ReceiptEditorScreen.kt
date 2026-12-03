package app.receiptai.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.ParsedReceipt
import app.receiptai.data.Account
import app.receiptai.data.AccountBalance
import app.receiptai.data.AppDatabase
import app.receiptai.data.Income
import app.receiptai.data.Receipt
import app.receiptai.data.Repo
import app.receiptai.data.Source
import java.util.Locale
import app.receiptai.ui.theme.ReceiptTheme
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditableItem(
    val uid: Long,
    val name: String = "",
    val qtyText: String = "1",
    val sumText: String = "",
    val category: String = "",
)

data class ReceiptEditorState(
    val loaded: Boolean = false,
    val receiptId: Long = 0L,
    val merchant: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val totalText: String = "",
    val currency: String = "KZT",
    val rawText: String = "",
    val warning: String = "",
    val warningDismissed: Boolean = false,
    val detectedIncome: Boolean = false,
    val saveAsIncome: Boolean = false,
    val bank: String = "",
    val cardLast4: String = "",
    val accountId: Long = 0L,
    val accounts: List<AccountBalance> = emptyList(),
    val matchedBankAccountName: String? = null,
    val showMissingBankDialog: Boolean = false,
    val fileUri: String? = null,
    val isImagePreview: Boolean = false,
    val pdfPreviewBitmap: Bitmap? = null,
    val isDuplicate: Boolean = false,
    val showDuplicateConfirm: Boolean = false,
    val items: List<EditableItem> = emptyList(),
    val categoryOptions: List<String> = emptyList(),
    val saving: Boolean = false,
    val toastMessage: String? = null,
    val finishedSavedOrDeleted: Boolean = false,
    val loadFailed: Boolean = false,
)

class ReceiptEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(ReceiptEditorState())
    val state: StateFlow<ReceiptEditorState> = _state.asStateFlow()

    private var initializedForId: Long? = null
    private var existingEntity: Receipt? = null
    private var source: String = Source.MANUAL
    private var nextItemUid: Long = 1L
    private var duplicateConfirmed: Boolean = false
    private var savedOrDiscarded: Boolean = false

    fun load(receiptId: Long) {
        if (initializedForId == receiptId && _state.value.loaded) return
        initializedForId = receiptId
        savedOrDiscarded = false
        duplicateConfirmed = false

        viewModelScope.launch {
            val dbCategories = withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().categories().map { it.name }
            }.toMutableList()
            if (dbCategories.isEmpty()) {
                dbCategories.add(app.getString(R.string.default_category_other))
            }

            val parsed: ParsedReceipt
            val fileUri: String?
            if (receiptId > 0L) {
                existingEntity = withContext(Dispatchers.IO) {
                    AppDatabase.get(app).dao().receipt(receiptId)
                }
                fileUri = existingEntity?.fileUri
                source = existingEntity?.source ?: Source.MANUAL
                parsed = try {
                    Repo.load(app, receiptId)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                    _state.update {
                        it.copy(
                            toastMessage = app.getString(R.string.error_load_receipt, reason),
                            loadFailed = true,
                        )
                    }
                    return@launch
                }
            } else {
                val draft = withContext(Dispatchers.IO) { DraftStore.load(app) }
                source = draft?.source ?: Source.MANUAL
                fileUri = draft?.fileUri
                parsed = draft?.receipt ?: ParsedReceipt()
            }

            for (item in parsed.items) {
                val trimmed = item.category.trim()
                if (trimmed.isNotEmpty() && dbCategories.none { it.equals(trimmed, ignoreCase = true) }) {
                    dbCategories.add(trimmed)
                }
            }

            val defaultCat = dbCategories.firstOrNull() ?: app.getString(R.string.default_category_other)
            val editableItems = if (parsed.items.isEmpty()) {
                listOf(EditableItem(uid = nextItemUid++, category = defaultCat))
            } else {
                parsed.items.map {
                    val cat = dbCategories.firstOrNull { opt -> opt.equals(it.category.trim(), ignoreCase = true) }
                        ?: it.category.trim().ifEmpty { defaultCat }
                    EditableItem(
                        uid = nextItemUid++,
                        name = it.name,
                        qtyText = Formatters.formatQtyForInput(if (it.qty > 0) it.qty else 1.0),
                        sumText = Formatters.formatCentsForInput(it.sumCents, emptyIfZero = it.sumCents == 0L),
                        category = cat,
                    )
                }
            }

            val effectiveTotal = if (parsed.totalCents > 0L) parsed.totalCents else parsed.itemsSum()
            val cur = parsed.currency.ifBlank { Formatters.defaultCurrency(app) }
            val date = if (parsed.dateMillis > 0L) parsed.dateMillis else System.currentTimeMillis()
            val isImg = ReceiptFiles.isImageUri(app, fileUri)
            val isPdf = ReceiptFiles.isPdfUri(app, fileUri)
            val pdfBmp = if (isPdf) ReceiptFiles.loadPreviewBitmap(app, fileUri, maxSide = 1024) else null

            val dupId = if (receiptId == 0L && !parsed.isIncome &&
                (parsed.merchant.isNotBlank() || parsed.totalCents > 0L || parsed.items.isNotEmpty())
            ) {
                runCatching { Repo.findDuplicate(app, parsed) }.getOrDefault(0L)
            } else {
                0L
            }

            val accounts = Repo.accounts(app)
            val defaultAccId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
                ?: 0L

            var resolvedAccountId = LastUsedAccount.resolve(app, accounts, parsed.accountId)
            var matchedBankName: String? = null
            var promptMissingBank = false

            if (receiptId == 0L && (parsed.bank.isNotBlank() || parsed.cardLast4.isNotBlank())) {
                val found = Repo.findAccount(app, parsed.bank, parsed.cardLast4)
                if (found != null) {
                    resolvedAccountId = found.id
                    matchedBankName = found.name
                } else if (parsed.accountId == 0L) {
                    resolvedAccountId = defaultAccId
                    promptMissingBank = true
                }
            } else if (receiptId > 0L) {
                resolvedAccountId = if (parsed.accountId > 0L && accounts.any { it.account.id == parsed.accountId }) {
                    parsed.accountId
                } else {
                    defaultAccId
                }
            }

            _state.update {
                ReceiptEditorState(
                    loaded = true,
                    receiptId = receiptId,
                    merchant = parsed.merchant,
                    dateMillis = date,
                    totalText = Formatters.formatCentsForInput(effectiveTotal, emptyIfZero = effectiveTotal == 0L),
                    currency = cur,
                    rawText = parsed.rawText,
                    warning = parsed.warning,
                    warningDismissed = false,
                    detectedIncome = receiptId == 0L && parsed.isIncome,
                    saveAsIncome = receiptId == 0L && parsed.isIncome,
                    bank = parsed.bank,
                    cardLast4 = parsed.cardLast4,
                    accountId = resolvedAccountId,
                    accounts = accounts,
                    matchedBankAccountName = matchedBankName,
                    showMissingBankDialog = promptMissingBank,
                    fileUri = fileUri,
                    isImagePreview = isImg,
                    pdfPreviewBitmap = pdfBmp,
                    isDuplicate = dupId > 0L,
                    items = editableItems,
                    categoryOptions = dbCategories,
                )
            }
        }
    }

    fun saveDraftOnPause() {
        val s = _state.value
        if (s.receiptId == 0L && s.loaded && !savedOrDiscarded) {
            DraftStore.save(app, buildParsedReceipt(s), source, s.fileUri)
        }
    }

    fun discardAndClose() {
        val s = _state.value
        if (s.receiptId == 0L && !savedOrDiscarded) {
            savedOrDiscarded = true
            ReceiptFiles.deleteOwned(app, s.fileUri)
            DraftStore.clear(app)
        }
    }

    override fun onCleared() {
        _state.value.pdfPreviewBitmap?.recycle()
    }

    fun updateMerchant(v: String) = _state.update { it.copy(merchant = v) }
    fun updateDate(millis: Long) = _state.update { it.copy(dateMillis = millis) }
    fun updateCurrency(v: String) = _state.update { it.copy(currency = v.uppercase().take(6)) }
    fun updateTotal(v: String) = _state.update { it.copy(totalText = v) }
    fun dismissWarning() = _state.update { it.copy(warningDismissed = true) }
    fun setSaveAsIncome(asIncome: Boolean) = _state.update { it.copy(saveAsIncome = asIncome) }

    fun selectAccount(accountId: Long) {
        _state.update { it.copy(accountId = accountId, matchedBankAccountName = null) }
    }

    fun dismissMissingBankDialogToDefault() {
        _state.update { s ->
            val defId = s.accounts.firstOrNull { it.account.isDefault }?.account?.id ?: 0L
            s.copy(showMissingBankDialog = false, accountId = defId, matchedBankAccountName = null)
        }
    }

    fun dismissMissingBankDialogOnly() {
        _state.update { it.copy(showMissingBankDialog = false) }
    }

    fun createBankAccountAndSelect(
        name: String,
        type: String,
        bank: String,
        cardLast4: String,
        currency: String,
        initialCents: Long,
        color: Int,
    ) {
        viewModelScope.launch {
            val cleanCur = currency.trim().uppercase(Locale.ROOT).ifEmpty { Formatters.defaultCurrency(app) }
            val newId = withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().insert(
                    Account(
                        name = name.trim(),
                        type = type,
                        bank = bank.trim(),
                        cardLast4 = cardLast4.trim(),
                        currency = cleanCur,
                        initialCents = initialCents,
                        color = color,
                        isDefault = false,
                    ),
                )
            }
            val updatedAccounts = Repo.accounts(app)
            LastUsedAccount.set(app, newId)
            _state.update {
                it.copy(
                    accounts = updatedAccounts,
                    accountId = newId,
                    matchedBankAccountName = name.trim(),
                    showMissingBankDialog = false,
                    toastMessage = app.getString(R.string.toast_account_saved),
                )
            }
        }
    }

    fun copyItemsSumToTotal() {
        val s = _state.value
        val sum = currentItemsSum(s.items)
        if (sum > 0L) {
            _state.update { it.copy(totalText = Formatters.formatCentsForInput(sum)) }
        }
    }

    fun addItem() {
        _state.update { s ->
            val defaultCat = s.categoryOptions.firstOrNull() ?: app.getString(R.string.default_category_other)
            s.copy(items = s.items + EditableItem(uid = nextItemUid++, category = defaultCat))
        }
    }

    fun removeItem(uid: Long) {
        _state.update { s -> s.copy(items = s.items.filterNot { it.uid == uid }) }
    }

    fun updateItemName(uid: Long, name: String) {
        _state.update { s -> s.copy(items = s.items.map { if (it.uid == uid) it.copy(name = name) else it }) }
    }

    fun updateItemQty(uid: Long, qty: String) {
        _state.update { s -> s.copy(items = s.items.map { if (it.uid == uid) it.copy(qtyText = qty) else it }) }
    }

    fun updateItemSum(uid: Long, sum: String) {
        _state.update { s -> s.copy(items = s.items.map { if (it.uid == uid) it.copy(sumText = sum) else it }) }
    }

    fun selectItemCategory(uid: Long, category: String) {
        val currentItem = _state.value.items.firstOrNull { it.uid == uid } ?: return
        val trimmed = category.trim()
        if (trimmed.isEmpty()) return

        _state.update { s ->
            val options = if (s.categoryOptions.none { it.equals(trimmed, ignoreCase = true) }) {
                s.categoryOptions + trimmed
            } else {
                s.categoryOptions
            }
            val canonical = options.first { it.equals(trimmed, ignoreCase = true) }
            s.copy(
                categoryOptions = options,
                items = s.items.map { if (it.uid == uid) it.copy(category = canonical) else it },
            )
        }

        if (!trimmed.equals(currentItem.category, ignoreCase = true) && currentItem.name.isNotBlank()) {
            viewModelScope.launch {
                runCatching { Analyzers.learn(app, currentItem.name.trim(), trimmed) }
            }
        }
    }

    fun savePrimary() {
        val s = _state.value
        if (s.saving) return
        if (s.receiptId == 0L && s.saveAsIncome) {
            saveAsIncomeEntry()
        } else {
            saveAsReceipt()
        }
    }

    fun confirmDuplicateAndSave() {
        duplicateConfirmed = true
        _state.update { it.copy(showDuplicateConfirm = false) }
        saveAsReceipt()
    }

    fun dismissDuplicateConfirm() {
        _state.update { it.copy(showDuplicateConfirm = false) }
    }

    private fun saveAsIncomeEntry() {
        val s = _state.value
        val parsed = buildParsedReceipt(s)
        val total = parsed.totalCents.takeIf { it > 0L } ?: parsed.itemsSum()
        if (total <= 0L) {
            _state.update { it.copy(toastMessage = app.getString(R.string.error_amount_positive)) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                if (s.accountId > 0L) LastUsedAccount.set(app, s.accountId)
                withContext(Dispatchers.IO) {
                    AppDatabase.get(app).dao().insert(
                        Income(
                            dateMillis = parsed.dateMillis,
                            amountCents = total,
                            note = parsed.merchant.ifBlank { app.getString(R.string.banner_income_title) },
                            accountId = s.accountId,
                        ),
                    )
                    // Clear the draft and delete the owned file like a completed save
                    ReceiptFiles.deleteOwned(app, s.fileUri)
                    DraftStore.clear(app)
                }
                savedOrDiscarded = true
                _state.update {
                    it.copy(
                        saving = false,
                        toastMessage = app.getString(R.string.toast_income_saved),
                        finishedSavedOrDeleted = true,
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(saving = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        saving = false,
                        toastMessage = app.getString(R.string.error_save_receipt, reason),
                    )
                }
            }
        }
    }

    private fun saveAsReceipt() {
        val s = _state.value
        val parsed = buildParsedReceipt(s)
        _state.update { it.copy(saving = true) }

        viewModelScope.launch {
            try {
                if (s.receiptId == 0L && !duplicateConfirmed) {
                    val dupId = runCatching { Repo.findDuplicate(app, parsed) }.getOrDefault(0L)
                    if (dupId > 0L) {
                        _state.update { it.copy(saving = false, showDuplicateConfirm = true) }
                        return@launch
                    }
                }
                if (s.accountId > 0L) LastUsedAccount.set(app, s.accountId)
                if (s.receiptId > 0L) {
                    Repo.updateReceipt(app, s.receiptId, parsed)
                } else {
                    Repo.saveReceipt(app, parsed, source, s.fileUri)
                    withContext(Dispatchers.IO) { DraftStore.clear(app) }
                }
                savedOrDiscarded = true
                _state.update {
                    it.copy(
                        saving = false,
                        toastMessage = app.getString(R.string.toast_receipt_saved),
                        finishedSavedOrDeleted = true,
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(saving = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        saving = false,
                        toastMessage = app.getString(R.string.error_save_receipt, reason),
                    )
                }
            }
        }
    }

    fun deleteExistingReceipt() {
        val entity = existingEntity ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.get(app).dao().delete(entity)
                ReceiptFiles.deleteOwned(app, entity.fileUri)
            }
            savedOrDiscarded = true
            _state.update {
                it.copy(
                    toastMessage = app.getString(R.string.toast_receipt_deleted),
                    finishedSavedOrDeleted = true,
                )
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toastMessage = null) }

    fun currentItemsSum(items: List<EditableItem>): Long =
        items.sumOf { Formatters.parseCents(it.sumText) }

    private fun buildParsedReceipt(s: ReceiptEditorState): ParsedReceipt {
        val merchant = s.merchant.trim()
        val currency = s.currency.trim().ifEmpty { Formatters.defaultCurrency(app) }
        val defaultCat = s.categoryOptions.firstOrNull() ?: app.getString(R.string.default_category_other)
        val parsedItems = mutableListOf<ParsedReceipt.Item>()
        for (row in s.items) {
            val name = row.name.trim()
            val qty = row.qtyText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val sumCents = Formatters.parseCents(row.sumText)
            if (name.isEmpty() && sumCents == 0L) continue
            parsedItems.add(
                ParsedReceipt.Item(
                    name = name.ifEmpty { merchant.ifEmpty { app.getString(R.string.untitled_merchant) } },
                    qty = qty,
                    sumCents = sumCents,
                    category = row.category.ifBlank { defaultCat },
                ),
            )
        }
        val typedTotal = Formatters.parseCents(s.totalText)
        val itemsSum = parsedItems.sumOf { it.sumCents }
        val total = if (typedTotal > 0L) typedTotal else itemsSum
        if (parsedItems.isEmpty() && total > 0L) {
            parsedItems.add(
                ParsedReceipt.Item(
                    name = merchant.ifEmpty { app.getString(R.string.untitled_merchant) },
                    qty = 1.0,
                    sumCents = total,
                    category = defaultCat,
                ),
            )
        }
        return ParsedReceipt(
            merchant = merchant,
            dateMillis = s.dateMillis,
            totalCents = total,
            currency = currency,
            rawText = s.rawText,
            items = parsedItems,
            warning = if (s.warningDismissed) "" else s.warning,
            isIncome = s.saveAsIncome,
            bank = s.bank,
            cardLast4 = s.cardLast4,
            accountId = s.accountId,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReceiptEditorScreen(
    receiptId: Long,
    onClose: () -> Unit,
    onSavedOrDeleted: () -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: ReceiptEditorViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extras = ReceiptTheme.extraColors

    var showDatePicker by remember { mutableStateOf(false) }
    var showFullPhoto by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showCreateBankAccountSheet by remember { mutableStateOf(false) }
    var rawTextExpanded by remember { mutableStateOf(false) }
    var newCategoryForItemUid by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(receiptId) {
        viewModel.load(receiptId)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.saveDraftOnPause()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.saveDraftOnPause() }
    }

    BackHandler {
        viewModel.discardAndClose()
        onClose()
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    LaunchedEffect(state.finishedSavedOrDeleted) {
        if (state.finishedSavedOrDeleted) onSavedOrDeleted()
    }

    LaunchedEffect(state.loadFailed) {
        if (state.loadFailed) onClose()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(if (receiptId > 0L) R.string.title_receipt else R.string.title_new_receipt),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    navigationIcon = {
                        Box(modifier = Modifier.padding(start = 8.dp)) {
                            TonalRoundIconButton(
                                onClick = {
                                    viewModel.discardAndClose()
                                    onClose()
                                },
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        if (receiptId > 0L) {
                            Box(modifier = Modifier.padding(end = 8.dp)) {
                                TonalRoundIconButton(
                                    onClick = { showDeleteConfirm = true },
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            // Dismissible warning card for ParsedReceipt.warning
            if (state.warning.isNotBlank() && !state.warningDismissed) {
                item(key = "warning_card") {
                    ElevatedCard(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = extras.warningContainer,
                            contentColor = extras.onWarningContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = state.warning,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { viewModel.dismissWarning() },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_dismiss),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.End,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                TextButton(onClick = onOpenAiSettings) {
                                    Text(
                                        stringResource(R.string.title_settings),
                                        color = extras.onWarningContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Incoming transfer / isIncome banner
            if (state.detectedIncome) {
                item(key = "income_banner") {
                    ElevatedCard(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(MaterialShapes.Clover4Leaf.toShape())
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_transfer),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.banner_income_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        stringResource(R.string.banner_income_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (state.saveAsIncome) {
                                    Button(
                                        onClick = { viewModel.savePrimary() },
                                        enabled = !state.saving,
                                    ) {
                                        Text(stringResource(R.string.action_save_as_income))
                                    }
                                    OutlinedButton(onClick = { viewModel.setSaveAsIncome(false) }) {
                                        Text(stringResource(R.string.action_mark_as_expense))
                                    }
                                } else {
                                    FilledTonalButton(onClick = { viewModel.setSaveAsIncome(true) }) {
                                        Text(stringResource(R.string.action_mark_as_income))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Duplicate banner
            if (state.isDuplicate && !state.saveAsIncome) {
                item(key = "duplicate_banner") {
                    OutlinedCard(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = extras.expenseContainer,
                            contentColor = extras.onExpenseContainer,
                        ),
                        border = BorderStroke(1.dp, extras.expense),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.warning_duplicate_banner),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            // Receipt photo (Coil AsyncImage) or PDF preview (PdfRenderer)
            if (state.isImagePreview && state.fileUri != null) {
                item(key = "photo_preview") {
                    OutlinedCard(
                        onClick = { showFullPhoto = true },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(184.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = Uri.parse(state.fileUri),
                                contentDescription = stringResource(R.string.label_receipt_photo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    stringResource(R.string.label_receipt_photo),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            } else if (state.pdfPreviewBitmap != null) {
                item(key = "pdf_preview") {
                    val bmp = state.pdfPreviewBitmap!!
                    OutlinedCard(
                        onClick = { showFullPhoto = true },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(184.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = stringResource(R.string.label_receipt_photo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    stringResource(R.string.label_receipt_photo),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Core fields card
            item(key = "core_fields") {
                ElevatedCard(
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = state.merchant,
                            onValueChange = { viewModel.updateMerchant(it) },
                            label = { Text(stringResource(R.string.hint_merchant)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(56.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(Formatters.formatDate(state.dateMillis))
                            }
                            OutlinedTextField(
                                value = state.currency,
                                onValueChange = { viewModel.updateCurrency(it) },
                                label = { Text(stringResource(R.string.hint_currency)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = state.totalText,
                            onValueChange = { viewModel.updateTotal(it) },
                            label = { Text(stringResource(R.string.hint_total)) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!state.saveAsIncome) {
                            val sum = viewModel.currentItemsSum(state.items)
                            val cur = state.currency.ifBlank { Formatters.defaultCurrency(context) }
                            AssistChip(
                                onClick = { viewModel.copyItemsSumToTotal() },
                                label = {
                                    Text(
                                        text = stringResource(R.string.label_items_sum, Formatters.formatMoney(sum, cur)),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    )
                                },
                            )
                        }
                        if (state.accounts.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.label_account),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                state.matchedBankAccountName?.let { matched ->
                                    AssistChip(
                                        onClick = {},
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        label = {
                                            Text(
                                                text = stringResource(
                                                    if (state.saveAsIncome) R.string.chip_credited_to_account
                                                    else R.string.chip_charged_from_account,
                                                    matched,
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        },
                                    )
                                }
                            }
                            AccountSelectorRow(
                                accounts = state.accounts,
                                selectedAccountId = state.accountId,
                                onSelect = { viewModel.selectAccount(it) },
                            )
                        }
                    }
                }
            }

            // Items section (shown when saving as expense receipt)
            if (!state.saveAsIncome) {
                item(key = "items_title") {
                    Text(
                        stringResource(R.string.label_items),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }

                itemsIndexed(state.items, key = { _, it -> it.uid }) { _, item ->
                    EditableItemCard(
                        item = item,
                        categories = state.categoryOptions,
                        onNameChange = { viewModel.updateItemName(item.uid, it) },
                        onQtyChange = { viewModel.updateItemQty(item.uid, it) },
                        onSumChange = { viewModel.updateItemSum(item.uid, it) },
                        onSelectCategory = { viewModel.selectItemCategory(item.uid, it) },
                        onNewCategory = { newCategoryForItemUid = item.uid },
                        onRemove = { viewModel.removeItem(item.uid) },
                    )
                }

                item(key = "add_item_btn") {
                    FilledTonalButton(
                        onClick = { viewModel.addItem() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.action_add_item))
                    }
                }
            }

            // Collapsible "Распознанный текст" card
            if (state.rawText.isNotBlank()) {
                item(key = "raw_text_card") {
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (rawTextExpanded) 180f else 0f,
                        label = "raw_chevron",
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { rawTextExpanded = !rawTextExpanded }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_document),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.section_raw_text),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .rotate(chevronRotation),
                                )
                            }
                            AnimatedVisibility(visible = rawTextExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                ) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Spacer(Modifier.height(12.dp))
                                    SelectionContainer {
                                        Text(
                                            text = state.rawText,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    val rawTextLabel = stringResource(R.string.section_raw_text)
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(
                                                    ClipData.newPlainText(
                                                        rawTextLabel,
                                                        state.rawText,
                                                    ),
                                                )
                                                Toast.makeText(context, R.string.toast_copied, Toast.LENGTH_SHORT).show()
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_copy),
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.action_copy))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // M3 Expressive HorizontalFloatingToolbar + VibrantFloatingActionButton (expressive-components.png)
        val saveLabel = stringResource(
            if (state.receiptId == 0L && state.saveAsIncome) R.string.action_save_as_income
            else R.string.action_save,
        )
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = { if (!state.saving && state.loaded) viewModel.savePrimary() },
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = saveLabel,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = saveLabel,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp),
        ) {
            if (!state.saveAsIncome) {
                IconButton(onClick = { viewModel.addItem() }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.action_add_item),
                    )
                }
            }
            IconButton(onClick = { showDatePicker = true }) {
                Icon(
                    imageVector = Icons.Rounded.DateRange,
                    contentDescription = Formatters.formatDate(state.dateMillis),
                )
            }
            if (receiptId > 0L) {
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                    )
                }
            }
        }
    }

    if (state.showMissingBankDialog) {
        val bankLabel = buildString {
            if (state.bank.isNotBlank()) append(state.bank.trim())
            if (state.cardLast4.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append("•••• ${state.cardLast4.trim()}")
            }
        }.ifEmpty { stringResource(R.string.label_account) }
        val shortBank = state.bank.trim().ifEmpty { bankLabel }

        AlertDialog(
            onDismissRequest = { viewModel.dismissMissingBankDialogToDefault() },
            title = { Text(stringResource(R.string.dialog_bank_account_title, shortBank)) },
            text = { Text(stringResource(R.string.dialog_bank_account_body, bankLabel, shortBank)) },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMissingBankDialogToDefault() }) {
                    Text(stringResource(R.string.action_to_common_account))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissMissingBankDialogOnly()
                        showCreateBankAccountSheet = true
                    },
                ) {
                    Text(stringResource(R.string.action_add_account))
                }
            },
        )
    }

    if (showCreateBankAccountSheet) {
        AccountEditorSheet(
            initial = null,
            defaultCurrency = state.currency.ifBlank { Formatters.defaultCurrency(context) },
            prefillBank = state.bank,
            prefillLast4 = state.cardLast4,
            onDismiss = { showCreateBankAccountSheet = false },
            onSave = { name, type, bank, last4, currency, initialCents, color ->
                showCreateBankAccountSheet = false
                viewModel.createBankAccountAndSelect(name, type, bank, last4, currency, initialCents, color)
            },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.dateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { viewModel.updateDate(it) }
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showFullPhoto) {
        Dialog(onDismissRequest = { showFullPhoto = false }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.End) {
                    if (state.isImagePreview && state.fileUri != null) {
                        AsyncImage(
                            model = Uri.parse(state.fileUri),
                            contentDescription = stringResource(R.string.label_receipt_photo),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(460.dp),
                        )
                    } else if (state.pdfPreviewBitmap != null) {
                        Image(
                            bitmap = state.pdfPreviewBitmap!!.asImageBitmap(),
                            contentDescription = stringResource(R.string.label_receipt_photo),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(460.dp),
                        )
                    }
                    TextButton(onClick = { showFullPhoto = false }) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }

    if (state.showDuplicateConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDuplicateConfirm() },
            title = { Text(stringResource(R.string.dialog_duplicate_title)) },
            text = { Text(stringResource(R.string.dialog_duplicate_body)) },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDuplicateConfirm() }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDuplicateAndSave() }) { Text(stringResource(R.string.action_save_anyway)) }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.dialog_delete_receipt_title)) },
            text = { Text(stringResource(R.string.dialog_delete_receipt_body)) },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteExistingReceipt()
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = extras.expense)
                }
            },
        )
    }

    newCategoryForItemUid?.let { uid ->
        var newCatName by remember(uid) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newCategoryForItemUid = null },
            title = { Text(stringResource(R.string.dialog_new_category_title)) },
            text = {
                OutlinedTextField(
                    value = newCatName,
                    onValueChange = { newCatName = it },
                    label = { Text(stringResource(R.string.hint_category_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            dismissButton = {
                TextButton(onClick = { newCategoryForItemUid = null }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newCatName.trim()
                        newCategoryForItemUid = null
                        if (trimmed.isNotEmpty()) {
                            viewModel.selectItemCategory(uid, trimmed)
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditableItemCard(
    item: EditableItem,
    categories: List<String>,
    onNameChange: (String) -> Unit,
    onQtyChange: (String) -> Unit,
    onSumChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onNewCategory: () -> Unit,
    onRemove: () -> Unit,
) {
    var catExpanded by remember { mutableStateOf(false) }

    // Filled, not outlined: the fields inside already draw outlines; a second stroke is noise.
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.hint_item_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.action_remove_item),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = item.qtyText,
                    onValueChange = onQtyChange,
                    label = { Text(stringResource(R.string.hint_item_qty)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = item.sumText,
                    onValueChange = onSumChange,
                    label = { Text(stringResource(R.string.hint_item_sum)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.6f),
                )
            }

            ExposedDropdownMenuBox(
                expanded = catExpanded,
                onExpandedChange = { catExpanded = !catExpanded },
            ) {
                OutlinedTextField(
                    value = item.category,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.hint_item_category)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                DropdownMenu(
                    expanded = catExpanded,
                    onDismissRequest = { catExpanded = false },
                    modifier = Modifier.exposedDropdownSize(),
                ) {
                    for (option in categories) {
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                catExpanded = false
                                onSelectCategory(option)
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.option_new_category),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        onClick = {
                            catExpanded = false
                            onNewCategory()
                        },
                    )
                }
            }
        }
    }
}
