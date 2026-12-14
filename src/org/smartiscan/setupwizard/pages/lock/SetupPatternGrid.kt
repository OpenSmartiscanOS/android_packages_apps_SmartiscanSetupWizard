package org.smartiscan.setupwizard.pages.lock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.ui.Design

/**
 * The pattern area of the set-lock page (A11 KeyguardLockPatternView on the light page, spec-b 9.3.1): 1080 x 1080
 * design px with 121 padding, 3 x 3 cells; hit test 0.6 of a cell around the cell centre (as the lockscreen grid,
 * P1.4 KeyguardPatternPad), the middle cell of a straight jump is taken too. The art is drawn (theme keys
 * app.setupwizard.pattern.* are not extracted yet). Cells are numbered row * 3 + column.
 */
class SetupPatternGrid(context: Context) : View(context) {
    interface Listener {
        fun onPatternStart()
        fun onPatternDetected(cells: List<Int>)
    }

    var listener: Listener? = null
    var inputEnabled = true
    var wrong = false
        set(v) { field = v; invalidate() }
    private val cells = ArrayList<Int>()
    private var inProgress = false
    private var touchX = 0f
    private var touchY = 0f
    private val s = Design.scale(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val tm = ThemeManager.from(context)
    private val artBg = tm.getDrawable("app.setupwizard.pattern.bg")
    private val artOn = tm.getDrawable("app.setupwizard.pattern.dot_on")
    private val artWrong = tm.getDrawable("app.setupwizard.pattern.dot_wrong")
    private val themed = artBg != null && artOn != null && artWrong != null
    /** A11 KeyguardLockPatternView art: the selected dot (237 x 271) is drawn at 131 + 292 i, its centre at 249.5 + 292 i. */
    private fun drawn(i: Int) = (249.5f + 292f * i) * s

    private val pad get() = 121f * s
    private val cell get() = (width - 2 * pad) / 3f
    private fun center(i: Int) = pad + cell / 2f + cell * i

    val pattern: List<Int> get() = cells.toList()

    fun clear() {
        cells.clear()
        inProgress = false
        wrong = false
        invalidate()
    }

    /** Shows a given pattern (the confirmed one); input stays off until [clear]. */
    fun show(list: List<Int>) {
        cells.clear()
        cells.addAll(list)
        inProgress = false
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val size = (1080f * s).roundToInt()
        setMeasuredDimension(size, size)
    }

    private fun hit(x: Float, y: Float): Int {
        val half = cell * 0.6f / 2f
        var row = -1
        var col = -1
        for (i in 0..2) {
            if (abs(y - center(i)) <= half) row = i
            if (abs(x - center(i)) <= half) col = i
        }
        if (row < 0 || col < 0) return -1
        val c = row * 3 + col
        return if (c in cells) -1 else c
    }

    private fun add(c: Int) {
        if (cells.isNotEmpty()) {
            val last = cells.last()
            val dr = c / 3 - last / 3
            val dc = c % 3 - last % 3
            if ((abs(dr) == 2 && abs(dc) != 1) || (abs(dc) == 2 && abs(dr) != 1)) {
                val mid = (last / 3 + (if (abs(dr) == 2) dr / 2 else 0)) * 3 + (last % 3 + (if (abs(dc) == 2) dc / 2 else 0))
                if (mid !in cells) cells.add(mid)
            }
        }
        cells.add(c)
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!inputEnabled || !isEnabled) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                clear()
                touchX = e.x; touchY = e.y
                val c = hit(e.x, e.y)
                if (c >= 0) { inProgress = true; listener?.onPatternStart(); add(c) }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                touchX = e.x; touchY = e.y
                val c = hit(e.x, e.y)
                if (c >= 0) {
                    if (!inProgress) { inProgress = true; listener?.onPatternStart() }
                    add(c)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (cells.isNotEmpty()) {
                    inProgress = false
                    listener?.onPatternDetected(cells.toList())
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> clear()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (themed) { drawThemed(canvas); return }
        val accent = if (wrong) 0xFFAE0400.toInt() else 0xFF0044E4.toInt()
        if (cells.isNotEmpty()) {
            path.reset()
            cells.forEachIndexed { i, c ->
                val x = center(c % 3); val y = center(c / 3)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (inProgress) path.lineTo(touchX, touchY)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 23f * s
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = accent
            paint.alpha = 128
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        for (r in 0..2) for (c in 0..2) {
            val x = center(c); val y = center(r)
            if ((r * 3 + c) in cells) {
                paint.color = accent
                paint.alpha = 51
                canvas.drawCircle(x, y, 62f * s, paint)
                paint.alpha = 255
                canvas.drawCircle(x, y, 24f * s, paint)
            } else {
                paint.color = 0xFFC8C8C8.toInt()
                canvas.drawCircle(x, y, 17f * s, paint)
            }
        }
    }

    private fun drawThemed(canvas: Canvas) {
        val bg = artBg!!
        val l = (width - bg.intrinsicWidth) / 2
        bg.setBounds(l, 0, l + bg.intrinsicWidth, bg.intrinsicHeight)
        bg.draw(canvas)
        if (cells.isEmpty()) return
        val accent = if (wrong) 0xFFAE0400.toInt() else 0xFF0044E4.toInt()
        path.reset()
        cells.forEachIndexed { i, c ->
            val x = drawn(c % 3); val y = drawn(c / 3)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (inProgress) path.lineTo(touchX, touchY)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 23f * s
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = accent
        paint.alpha = 128
        canvas.drawPath(path, paint)
        val dot = if (wrong) artWrong!! else artOn!!
        for (c in cells) {
            val x = (131f * s + 292f * s * (c % 3)).toInt()
            val y = (131f * s + 292f * s * (c / 3)).toInt()
            dot.setBounds(x, y, x + dot.intrinsicWidth, y + dot.intrinsicHeight)
            dot.draw(canvas)
        }
    }
}
