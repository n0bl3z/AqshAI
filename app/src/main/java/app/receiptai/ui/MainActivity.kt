package app.receiptai.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.ParsedReceipt
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.Receipt
import app.receiptai.data.Source
import app.receiptai.databinding.ActivityMainBinding
import app.receiptai.databinding.DialogProgressBinding
import app.receiptai.databinding.ItemReceiptBinding
import app.receiptai.databinding.SheetAddEntryBinding
import app.receiptai.input.TextExtractor
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var adapter: ReceiptAdapter

    private var year: Int = Calendar.getInstance().get(Calendar.YEAR)
    private var month0: Int = Calendar.getInstance().get(Calendar.MONTH)
    private var pendingPhotoFile: File? = null
    private var pendingPhotoUri: Uri? = null
    private var loadJob: Job? = null
    private var insightsJob: Job? = null

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingPhotoFile
        pendingPhotoFile = null
        pendingPhotoUri = null
        if (ok && file != null && file.exists() && file.length() > 0L) {
            processReceiptUri(Uri.fromFile(file), "image/jpeg", Source.CAMERA, copyToLocal = false)
        } else {
            file?.delete()
        }
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            processReceiptUri(uri, contentResolver.getType(uri) ?: "image/*", Source.GALLERY, copyToLocal = true)
        }
    }

    private val openDocLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            processReceiptUri(uri, contentResolver.getType(uri), Source.DOCUMENT, copyToLocal = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        if (savedInstanceState != null) {
            year = savedInstanceState.getInt(STATE_YEAR, year)
            month0 = savedInstanceState.getInt(STATE_MONTH, month0)
            val savedPath = savedInstanceState.getString(STATE_PHOTO_PATH)
            if (!savedPath.isNullOrEmpty()) {
                pendingPhotoFile = File(savedPath)
            }
        }

        adapter = ReceiptAdapter { row ->
            startActivity(
                Intent(this, ReceiptActivity::class.java)
                    .putExtra(ReceiptActivity.EXTRA_RECEIPT_ID, row.receipt.id)
            )
        }
        b.rvReceipts.layoutManager = LinearLayoutManager(this)
        b.rvReceipts.adapter = adapter

        b.btnPrevMonth.setOnClickListener { shiftMonth(-1) }
        b.btnNextMonth.setOnClickListener { shiftMonth(1) }
        b.fabAdd.setOnClickListener { showAddSheet() }

        updateMonthLabel()

        if (savedInstanceState == null) {
            val sharing = intent?.action == Intent.ACTION_SEND
            handleIncomingIntent(intent)
            if (!sharing) offerDraftRestore()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_YEAR, year)
        outState.putInt(STATE_MONTH, month0)
        pendingPhotoFile?.absolutePath?.let { outState.putString(STATE_PHOTO_PATH, it) }
    }

    override fun onResume() {
        super.onResume()
        refreshMonth()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.menu_stats -> {
                startActivity(
                    Intent(this, StatsActivity::class.java)
                        .putExtra(StatsActivity.EXTRA_YEAR, year)
                        .putExtra(StatsActivity.EXTRA_MONTH, month0)
                )
                true
            }
            R.id.menu_categories -> {
                startActivity(Intent(this, CategoriesActivity::class.java))
                true
            }
            R.id.menu_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun shiftMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month0)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, delta)
        }
        year = cal.get(Calendar.YEAR)
        month0 = cal.get(Calendar.MONTH)
        updateMonthLabel()
        refreshMonth()
    }

    private fun updateMonthLabel() {
        b.tvMonth.text = Formatters.monthTitle(year, month0)
    }

    private fun refreshMonth() {
        val (from, to) = Formatters.monthRange(year, month0)
        val currency = Formatters.defaultCurrency(this)

        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(this@MainActivity).dao()
                val income = dao.incomeSum(from, to)
                val spent = dao.spentSum(from, to)
                val receipts = dao.receipts(from, to)
                val catMap = dao.categories().associateBy { it.id }
                val rows = receipts.map { r ->
                    val items = dao.items(r.id)
                    val topCat = items
                        .groupBy { it.categoryId }
                        .maxByOrNull { (_, list) -> list.sumOf { it.sumCents } }
                        ?.key
                        ?.let { catMap[it] }
                    ReceiptRow(r, topCat)
                }
                MonthSnapshot(income, spent, rows)
            }

            b.tvIncome.text = Formatters.formatMoney(data.incomeCents, currency)
            b.tvSpent.text = Formatters.formatMoney(data.spentCents, currency)
            val balance = data.incomeCents - data.spentCents
            b.tvBalance.text = Formatters.formatMoney(balance, currency)
            b.tvBalance.setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (balance >= 0L) R.color.income_green else R.color.spent_red,
                )
            )

            adapter.submit(data.rows)
            b.tvEmpty.visibility = if (data.rows.isEmpty()) View.VISIBLE else View.GONE
        }

        insightsJob?.cancel()
        insightsJob = lifecycleScope.launch {
            val tips = try {
                Analyzers.insights(this@MainActivity, from, to).trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ""
            }
            if (tips.isNotEmpty()) {
                b.tvInsights.text = tips
                b.cardInsights.visibility = View.VISIBLE
            } else {
                b.cardInsights.visibility = View.GONE
            }
        }
    }

    private fun showAddSheet() {
        val dialog = BottomSheetDialog(this)
        val s = SheetAddEntryBinding.inflate(layoutInflater)
        dialog.setContentView(s.root)

        val clipImageUri = peekClipboardImageUri()
        if (clipImageUri != null) {
            s.actionPastePhoto.visibility = View.VISIBLE
            s.actionPastePhoto.setOnClickListener {
                dialog.dismiss()
                val uri = readClipboardImageUri()
                if (uri != null) {
                    processReceiptUri(uri, contentResolver.getType(uri) ?: "image/*", Source.GALLERY, copyToLocal = true)
                } else {
                    Toast.makeText(this, R.string.error_clipboard_no_image, Toast.LENGTH_SHORT).show()
                }
            }
        }

        s.actionTakePhoto.setOnClickListener {
            dialog.dismiss()
            launchCamera()
        }
        s.actionPickPhoto.setOnClickListener {
            dialog.dismiss()
            pickImageLauncher.launch("image/*")
        }
        s.actionPickDoc.setOnClickListener {
            dialog.dismiss()
            openDocLauncher.launch(arrayOf("application/pdf", "text/*", "image/*"))
        }
        s.actionManual.setOnClickListener {
            dialog.dismiss()
            openReceiptEditor(ParsedReceipt(), Source.MANUAL, null)
        }
        s.actionAddIncome.setOnClickListener {
            dialog.dismiss()
            val defaultDate = defaultDateInSelectedMonth()
            Formatters.showAddIncomeDialog(this, defaultDate) { refreshMonth() }
        }

        dialog.show()
    }

    private fun defaultDateInSelectedMonth(): Long {
        val now = Calendar.getInstance()
        if (now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) == month0) {
            return now.timeInMillis
        }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month0)
            set(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
    }

    private fun launchCamera() {
        val (file, uri) = ReceiptFiles.createCameraPhoto(this)
        pendingPhotoFile = file
        pendingPhotoUri = uri
        try {
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            file.delete()
            pendingPhotoFile = null
            pendingPhotoUri = null
            Toast.makeText(this, R.string.error_no_camera, Toast.LENGTH_SHORT).show()
        }
    }

    private fun peekClipboardImageUri(): Uri? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val desc = cm.primaryClipDescription ?: return null
        if (desc.hasMimeType("image/*")) {
            return Uri.EMPTY
        }
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
        for (i in 0 until clip.itemCount) {
            val u = clip.getItemAt(i).uri ?: continue
            val t = runCatching { contentResolver.getType(u) }.getOrNull()
            if (t != null && t.startsWith("image/")) return u
        }
        return null
    }

    private fun readClipboardImageUri(): Uri? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
        for (i in 0 until clip.itemCount) {
            val u = clip.getItemAt(i).uri ?: continue
            val t = runCatching { contentResolver.getType(u) }.getOrNull()
            if (t == null || t.startsWith("image/")) return u
        }
        return null
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val mime = intent.type
        val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        // Clear action so rotation doesn't re-trigger processing
        intent.action = null

        when {
            streamUri != null -> {
                processReceiptUri(streamUri, mime, Source.SHARE, copyToLocal = true)
            }
            !sharedText.isNullOrBlank() -> {
                processSharedText(sharedText, mime)
            }
        }
    }

    private fun processReceiptUri(uri: Uri, mime: String?, source: String, copyToLocal: Boolean) {
        val progressBinding = DialogProgressBinding.inflate(layoutInflater)
        progressBinding.tvProgressMessage.setText(R.string.recognizing_receipt)
        val progress = MaterialAlertDialogBuilder(this)
            .setView(progressBinding.root)
            .setCancelable(false)
            .create()
        progress.show()

        lifecycleScope.launch {
            var localUri: Uri? = null
            var extractedText = ""
            try {
                localUri = if (copyToLocal) {
                    ReceiptFiles.copyToReceipts(this@MainActivity, uri, mime)
                } else {
                    uri
                }
                val extracted = TextExtractor.extract(this@MainActivity, localUri, mime)
                extractedText = extracted.text
                val categories = withContext(Dispatchers.IO) {
                    AppDatabase.get(this@MainActivity).dao().categories().map { it.name }
                }
                val parsed = Analyzers.analyze(this@MainActivity, extracted.text, extracted.jpeg, categories)
                progress.dismiss()
                openReceiptEditor(parsed, source, localUri.toString())
            } catch (e: CancellationException) {
                progress.dismiss()
                throw e
            } catch (t: Throwable) {
                progress.dismiss()
                showRecognizeError(t, source, localUri?.toString(), extractedText)
            }
        }
    }

    private fun processSharedText(text: String, mime: String?) {
        val progressBinding = DialogProgressBinding.inflate(layoutInflater)
        progressBinding.tvProgressMessage.setText(R.string.recognizing_receipt)
        val progress = MaterialAlertDialogBuilder(this)
            .setView(progressBinding.root)
            .setCancelable(false)
            .create()
        progress.show()

        lifecycleScope.launch {
            var localUri: Uri? = null
            var extractedText = text
            try {
                localUri = ReceiptFiles.saveTextToReceipts(this@MainActivity, text, mime)
                val extracted = TextExtractor.extract(this@MainActivity, localUri, mime ?: "text/plain")
                extractedText = extracted.text
                val categories = withContext(Dispatchers.IO) {
                    AppDatabase.get(this@MainActivity).dao().categories().map { it.name }
                }
                val parsed = Analyzers.analyze(this@MainActivity, extracted.text, null, categories)
                progress.dismiss()
                openReceiptEditor(parsed, Source.SHARE, localUri.toString())
            } catch (e: CancellationException) {
                progress.dismiss()
                throw e
            } catch (t: Throwable) {
                progress.dismiss()
                showRecognizeError(t, Source.SHARE, localUri?.toString(), extractedText)
            }
        }
    }

    private fun showRecognizeError(t: Throwable, source: String, fileUri: String?, rawText: String) {
        val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.error_recognize_title)
            .setMessage(getString(R.string.error_recognize_body, reason))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_manual) { _, _ ->
                openReceiptEditor(ParsedReceipt(rawText = rawText), source, fileUri)
            }
            .show()
    }

    private fun openReceiptEditor(parsed: ParsedReceipt, source: String, fileUri: String?) {
        DraftStore.save(this, parsed, source, fileUri)
        startActivity(Intent(this, ReceiptActivity::class.java))
    }

    /** The app was closed while a new receipt was being reviewed: offer to continue it. */
    private fun offerDraftRestore() {
        if (!DraftStore.exists(this)) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_draft_title)
            .setMessage(R.string.dialog_draft_body)
            .setCancelable(false)
            .setPositiveButton(R.string.action_continue) { _, _ ->
                startActivity(Intent(this, ReceiptActivity::class.java))
            }
            .setNegativeButton(R.string.action_discard) { _, _ ->
                ReceiptFiles.deleteOwned(this, DraftStore.load(this)?.fileUri)
                DraftStore.clear(this)
            }
            .show()
    }

    private data class MonthSnapshot(
        val incomeCents: Long,
        val spentCents: Long,
        val rows: List<ReceiptRow>,
    )

    private data class ReceiptRow(
        val receipt: Receipt,
        val topCategory: Category?,
    )

    private class ReceiptAdapter(
        private val onClick: (ReceiptRow) -> Unit,
    ) : RecyclerView.Adapter<ReceiptAdapter.VH>() {

        private var items: List<ReceiptRow> = emptyList()

        fun submit(newItems: List<ReceiptRow>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemReceiptBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = items[position]
            val r = row.receipt
            val ctx = holder.itemView.context
            holder.b.tvMerchant.text = r.merchant.ifBlank { ctx.getString(R.string.untitled_merchant) }
            val dateStr = Formatters.formatDate(r.dateMillis)
            val catName = row.topCategory?.name
            holder.b.tvSubline.text = if (catName.isNullOrBlank()) dateStr else "$dateStr · $catName"
            holder.b.tvTotal.text = Formatters.formatMoney(r.totalCents, r.currency)
            Formatters.tintDot(holder.b.viewCatDot, row.topCategory?.color ?: 0xFF9E9E9E.toInt())
            holder.itemView.setOnClickListener { onClick(row) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val b: ItemReceiptBinding) : RecyclerView.ViewHolder(b.root)
    }

    companion object {
        private const val STATE_YEAR = "year"
        private const val STATE_MONTH = "month"
        private const val STATE_PHOTO_PATH = "photo_path"
    }
}
