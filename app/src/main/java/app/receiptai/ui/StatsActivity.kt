package app.receiptai.ui

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.CategorySum
import app.receiptai.data.Income
import app.receiptai.databinding.ActivityStatsBinding
import app.receiptai.databinding.DialogProgressBinding
import app.receiptai.databinding.ItemIncomeBinding
import app.receiptai.databinding.ItemStatCategoryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.roundToInt

class StatsActivity : AppCompatActivity() {

    private lateinit var b: ActivityStatsBinding

    private var year: Int = Calendar.getInstance().get(Calendar.YEAR)
    private var month0: Int = Calendar.getInstance().get(Calendar.MONTH)
    private var monthIncomeCents: Long = 0L
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(b.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        year = savedInstanceState?.getInt(EXTRA_YEAR)
            ?: intent.getIntExtra(EXTRA_YEAR, year)
        month0 = savedInstanceState?.getInt(EXTRA_MONTH)
            ?: intent.getIntExtra(EXTRA_MONTH, month0)

        b.btnPrevMonth.setOnClickListener { shiftMonth(-1) }
        b.btnNextMonth.setOnClickListener { shiftMonth(1) }
        b.btnAddIncome.setOnClickListener {
            Formatters.showAddIncomeDialog(this, defaultDateInSelectedMonth()) { refresh() }
        }
        b.btnPlanBudget.setOnClickListener { startBudgetPlan() }

        updateMonthLabel()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(EXTRA_YEAR, year)
        outState.putInt(EXTRA_MONTH, month0)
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

    private fun shiftMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month0)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, delta)
        }
        year = cal.get(Calendar.YEAR)
        month0 = cal.get(Calendar.MONTH)
        updateMonthLabel()
        refresh()
    }

    private fun updateMonthLabel() {
        b.tvMonth.text = Formatters.monthTitle(year, month0)
    }

    private fun defaultDateInSelectedMonth(): Long {
        val now = Calendar.getInstance()
        if (now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) == month0) {
            return now.timeInMillis
        }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month0)
            set(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
    }

    private fun refresh() {
        val (from, to) = Formatters.monthRange(year, month0)
        val currency = Formatters.defaultCurrency(this)

        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(this@StatsActivity).dao()
                val byCat = dao.spentByCategory(from, to)
                val totalSpent = dao.spentSum(from, to)
                val incomes = dao.incomes(from, to)
                val totalIncome = dao.incomeSum(from, to)
                StatsSnapshot(byCat, totalSpent, incomes, totalIncome)
            }

            monthIncomeCents = snapshot.totalIncome
            b.tvTotalSpent.text = Formatters.formatMoney(snapshot.totalSpent, currency)
            b.tvTotalIncome.text = Formatters.formatMoney(snapshot.totalIncome, currency)

            renderCategories(snapshot.byCat, snapshot.totalSpent, currency)
            renderIncomes(snapshot.incomes, currency)
        }
    }

    private fun renderCategories(list: List<CategorySum>, totalSpent: Long, currency: String) {
        b.spendingContainer.removeAllViews()
        b.tvEmptySpending.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        val denom = if (totalSpent > 0L) totalSpent else list.sumOf { it.sumCents }.coerceAtLeast(1L)
        val redColor = ContextCompat.getColor(this, R.color.spent_red)
        val secondaryColor = ContextCompat.getColor(this, R.color.text_secondary)

        for (cat in list) {
            val row = ItemStatCategoryBinding.inflate(layoutInflater, b.spendingContainer, false)
            Formatters.tintDot(row.viewCatDot, cat.color)
            row.tvCatName.text = cat.name
            row.tvCatAmount.text = Formatters.formatMoney(cat.sumCents, currency)

            val sharePct = ((cat.sumCents * 100.0) / denom).roundToInt().coerceIn(0, 100)
            row.tvCatPercent.text = "$sharePct%"

            if (cat.limitCents > 0L) {
                val ratio = (cat.sumCents.toDouble() / cat.limitCents.toDouble()).coerceIn(0.0, 1.0)
                val over = cat.sumCents > cat.limitCents
                row.progressBar.progress = (ratio * 1000).roundToInt()
                row.progressBar.setIndicatorColor(if (over) redColor else cat.color)

                val limitFormatted = Formatters.formatMoney(cat.limitCents, currency)
                row.tvLimitInfo.visibility = View.VISIBLE
                row.tvLimitInfo.text = getString(
                    if (over) R.string.label_limit_exceeded else R.string.label_limit_progress,
                    limitFormatted,
                )
                row.tvLimitInfo.setTextColor(if (over) redColor else secondaryColor)
            } else {
                val ratio = (cat.sumCents.toDouble() / denom.toDouble()).coerceIn(0.0, 1.0)
                row.progressBar.progress = (ratio * 1000).roundToInt()
                row.progressBar.setIndicatorColor(cat.color)
                row.tvLimitInfo.visibility = View.GONE
            }
            b.spendingContainer.addView(row.root)
        }
    }

    private fun renderIncomes(list: List<Income>, currency: String) {
        b.incomesContainer.removeAllViews()
        b.tvEmptyIncomes.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

        for (inc in list) {
            val row = ItemIncomeBinding.inflate(layoutInflater, b.incomesContainer, false)
            row.tvIncomeNote.text = inc.note.ifBlank { getString(R.string.label_income) }
            row.tvIncomeDate.text = Formatters.formatDate(inc.dateMillis)
            row.tvIncomeAmount.text = "+" + Formatters.formatMoney(inc.amountCents, currency)
            row.btnDeleteIncome.setOnClickListener { confirmDeleteIncome(inc) }
            b.incomesContainer.addView(row.root)
        }
    }

    private fun confirmDeleteIncome(inc: Income) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_income_title)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        AppDatabase.get(this@StatsActivity).dao().delete(inc)
                    }
                    Toast.makeText(this@StatsActivity, R.string.toast_income_deleted, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            .show()
    }

    private fun startBudgetPlan() {
        if (monthIncomeCents > 0L) {
            runBudgetPlan(monthIncomeCents)
            return
        }
        val input = EditText(this).apply {
            hint = getString(R.string.hint_income_amount)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_plan_budget)
            .setMessage(R.string.dialog_plan_income_prompt)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val cents = Formatters.parseCents(input.text?.toString())
                if (cents <= 0L) {
                    Toast.makeText(this, R.string.error_amount_positive, Toast.LENGTH_SHORT).show()
                } else {
                    runBudgetPlan(cents)
                }
            }
            .show()
    }

    private fun runBudgetPlan(incomeCents: Long) {
        val pb = DialogProgressBinding.inflate(layoutInflater)
        pb.tvProgressMessage.setText(R.string.planning_budget)
        val progress = MaterialAlertDialogBuilder(this)
            .setView(pb.root)
            .setCancelable(false)
            .create()
        progress.show()

        lifecycleScope.launch {
            try {
                val plan = Analyzers.planBudget(this@StatsActivity, incomeCents)
                progress.dismiss()
                showPlanDialog(plan, incomeCents)
            } catch (e: CancellationException) {
                progress.dismiss()
                throw e
            } catch (t: Throwable) {
                progress.dismiss()
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                Toast.makeText(
                    this@StatsActivity,
                    getString(R.string.error_plan_budget, reason),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun showPlanDialog(plan: Map<String, Long>, incomeCents: Long) {
        val currency = Formatters.defaultCurrency(this)
        val total = incomeCents.coerceAtLeast(1L)
        val lines = plan.entries
            .sortedByDescending { it.value }
            .joinToString("\n") { (name, cents) ->
                val pct = ((cents * 100.0) / total).roundToInt()
                "• $name: ${Formatters.formatMoney(cents, currency)} ($pct%)"
            }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_plan_title)
            .setMessage(lines.ifEmpty { "—" })
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_apply_limits) { _, _ ->
                applyPlanLimits(plan)
            }
            .show()
    }

    private fun applyPlanLimits(plan: Map<String, Long>) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(this@StatsActivity).dao()
                for ((rawName, cents) in plan) {
                    val name = rawName.trim()
                    if (name.isEmpty()) continue
                    val existing = dao.categoryByName(name)
                    if (existing != null) {
                        dao.update(existing.copy(limitCents = cents.coerceAtLeast(0L)))
                    } else {
                        dao.insert(
                            Category(
                                name = name,
                                color = Formatters.pickColorForName(name),
                                limitCents = cents.coerceAtLeast(0L),
                                auto = true,
                            )
                        )
                    }
                }
            }
            Toast.makeText(this@StatsActivity, R.string.toast_limits_applied, Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    private data class StatsSnapshot(
        val byCat: List<CategorySum>,
        val totalSpent: Long,
        val incomes: List<Income>,
        val totalIncome: Long,
    )

    companion object {
        const val EXTRA_YEAR = "year"
        const val EXTRA_MONTH = "month"
    }
}
