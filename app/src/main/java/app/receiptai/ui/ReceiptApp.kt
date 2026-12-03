package app.receiptai.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.receiptai.R
import app.receiptai.data.AccountBalance
import app.receiptai.ui.camera.rememberReceiptScanner

object Routes {
    const val HOME = "home"
    const val ANALYTICS = "analytics"
    const val CHAT = "chat"
    const val PROFILE = "profile"
    const val RECEIPTS = "receipts"
    const val RECEIPT = "receipt/{receiptId}"
    const val CATEGORIES = "categories"
    const val RECURRING = "recurring"
    const val GOALS = "goals"
    const val ACCOUNTS = "accounts"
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

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = if (showBottomBar) 104.dp else 12.dp),
                )
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = {
                    fadeIn(animationSpec = tween(durationMillis = 200)) +
                        slideInHorizontally(animationSpec = tween(durationMillis = 220)) { it / 18 }
                },
                exitTransition = {
                    fadeOut(animationSpec = tween(durationMillis = 150))
                },
                popEnterTransition = {
                    fadeIn(animationSpec = tween(durationMillis = 180)) +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(durationMillis = 180))
                },
                popExitTransition = {
                    fadeOut(animationSpec = tween(durationMillis = 160)) +
                        scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 160))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        selectedMonth = appState.selectedMonth,
                        dataVersion = appState.dataVersion,
                        onShiftMonth = { appViewModel.shiftMonth(it) },
                        onOpenMonthPicker = { appViewModel.openMonthPicker() },
                        onOpenChat = { navigateTopTab(Routes.CHAT) },
                        onScanFirst = { launchScanner() },
                        onOpenReceipt = { id -> navController.navigate(Routes.receipt(id)) },
                        onOpenAllReceipts = { navController.navigate(Routes.RECEIPTS) },
                        onOpenCategories = { navController.navigate(Routes.CATEGORIES) },
                        onOpenRecurring = { navController.navigate(Routes.RECURRING) },
                        onOpenGoals = { navController.navigate(Routes.GOALS) },
                        onOpenAccounts = { navController.navigate(Routes.ACCOUNTS) },
                    )
                }
                composable(Routes.ANALYTICS) {
                    AnalyticsScreen(
                        selectedMonth = appState.selectedMonth,
                        dataVersion = appState.dataVersion,
                        onShiftMonth = { appViewModel.shiftMonth(it) },
                        onOpenMonthPicker = { appViewModel.openMonthPicker() },
                        onAddIncome = { appViewModel.openAddIncomeDialog() },
                        onDataChanged = { appViewModel.bumpDataVersion() },
                    )
                }
                composable(Routes.CHAT) {
                    ChatScreen(
                        dataVersion = appState.dataVersion,
                        floatingBarVisible = showBottomBar,
                    )
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(
                        dataVersion = appState.dataVersion,
                        onOpenAccounts = { navController.navigate(Routes.ACCOUNTS) },
                        onOpenAllReceipts = { navController.navigate(Routes.RECEIPTS) },
                        onOpenRecurring = { navController.navigate(Routes.RECURRING) },
                        onOpenGoals = { navController.navigate(Routes.GOALS) },
                        onOpenCategories = { navController.navigate(Routes.CATEGORIES) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onCurrencyChanged = { appViewModel.bumpDataVersion() },
                    )
                }
                composable(Routes.ACCOUNTS) {
                    AccountsScreen(
                        dataVersion = appState.dataVersion,
                        onBack = { navController.popBackStack() },
                        onDataChanged = { appViewModel.bumpDataVersion() },
                    )
                }
                composable(Routes.RECEIPTS) {
                    ReceiptsScreen(
                        dataVersion = appState.dataVersion,
                        onOpenReceipt = { id -> navController.navigate(Routes.receipt(id)) },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.RECURRING) {
                    RecurringScreen(
                        dataVersion = appState.dataVersion,
                        onBack = { navController.popBackStack() },
                        onDataChanged = { appViewModel.bumpDataVersion() },
                    )
                }
                composable(Routes.GOALS) {
                    GoalsScreen(
                        dataVersion = appState.dataVersion,
                        onBack = { navController.popBackStack() },
                        onDataChanged = { appViewModel.bumpDataVersion() },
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
                        onDataChanged = { appViewModel.bumpDataVersion() },
                    )
                }
            }
        }

        // Floating pill bottom navigation bar (detached from edges, inspired by your-mix.png)
        if (showBottomBar) {
            FloatingPillNavBar(
                currentRoute = currentRoute,
                onSelectRoute = ::navigateTopTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }

        // Scrim behind the expanded centered "+" menu so tapping outside dismisses cleanly
        AnimatedVisibility(
            visible = showBottomBar && fabMenuExpanded,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { fabMenuExpanded = false },
                    ),
            )
        }

        // Oversized vibrant contrasting "+" FloatingActionButtonMenu breaking out of the floating pill bar
        if (showBottomBar) {
            FloatingActionButtonMenu(
                expanded = fabMenuExpanded,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 26.dp),
                button = {
                    MorphingCenterFab(
                        expanded = fabMenuExpanded,
                        onToggle = { fabMenuExpanded = !fabMenuExpanded },
                    )
                },
            ) {
                FloatingActionButtonMenuItem(
                    onClick = {
                        fabMenuExpanded = false
                        appViewModel.openAddExpenseSheet()
                    },
                    icon = { Icon(Icons.Rounded.ShoppingCart, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_quick_expense)) },
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        fabMenuExpanded = false
                        appViewModel.openAddIncomeDialog()
                    },
                    icon = { Icon(painterResource(R.drawable.ic_income), contentDescription = null) },
                    text = { Text(stringResource(R.string.action_add_income)) },
                )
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
            }
        }
    }

    if (appState.showMonthPicker) {
        MonthPickerSheet(
            selected = appState.selectedMonth,
            onPick = { appViewModel.setMonth(it) },
            onDismiss = { appViewModel.dismissMonthPicker() },
        )
    }

    if (appState.showAddExpense) {
        AddExpenseBottomSheet(
            initialDateMillis = Formatters.defaultDateInMonth(appState.selectedMonth),
            categories = appState.expenseCategories,
            accounts = appState.accounts,
            initialAccountId = appState.defaultAccountId,
            saving = appState.savingQuickExpense,
            onDismiss = { appViewModel.dismissAddExpenseSheet() },
            onSave = { dateMillis, cents, description, category, accountId ->
                appViewModel.saveQuickExpense(dateMillis, cents, description, category, accountId)
            },
        )
    }

    if (appState.showAddIncome) {
        AddIncomeBottomSheet(
            initialDateMillis = Formatters.defaultDateInMonth(appState.selectedMonth),
            categories = appState.incomeCategories,
            accounts = appState.accounts,
            initialAccountId = appState.defaultAccountId,
            saving = appState.savingQuickIncome,
            onDismiss = { appViewModel.dismissAddIncomeDialog() },
            onSave = { dateMillis, cents, note, category, accountId ->
                appViewModel.saveIncome(dateMillis, cents, note, category, accountId)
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
}

@Composable
private fun FloatingPillNavBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(70.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingPillNavItem(
                label = stringResource(R.string.nav_home),
                selected = currentRoute == Routes.HOME,
                iconVector = Icons.Rounded.Home,
                onClick = { onSelectRoute(Routes.HOME) },
                modifier = Modifier.weight(1f),
            )
            FloatingPillNavItem(
                label = stringResource(R.string.nav_analytics),
                selected = currentRoute == Routes.ANALYTICS,
                iconPainter = painterResource(R.drawable.ic_nav_analytics),
                onClick = { onSelectRoute(Routes.ANALYTICS) },
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(68.dp))
            FloatingPillNavItem(
                label = stringResource(R.string.nav_chat),
                selected = currentRoute == Routes.CHAT,
                iconPainter = painterResource(R.drawable.ic_nav_chat),
                onClick = { onSelectRoute(Routes.CHAT) },
                modifier = Modifier.weight(1f),
            )
            FloatingPillNavItem(
                label = stringResource(R.string.nav_profile),
                selected = currentRoute == Routes.PROFILE,
                iconVector = Icons.Rounded.Person,
                onClick = { onSelectRoute(Routes.PROFILE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingPillNavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconVector: ImageVector? = null,
    iconPainter: Painter? = null,
) {
    val indicatorColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "nav_pill_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "nav_pill_fg",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(58.dp)
            // Not CircleShape: a 58dp pill clips the label corners at the bottom of narrow slots.
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp)
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = label
            },
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(indicatorColor)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            } else if (iconPainter != null) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            // sp min is font-scaled too; 7.sp still renders ~9sp at 1.3x so "Аналитика" fits a 360dp bar.
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphingCenterFab(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val animationsEnabled = rememberAnimationsEnabled()

    val morph = remember {
        Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Circle)
    }
    val morphProgress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.defaultSpatialSpec() else tween(0),
        label = "fab_morph",
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.defaultSpatialSpec() else tween(0),
        label = "fab_icon_rot",
    )
    // Contrasting vibrant tertiary role (like the coral/salmon primary CTAs in the references)
    val containerColor by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "fab_container_color",
    )
    val contentColor by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onTertiary,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "fab_content_color",
    )

    val addEntryDesc = stringResource(R.string.add_entry)
    val stateDesc = stringResource(if (expanded) R.string.fab_menu_expanded else R.string.fab_menu_collapsed)
    val morphShape = remember(morph, morphProgress) { MorphPolygonShape(morph, morphProgress) }

    Box(
        modifier = Modifier.size(66.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onToggle,
            shape = morphShape,
            color = containerColor,
            contentColor = contentColor,
            // No shadow: a concave morphing outline makes Skia tessellate a concave spot shadow
            // on the CPU every frame (froze the RenderThread / caused the "stuck" back swipe).
            modifier = Modifier
                .size(64.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = addEntryDesc
                    stateDescription = stateDesc
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (morphProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer { rotationZ = iconRotation },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    private val matrix = Matrix()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress = progress.coerceIn(0f, 1f))
        matrix.reset()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        path.translate(size.center - path.getBounds().center)
        return Outline.Generic(path)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseBottomSheet(
    initialDateMillis: Long,
    categories: List<String>,
    accounts: List<AccountBalance>,
    initialAccountId: Long,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (dateMillis: Long, amountCents: Long, description: String, category: String, accountId: Long) -> Unit,
) {
    var amountText by remember { mutableStateOf("") }
    var descriptionText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") } // "" = Авто
    var selectedAccountId by remember(initialAccountId) { mutableLongStateOf(initialAccountId) }
    var selectedDateMillis by remember { mutableLongStateOf(initialDateMillis) }
    var amountError by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.sheet_expense_title), style = MaterialTheme.typography.headlineSmall)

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
                enabled = !saving,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = descriptionText,
                onValueChange = { descriptionText = it },
                label = { Text(stringResource(R.string.hint_expense_what)) },
                singleLine = true,
                enabled = !saving,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (accounts.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.label_account),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AccountSelectorRow(
                    accounts = accounts,
                    selectedAccountId = selectedAccountId,
                    onSelect = { selectedAccountId = it },
                    enabled = !saving,
                )
            }

            Text(
                text = stringResource(R.string.hint_item_category),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = selectedCategory.isEmpty(),
                    onClick = { selectedCategory = "" },
                    enabled = !saving,
                    label = { Text(stringResource(R.string.label_category_auto)) },
                )
                for (cat in categories) {
                    FilterChip(
                        selected = selectedCategory.equals(cat, ignoreCase = true),
                        onClick = { selectedCategory = cat },
                        enabled = !saving,
                        label = { Text(cat) },
                    )
                }
            }

            OutlinedButton(
                onClick = { showDatePicker = true },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Formatters.formatDate(selectedDateMillis))
            }

            Button(
                onClick = {
                    val cents = Formatters.parseCents(amountText)
                    if (cents <= 0L) {
                        amountError = true
                    } else {
                        onSave(selectedDateMillis, cents, descriptionText, selectedCategory, selectedAccountId)
                    }
                },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.categorizing_short))
                } else {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AddIncomeBottomSheet(
    initialDateMillis: Long,
    categories: List<String>,
    accounts: List<AccountBalance>,
    initialAccountId: Long,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (dateMillis: Long, amountCents: Long, note: String, category: String, accountId: Long) -> Unit,
) {
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") } // "" = Авто
    var selectedAccountId by remember(initialAccountId) { mutableLongStateOf(initialAccountId) }
    var selectedDateMillis by remember { mutableLongStateOf(initialDateMillis) }
    var amountError by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.dialog_income_title), style = MaterialTheme.typography.headlineSmall)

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
                enabled = !saving,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text(stringResource(R.string.hint_income_note)) },
                singleLine = true,
                enabled = !saving,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (accounts.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.label_account),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AccountSelectorRow(
                    accounts = accounts,
                    selectedAccountId = selectedAccountId,
                    onSelect = { selectedAccountId = it },
                    enabled = !saving,
                )
            }

            Text(
                text = stringResource(R.string.hint_item_category),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = selectedCategory.isEmpty(),
                    onClick = { selectedCategory = "" },
                    enabled = !saving,
                    label = { Text(stringResource(R.string.label_category_auto)) },
                )
                for (cat in categories) {
                    FilterChip(
                        selected = selectedCategory.equals(cat, ignoreCase = true),
                        onClick = { selectedCategory = cat },
                        enabled = !saving,
                        label = { Text(cat) },
                    )
                }
            }

            OutlinedButton(
                onClick = { showDatePicker = true },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Formatters.formatDate(selectedDateMillis))
            }
            Button(
                onClick = {
                    val cents = Formatters.parseCents(amountText)
                    if (cents <= 0L) {
                        amountError = true
                    } else {
                        onSave(selectedDateMillis, cents, noteText, selectedCategory, selectedAccountId)
                    }
                },
                enabled = !saving,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.categorizing_short))
                } else {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }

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
