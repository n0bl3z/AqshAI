package app.receiptai.ui

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.ParsedReceipt
import app.receiptai.data.AppDatabase
import app.receiptai.data.Receipt
import app.receiptai.data.Repo
import app.receiptai.data.Source
import app.receiptai.databinding.ActivityReceiptBinding
import app.receiptai.databinding.ItemReceiptEditBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class ReceiptActivity : AppCompatActivity() {

    private lateinit var b: ActivityReceiptBinding

    private var receiptId: Long = 0L
    private var existingEntity: Receipt? = null
    private var source: String = Source.MANUAL
    private var fileUri: String? = null
    private var rawText: String = ""
    private var rawTextExpanded: Boolean = false
    private var dateMillis: Long = System.currentTimeMillis()
    private var previewBitmap: Bitmap? = null

    private val categoryOptions = mutableListOf<String>()
    private val itemRows = mutableListOf<ItemRowHolder>()
    private var duplicateConfirmed = false
    private var saved = false
    private var draftReady = false // don't overwrite the stored draft before it is shown

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityReceiptBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        receiptId = intent.getLongExtra(EXTRA_RECEIPT_ID, 0L)
        b.toolbar.title = getString(if (receiptId > 0L) R.string.title_receipt else R.string.title_new_receipt)

        b.btnDate.setOnClickListener { pickDate() }
        b.btnAddItem.setOnClickListener {
            addItemRow(ParsedReceipt.Item(category = defaultCategoryName()))
            updateItemsSumLabel()
        }
        b.btnSave.setOnClickListener { saveReceipt() }
        b.cardPhoto.setOnClickListener { showFullPhoto() }
        b.tvItemsSum.setOnClickListener {
            val sum = currentItemsSum()
            if (sum > 0L) {
                b.etTotal.setText(Formatters.formatCentsForInput(sum))
            }
        }
        b.headerRawText.setOnClickListener { toggleRawText() }
        b.btnCopyRawText.setOnClickListener { copyRawText() }

        loadInitialData()
    }

    override fun onPause() {
        super.onPause()
        // onPause is the last callback guaranteed before the process may be killed.
        if (receiptId == 0L && draftReady && !saved) DraftStore.save(this, buildParsedReceipt(), source, fileUri)
    }

    override fun onDestroy() {
        if (isFinishing && receiptId == 0L) {
            // Saved, or abandoned with Back: the draft is done. An abandoned one also drops its copied photo/PDF.
            if (!saved) ReceiptFiles.deleteOwned(this, fileUri)
            DraftStore.clear(this)
        }
        previewBitmap?.recycle()
        previewBitmap = null
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (receiptId > 0L) {
            menuInflater.inflate(R.menu.menu_receipt, menu)
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.menu_delete_receipt -> {
                confirmDelete()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun toggleRawText() {
        rawTextExpanded = !rawTextExpanded
        b.rawTextBody.visibility = if (rawTextExpanded) View.VISIBLE else View.GONE
        b.ivRawTextChevron.animate()
            .rotation(if (rawTextExpanded) 180f else 0f)
            .setDuration(180L)
            .start()
    }

    private fun copyRawText() {
        if (rawText.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.section_raw_text), rawText))
        Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show()
    }

    private fun loadInitialData() {
        lifecycleScope.launch {
            val dbCategories = withContext(Dispatchers.IO) {
                AppDatabase.get(this@ReceiptActivity).dao().categories().map { it.name }
            }
            categoryOptions.clear()
            categoryOptions.addAll(dbCategories)
            if (categoryOptions.isEmpty()) {
                categoryOptions.add(getString(R.string.default_category_other))
            }

            val parsed: ParsedReceipt
            if (receiptId > 0L) {
                existingEntity = withContext(Dispatchers.IO) {
                    AppDatabase.get(this@ReceiptActivity).dao().receipt(receiptId)
                }
                fileUri = existingEntity?.fileUri
                source = existingEntity?.source ?: Source.MANUAL
                parsed = try {
                    Repo.load(this@ReceiptActivity, receiptId)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                    Toast.makeText(
                        this@ReceiptActivity,
                        getString(R.string.error_load_receipt, reason),
                        Toast.LENGTH_LONG,
                    ).show()
                    finish()
                    return@launch
                }
            } else {
                val draft = withContext(Dispatchers.IO) { DraftStore.load(this@ReceiptActivity) }
                source = draft?.source ?: Source.MANUAL
                fileUri = draft?.fileUri
                parsed = draft?.receipt ?: ParsedReceipt()
            }

            bindReceipt(parsed)
            draftReady = true
            if (parsed.warning.isNotBlank()) {
                Snackbar.make(b.root, parsed.warning, Snackbar.LENGTH_LONG).setDuration(8000).show()
            }
            loadPreviewPhoto()

            if (receiptId == 0L && (parsed.merchant.isNotBlank() || parsed.totalCents > 0L || parsed.items.isNotEmpty())) {
                checkDuplicateBanner(parsed)
            }
        }
    }

    private fun bindReceipt(parsed: ParsedReceipt) {
        rawText = parsed.rawText
        if (rawText.isNotBlank()) {
            b.cardRawText.visibility = View.VISIBLE
            b.tvRawText.text = rawText
            b.rawTextBody.visibility = if (rawTextExpanded) View.VISIBLE else View.GONE
            b.ivRawTextChevron.rotation = if (rawTextExpanded) 180f else 0f
        } else {
            b.cardRawText.visibility = View.GONE
        }

        dateMillis = if (parsed.dateMillis > 0L) parsed.dateMillis else System.currentTimeMillis()
        b.etMerchant.setText(parsed.merchant)
        b.btnDate.text = Formatters.formatDate(dateMillis)

        val effectiveTotal = if (parsed.totalCents > 0L) parsed.totalCents else parsed.itemsSum()
        b.etTotal.setText(Formatters.formatCentsForInput(effectiveTotal, emptyIfZero = effectiveTotal == 0L))

        val cur = parsed.currency.ifBlank { Formatters.defaultCurrency(this) }
        b.etCurrency.setText(cur)

        // Ensure all AI-suggested item categories exist in dropdown options
        for (it in parsed.items) {
            addCategoryOptionIfMissing(it.category)
        }

        b.itemsContainer.removeAllViews()
        itemRows.clear()
        if (parsed.items.isEmpty()) {
            addItemRow(ParsedReceipt.Item(category = defaultCategoryName()))
        } else {
            parsed.items.forEach { addItemRow(it) }
        }
        updateItemsSumLabel()
    }

    private fun loadPreviewPhoto() {
        val uriStr = fileUri ?: return
        lifecycleScope.launch {
            val bmp = ReceiptFiles.loadPreviewBitmap(this@ReceiptActivity, uriStr, maxSide = 1024)
            if (bmp != null) {
                previewBitmap?.recycle()
                previewBitmap = bmp
                b.ivReceiptPhoto.setImageBitmap(bmp)
                b.cardPhoto.visibility = View.VISIBLE
            } else {
                b.cardPhoto.visibility = View.GONE
            }
        }
    }

    private fun showFullPhoto() {
        val bmp = previewBitmap ?: return
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        MaterialAlertDialogBuilder(this)
            .setView(iv)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun checkDuplicateBanner(parsed: ParsedReceipt) {
        lifecycleScope.launch {
            val dupId = try {
                Repo.findDuplicate(this@ReceiptActivity, parsed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                0L
            }
            b.tvDuplicateBanner.visibility = if (dupId > 0L) View.VISIBLE else View.GONE
        }
    }

    private fun pickDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = dateMillis }
        DatePickerDialog(
            this,
            { _, y, m, d ->
                cal.set(y, m, d)
                dateMillis = cal.timeInMillis
                b.btnDate.text = Formatters.formatDate(dateMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    private fun defaultCategoryName(): String =
        categoryOptions.firstOrNull() ?: getString(R.string.default_category_other)

    private fun addCategoryOptionIfMissing(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return defaultCategoryName()
        val existing = categoryOptions.firstOrNull { it.equals(trimmed, ignoreCase = true) }
        if (existing != null) return existing
        categoryOptions.add(trimmed)
        return trimmed
    }

    private fun addItemRow(item: ParsedReceipt.Item) {
        val rb = ItemReceiptEditBinding.inflate(layoutInflater, b.itemsContainer, false)
        val initialCat = addCategoryOptionIfMissing(item.category)
        val holder = ItemRowHolder(rb, initialCat)

        rb.etItemName.setText(item.name)
        rb.etItemQty.setText(Formatters.formatQtyForInput(if (item.qty > 0) item.qty else 1.0))
        rb.etItemSum.setText(Formatters.formatCentsForInput(item.sumCents, emptyIfZero = item.sumCents == 0L))

        rb.etItemSum.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateItemsSumLabel()
            }
        })

        rb.btnRemoveItem.setOnClickListener {
            b.itemsContainer.removeView(rb.root)
            itemRows.remove(holder)
            updateItemsSumLabel()
        }

        setupSpinnerForHolder(holder)
        itemRows.add(holder)
        b.itemsContainer.addView(rb.root)
    }

    private fun setupSpinnerForHolder(holder: ItemRowHolder) {
        val newOptionLabel = getString(R.string.option_new_category)
        val entries = ArrayList<String>(categoryOptions.size + 1).apply {
            addAll(categoryOptions)
            add(newOptionLabel)
        }
        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, entries).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        holder.suppressSelection = true
        holder.b.spItemCategory.adapter = spinnerAdapter
        val idx = categoryOptions.indexOfFirst { it.equals(holder.selectedCategory, ignoreCase = true) }
            .coerceAtLeast(0)
        holder.b.spItemCategory.setSelection(idx, false)
        holder.b.spItemCategory.post { holder.suppressSelection = false }

        holder.b.spItemCategory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (holder.suppressSelection) return
                if (position == entries.lastIndex) {
                    promptNewCategory(holder)
                    return
                }
                val chosen = entries.getOrNull(position) ?: return
                if (!chosen.equals(holder.selectedCategory, ignoreCase = true)) {
                    holder.selectedCategory = chosen
                    val itemName = holder.b.etItemName.text?.toString().orEmpty().trim()
                    if (itemName.isNotEmpty()) {
                        teachCategory(itemName, chosen)
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun promptNewCategory(holder: ItemRowHolder) {
        val input = EditText(this).apply {
            hint = getString(R.string.hint_category_name)
            setSingleLine(true)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_new_category_title)
            .setView(container)
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                refreshAllSpinners()
            }
            .setOnCancelListener {
                refreshAllSpinners()
            }
            .setPositiveButton(R.string.action_save) { _, _ ->
                val newName = input.text?.toString().orEmpty().trim()
                if (newName.isNotEmpty()) {
                    val canonical = addCategoryOptionIfMissing(newName)
                    holder.selectedCategory = canonical
                    refreshAllSpinners()
                    val itemName = holder.b.etItemName.text?.toString().orEmpty().trim()
                    if (itemName.isNotEmpty()) {
                        teachCategory(itemName, canonical)
                    }
                } else {
                    refreshAllSpinners()
                }
            }
            .show()
    }

    private fun refreshAllSpinners() {
        itemRows.forEach { setupSpinnerForHolder(it) }
    }

    private fun teachCategory(itemName: String, category: String) {
        lifecycleScope.launch {
            try {
                Analyzers.learn(this@ReceiptActivity, itemName, category)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Local learner errors must not interrupt editing
            }
        }
    }

    private fun currentItemsSum(): Long =
        itemRows.sumOf { Formatters.parseCents(it.b.etItemSum.text?.toString()) }

    private fun updateItemsSumLabel() {
        val sum = currentItemsSum()
        val cur = b.etCurrency.text?.toString().orEmpty().ifBlank { Formatters.defaultCurrency(this) }
        b.tvItemsSum.text = getString(R.string.label_items_sum, Formatters.formatMoney(sum, cur))
    }

    private fun buildParsedReceipt(): ParsedReceipt {
        val merchant = b.etMerchant.text?.toString().orEmpty().trim()
        val currency = b.etCurrency.text?.toString().orEmpty().trim()
            .ifEmpty { Formatters.defaultCurrency(this) }
        val items = mutableListOf<ParsedReceipt.Item>()
        for (row in itemRows) {
            val name = row.b.etItemName.text?.toString().orEmpty().trim()
            val qty = row.b.etItemQty.text?.toString().orEmpty().replace(',', '.').toDoubleOrNull()
                ?.takeIf { it > 0.0 } ?: 1.0
            val sumCents = Formatters.parseCents(row.b.etItemSum.text?.toString())
            if (name.isEmpty() && sumCents == 0L) continue
            items.add(
                ParsedReceipt.Item(
                    name = name.ifEmpty { merchant.ifEmpty { getString(R.string.untitled_merchant) } },
                    qty = qty,
                    sumCents = sumCents,
                    category = row.selectedCategory.ifBlank { defaultCategoryName() },
                )
            )
        }
        val typedTotal = Formatters.parseCents(b.etTotal.text?.toString())
        val itemsSum = items.sumOf { it.sumCents }
        val total = if (typedTotal > 0L) typedTotal else itemsSum

        // If user entered only a total without item rows, create one summary item so stats reflect it
        if (items.isEmpty() && total > 0L) {
            items.add(
                ParsedReceipt.Item(
                    name = merchant.ifEmpty { getString(R.string.untitled_merchant) },
                    qty = 1.0,
                    sumCents = total,
                    category = defaultCategoryName(),
                )
            )
        }

        return ParsedReceipt(
            merchant = merchant,
            dateMillis = dateMillis,
            totalCents = total,
            currency = currency,
            rawText = rawText,
            items = items,
        )
    }

    private fun saveReceipt() {
        val parsed = buildParsedReceipt()
        b.btnSave.isEnabled = false

        lifecycleScope.launch {
            try {
                if (receiptId == 0L && !duplicateConfirmed) {
                    val dupId = try {
                        Repo.findDuplicate(this@ReceiptActivity, parsed)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        0L
                    }
                    if (dupId > 0L) {
                        b.btnSave.isEnabled = true
                        MaterialAlertDialogBuilder(this@ReceiptActivity)
                            .setTitle(R.string.dialog_duplicate_title)
                            .setMessage(R.string.dialog_duplicate_body)
                            .setNegativeButton(R.string.action_cancel, null)
                            .setPositiveButton(R.string.action_save_anyway) { _, _ ->
                                duplicateConfirmed = true
                                saveReceipt()
                            }
                            .show()
                        return@launch
                    }
                }

                if (receiptId > 0L) {
                    Repo.updateReceipt(this@ReceiptActivity, receiptId, parsed)
                } else {
                    Repo.saveReceipt(this@ReceiptActivity, parsed, source, fileUri)
                }
                saved = true
                Toast.makeText(this@ReceiptActivity, R.string.toast_receipt_saved, Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: CancellationException) {
                b.btnSave.isEnabled = true
                throw e
            } catch (t: Throwable) {
                b.btnSave.isEnabled = true
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                Toast.makeText(
                    this@ReceiptActivity,
                    getString(R.string.error_save_receipt, reason),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun confirmDelete() {
        val entity = existingEntity ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_receipt_title)
            .setMessage(R.string.dialog_delete_receipt_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        AppDatabase.get(this@ReceiptActivity).dao().delete(entity)
                        ReceiptFiles.deleteOwned(this@ReceiptActivity, entity.fileUri)
                    }
                    Toast.makeText(this@ReceiptActivity, R.string.toast_receipt_deleted, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            .show()
    }

    private class ItemRowHolder(
        val b: ItemReceiptEditBinding,
        var selectedCategory: String,
        var suppressSelection: Boolean = false,
    )

    companion object {
        const val EXTRA_RECEIPT_ID = "receipt_id"
    }
}
