package app.receiptai.ui.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class ReceiptFrameView(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val frame = RectF()
    private val shade = Path()
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88000000.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private var focusX = 0f
    private var focusY = 0f
    private var showFocus = false
    private val clearFocus = Runnable {
        showFocus = false
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val availableHeight = (h - paddingTop - paddingBottom).coerceAtLeast(0)
        val frameHeight = minOf(availableHeight.toFloat(), w * 1.18f)
        val frameWidth = minOf(w * 0.76f, frameHeight * 0.68f)
        val top = paddingTop + (availableHeight - frameHeight) / 2
        frame.set((w - frameWidth) / 2, top, (w + frameWidth) / 2, top + frameHeight)
        shade.reset()
        shade.fillType = Path.FillType.EVEN_ODD
        shade.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        shade.addRoundRect(frame, 16 * density, 16 * density, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(shade, shadePaint)
        canvas.drawRoundRect(frame, 16 * density, 16 * density, line)
        if (showFocus) canvas.drawCircle(focusX, focusY, 20 * density, line)
    }

    internal fun showFocus(x: Float, y: Float) {
        focusX = x
        focusY = y
        showFocus = true
        removeCallbacks(clearFocus)
        postDelayed(clearFocus, 900)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clearFocus)
        super.onDetachedFromWindow()
    }
}
