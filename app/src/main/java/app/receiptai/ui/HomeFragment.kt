package app.receiptai.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.data.AppDatabase
import app.receiptai.data.Category
import app.receiptai.data.Receipt
import app.receiptai.databinding.FragmentHomeBinding
import app.receiptai.databinding.ItemHomeEmptyBinding
import app.receiptai.databinding.ItemHomeHeaderBinding
import app.receiptai.databinding.ItemReceiptBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment(), MonthAwareFragment {

    private var _b: FragmentHomeBinding? = null
    private val b get() = _b!!

    private lateinit var adapter: HomeAdapter
    private var loadJob: Job? = null
    private var insightsJob: Job? = null

    private val host: MainHost? get() = activity as? MainHost

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _b = FragmentHomeBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = HomeAdapter(
            onPrevMonth = { host?.shiftMonth(-1) },
            onNextMonth = { host?.shiftMonth(1) },
            onOpenChat = { host?.switchTab(MainTab.CHAT) },
            onScanFirst = { host?.launchScanner() },
            onReceiptClick = { row -> host?.openReceipt(row.receipt.id) },
        )
        b.rvHome.layoutManager = LinearLayoutManager(requireContext())
        b.rvHome.adapter = adapter
        refresh()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        insightsJob?.cancel()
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
        val (from, to) = Formatters.monthRange(year, month0)
        val currency = Formatters.defaultCurrency(ctx)
        val monthLabel = Formatters.monthTitle(year, month0)

        adapter.updateMonthLabel(monthLabel)

        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val dao = AppDatabase.get(ctx).dao()
                val income = dao.incomeSum(from, to)
                val spent = dao.spentSum(from, to)
                val receipts = dao.receipts(from, to)
                val catMap = dao.categories().associateBy { it.id }
                val rows = receipts.map { r ->
                    val items = dao.items(r.id)
                    val topCat = items
                        .groupBy { it.categoryId }
                        .maxByOrNull { (_, list) -> list.sumOf { it.sumCents } }
                        ?.key
                        ?.let { catMap[it] }
                    ReceiptRow(r, topCat)
                }
                HomeSnapshot(monthLabel, income, spent, currency, rows)
            }
            adapter.submitData(data)
        }

        insightsJob?.cancel()
        insightsJob = viewLifecycleOwner.lifecycleScope.launch {
            val tips = try {
                Analyzers.insights(ctx, from, to).trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ""
            }
            adapter.submitInsights(tips)
        }
    }

    private data class HomeSnapshot(
        val monthLabel: String,
        val incomeCents: Long,
        val spentCents: Long,
        val currency: String,
        val rows: List<ReceiptRow>,
    )

    private data class ReceiptRow(
        val receipt: Receipt,
        val topCategory: Category?,
    )

    private class HomeAdapter(
        private val onPrevMonth: () -> Unit,
        private val onNextMonth: () -> Unit,
        private val onOpenChat: () -> Unit,
        private val onScanFirst: () -> Unit,
        private val onReceiptClick: (ReceiptRow) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var monthLabel: String = ""
        private var incomeCents: Long = 0L
        private var spentCents: Long = 0L
        private var currency: String = ""
        private var insightsText: String = ""
        private var rows: List<ReceiptRow> = emptyList()
        private var lastBalanceAnimated: Long? = null

        fun updateMonthLabel(label: String) {
            monthLabel = label
            notifyItemChanged(0)
        }

        fun submitData(snapshot: HomeSnapshot) {
            monthLabel = snapshot.monthLabel
            incomeCents = snapshot.incomeCents
            spentCents = snapshot.spentCents
            currency = snapshot.currency
            rows = snapshot.rows
            notifyDataSetChanged()
        }

        fun submitInsights(tips: String) {
            if (insightsText == tips) return
            insightsText = tips
            notifyItemChanged(0)
        }

        override fun getItemCount(): Int = 1 + if (rows.isEmpty()) 1 else rows.size

        override fun getItemViewType(position: Int): Int = when {
            position == 0 -> TYPE_HEADER
            rows.isEmpty() -> TYPE_EMPTY
            else -> TYPE_RECEIPT
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_HEADER -> HeaderVH(ItemHomeHeaderBinding.inflate(inflater, parent, false))
                TYPE_EMPTY -> EmptyVH(ItemHomeEmptyBinding.inflate(inflater, parent, false))
                else -> ReceiptVH(ItemReceiptBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is HeaderVH -> bindHeader(holder)
                is EmptyVH -> holder.b.btnScanFirst.setOnClickListener { onScanFirst() }
                is ReceiptVH -> bindReceipt(holder, rows[position - 1])
            }
        }

        private fun bindHeader(holder: HeaderVH) {
            val ctx = holder.itemView.context
            holder.b.tvMonth.text = monthLabel
            holder.b.btnPrevMonth.setOnClickListener { onPrevMonth() }
            holder.b.btnNextMonth.setOnClickListener { onNextMonth() }

            val balance = incomeCents - spentCents
            holder.b.tvBalance.text = Formatters.formatMoney(balance, currency)
            holder.b.tvBalance.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (balance < 0L) R.color.spent_red else R.color.text_primary,
                )
            )
            if (lastBalanceAnimated != null && lastBalanceAnimated != balance) {
                Formatters.animateSubtleTextChange(holder.b.tvBalance)
            }
            lastBalanceAnimated = balance

            holder.b.tvIncome.text = Formatters.formatMoney(incomeCents, currency)
            holder.b.tvSpent.text = Formatters.formatMoney(spentCents, currency)

            if (insightsText.isNotEmpty()) {
                holder.b.tvInsights.text = insightsText
                holder.b.cardInsights.visibility = View.VISIBLE
                holder.b.cardInsights.setOnClickListener { onOpenChat() }
            } else {
                holder.b.cardInsights.visibility = View.GONE
            }

            if (rows.isEmpty()) {
                holder.b.sectionReceiptsHeader.visibility = View.GONE
            } else {
                holder.b.sectionReceiptsHeader.visibility = View.VISIBLE
                holder.b.tvReceiptsCount.text = rows.size.toString()
            }
        }

        private fun bindReceipt(holder: ReceiptVH, row: ReceiptRow) {
            val r = row.receipt
            val ctx = holder.itemView.context
            val merchantName = r.merchant.ifBlank { ctx.getString(R.string.untitled_merchant) }
            val catColor = row.topCategory?.color ?: ContextCompat.getColor(ctx, R.color.brand_primary)
            val catTextColor = Formatters.readableCategoryTextColor(ctx, catColor)

            holder.b.tvAvatar.text = Formatters.merchantInitial(merchantName)
            holder.b.tvAvatar.setTextColor(catTextColor)
            Formatters.tintDot(holder.b.tvAvatar, Formatters.softTint(catColor, 38))

            holder.b.tvMerchant.text = merchantName
            holder.b.tvDate.text = Formatters.formatShortDate(r.dateMillis)

            val catName = row.topCategory?.name
            if (!catName.isNullOrBlank()) {
                holder.b.tvCategoryChip.visibility = View.VISIBLE
                holder.b.tvCategoryChip.text = catName
                holder.b.tvCategoryChip.setTextColor(catTextColor)
                Formatters.tintRoundedBg(holder.b.tvCategoryChip, Formatters.softTint(catColor, 30), 999f)
            } else {
                holder.b.tvCategoryChip.visibility = View.GONE
            }

            holder.b.tvTotal.text = Formatters.formatMoney(r.totalCents, r.currency)
            holder.itemView.setOnClickListener { onReceiptClick(row) }
        }

        private class HeaderVH(val b: ItemHomeHeaderBinding) : RecyclerView.ViewHolder(b.root)
        private class EmptyVH(val b: ItemHomeEmptyBinding) : RecyclerView.ViewHolder(b.root)
        private class ReceiptVH(val b: ItemReceiptBinding) : RecyclerView.ViewHolder(b.root)

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_EMPTY = 1
            private const val TYPE_RECEIPT = 2
        }
    }
}
