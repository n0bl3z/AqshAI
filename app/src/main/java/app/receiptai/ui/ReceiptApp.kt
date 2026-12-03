package app.receiptai.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.receiptai.R
import app.receiptai.ui.camera.rememberReceiptScanner
import app.receiptai.ui.theme.ReceiptTheme

object Routes {
    const val HOME = "home"
    const val ANALYTICS = "analytics"
    const val CHAT = "chat"
    const val PROFILE = "profile"
    const val RECEIPT = "receipt/{receiptId}"
    const val CATEGORIES = "categories"
    const val SETTINGS = "settings"

    fun receipt(receiptId: Long): String = "receipt/$receiptId"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceiptApp(appViewModel: AppViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val appState by appViewModel.state.collectAsStateWithLifecycle()

    var showAddSheet by remember { mutableStateOf(false) }

    val launchScanner = rememberReceiptScanner { file ->
        if (file != null) appViewModel.processScannedFile(file)
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) appViewModel.processGalleryUri(uri)
    }

    val openDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) appViewModel.processDocumentUri(uri)
    }

    LaunchedEffect(appState.toastMessage) {
        val msg = appState.toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            appViewModel.consumeToast()
        }
    }

    LaunchedEffect(appState.pendingOpenEditorId) {
        val targetId = appState.pendingOpenEditorId
        if (targetId != null) {
            appViewModel.consumeOpenEditorRequest()
            navController.navigate(Routes.receipt(targetId)) {
                launchSingleTop = true
            }
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopTab = currentRoute in setOf(Routes.HOME, Routes.ANALYTICS, Routes.CHAT, Routes.PROFILE)
    val imeVisible = WindowInsets.isImeVisible
    val showBottomBar = isTopTab && !(currentRoute == Routes.CHAT && imeVisible)

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                ReceiptBottomBar(
                    currentRoute = currentRoute,
                    onSelectTab = ::navigateTopTab,
                    onOpenAdd = { showAddSheet = true },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    selectedMonth = appState.selectedMonth,
                    dataVersion = appState.dataVersion,
                    onShiftMonth = { appViewModel.shiftMonth(it) },
                    onOpenChat = { navigateTopTab(Routes.CHAT) },
                    onScanFirst = { launchScanner() },
                    onOpenReceipt = { id -> navController.navigate(Routes.receipt(id)) },
                )
            }
            composable(Routes.ANALYTICS) {
                AnalyticsScreen(
                    selectedMonth = appState.selectedMonth,
                    dataVersion = appState.dataVersion,
                    onShiftMonth = { appViewModel.shiftMonth(it) },
                    onAddIncome = { appViewModel.openAddIncomeDialog() },
                    onDataChanged = { appViewModel.bumpDataVersion() },
                )
            }
            composable(Routes.CHAT) {
                ChatScreen(
                    dataVersion = appState.dataVersion,
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    dataVersion = appState.dataVersion,
                    onOpenCategories = { navController.navigate(Routes.CATEGORIES) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onCurrencyChanged = { appViewModel.bumpDataVersion() },
                )
            }
            composable(
                route = Routes.RECEIPT,
                arguments = listOf(navArgument("receiptId") { type = NavType.LongType }),
            ) { entry ->
                val receiptId = entry.arguments?.getLong("receiptId") ?: 0L
                ReceiptEditorScreen(
                    receiptId = receiptId,
                    onClose = { navController.popBackStack() },
                    onSavedOrDeleted = {
                        appViewModel.bumpDataVersion()
                        navController.popBackStack()
                    },
                    onOpenAiSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            composable(Routes.CATEGORIES) {
                CategoriesScreen(
                    onBack = { navController.popBackStack() },
                    onDataChanged = { appViewModel.bumpDataVersion() },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = {
                        appViewModel.bumpDataVersion()
                        navController.popBackStack()
                    },
                )
            }
        }
    }

    if (showAddSheet) {
        val hasClipImage = remember(showAddSheet) { peekClipboardImageUri(context) != null }
        val noClipImageMsg = stringResource(R.string.error_clipboard_no_image)
        AddEntryBottomSheet(
            hasClipboardImage = hasClipImage,
            onDismiss = { showAddSheet = false },
            onScan = {
                showAddSheet = false
                launchScanner()
            },
            onPickGallery = {
                showAddSheet = false
                pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onPasteClipboard = {
                showAddSheet = false
                val uri = readClipboardImageUri(context)
                if (uri != null) {
                    appViewModel.processGalleryUri(uri)
                } else {
                    appViewModel.showToast(noClipImageMsg)
                }
            },
            onPickDocument = {
                showAddSheet = false
                openDocLauncher.launch(arrayOf("application/pdf", "text/*", "image/*"))
            },
            onManual = {
                showAddSheet = false
                appViewModel.openManualReceipt()
            },
            onAddIncome = {
                showAddSheet = false
                appViewModel.openAddIncomeDialog()
            },
        )
    }

    appState.processingMessage?.let { message ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                    Text(message, style = MaterialTheme.typography.bodyLarge)
                }
            },
        )
    }

    appState.recognizeError?.let { err ->
        AlertDialog(
            onDismissRequest = { appViewModel.dismissRecognizeError(deleteFile = true) },
            title = { Text(stringResource(R.string.error_recognize_title)) },
            text = { Text(stringResource(R.string.error_recognize_body, err.reason)) },
            dismissButton = {
                TextButton(onClick = { appViewModel.dismissRecognizeError(deleteFile = true) }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = { appViewModel.openManualFromRecognizeError() }) {
                    Text(stringResource(R.string.action_manual))
                }
            },
        )
    }

    if (appState.showDraftRestore) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.dialog_draft_title)) },
            text = { Text(stringResource(R.string.dialog_draft_body)) },
            dismissButton = {
                TextButton(onClick = { appViewModel.discardPendingDraft() }) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            confirmButton = {
                TextButton(onClick = { appViewModel.restorePendingDraft() }) {
                    Text(stringResource(R.string.action_continue))
                }
            },
        )
    }

    if (appState.showAddIncome) {
        AddIncomeDialog(
            initialDateMillis = Formatters.defaultDateInMonth(appState.selectedMonth),
            onDismiss = { appViewModel.dismissAddIncomeDialog() },
            onSave = { dateMillis, cents, note -> appViewModel.saveIncome(dateMillis, cents, note) },
        )
    }
}

@Composable
private fun ReceiptBottomBar(
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
    onOpenAdd: () -> Unit,
) {
    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
        HorizontalDivider(color = ReceiptTheme.extraColors.outlineSubtle)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
        ) {
            val itemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            NavigationBarItem(
                selected = currentRoute == Routes.HOME,
                onClick = { onSelectTab(Routes.HOME) },
                icon = { Icon(painterResource(R.drawable.ic_nav_home), contentDescription = stringResource(R.string.nav_home)) },
                label = { Text(stringResource(R.string.nav_home), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = itemColors,
            )
            NavigationBarItem(
                selected = currentRoute == Routes.ANALYTICS,
                onClick = { onSelectTab(Routes.ANALYTICS) },
                icon = { Icon(painterResource(R.drawable.ic_nav_analytics), contentDescription = stringResource(R.string.nav_analytics)) },
                label = { Text(stringResource(R.string.nav_analytics), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = itemColors,
            )

            // Center raised "+" action slot
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    onClick = onOpenAdd,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = stringResource(R.string.add_entry),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            NavigationBarItem(
                selected = currentRoute == Routes.CHAT,
                onClick = { onSelectTab(Routes.CHAT) },
                icon = { Icon(painterResource(R.drawable.ic_nav_chat), contentDescription = stringResource(R.string.nav_chat)) },
                label = { Text(stringResource(R.string.nav_chat), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = itemColors,
            )
            NavigationBarItem(
                selected = currentRoute == Routes.PROFILE,
                onClick = { onSelectTab(Routes.PROFILE) },
                icon = { Icon(painterResource(R.drawable.ic_nav_profile), contentDescription = stringResource(R.string.nav_profile)) },
                label = { Text(stringResource(R.string.nav_profile), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = itemColors,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEntryBottomSheet(
    hasClipboardImage: Boolean,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onPickGallery: () -> Unit,
    onPasteClipboard: () -> Unit,
    onPickDocument: () -> Unit,
    onManual: () -> Unit,
    onAddIncome: () -> Unit,
) {
    val extras = ReceiptTheme.extraColors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(stringResource(R.string.sheet_title_add), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.sheet_subtitle_add),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                AddActionTile(
                    title = stringResource(R.string.action_scan_receipt),
                    subtitle = stringResource(R.string.action_scan_receipt_sub),
                    iconRes = R.drawable.ic_camera,
                    cardBg = MaterialTheme.colorScheme.primaryContainer,
                    iconBg = MaterialTheme.colorScheme.primary,
                    iconTint = MaterialTheme.colorScheme.onPrimary,
                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    subtitleColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    isCircleIcon = true,
                    onClick = onScan,
                    modifier = Modifier.weight(1f),
                )
                AddActionTile(
                    title = stringResource(R.string.action_pick_photo),
                    subtitle = stringResource(R.string.action_pick_photo_sub),
                    iconRes = R.drawable.ic_photo,
                    cardBg = MaterialTheme.colorScheme.surfaceVariant,
                    iconBg = extras.tileBlueBg,
                    iconTint = extras.tileBlueFg,
                    onClick = onPickGallery,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                AddActionTile(
                    title = stringResource(R.string.action_paste_photo),
                    subtitle = stringResource(
                        if (hasClipboardImage) R.string.action_paste_photo_ready else R.string.action_paste_photo_sub,
                    ),
                    iconRes = R.drawable.ic_paste,
                    cardBg = MaterialTheme.colorScheme.surfaceVariant,
                    iconBg = extras.tilePurpleBg,
                    iconTint = extras.tilePurpleFg,
                    subtitleColor = if (hasClipboardImage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onPasteClipboard,
                    modifier = Modifier.weight(1f),
                )
                AddActionTile(
                    title = stringResource(R.string.action_pick_doc),
                    subtitle = stringResource(R.string.action_pick_doc_sub),
                    iconRes = R.drawable.ic_document,
                    cardBg = MaterialTheme.colorScheme.surfaceVariant,
                    iconBg = extras.tileAmberBg,
                    iconTint = extras.tileAmberFg,
                    onClick = onPickDocument,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                AddActionTile(
                    title = stringResource(R.string.action_manual),
                    subtitle = stringResource(R.string.action_manual_sub),
                    iconRes = R.drawable.ic_edit,
                    cardBg = MaterialTheme.colorScheme.surfaceVariant,
                    iconBg = extras.tileSlateBg,
                    iconTint = extras.tileSlateFg,
                    onClick = onManual,
                    modifier = Modifier.weight(1f),
                )
                AddActionTile(
                    title = stringResource(R.string.action_add_income),
                    subtitle = stringResource(R.string.action_add_income_sub),
                    iconRes = R.drawable.ic_income,
                    cardBg = MaterialTheme.colorScheme.surfaceVariant,
                    iconBg = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = extras.incomeGreen,
                    onClick = onAddIncome,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AddActionTile(
    title: String,
    subtitle: String,
    iconRes: Int,
    cardBg: Color,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    isCircleIcon: Boolean = false,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(if (isCircleIcon) CircleShape else RoundedCornerShape(14.dp))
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
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddIncomeDialog(
    initialDateMillis: Long,
    onDismiss: () -> Unit,
    onSave: (Long, Long, String) -> Unit,
) {
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var selectedDateMillis by remember { mutableLongStateOf(initialDateMillis) }
    var amountError by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_income_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        amountError = false
                    },
                    label = { Text(stringResource(R.string.hint_income_amount)) },
                    isError = amountError,
                    supportingText = if (amountError) {
                        { Text(stringResource(R.string.error_amount_positive)) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.hint_income_note)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(Formatters.formatDate(selectedDateMillis))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cents = Formatters.parseCents(amountText)
                    if (cents <= 0L) {
                        amountError = true
                    } else {
                        onSave(selectedDateMillis, cents, noteText)
                    }
                },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { selectedDateMillis = it }
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

private fun peekClipboardImageUri(context: Context): Uri? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    if (!cm.hasPrimaryClip()) return null
    val desc = cm.primaryClipDescription ?: return null
    if (desc.hasMimeType("image/*")) return Uri.EMPTY
    val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
    for (i in 0 until clip.itemCount) {
        val u = clip.getItemAt(i).uri ?: continue
        val t = runCatching { context.contentResolver.getType(u) }.getOrNull()
        if (t != null && t.startsWith("image/")) return u
    }
    return null
}

private fun readClipboardImageUri(context: Context): Uri? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
    for (i in 0 until clip.itemCount) {
        val u = clip.getItemAt(i).uri ?: continue
        val t = runCatching { context.contentResolver.getType(u) }.getOrNull()
        if (t == null || t.startsWith("image/")) return u
    }
    return null
}
