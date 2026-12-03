package app.receiptai.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import app.receiptai.R
import kotlin.math.min

/** Lightweight Canvas donut chart (no chart libraries, zero allocations in onDraw). */
class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    data class Slice(val value: Long, val color: Int)

    private var slices: List<Slice> = emptyList()
    private var totalValue: Long = 0L
    private var centerLabel: String = ""
    private var centerAmount: String = ""
    private var sweepProgress: Float = 1f
    private var animator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private val ringStrokePx = 22f * density
    private val rect = RectF()

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ringStrokePx
        strokeCap = Paint.Cap.BUTT
    }

    private val emptyRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ringStrokePx
        color = ContextCompat.getColor(context, R.color.donut_empty_ring)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.manrope_medium)
    }

    private val baseAmountTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20f, resources.displayMetrics)
    private val amountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = baseAmountTextSize
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.manrope_bold)
        fontFeatureSettings = "tnum"
    }

    fun setData(newSlices: List<Slice>, label: String, amount: String) {
        slices = newSlices.filter { it.value > 0L }
        totalValue = slices.sumOf { it.value }
        centerLabel = label
        centerAmount = amount

        animator?.cancel()
        if (slices.isNotEmpty() && Formatters.areAnimationsEnabled(context)) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 380L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    sweepProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            sweepProgress = 1f
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return

        val diameter = min(w, h) - ringStrokePx
        if (diameter <= 0f) return

        val cx = paddingLeft + w / 2f
        val cy = paddingTop + h / 2f
        val half = diameter / 2f
        rect.set(cx - half, cy - half, cx + half, cy + half)

        if (slices.isEmpty() || totalValue <= 0L) {
            canvas.drawArc(rect, 0f, 360f, false, emptyRingPaint)
        } else {
            val gapDeg = if (slices.size > 1) 2.5f else 0f
            val totalSweep = 360f * sweepProgress
            var startAngle = -90f
            for (slice in slices) {
                val rawSweep = (slice.value.toFloat() / totalValue.toFloat()) * totalSweep
                val drawSweep = (rawSweep - gapDeg).coerceAtLeast(if (rawSweep > 0.5f) 1f else 0f)
                if (drawSweep > 0f) {
                    ringPaint.color = slice.color
                    canvas.drawArc(rect, startAngle + gapDeg / 2f, drawSweep, false, ringPaint)
                }
                startAngle += rawSweep
            }
        }

        // Fit center amount cleanly inside inner diameter
        val innerDiameter = (diameter - ringStrokePx - 16f * density).coerceAtLeast(48f * density)
        amountPaint.textSize = baseAmountTextSize
        if (centerAmount.isNotEmpty()) {
            val measured = amountPaint.measureText(centerAmount)
            if (measured > innerDiameter) {
                val scale = (innerDiameter / measured).coerceAtLeast(0.55f)
                amountPaint.textSize = baseAmountTextSize * scale
            }
        }

        val labelFm = labelPaint.fontMetrics
        val amountFm = amountPaint.fontMetrics
        val gap = 4f * density
        val totalTextHeight = (labelFm.descent - labelFm.ascent) + gap + (amountFm.descent - amountFm.ascent)
        val topY = cy - totalTextHeight / 2f

        val labelBaseline = topY - labelFm.ascent
        val amountBaseline = labelBaseline + labelFm.descent + gap - amountFm.ascent

        if (centerLabel.isNotEmpty()) {
            canvas.drawText(centerLabel, cx, labelBaseline, labelPaint)
        }
        if (centerAmount.isNotEmpty()) {
            canvas.drawText(centerAmount, cx, amountBaseline, amountPaint)
        }
    }
}
