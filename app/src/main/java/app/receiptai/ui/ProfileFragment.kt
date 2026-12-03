package app.receiptai.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.databinding.DialogCurrencyBinding
import app.receiptai.databinding.FragmentProfileBinding
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class ProfileFragment : Fragment(), MonthAwareFragment {

    private var _b: FragmentProfileBinding? = null
    private val b get() = _b!!

    private var loadJob: Job? = null
    private val host: MainHost? get() = activity as? MainHost

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _b = FragmentProfileBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        b.rowCategories.setOnClickListener {
            startActivity(Intent(requireContext(), CategoriesActivity::class.java))
        }
        b.rowAiSettings.setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }
        b.rowCurrency.setOnClickListener {
            showCurrencyDialog()
        }
        b.rowAbout.setOnClickListener {
            showAboutDialog()
        }

        refresh()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        _b = null
        super.onDestroyView()
    }

    override fun onDataOrMonthChanged() {
        if (_b != null) refresh()
    }

    private fun refresh() {
        val ctx = context ?: return
        val prefs = Prefs.get(ctx)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        val model = prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL).orEmpty().ifBlank { Prefs.DEF_API_MODEL }
        val currency = Formatters.defaultCurrency(ctx)
        val versionName = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        }.getOrDefault("0.1").ifBlank { "0.1" }

        val aiStatus = if (mode == Prefs.MODE_API) {
            getString(R.string.profile_ai_status_api, model)
        } else {
            getString(R.string.profile_ai_status_local)
        }

        b.tvAiStatus.text = aiStatus
        b.tvAiSettingsSub.text = aiStatus
        b.tvCurrencyBadge.text = currency
        b.tvCurrencyValue.text = currency
        b.tvAboutSub.text = getString(R.string.profile_row_about_sub, versionName)

        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val (receiptsCount, catsCount) = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(ctx).dao()
                val rCount = dao.receipts(0L, Long.MAX_VALUE).size
                val cCount = dao.categories().size
                rCount to cCount
            }
            b.tvProfileStats.text = getString(R.string.profile_stats_summary, receiptsCount, catsCount)
        }
    }

    private fun showCurrencyDialog() {
        val ctx = context ?: return
        val db = DialogCurrencyBinding.inflate(layoutInflater)
        val current = Formatters.defaultCurrency(ctx)
        var selectedPreset = current

        for (code in PRESET_CURRENCIES) {
            val chip = Chip(ctx).apply {
                text = code
                isCheckable = true
                isChecked = code.equals(current, ignoreCase = true)
                setOnClickListener {
                    selectedPreset = code
                    db.etCustomCurrency.setText(code)
                }
            }
            db.chipGroupCurrency.addView(chip)
        }
        db.etCustomCurrency.setText(current)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dialog_currency_title)
            .setView(db.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val typed = db.etCustomCurrency.text?.toString().orEmpty().trim()
                    .uppercase(Locale.ROOT)
                    .ifEmpty { selectedPreset }
                    .ifEmpty { Prefs.DEF_CURRENCY }
                Prefs.get(ctx).edit().putString(Prefs.CURRENCY, typed).apply()
                Toast.makeText(ctx, getString(R.string.toast_currency_saved, typed), Toast.LENGTH_SHORT).show()
                host?.notifyDataChanged()
            }
            .show()
    }

    private fun showAboutDialog() {
        val ctx = context ?: return
        val versionName = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        }.getOrDefault("0.1").ifBlank { "0.1" }

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dialog_about_title)
            .setMessage(getString(R.string.dialog_about_body, versionName))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    companion object {
        private val PRESET_CURRENCIES = listOf("KZT", "RUB", "USD", "EUR", "UAH", "BYN", "UZS")
    }
}
