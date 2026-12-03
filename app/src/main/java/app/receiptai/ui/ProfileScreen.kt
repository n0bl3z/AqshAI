package app.receiptai.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.edit
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class ProfileUiState(
    val aiStatus: String = "",
    val currency: String = "KZT",
    val versionName: String = "0.2",
    val receiptsCount: Int = 0,
    val categoriesCount: Int = 0,
)

class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    fun refresh() {
        val prefs = Prefs.get(app)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        val model = prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL).orEmpty().ifBlank { Prefs.DEF_API_MODEL }
        val currency = Formatters.defaultCurrency(app)
        val version = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        }.getOrDefault("0.2").ifBlank { "0.2" }

        val aiStatus = if (mode == Prefs.MODE_API) {
            app.getString(R.string.profile_ai_status_api, model)
        } else {
            app.getString(R.string.profile_ai_status_local)
        }
        _state.update { it.copy(aiStatus = aiStatus, currency = currency, versionName = version) }

        viewModelScope.launch {
            val (rCount, cCount) = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                dao.receipts(0L, Long.MAX_VALUE).size to dao.categories().size
            }
            _state.update { it.copy(receiptsCount = rCount, categoriesCount = cCount) }
        }
    }

    fun saveCurrency(code: String) {
        val cleaned = code.trim().uppercase(Locale.ROOT).ifEmpty { Prefs.DEF_CURRENCY }
        Prefs.get(app).edit { putString(Prefs.CURRENCY, cleaned) }
        _state.update { it.copy(currency = cleaned) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    dataVersion: Long,
    onOpenCategories: () -> Unit,
    onOpenSettings: () -> Unit,
    onCurrencyChanged: () -> Unit,
    viewModel: ProfileViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extras = ReceiptTheme.extraColors

    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(dataVersion) {
        viewModel.refresh()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "title") {
            Text(
                stringResource(R.string.title_profile),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item(key = "hero") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            state.aiStatus,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.profile_stats_summary, state.receiptsCount, state.categoriesCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extras.outlineSubtle),
                    ) {
                        Text(
                            text = state.currency,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        item(key = "settings_group") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.outlineSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    ProfileRow(
                        title = stringResource(R.string.profile_row_categories),
                        subtitle = stringResource(R.string.profile_row_categories_sub),
                        iconRes = R.drawable.ic_category_grid,
                        iconBg = extras.tileBlueBg,
                        iconTint = extras.tileBlueFg,
                        onClick = onOpenCategories,
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 70.dp), color = extras.outlineSubtle)
                    ProfileRow(
                        title = stringResource(R.string.profile_row_ai_settings),
                        subtitle = state.aiStatus,
                        iconRes = R.drawable.ic_ai_settings,
                        iconBg = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = onOpenSettings,
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 70.dp), color = extras.outlineSubtle)
                    ProfileRow(
                        title = stringResource(R.string.profile_row_currency),
                        subtitle = state.currency,
                        iconRes = R.drawable.ic_currency,
                        iconBg = extras.tileAmberBg,
                        iconTint = extras.tileAmberFg,
                        onClick = { showCurrencyDialog = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 70.dp), color = extras.outlineSubtle)
                    ProfileRow(
                        title = stringResource(R.string.profile_row_about),
                        subtitle = stringResource(R.string.profile_row_about_sub, state.versionName),
                        iconRes = R.drawable.ic_info,
                        iconBg = extras.tileSlateBg,
                        iconTint = extras.tileSlateFg,
                        onClick = { showAboutDialog = true },
                    )
                }
            }
        }
    }

    if (showCurrencyDialog) {
        val presets = remember { listOf("KZT", "RUB", "USD", "EUR", "UAH", "BYN", "UZS") }
        var currencyInput by remember { mutableStateOf(state.currency) }

        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            title = { Text(stringResource(R.string.dialog_currency_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (code in presets) {
                            FilterChip(
                                selected = currencyInput.equals(code, ignoreCase = true),
                                onClick = { currencyInput = code },
                                label = { Text(code) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = currencyInput,
                        onValueChange = { currencyInput = it.uppercase().take(6) },
                        label = { Text(stringResource(R.string.hint_custom_currency)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCurrencyDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val saved = currencyInput.trim().uppercase(Locale.ROOT).ifEmpty { Prefs.DEF_CURRENCY }
                        viewModel.saveCurrency(saved)
                        showCurrencyDialog = false
                        Toast.makeText(context, resources.getString(R.string.toast_currency_saved, saved), Toast.LENGTH_SHORT).show()
                        onCurrencyChanged()
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text(stringResource(R.string.dialog_about_title)) },
            text = { Text(stringResource(R.string.dialog_about_body, state.versionName)) },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}

@Composable
private fun ProfileRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}
