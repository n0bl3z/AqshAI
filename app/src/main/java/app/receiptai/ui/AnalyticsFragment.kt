package app.receiptai.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.CategorySum
import app.receiptai.data.Income
import app.receiptai.databinding.DialogProgressBinding
import app.receiptai.databinding.FragmentAnalyticsBinding
import app.receiptai.databinding.ItemIncomeBinding
import app.receiptai.databinding.ItemStatCategoryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class AnalyticsFragment : Fragment(), MonthAwareFragment {

    private var _b: FragmentAnalyticsBinding? = null
    private val b get() = _b!!

    private var monthIncomeCents: Long = 0L
    private var loadJob: Job? = null

    private val host: MainHost? get() = activity as? MainHost

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _b = FragmentAnalyticsBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        b.btnPrevMonth.setOnClickListener { host?.shiftMonth(-1) }
        b.btnNextMonth.setOnClickListener { host?.shiftMonth(1) }
        b.btnAddIncome.setOnClickListener { host?.openAddIncome() }
        b.cardPlanBudget.setOnClickListener { startBudgetPlan() }
        refresh()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        _b = null
        super.onDestroyView()
    }

    override fun onDataOrMonthChanged() {
        if (_b != null) refresh()
    }

    private fun refresh() {
        val h = host ?: return
        val ctx = context ?: return
        val year = h.selectedYear
        val month0 = h.selectedMonth0
        b.tvMonth.text = Formatters.monthTitle(year, month0)

        val (from, to) = Formatters.monthRange(year, month0)
        val currency = Formatters.defaultCurrency(ctx)

        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(ctx).dao()
                val byCat = dao.spentByCategory(from, to)
                val totalSpent = dao.spentSum(from, to)
                val incomes = dao.incomes(from, to)
                val totalIncome = dao.incomeSum(from, to)
                StatsSnapshot(byCat, totalSpent, incomes, totalIncome)
            }

            monthIncomeCents = snapshot.totalIncome
            b.tvTotalIncome.text = Formatters.formatMoney(snapshot.totalIncome, currency)

            val slices = snapshot.byCat.map { DonutChartView.Slice(it.sumCents, it.color) }
            b.donutChart.setData(
                newSlices = slices,
                label = getString(R.string.donut_center_spent),
                amount = Formatters.formatMoney(snapshot.totalSpent, currency),
            )

            renderCategories(snapshot.byCat, snapshot.totalSpent, currency)
            renderIncomes(snapshot.incomes, currency)
        }
    }

    private fun renderCategories(list: List<CategorySum>, totalSpent: Long, currency: String) {
        val ctx = context ?: return
        b.spendingContainer.removeAllViews()
        b.tvEmptySpending.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

        val denom = if (totalSpent > 0L) totalSpent else list.sumOf { it.sumCents }.coerceAtLeast(1L)
        val redColor = ContextCompat.getColor(ctx, R.color.spent_red)
        val secondaryColor = ContextCompat.getColor(ctx, R.color.text_secondary)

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
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dialog_delete_income_title)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        AppDatabase.get(ctx).dao().delete(inc)
                    }
                    Toast.makeText(ctx, R.string.toast_income_deleted, Toast.LENGTH_SHORT).show()
                    host?.notifyDataChanged()
                }
            }
            .show()
    }

    private fun startBudgetPlan() {
        val ctx = context ?: return
        if (monthIncomeCents > 0L) {
            runBudgetPlan(monthIncomeCents)
            return
        }
        val input = EditText(ctx).apply {
            hint = getString(R.string.hint_income_amount)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.action_plan_budget)
            .setMessage(R.string.dialog_plan_income_prompt)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val cents = Formatters.parseCents(input.text?.toString())
                if (cents <= 0L) {
                    Toast.makeText(ctx, R.string.error_amount_positive, Toast.LENGTH_SHORT).show()
                } else {
                    runBudgetPlan(cents)
                }
            }
            .show()
    }

    private fun runBudgetPlan(incomeCents: Long) {
        val ctx = context ?: return
        val pb = DialogProgressBinding.inflate(layoutInflater)
        pb.tvProgressMessage.setText(R.string.planning_budget)
        val progress = MaterialAlertDialogBuilder(ctx)
            .setView(pb.root)
            .setCancelable(false)
            .create()
        progress.show()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val plan = Analyzers.planBudget(ctx, incomeCents)
                progress.dismiss()
                showPlanDialog(plan, incomeCents)
            } catch (e: CancellationException) {
                progress.dismiss()
                throw e
            } catch (t: Throwable) {
                progress.dismiss()
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                Toast.makeText(ctx, getString(R.string.error_plan_budget, reason), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showPlanDialog(plan: Map<String, Long>, incomeCents: Long) {
        val ctx = context ?: return
        val currency = Formatters.defaultCurrency(ctx)
        val total = incomeCents.coerceAtLeast(1L)
        val lines = plan.entries
            .sortedByDescending { it.value }
            .joinToString("\n") { (name, cents) ->
                val pct = ((cents * 100.0) / total).roundToInt()
                "• $name: ${Formatters.formatMoney(cents, currency)} ($pct%)"
            }

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dialog_plan_title)
            .setMessage(lines.ifEmpty { "—" })
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_apply_limits) { _, _ ->
                applyPlanLimits(plan)
            }
            .show()
    }

    private fun applyPlanLimits(plan: Map<String, Long>) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(ctx).dao()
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
            Toast.makeText(ctx, R.string.toast_limits_applied, Toast.LENGTH_SHORT).show()
            host?.notifyDataChanged()
        }
    }

    private data class StatsSnapshot(
        val byCat: List<CategorySum>,
        val totalSpent: Long,
        val incomes: List<Income>,
        val totalIncome: Long,
    )
}
