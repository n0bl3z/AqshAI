package app.receiptai.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class SettingsUiState(
    val apiSelected: Boolean = false,
    val apiUrl: String = Prefs.DEF_API_URL,
    val apiKey: String = "",
    val apiModel: String = Prefs.DEF_API_MODEL,
    val apiVision: Boolean = false,
    val defaultCurrency: String = Prefs.DEF_CURRENCY,
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private fun loadInitial(): SettingsUiState {
        val prefs = Prefs.get(app)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        return SettingsUiState(
            apiSelected = mode == Prefs.MODE_API,
            apiUrl = prefs.getString(Prefs.API_URL, Prefs.DEF_API_URL).orEmpty(),
            apiKey = prefs.getString(Prefs.API_KEY, "").orEmpty(),
            apiModel = prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL).orEmpty(),
            apiVision = prefs.getBoolean(Prefs.API_VISION, false),
            defaultCurrency = prefs.getString(Prefs.CURRENCY, Prefs.DEF_CURRENCY).orEmpty(),
        )
    }

    fun setApiSelected(v: Boolean) = _state.update { it.copy(apiSelected = v) }
    fun setApiUrl(v: String) = _state.update { it.copy(apiUrl = v) }
    fun setApiKey(v: String) = _state.update { it.copy(apiKey = v) }
    fun setApiModel(v: String) = _state.update { it.copy(apiModel = v) }
    fun setApiVision(v: Boolean) = _state.update { it.copy(apiVision = v) }
    fun setDefaultCurrency(v: String) = _state.update { it.copy(defaultCurrency = v.uppercase().take(6)) }

    fun save() {
        val s = _state.value
        val mode = if (s.apiSelected) Prefs.MODE_API else Prefs.MODE_LOCAL
        val url = s.apiUrl.trim().ifEmpty { Prefs.DEF_API_URL }
        val key = s.apiKey.trim()
        val model = s.apiModel.trim().ifEmpty { Prefs.DEF_API_MODEL }
        val currency = s.defaultCurrency.trim().uppercase(Locale.ROOT).ifEmpty { Prefs.DEF_CURRENCY }

        Prefs.get(app).edit {
            putString(Prefs.AI_MODE, mode)
            putString(Prefs.API_URL, url)
            putString(Prefs.API_KEY, key)
            putString(Prefs.API_MODEL, model)
            putBoolean(Prefs.API_VISION, s.apiVision)
            putString(Prefs.CURRENCY, currency)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extras = ReceiptTheme.extraColors
    var showApiKey by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.title_settings), style = MaterialTheme.typography.titleMedium) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                HorizontalDivider(color = extras.outlineSubtle)
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.navigationBarsPadding().imePadding()) {
                    HorizontalDivider(color = extras.outlineSubtle)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Button(
                            onClick = {
                                viewModel.save()
                                Toast.makeText(context, R.string.toast_settings_saved, Toast.LENGTH_SHORT).show()
                                onSaved()
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text(stringResource(R.string.action_save))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "section_mode") {
                Text(
                    stringResource(R.string.section_ai_mode),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item(key = "mode_local") {
                ModeOptionCard(
                    title = stringResource(R.string.ai_mode_local),
                    subtitle = stringResource(R.string.ai_mode_local_desc),
                    selected = !state.apiSelected,
                    onClick = { viewModel.setApiSelected(false) },
                )
            }

            item(key = "mode_api") {
                ModeOptionCard(
                    title = stringResource(R.string.ai_mode_api),
                    subtitle = stringResource(R.string.ai_mode_api_desc),
                    selected = state.apiSelected,
                    onClick = { viewModel.setApiSelected(true) },
                )
            }

            item(key = "api_config") {
                AnimatedVisibility(visible = state.apiSelected) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, extras.outlineSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.section_api_config), style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                value = state.apiUrl,
                                onValueChange = { viewModel.setApiUrl(it) },
                                label = { Text(stringResource(R.string.hint_api_url)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = state.apiKey,
                                onValueChange = { viewModel.setApiKey(it) },
                                label = { Text(stringResource(R.string.hint_api_key)) },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    TextButton(onClick = { showApiKey = !showApiKey }) {
                                        Text(if (showApiKey) "Скрыть" else "Показать", style = MaterialTheme.typography.labelMedium)
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = state.apiModel,
                                onValueChange = { viewModel.setApiModel(it) },
                                label = { Text(stringResource(R.string.hint_api_model)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            ) {
                                Text(
                                    stringResource(R.string.switch_api_vision),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = state.apiVision,
                                    onCheckedChange = { viewModel.setApiVision(it) },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "general_card") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, extras.outlineSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.section_general), style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = state.defaultCurrency,
                            onValueChange = { viewModel.setDefaultCurrency(it) },
                            label = { Text(stringResource(R.string.hint_default_currency)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else ReceiptTheme.extraColors.outlineSubtle,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
