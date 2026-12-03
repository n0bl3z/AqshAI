package app.receiptai.ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.room.withTransaction
import app.receiptai.R
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.databinding.ActivityCategoriesBinding
import app.receiptai.databinding.DialogCategoryBinding
import app.receiptai.databinding.ItemCategoryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CategoriesActivity : AppCompatActivity() {

    private lateinit var b: ActivityCategoriesBinding
    private lateinit var adapter: CategoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCategoriesBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        adapter = CategoryAdapter(
            onEdit = { showCategoryDialog(it.category) },
            onDelete = { confirmDelete(it.category) },
        )
        b.rvCategories.layoutManager = LinearLayoutManager(this)
        b.rvCategories.adapter = adapter
        b.fabAddCategory.setOnClickListener { showCategoryDialog(null) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        val currency = Formatters.defaultCurrency(this)
        lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(this@CategoriesActivity).dao()
                dao.categories().map { cat ->
                    CategoryRow(cat, dao.itemCount(cat.id))
                }
            }
            adapter.submit(rows, currency)
            b.tvEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showCategoryDialog(existing: Category?) {
        val db = DialogCategoryBinding.inflate(layoutInflater)
        var selectedColor = existing?.color ?: Formatters.CATEGORY_COLORS.first()

        db.etCatName.setText(existing?.name.orEmpty())
        db.etCatLimit.setText(
            if (existing != null && existing.limitCents > 0L) Formatters.formatCentsForInput(existing.limitCents) else ""
        )

        val swatchViews = mutableListOf<Pair<View, Int>>()
        val density = resources.displayMetrics.density
        val sizePx = (34 * density).toInt()
        val marginPx = (6 * density).toInt()
        val strokeColor = ContextCompat.getColor(this, R.color.text_primary)

        fun refreshSwatches() {
            for ((v, col) in swatchViews) {
                val isSelected = col == selectedColor
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(col)
                    if (isSelected) {
                        setStroke((3 * density).toInt(), strokeColor)
                    }
                }
                v.scaleX = if (isSelected) 1.15f else 1f
                v.scaleY = if (isSelected) 1.15f else 1f
            }
        }

        Formatters.CATEGORY_COLORS.forEachIndexed { index, colorInt ->
            val targetRow = if (index < 6) db.colorRow1 else db.colorRow2
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    setMargins(marginPx, marginPx / 2, marginPx, marginPx / 2)
                }
                setOnClickListener {
                    selectedColor = colorInt
                    refreshSwatches()
                }
            }
            swatchViews.add(swatch to colorInt)
            targetRow.addView(swatch)
        }
        refreshSwatches()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.dialog_new_category_title else R.string.dialog_edit_category_title)
            .setView(db.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = db.etCatName.text?.toString().orEmpty().trim()
                if (name.isEmpty()) {
                    db.etCatName.error = getString(R.string.error_category_name_empty)
                    return@setOnClickListener
                }
                val limitCents = Formatters.parseCents(db.etCatLimit.text?.toString()).coerceAtLeast(0L)
                lifecycleScope.launch {
                    val conflict = withContext(Dispatchers.IO) {
                        val dao = AppDatabase.get(this@CategoriesActivity).dao()
                        val byName = dao.categoryByName(name)
                        if (existing == null) {
                            if (byName != null) {
                                dao.update(byName.copy(color = selectedColor, limitCents = limitCents))
                            } else {
                                dao.insert(Category(name = name, color = selectedColor, limitCents = limitCents, auto = false))
                            }
                            false
                        } else if (byName != null && byName.id != existing.id) {
                            true
                        } else {
                            val appDb = AppDatabase.get(this@CategoriesActivity)
                            appDb.withTransaction {
                                dao.update(existing.copy(name = name, color = selectedColor, limitCents = limitCents))
                                if (!existing.name.equals(name, ignoreCase = true)) {
                                    dao.moveLearned(existing.name, name)
                                    dao.deleteLearned(existing.name)
                                }
                            }
                            false
                        }
                    }
                    if (conflict) {
                        db.etCatName.error = getString(R.string.error_category_exists)
                        return@launch
                    }
                    Toast.makeText(this@CategoriesActivity, R.string.toast_category_saved, Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    refresh()
                }
            }
        }
        dialog.show()
    }

    private fun confirmDelete(cat: Category) {
        val otherName = getString(R.string.default_category_other)
        if (cat.name.equals(otherName, ignoreCase = true)) {
            Toast.makeText(this, R.string.toast_cannot_delete_other, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.dialog_delete_category_title, cat.name))
            .setMessage(R.string.dialog_delete_category_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                lifecycleScope.launch {
                    val appDb = AppDatabase.get(this@CategoriesActivity)
                    appDb.withTransaction {
                        val dao = appDb.dao()
                        dao.deleteLearned(cat.name)
                        val other = dao.categoryByName(otherName) ?: run {
                            val id = dao.insert(Category(name = otherName, color = 0xFF757575.toInt(), auto = false))
                            if (id > 0L) Category(id = id, name = otherName, color = 0xFF757575.toInt())
                            else dao.categoryByName(otherName)!!
                        }
                        dao.moveItems(cat.id, other.id)
                        dao.delete(cat)
                    }
                    Toast.makeText(this@CategoriesActivity, R.string.toast_category_deleted, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            .show()
    }

    private data class CategoryRow(val category: Category, val itemCount: Int)

    private class CategoryAdapter(
        private val onEdit: (CategoryRow) -> Unit,
        private val onDelete: (CategoryRow) -> Unit,
    ) : RecyclerView.Adapter<CategoryAdapter.VH>() {

        private var items: List<CategoryRow> = emptyList()
        private var currency: String = ""

        fun submit(newItems: List<CategoryRow>, cur: String) {
            items = newItems
            currency = cur
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = items[position]
            val cat = row.category
            val ctx = holder.itemView.context
            Formatters.tintDot(holder.b.viewCatDot, cat.color)
            holder.b.tvCatName.text = cat.name
            holder.b.tvAutoBadge.visibility = if (cat.auto) View.VISIBLE else View.GONE

            val limitStr = if (cat.limitCents > 0L) {
                ctx.getString(R.string.label_limit_value, Formatters.formatMoney(cat.limitCents, currency))
            } else {
                ctx.getString(R.string.label_no_limit)
            }
            val countStr = ctx.getString(R.string.label_items_count, row.itemCount)
            holder.b.tvCatDetails.text = "$limitStr · $countStr"

            holder.itemView.setOnClickListener { onEdit(row) }
            holder.b.btnDeleteCategory.setOnClickListener { onDelete(row) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val b: ItemCategoryBinding) : RecyclerView.ViewHolder(b.root)
    }
}
