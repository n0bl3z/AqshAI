package app.receiptai.ui

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.databinding.ActivitySettingsBinding
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding
    private var apiSelected: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val prefs = Prefs.get(this)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        apiSelected = mode == Prefs.MODE_API

        b.etApiUrl.setText(prefs.getString(Prefs.API_URL, Prefs.DEF_API_URL))
        b.etApiKey.setText(prefs.getString(Prefs.API_KEY, ""))
        b.etApiModel.setText(prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL))
        b.switchVision.isChecked = prefs.getBoolean(Prefs.API_VISION, false)
        b.etDefaultCurrency.setText(prefs.getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY))

        b.cardModeLocal.setOnClickListener {
            apiSelected = false
            updateModeSelection()
        }
        b.cardModeApi.setOnClickListener {
            apiSelected = true
            updateModeSelection()
        }
        b.btnSaveSettings.setOnClickListener { saveSettings() }

        updateModeSelection()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun updateModeSelection() {
        b.rbLocal.isChecked = !apiSelected
        b.rbApi.isChecked = apiSelected

        val brand = ContextCompat.getColor(this, R.color.brand_primary)
        val subtle = ContextCompat.getColor(this, R.color.outline_subtle)
        val strokeActive = (2 * resources.displayMetrics.density).toInt()
        val strokeNormal = (1 * resources.displayMetrics.density).toInt()

        b.cardModeLocal.strokeColor = if (!apiSelected) brand else subtle
        b.cardModeLocal.strokeWidth = if (!apiSelected) strokeActive else strokeNormal
        b.cardModeApi.strokeColor = if (apiSelected) brand else subtle
        b.cardModeApi.strokeWidth = if (apiSelected) strokeActive else strokeNormal

        b.apiConfigGroup.visibility = if (apiSelected) View.VISIBLE else View.GONE
    }

    private fun saveSettings() {
        val mode = if (apiSelected) Prefs.MODE_API else Prefs.MODE_LOCAL
        val url = b.etApiUrl.text?.toString().orEmpty().trim().ifEmpty { Prefs.DEF_API_URL }
        val key = b.etApiKey.text?.toString().orEmpty().trim()
        val model = b.etApiModel.text?.toString().orEmpty().trim().ifEmpty { Prefs.DEF_API_MODEL }
        val vision = b.switchVision.isChecked
        val currency = b.etDefaultCurrency.text?.toString().orEmpty().trim()
            .uppercase(Locale.ROOT)
            .ifEmpty { Prefs.DEF_CURRENCY }

        Prefs.get(this).edit()
            .putString(Prefs.AI_MODE, mode)
            .putString(Prefs.API_URL, url)
            .putString(Prefs.API_KEY, key)
            .putString(Prefs.API_MODEL, model)
            .putBoolean(Prefs.API_VISION, vision)
            .putString(Prefs.CURRENCY, currency)
            .apply()

        Toast.makeText(this, R.string.toast_settings_saved, Toast.LENGTH_SHORT).show()
        finish()
    }
}
