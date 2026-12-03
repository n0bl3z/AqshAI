package app.receiptai.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.ParsedReceipt
import app.receiptai.data.AppDatabase
import app.receiptai.data.Source
import app.receiptai.databinding.ActivityMainBinding
import app.receiptai.databinding.DialogProgressBinding
import app.receiptai.databinding.SheetAddEntryBinding
import app.receiptai.input.TextExtractor
import app.receiptai.ui.camera.ScanReceipt
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

enum class MainTab(val tag: String) {
    HOME("tab_home"),
    ANALYTICS("tab_analytics"),
    CHAT("tab_chat"),
    PROFILE("tab_profile"),
}

interface MainHost {
    val selectedYear: Int
    val selectedMonth0: Int
    fun shiftMonth(delta: Int)
    fun openAddSheet()
    fun launchScanner()
    fun openAddIncome()
    fun openReceipt(receiptId: Long)
    fun switchTab(tab: MainTab)
    fun notifyDataChanged()
}

interface MonthAwareFragment {
    fun onDataOrMonthChanged()
}

class MainActivity : AppCompatActivity(), MainHost {

    private lateinit var b: ActivityMainBinding

    override var selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR)
        private set
    override var selectedMonth0: Int = Calendar.getInstance().get(Calendar.MONTH)
        private set

    private var currentTab: MainTab = MainTab.HOME
    private var imeVisible: Boolean = false

    private val scanReceiptLauncher = registerForActivityResult(ScanReceipt()) { file ->
        if (file != null && file.exists() && file.length() > 0L) {
            processReceiptUri(Uri.fromFile(file), "image/jpeg", Source.CAMERA, copyToLocal = false)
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
            selectedYear = savedInstanceState.getInt(STATE_YEAR, selectedYear)
            selectedMonth0 = savedInstanceState.getInt(STATE_MONTH, selectedMonth0)
            val savedTabName = savedInstanceState.getString(STATE_TAB)
            currentTab = MainTab.entries.firstOrNull { it.name == savedTabName } ?: MainTab.HOME
        }

        b.tabHome.setOnClickListener { switchTab(MainTab.HOME) }
        b.tabAnalytics.setOnClickListener { switchTab(MainTab.ANALYTICS) }
        b.tabChat.setOnClickListener { switchTab(MainTab.CHAT) }
        b.tabProfile.setOnClickListener { switchTab(MainTab.PROFILE) }
        b.btnCenterAdd.setOnClickListener { openAddSheet() }

        ViewCompat.setOnApplyWindowInsetsListener(b.rootContainer) { _, insets ->
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            updateBottomBarVisibility()
            insets
        }

        selectTabInternal(currentTab, forceCommit = true)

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
        outState.putInt(STATE_YEAR, selectedYear)
        outState.putInt(STATE_MONTH, selectedMonth0)
        outState.putString(STATE_TAB, currentTab.name)
    }

    override fun onResume() {
        super.onResume()
        notifyDataChanged()
    }

    override fun shiftMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth0)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, delta)
        }
        selectedYear = cal.get(Calendar.YEAR)
        selectedMonth0 = cal.get(Calendar.MONTH)
        notifyDataChanged()
    }

    override fun switchTab(tab: MainTab) {
        if (tab == currentTab) return
        selectTabInternal(tab, forceCommit = false)
    }

    override fun notifyDataChanged() {
        supportFragmentManager.fragments.forEach { f ->
            if (f is MonthAwareFragment && f.isAdded) {
                f.onDataOrMonthChanged()
            }
        }
    }

    override fun openReceipt(receiptId: Long) {
        startActivity(
            Intent(this, ReceiptActivity::class.java)
                .putExtra(ReceiptActivity.EXTRA_RECEIPT_ID, receiptId)
        )
    }

    override fun launchScanner() {
        try {
            scanReceiptLauncher.launch(Unit)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_no_camera, Toast.LENGTH_SHORT).show()
        }
    }

    override fun openAddIncome() {
        Formatters.showAddIncomeDialog(this, defaultDateInSelectedMonth()) { notifyDataChanged() }
    }

    override fun openAddSheet() {
        val dialog = BottomSheetDialog(this)
        val s = SheetAddEntryBinding.inflate(layoutInflater)
        dialog.setContentView(s.root)

        val hasClipImage = peekClipboardImageUri() != null
        if (hasClipImage) {
            s.tvPasteSubtitle.setText(R.string.action_paste_photo_ready)
            s.tvPasteSubtitle.setTextColor(ContextCompat.getColor(this, R.color.brand_primary))
        } else {
            s.tvPasteSubtitle.setText(R.string.action_paste_photo_sub)
            s.tvPasteSubtitle.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }

        s.actionScanReceipt.setOnClickListener {
            dialog.dismiss()
            launchScanner()
        }
        s.actionPickPhoto.setOnClickListener {
            dialog.dismiss()
            pickImageLauncher.launch("image/*")
        }
        s.actionPastePhoto.setOnClickListener {
            dialog.dismiss()
            val uri = readClipboardImageUri()
            if (uri != null) {
                processReceiptUri(uri, contentResolver.getType(uri) ?: "image/*", Source.GALLERY, copyToLocal = true)
            } else {
                Toast.makeText(this, R.string.error_clipboard_no_image, Toast.LENGTH_SHORT).show()
            }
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
            openAddIncome()
        }

        dialog.show()
    }

    private fun selectTabInternal(tab: MainTab, forceCommit: Boolean) {
        currentTab = tab
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        if (!forceCommit) {
            tx.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
        }

        for (t in MainTab.entries) {
            val existing = fm.findFragmentByTag(t.tag)
            if (t == tab) {
                if (existing == null) {
                    tx.add(R.id.fragmentContainer, createFragment(t), t.tag)
                } else {
                    tx.show(existing)
                }
            } else if (existing != null && !existing.isHidden) {
                tx.hide(existing)
            }
        }
        tx.commitNowAllowingStateLoss()

        updateTabStyles()
        updateBottomBarVisibility()
        (fm.findFragmentByTag(tab.tag) as? MonthAwareFragment)?.onDataOrMonthChanged()
    }

    private fun createFragment(tab: MainTab): Fragment = when (tab) {
        MainTab.HOME -> HomeFragment()
        MainTab.ANALYTICS -> AnalyticsFragment()
        MainTab.CHAT -> ChatFragment()
        MainTab.PROFILE -> ProfileFragment()
    }

    private fun updateTabStyles() {
        val activeColor = ContextCompat.getColor(this, R.color.brand_primary)
        val inactiveColor = ContextCompat.getColor(this, R.color.nav_inactive)

        fun styleSlot(pill: View, icon: ImageView, label: TextView, active: Boolean) {
            pill.setBackgroundResource(if (active) R.drawable.bg_nav_pill else 0)
            val color = if (active) activeColor else inactiveColor
            icon.imageTintList = android.content.res.ColorStateList.valueOf(color)
            label.setTextColor(color)
        }

        styleSlot(b.pillHome, b.ivNavHome, b.tvNavHome, currentTab == MainTab.HOME)
        styleSlot(b.pillAnalytics, b.ivNavAnalytics, b.tvNavAnalytics, currentTab == MainTab.ANALYTICS)
        styleSlot(b.pillChat, b.ivNavChat, b.tvNavChat, currentTab == MainTab.CHAT)
        styleSlot(b.pillProfile, b.ivNavProfile, b.tvNavProfile, currentTab == MainTab.PROFILE)
    }

    private fun updateBottomBarVisibility() {
        val hide = imeVisible && currentTab == MainTab.CHAT
        b.bottomBarWrapper.visibility = if (hide) View.GONE else View.VISIBLE
    }

    private fun defaultDateInSelectedMonth(): Long {
        val now = Calendar.getInstance()
        if (now.get(Calendar.YEAR) == selectedYear && now.get(Calendar.MONTH) == selectedMonth0) {
            return now.timeInMillis
        }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth0)
            set(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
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

    companion object {
        private const val STATE_YEAR = "year"
        private const val STATE_MONTH = "month"
        private const val STATE_TAB = "tab"
    }
}
