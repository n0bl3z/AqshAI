package app.receiptai.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import app.receiptai.R
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.ui.theme.ReceiptTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CategoryRow(val category: Category, val itemCount: Int)

data class CategoriesUiState(
    val rows: List<CategoryRow> = emptyList(),
    val currency: String = "KZT",
    val toastMessage: String? = null,
)

class CategoriesViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(CategoriesUiState())
    val state: StateFlow<CategoriesUiState> = _state.asStateFlow()

    fun refresh() {
        val currency = Formatters.defaultCurrency(app)
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(app).dao()
                dao.categories().map { cat -> CategoryRow(cat, dao.itemCount(cat.id)) }
            }
            _state.update { it.copy(rows = rows, currency = currency) }
        }
    }

    fun saveCategory(
        existing: Category?,
        name: String,
        color: Int,
        limitCents: Long,
        onResult: (conflictError: Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val conflict = withContext(Dispatchers.IO) {
                val db = AppDatabase.get(app)
                val dao = db.dao()
                val byName = dao.categoryByName(name)
                if (existing == null) {
                    if (byName != null) {
                        dao.update(byName.copy(color = color, limitCents = limitCents))
                    } else {
                        dao.insert(Category(name = name, color = color, limitCents = limitCents, auto = false))
                    }
                    false
                } else if (byName != null && byName.id != existing.id) {
                    true
                } else {
                    db.withTransaction {
                        dao.update(existing.copy(name = name, color = color, limitCents = limitCents))
                        if (!existing.name.equals(name, ignoreCase = true)) {
                            dao.moveLearned(existing.name, name)
                            dao.deleteLearned(existing.name)
                        }
                    }
                    false
                }
            }
            if (!conflict) {
                _state.update { it.copy(toastMessage = app.getString(R.string.toast_category_saved)) }
                refresh()
            }
            onResult(conflict)
        }
    }

    fun deleteCategory(cat: Category, onDone: () -> Unit) {
        val otherName = app.getString(R.string.default_category_other)
        if (cat.name.equals(otherName, ignoreCase = true)) {
            _state.update { it.copy(toastMessage = app.getString(R.string.toast_cannot_delete_other)) }
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = AppDatabase.get(app)
                db.withTransaction {
                    val dao = db.dao()
                    dao.deleteLearned(cat.name)
                    val other = dao.categoryByName(otherName) ?: run {
                        val id = dao.insert(Category(name = otherName, color = 0xFF757575.toInt(), auto = false))
                        if (id > 0L) Category(id = id, name = otherName, color = 0xFF757575.toInt())
                        else dao.categoryByName(otherName)!!
                    }
                    dao.moveItems(cat.id, other.id)
                    dao.delete(cat)
                }
            }
            _state.update { it.copy(toastMessage = app.getString(R.string.toast_category_deleted)) }
            refresh()
            onDone()
        }
    }

    fun consumeToast() = _state.update { it.copy(toastMessage = null) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    viewModel: CategoriesViewModel = viewModel(),
) {
    val context = LocalContext.current
    val otherName = stringResource(R.string.default_category_other)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_categories),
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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingCategory = null
                    showEditDialog = true
                },
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                shape = RoundedCornerShape(22.dp),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_add_category)) },
            )
        },
    ) { innerPadding ->
        if (state.rows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.empty_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            ) {
                item(key = "categories_card") {
                    Card(
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            state.rows.forEachIndexed { idx, row ->
                                CategoryListRow(
                                    row = row,
                                    currency = state.currency,
                                    onEdit = {
                                        editingCategory = row.category
                                        showEditDialog = true
                                    },
                                    onDelete = {
                                        if (row.category.name.equals(otherName, ignoreCase = true)) {
                                            Toast.makeText(context, R.string.toast_cannot_delete_other, Toast.LENGTH_SHORT).show()
                                        } else {
                                            deletingCategory = row.category
                                        }
                                    },
                                )
                                if (idx < state.rows.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        CategoryEditDialog(
            existing = editingCategory,
            onDismiss = { showEditDialog = false },
            onSave = { name, color, limitCents, onConflict ->
                viewModel.saveCategory(editingCategory, name, color, limitCents) { conflict ->
                    if (conflict) {
                        onConflict()
                    } else {
                        showEditDialog = false
                        onDataChanged()
                    }
                }
            },
        )
    }

    deletingCategory?.let { cat ->
        AlertDialog(
            onDismissRequest = { deletingCategory = null },
            title = { Text(stringResource(R.string.dialog_delete_category_title, cat.name)) },
            text = { Text(stringResource(R.string.dialog_delete_category_body)) },
            dismissButton = {
                TextButton(onClick = { deletingCategory = null }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingCategory = null
                        viewModel.deleteCategory(cat, onDataChanged)
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = ReceiptTheme.extraColors.expense)
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryListRow(
    row: CategoryRow,
    currency: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val cat = row.category
    val isTransfer = Formatters.isTransferCategory(cat.name)
    val shape = if (isTransfer) MaterialShapes.Clover4Leaf.toShape() else MaterialShapes.Cookie6Sided.toShape()

    ListItem(
        modifier = Modifier.clickable(onClick = onEdit),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(shape)
                    .background(Color(cat.color).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isTransfer) {
                    Icon(
                        painter = painterResource(R.drawable.ic_transfer),
                        contentDescription = null,
                        tint = Color(cat.color),
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(cat.color)),
                    )
                }
            }
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = cat.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cat.auto) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.label_auto_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        supportingContent = {
            val limitStr = if (cat.limitCents > 0L) {
                stringResource(R.string.label_limit_value, Formatters.formatMoney(cat.limitCents, currency))
            } else {
                stringResource(R.string.label_no_limit)
            }
            val countStr = stringResource(R.string.label_items_count, row.itemCount)
            Text("$limitStr · $countStr")
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                )
            }
        },
    )
}

@Composable
private fun CategoryEditDialog(
    existing: Category?,
    onDismiss: () -> Unit,
    onSave: (name: String, color: Int, limitCents: Long, onConflict: () -> Unit) -> Unit,
) {
    val emptyNameError = stringResource(R.string.error_category_name_empty)
    val existsError = stringResource(R.string.error_category_exists)
    var nameText by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var limitText by remember(existing) {
        mutableStateOf(
            if (existing != null && existing.limitCents > 0L) Formatters.formatCentsForInput(existing.limitCents) else "",
        )
    }
    var selectedColor by remember(existing) { mutableIntStateOf(existing?.color ?: Formatters.CATEGORY_COLORS.first()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (existing == null) R.string.dialog_new_category_title else R.string.dialog_edit_category_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.hint_category_name)) },
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = it },
                    label = { Text(stringResource(R.string.hint_monthly_limit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.label_color),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val colors = Formatters.CATEGORY_COLORS
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    for (rowStart in listOf(0, 6)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (i in rowStart until minOf(rowStart + 6, colors.size)) {
                                val c = colors[i]
                                val selected = c == selectedColor
                                val swatchColor = Color(c)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .scale(if (selected) 1.12f else 1f)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .then(
                                            if (selected) {
                                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable { selectedColor = c },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = if (swatchColor.luminance() > 0.5f) Color.Black else Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = nameText.trim()
                    if (trimmed.isEmpty()) {
                        errorText = emptyNameError
                        return@TextButton
                    }
                    val limit = Formatters.parseCents(limitText).coerceAtLeast(0L)
                    onSave(trimmed, selectedColor, limit) {
                        errorText = existsError
                    }
                },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
    )
}
