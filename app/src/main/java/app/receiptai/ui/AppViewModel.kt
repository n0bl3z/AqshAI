package app.receiptai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.ParsedReceipt
import app.receiptai.data.AccountBalance
import app.receiptai.data.AppDatabase
import app.receiptai.data.Income
import app.receiptai.data.Repo
import app.receiptai.data.Source
import app.receiptai.input.TextExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth

data class RecognizeError(
    val reason: String,
    val source: String,
    val fileUri: String?,
    val rawText: String,
)

data class AppUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val dataVersion: Long = 0L,
    val processingMessage: String? = null,
    val recognizeError: RecognizeError? = null,
    val showDraftRestore: Boolean = false,
    val showMonthPicker: Boolean = false,
    val showAddIncome: Boolean = false,
    val savingQuickIncome: Boolean = false,
    val incomeCategories: List<String> = emptyList(),
    val showAddExpense: Boolean = false,
    val savingQuickExpense: Boolean = false,
    val expenseCategories: List<String> = emptyList(),
    val accounts: List<AccountBalance> = emptyList(),
    val defaultAccountId: Long = 0L,
    val pendingOpenEditorId: Long? = null,
    val toastMessage: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    fun shiftMonth(delta: Long) {
        _state.update { it.copy(selectedMonth = it.selectedMonth.plusMonths(delta)) }
    }

    fun setMonth(month: YearMonth) {
        _state.update { it.copy(selectedMonth = month, showMonthPicker = false) }
    }

    fun openMonthPicker() {
        _state.update { it.copy(showMonthPicker = true) }
    }

    fun dismissMonthPicker() {
        _state.update { it.copy(showMonthPicker = false) }
    }

    fun bumpDataVersion() {
        _state.update { it.copy(dataVersion = it.dataVersion + 1L) }
    }

    fun checkPendingDraft() {
        if (DraftStore.exists(app)) {
            _state.update { it.copy(showDraftRestore = true) }
        }
    }

    fun restorePendingDraft() {
        _state.update { it.copy(showDraftRestore = false, pendingOpenEditorId = 0L) }
    }

    fun discardPendingDraft() {
        _state.update { it.copy(showDraftRestore = false) }
        viewModelScope.launch(Dispatchers.IO) {
            ReceiptFiles.deleteOwned(app, DraftStore.load(app)?.fileUri)
            DraftStore.clear(app)
        }
    }

    fun consumeOpenEditorRequest() {
        _state.update { it.copy(pendingOpenEditorId = null) }
    }

    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    fun showToast(message: String) {
        _state.update { it.copy(toastMessage = message) }
    }

    fun openAddIncomeDialog() {
        val defaults = defaultIncomeCategories()
        _state.update {
            it.copy(
                showAddIncome = true,
                savingQuickIncome = false,
                incomeCategories = if (it.incomeCategories.isEmpty()) defaults else it.incomeCategories,
            )
        }
        viewModelScope.launch {
            val (existing, accounts) = withContext(Dispatchers.IO) {
                val inc = AppDatabase.get(app).dao().allIncomes().map { it.category }
                val accs = Repo.accounts(app)
                inc to accs
            }
            val merged = Formatters.mergeIncomeCategories(existing, defaults)
            val resolvedAcc = LastUsedAccount.resolve(app, accounts)
            _state.update {
                it.copy(
                    incomeCategories = merged,
                    accounts = accounts,
                    defaultAccountId = resolvedAcc,
                )
            }
        }
    }

    fun dismissAddIncomeDialog() {
        if (_state.value.savingQuickIncome) return
        _state.update { it.copy(showAddIncome = false) }
    }

    fun saveIncome(dateMillis: Long, amountCents: Long, note: String, category: String, accountId: Long) {
        if (_state.value.savingQuickIncome) return
        _state.update { it.copy(savingQuickIncome = true) }
        viewModelScope.launch {
            try {
                val cleanNote = note.trim()
                val chosen = category.trim().ifEmpty {
                    Analyzers.categorize(app, cleanNote, isIncome = true).trim()
                }
                if (accountId > 0L) LastUsedAccount.set(app, accountId)
                withContext(Dispatchers.IO) {
                    AppDatabase.get(app).dao().insert(
                        Income(
                            dateMillis = dateMillis,
                            amountCents = amountCents,
                            note = cleanNote,
                            category = chosen,
                            accountId = accountId,
                        ),
                    )
                }
                val toast = if (chosen.isNotEmpty()) {
                    app.getString(R.string.toast_saved_in_category, chosen)
                } else {
                    app.getString(R.string.toast_income_saved)
                }
                _state.update {
                    it.copy(
                        showAddIncome = false,
                        savingQuickIncome = false,
                        dataVersion = it.dataVersion + 1L,
                        toastMessage = toast,
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(savingQuickIncome = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        savingQuickIncome = false,
                        toastMessage = app.getString(R.string.error_save_income, reason),
                    )
                }
            }
        }
    }

    fun openAddExpenseSheet() {
        _state.update { it.copy(showAddExpense = true, savingQuickExpense = false) }
        viewModelScope.launch {
            val (categories, accounts) = withContext(Dispatchers.IO) {
                val cats = AppDatabase.get(app).dao().categories().map { it.name }
                val accs = Repo.accounts(app)
                cats to accs
            }
            val resolvedAcc = LastUsedAccount.resolve(app, accounts)
            _state.update {
                it.copy(
                    expenseCategories = categories,
                    accounts = accounts,
                    defaultAccountId = resolvedAcc,
                )
            }
        }
    }

    fun dismissAddExpenseSheet() {
        if (_state.value.savingQuickExpense) return
        _state.update { it.copy(showAddExpense = false) }
    }

    fun saveQuickExpense(
        dateMillis: Long,
        amountCents: Long,
        description: String,
        category: String,
        accountId: Long,
    ) {
        if (_state.value.savingQuickExpense) return
        _state.update { it.copy(savingQuickExpense = true) }
        viewModelScope.launch {
            val cleanDesc = description.trim()
            val title = cleanDesc.ifEmpty { app.getString(R.string.label_expense_default) }
            val currency = Formatters.defaultCurrency(app)
            try {
                val resolvedCategory = category.trim().ifEmpty {
                    Analyzers.categorize(app, cleanDesc.ifEmpty { title }, isIncome = false).trim()
                }
                if (accountId > 0L) LastUsedAccount.set(app, accountId)
                val parsed = ParsedReceipt(
                    merchant = title,
                    dateMillis = dateMillis,
                    totalCents = amountCents,
                    currency = currency,
                    rawText = "",
                    accountId = accountId,
                    items = mutableListOf(
                        ParsedReceipt.Item(
                            name = title,
                            qty = 1.0,
                            sumCents = amountCents,
                            category = resolvedCategory,
                        ),
                    ),
                )
                Repo.saveReceipt(app, parsed, Source.MANUAL, null)
                val toast = if (resolvedCategory.isNotEmpty()) {
                    app.getString(R.string.toast_saved_in_category, resolvedCategory)
                } else {
                    app.getString(R.string.toast_expense_saved)
                }
                _state.update {
                    it.copy(
                        showAddExpense = false,
                        savingQuickExpense = false,
                        dataVersion = it.dataVersion + 1L,
                        toastMessage = toast,
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(savingQuickExpense = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        savingQuickExpense = false,
                        toastMessage = app.getString(R.string.error_save_receipt, reason),
                    )
                }
            }
        }
    }

    private fun defaultIncomeCategories(): List<String> = listOf(
        app.getString(R.string.income_cat_salary),
        app.getString(R.string.income_cat_side),
        app.getString(R.string.income_cat_transfers),
        app.getString(R.string.income_cat_cashback),
    )

    fun openManualReceipt() {
        openDraftInEditor(ParsedReceipt(), Source.MANUAL, null)
    }

    fun processScannedFile(file: File) {
        if (file.exists() && file.length() > 0L) {
            processReceiptUri(Uri.fromFile(file), "image/jpeg", Source.CAMERA, copyToLocal = false)
        }
    }

    fun processGalleryUri(uri: Uri) {
        val mime = app.contentResolver.getType(uri) ?: "image/*"
        processReceiptUri(uri, mime, Source.GALLERY, copyToLocal = true)
    }

    fun processDocumentUri(uri: Uri) {
        val mime = app.contentResolver.getType(uri)
        processReceiptUri(uri, mime, Source.DOCUMENT, copyToLocal = true)
    }

    fun processSharedStream(uri: Uri, mime: String?) {
        processReceiptUri(uri, mime, Source.SHARE, copyToLocal = true)
    }

    fun processSharedText(text: String, mime: String?) {
        _state.update { it.copy(processingMessage = app.getString(R.string.recognizing_receipt)) }
        viewModelScope.launch {
            var localUri: Uri? = null
            var extractedText = text
            try {
                localUri = ReceiptFiles.saveTextToReceipts(app, text, mime)
                val extracted = TextExtractor.extract(app, localUri, mime ?: "text/plain")
                extractedText = extracted.text
                val categories = withContext(Dispatchers.IO) {
                    AppDatabase.get(app).dao().categories().map { it.name }
                }
                val parsed = Analyzers.analyze(app, extracted.text, null, categories)
                _state.update { it.copy(processingMessage = null) }
                openDraftInEditor(parsed, Source.SHARE, localUri.toString())
            } catch (e: CancellationException) {
                _state.update { it.copy(processingMessage = null) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        processingMessage = null,
                        recognizeError = RecognizeError(reason, Source.SHARE, localUri?.toString(), extractedText),
                    )
                }
            }
        }
    }

    fun dismissRecognizeError(deleteFile: Boolean) {
        val err = _state.value.recognizeError
        _state.update { it.copy(recognizeError = null) }
        if (deleteFile && err != null) {
            viewModelScope.launch(Dispatchers.IO) {
                ReceiptFiles.deleteOwned(app, err.fileUri)
            }
        }
    }

    fun openManualFromRecognizeError() {
        val err = _state.value.recognizeError ?: return
        _state.update { it.copy(recognizeError = null) }
        openDraftInEditor(ParsedReceipt(rawText = err.rawText), err.source, err.fileUri)
    }

    private fun processReceiptUri(uri: Uri, mime: String?, source: String, copyToLocal: Boolean) {
        _state.update { it.copy(processingMessage = app.getString(R.string.recognizing_receipt)) }
        viewModelScope.launch {
            var localUri: Uri? = null
            var extractedText = ""
            try {
                localUri = if (copyToLocal) {
                    ReceiptFiles.copyToReceipts(app, uri, mime)
                } else {
                    uri
                }
                val extracted = TextExtractor.extract(app, localUri, mime)
                extractedText = extracted.text
                val categories = withContext(Dispatchers.IO) {
                    AppDatabase.get(app).dao().categories().map { it.name }
                }
                val parsed = Analyzers.analyze(app, extracted.text, extracted.jpeg, categories)
                _state.update { it.copy(processingMessage = null) }
                openDraftInEditor(parsed, source, localUri.toString())
            } catch (e: CancellationException) {
                _state.update { it.copy(processingMessage = null) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        processingMessage = null,
                        recognizeError = RecognizeError(reason, source, localUri?.toString(), extractedText),
                    )
                }
            }
        }
    }

    private fun openDraftInEditor(parsed: ParsedReceipt, source: String, fileUri: String?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DraftStore.save(app, parsed, source, fileUri)
            }
            _state.update { it.copy(pendingOpenEditorId = 0L) }
        }
    }
}
