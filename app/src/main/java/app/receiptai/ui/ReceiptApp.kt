package app.receiptai.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun ReceiptApp(appViewModel: AppViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val appState by appViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }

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
            snackbarHostState.showSnackbar(msg)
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
    val showFabMenu = currentRoute == Routes.HOME || currentRoute == Routes.ANALYTICS

    LaunchedEffect(currentRoute) {
        fabMenuExpanded = false
    }

    BackHandler(enabled = fabMenuExpanded) {
        fabMenuExpanded = false
    }

    fun navigateTopTab(route: String) {
        fabMenuExpanded = false
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val noClipboardMsg = stringResource(R.string.error_clipboard_no_image)
    val addEntryDesc = stringResource(R.string.add_entry)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.HOME,
                        onClick = { navigateTopTab(Routes.HOME) },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_home), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.ANALYTICS,
                        onClick = { navigateTopTab(Routes.ANALYTICS) },
                        icon = { Icon(painterResource(R.drawable.ic_nav_analytics), contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_analytics), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.CHAT,
                        onClick = { navigateTopTab(Routes.CHAT) },
                        icon = { Icon(painterResource(R.drawable.ic_nav_chat), contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_chat), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.PROFILE,
                        onClick = { navigateTopTab(Routes.PROFILE) },
                        icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_profile), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (showFabMenu) {
                FloatingActionButtonMenu(
                    expanded = fabMenuExpanded,
                    button = {
                        ToggleFloatingActionButton(
                            checked = fabMenuExpanded,
                            onCheckedChange = { fabMenuExpanded = it },
                            modifier = Modifier.semantics {
                                contentDescription = addEntryDesc
                                stateDescription = if (fabMenuExpanded) "Открыто" else "Закрыто"
                            },
                        ) {
                            val iconVector by remember {
                                derivedStateOf {
                                    if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add
                                }
                            }
                            Icon(
                                painter = rememberVectorPainter(iconVector),
                                contentDescription = null,
                                modifier = Modifier.animateIcon({ checkedProgress }),
                            )
                        }
                    },
                ) {
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            launchScanner()
                        },
                        icon = { Icon(painterResource(R.drawable.ic_camera), contentDescription = null) },
                        text = { Text(stringResource(R.string.action_scan_receipt)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_photo), contentDescription = null) },
                        text = { Text(stringResource(R.string.action_pick_photo)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            openDocLauncher.launch(arrayOf("application/pdf", "text/*", "image/*"))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_document), contentDescription = null) },
                        text = { Text(stringResource(R.string.action_pick_doc)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            val uri = readClipboardImageUri(context)
                            if (uri != null) {
                                appViewModel.processGalleryUri(uri)
                            } else {
                                appViewModel.showToast(noClipboardMsg)
                            }
                        },
                        icon = { Icon(painterResource(R.drawable.ic_paste), contentDescription = null) },
                        text = { Text(stringResource(R.string.action_paste_photo)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            appViewModel.openManualReceipt()
                        },
                        icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        text = { Text(stringResource(R.string.action_manual)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            appViewModel.openAddIncomeDialog()
                        },
                        icon = { Icon(painterResource(R.drawable.ic_income), contentDescription = null) },
                        text = { Text(stringResource(R.string.action_add_income)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // The bottom bar already covers the gesture bar; inner screen Scaffolds must not pad it again.
                .consumeWindowInsets(innerPadding),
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
                    LoadingIndicator(modifier = Modifier.size(40.dp))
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
                    Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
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
