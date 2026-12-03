package app.receiptai.ui

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val prefs = Prefs.get(this)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        if (mode == Prefs.MODE_API) {
            b.rbApi.isChecked = true
        } else {
            b.rbLocal.isChecked = true
        }
        updateApiVisibility()

        b.etApiUrl.setText(prefs.getString(Prefs.API_URL, Prefs.DEF_API_URL))
        b.etApiKey.setText(prefs.getString(Prefs.API_KEY, ""))
        b.etApiModel.setText(prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL))
        b.switchVision.isChecked = prefs.getBoolean(Prefs.API_VISION, false)
        b.etDefaultCurrency.setText(prefs.getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY))

        b.rgAiMode.setOnCheckedChangeListener { _, _ -> updateApiVisibility() }
        b.btnSaveSettings.setOnClickListener { saveSettings() }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun updateApiVisibility() {
        b.apiConfigGroup.visibility = if (b.rbApi.isChecked) View.VISIBLE else View.GONE
    }

    private fun saveSettings() {
        val mode = if (b.rbApi.isChecked) Prefs.MODE_API else Prefs.MODE_LOCAL
        val url = b.etApiUrl.text?.toString().orEmpty().trim().ifEmpty { Prefs.DEF_API_URL }
        val key = b.etApiKey.text?.toString().orEmpty().trim()
        val model = b.etApiModel.text?.toString().orEmpty().trim().ifEmpty { Prefs.DEF_API_MODEL }
        val vision = b.switchVision.isChecked
        val currency = b.etDefaultCurrency.text?.toString().orEmpty().trim()
            .uppercase()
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
