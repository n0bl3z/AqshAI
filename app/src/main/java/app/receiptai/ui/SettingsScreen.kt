package app.receiptai.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.receiptai.R
import app.receiptai.core.Prefs
import app.receiptai.data.Backup
import app.receiptai.ui.theme.ReceiptTheme
import app.receiptai.work.Reminders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

data class SettingsUiState(
    val apiSelected: Boolean = false,
    val apiUrl: String = Prefs.DEF_API_URL,
    val apiKey: String = "",
    val apiModel: String = Prefs.DEF_API_MODEL,
    val apiVision: Boolean = false,
    val defaultCurrency: String = Prefs.DEF_CURRENCY,
    val remindDaily: Boolean = false,
    val remindHour: Int = Prefs.DEF_REMIND_HOUR,
    val budgetAlerts: Boolean = true,
    val dataBusy: Boolean = false,
    val snackbarMessage: String? = null,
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
            remindDaily = prefs.getBoolean(Prefs.REMIND_DAILY, false),
            remindHour = prefs.getInt(Prefs.REMIND_HOUR, Prefs.DEF_REMIND_HOUR).coerceIn(0, 23),
            budgetAlerts = prefs.getBoolean(Prefs.BUDGET_ALERTS, true),
        )
    }

    fun setApiSelected(v: Boolean) = _state.update { it.copy(apiSelected = v) }
    fun setApiUrl(v: String) = _state.update { it.copy(apiUrl = v) }
    fun setApiKey(v: String) = _state.update { it.copy(apiKey = v) }
    fun setApiModel(v: String) = _state.update { it.copy(apiModel = v) }
    fun setApiVision(v: Boolean) = _state.update { it.copy(apiVision = v) }
    fun setDefaultCurrency(v: String) = _state.update { it.copy(defaultCurrency = v.uppercase().take(6)) }

    fun setRemindDaily(enabled: Boolean) {
        _state.update { it.copy(remindDaily = enabled) }
        Prefs.get(app).edit { putBoolean(Prefs.REMIND_DAILY, enabled) }
        scheduleRemindersSafely()
    }

    fun setRemindHour(hour: Int) {
        val clamped = hour.coerceIn(0, 23)
        _state.update { it.copy(remindHour = clamped) }
        Prefs.get(app).edit { putInt(Prefs.REMIND_HOUR, clamped) }
        scheduleRemindersSafely()
    }

    fun setBudgetAlerts(enabled: Boolean) {
        _state.update { it.copy(budgetAlerts = enabled) }
        Prefs.get(app).edit { putBoolean(Prefs.BUDGET_ALERTS, enabled) }
        scheduleRemindersSafely()
    }

    fun showSnackbar(message: String) {
        _state.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun exportCsv(uri: Uri) {
        if (_state.value.dataBusy) return
        _state.update { it.copy(dataBusy = true) }
        viewModelScope.launch {
            try {
                Backup.exportCsv(app, uri)
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.toast_export_csv_ok),
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(dataBusy = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.error_data_operation, reason),
                    )
                }
            }
        }
    }

    fun exportJson(uri: Uri) {
        if (_state.value.dataBusy) return
        _state.update { it.copy(dataBusy = true) }
        viewModelScope.launch {
            try {
                Backup.exportJson(app, uri)
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.toast_backup_json_ok),
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(dataBusy = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.error_data_operation, reason),
                    )
                }
            }
        }
    }

    fun importJson(uri: Uri, onRestored: () -> Unit) {
        if (_state.value.dataBusy) return
        _state.update { it.copy(dataBusy = true) }
        viewModelScope.launch {
            try {
                val count = Backup.importJson(app, uri)
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.toast_restore_json_ok, count),
                    )
                }
                onRestored()
            } catch (e: CancellationException) {
                _state.update { it.copy(dataBusy = false) }
                throw e
            } catch (t: Throwable) {
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                _state.update {
                    it.copy(
                        dataBusy = false,
                        snackbarMessage = app.getString(R.string.error_data_operation, reason),
                    )
                }
            }
        }
    }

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
            putBoolean(Prefs.REMIND_DAILY, s.remindDaily)
            putInt(Prefs.REMIND_HOUR, s.remindHour)
            putBoolean(Prefs.BUDGET_ALERTS, s.budgetAlerts)
        }
        scheduleRemindersSafely()
    }

    private fun scheduleRemindersSafely() {
        runCatching { Reminders.schedule(app) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showApiKey by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (granted) {
            action?.invoke()
        } else {
            viewModel.showSnackbar(resources.getString(R.string.toast_notifications_denied))
        }
    }

    fun requestNotificationsOrRun(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationAction = onGranted
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) viewModel.exportCsv(uri)
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportJson(uri)
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_settings),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 8.dp)) {
                        TonalRoundIconButton(
                            onClick = onBack,
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(modifier = Modifier.navigationBarsPadding().imePadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
                            shapes = ButtonDefaults.shapes(),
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                            @Suppress("DEPRECATION")
                            OutlinedTextField(
                                value = state.apiKey,
                                onValueChange = { viewModel.setApiKey(it) },
                                label = { Text(stringResource(R.string.hint_api_key)) },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    TextButton(onClick = { showApiKey = !showApiKey }) {
                                        Text(
                                            if (showApiKey) stringResource(R.string.action_dismiss) else "Показать",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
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
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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

            item(key = "notifications_card") {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.section_notifications),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.switch_remind_daily),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = state.remindDaily,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        requestNotificationsOrRun { viewModel.setRemindDaily(true) }
                                    } else {
                                        viewModel.setRemindDaily(false)
                                    }
                                },
                            )
                        }

                        AnimatedVisibility(visible = state.remindDaily) {
                            Surface(
                                onClick = { showTimePicker = true },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.label_remind_time),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = String.format(Locale.ROOT, "%02d:00", state.remindHour),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.switch_budget_alerts),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = state.budgetAlerts,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        requestNotificationsOrRun { viewModel.setBudgetAlerts(true) }
                                    } else {
                                        viewModel.setBudgetAlerts(false)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            item(key = "data_card") {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.section_data),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.dataBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        ListItem(
                            modifier = Modifier.clickable(enabled = !state.dataBusy) {
                                exportCsvLauncher.launch("receipts_${LocalDate.now()}.csv")
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(stringResource(R.string.action_export_csv)) },
                            supportingContent = { Text(stringResource(R.string.action_export_csv_sub)) },
                            trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        ListItem(
                            modifier = Modifier.clickable(enabled = !state.dataBusy) {
                                exportJsonLauncher.launch("receiptai_backup_${LocalDate.now()}.json")
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(stringResource(R.string.action_backup_json)) },
                            supportingContent = { Text(stringResource(R.string.action_backup_json_sub)) },
                            trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        ListItem(
                            modifier = Modifier.clickable(enabled = !state.dataBusy) {
                                importJsonLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(stringResource(R.string.action_restore_json)) },
                            supportingContent = { Text(stringResource(R.string.action_restore_json_sub)) },
                            trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                        )
                    }
                }
            }
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = state.remindHour,
            initialMinute = 0,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(stringResource(R.string.dialog_remind_time_title)) },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TimePicker(state = timeState)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setRemindHour(timeState.hour)
                        showTimePicker = false
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text(stringResource(R.string.dialog_restore_title)) },
            text = { Text(stringResource(R.string.dialog_restore_body)) },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestoreUri = null
                        viewModel.importJson(uri, onRestored = onDataChanged)
                    },
                ) {
                    Text(stringResource(R.string.action_restore), color = ReceiptTheme.extraColors.expense)
                }
            },
        )
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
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
