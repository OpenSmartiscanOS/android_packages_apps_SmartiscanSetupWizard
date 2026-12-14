package org.smartiscan.setupwizard.pages.lock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import org.smartiscan.ui.Design
import org.smartiscan.ui.Fonts

/**
 * The number keys of the PIN page on the light page (spec-b 9.3.2, 9.3.4): three equal columns and four rows, the
 * lower left key empty, the lower right one deletes. The wizard has no A11 keyboard pictures (they are theme keys
 * app.setupwizard.keypad.*, not extracted yet), so the keys are drawn: a digit in dark text, the pressed key on a
 * light grey. Hit and key order follow the lockscreen pad (KeyguardPinPad, P1.4).
 */
class SetupPinPad(context: Context) : View(context) {
    interface Listener {
        fun onDigit(digit: Int)
        fun onDelete()
    }

    var listener: Listener? = null
    private val s = Design.scale(context)
    private val rowH = KEY_HEIGHT * s
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF333333.toInt()
        textSize = 66f * s
        textAlign = Paint.Align.CENTER
        typeface = Fonts.typeface(context, Fonts.WEIGHT_REGULAR)
    }
    private val fill = Paint().apply { color = 0xFFE9E9E9.toInt() }
    private val line = Paint().apply { color = 0xFFE5E5E5.toInt() }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF333333.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 5f * s
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private var pressed = -1

    /** Key at [index] (0..11, row-major): digits 1..9, blank, 0, delete. */
    private fun keyOf(index: Int): Int = when (index) {
        in 0..8 -> index + 1
        9 -> BLANK
        10 -> 0
        else -> DELETE
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (rowH * 4).toInt())
    }

    private fun indexAt(x: Float, y: Float): Int {
        if (x < 0 || y < 0 || x >= width || y >= height) return -1
        return (y / rowH).toInt() * 3 + (x / (width / 3f)).toInt().coerceIn(0, 2)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val i = indexAt(e.x, e.y)
                if (i < 0 || keyOf(i) == BLANK) return true
                pressed = i
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val k = keyOf(i)
                if (k == DELETE) listener?.onDelete() else listener?.onDigit(k)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressed = -1
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val cw = width / 3f
        canvas.drawRect(0f, 0f, width.toFloat(), maxOf(1f, s), line)
        for (i in 0 until 12) {
            val k = keyOf(i)
            if (k == BLANK) continue
            val l = (i % 3) * cw
            val t = (i / 3) * rowH
            if (i == pressed) canvas.drawRect(l, t, l + cw, t + rowH, fill)
            val cx = l + cw / 2
            val cy = t + rowH / 2
            if (k == DELETE) {
                val w = 44f * s
                val h = 30f * s
                val p = Path().apply {
                    moveTo(cx - w, cy)
                    lineTo(cx - w / 2, cy - h)
                    lineTo(cx + w, cy - h)
                    lineTo(cx + w, cy + h)
                    lineTo(cx - w / 2, cy + h)
                    close()
                    moveTo(cx - w / 8, cy - h / 2); lineTo(cx + w / 2, cy + h / 2)
                    moveTo(cx + w / 2, cy - h / 2); lineTo(cx - w / 8, cy + h / 2)
                }
                canvas.drawPath(p, icon)
            } else {
                canvas.drawText(k.toString(), cx, cy - (text.ascent() + text.descent()) / 2, text)
            }
        }
    }

    companion object {
        private const val KEY_HEIGHT = 150f
        private const val BLANK = -1
        private const val DELETE = -2
    }
}

/** The dots under the PIN header (A11 password_cover): [slots] outlines for a PIN of known length, or none (just the entered dots). */
class SetupPinDots(context: Context) : View(context) {
    private val s = Design.scale(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var slots = 0
        set(v) { field = v; requestLayout(); invalidate() }
    var filled = 0
        set(v) { field = v; requestLayout(); invalidate() }
    var wrong = false
        set(v) { field = v; invalidate() }

    private fun count() = if (slots > 0) slots else filled

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (DOT * s).toInt() + 2)
    }

    override fun onDraw(canvas: Canvas) {
        val n = count()
        if (n == 0) return
        val d = DOT * s
        val gap = GAP * s
        val total = n * d + (n - 1) * gap
        var x = (width - total) / 2 + d / 2
        val y = height / 2f
        for (i in 0 until n) {
            if (i < filled) {
                paint.style = Paint.Style.FILL
                paint.color = if (wrong) 0xFFD44D44.toInt() else 0xFF4D4D4D.toInt()
                canvas.drawCircle(x, y, d / 2, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f * s
                paint.color = 0xFFBFBFBF.toInt()
                canvas.drawCircle(x, y, d / 2 - 1.5f * s, paint)
            }
            x += d + gap
        }
    }

    private companion object {
        const val DOT = 36f
        const val GAP = 44f
    }
}
