package org.smartiscan.setupwizard.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import org.smartiscan.ui.Design

/**
 * Drawings used when the theme has no picture for a key (spec-b 5.5: the theme pack carries the A11 pictures, a
 * device without one still shows simple shapes; these have no A11 counterpart). Sizes in 1080 design pixels.
 */
internal abstract class ShapeDrawable(context: Context) : Drawable() {
    protected val s = Design.scale(context)
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A rounded rectangle with a centred text: the thumbnail / large preview stand-in. */
internal class LabelDrawable(context: Context, private val text: String, private val fill: Int, private val textPx: Float,
    private val radius: Float) : ShapeDrawable(context) {
    override fun draw(canvas: Canvas) {
        val b = RectF(bounds)
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawRoundRect(b, radius * s, radius * s, paint)
        paint.color = 0xFFFFFFFF.toInt()
        paint.textSize = textPx * s
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(text, b.centerX(), b.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
    }
}

/** The phone body outline (black rounded frame, the screen left open). */
internal class PhoneOutline(context: Context) : ShapeDrawable(context) {
    override fun draw(canvas: Canvas) {
        val b = bounds
        val inset = 36f * s
        val body = RectF(b.left + inset, b.top + 30f * s, b.right - inset, b.bottom - 30f * s)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 18f * s
        paint.color = 0xFF222222.toInt()
        canvas.drawRoundRect(body, 80f * s, 80f * s, paint)
    }
}

/** Option strip background: #FAFAFA with a 1 px #E5E5E5 line on top (A11 preview_slider_bg). */
internal class BarBackground(context: Context) : ShapeDrawable(context) {
    override fun draw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFAFAFA.toInt()
        canvas.drawRect(RectF(bounds), paint)
        paint.color = 0xFFE5E5E5.toInt()
        canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top + maxOf(1f, s), paint)
    }
}

/** The red circle with a white tick (A11 option_selected / launcher.picker.dot_selected); [veil]: a white veil over the box first. */
internal class SelectedMark(context: Context, private val diameter: Float, private val veil: Boolean) : ShapeDrawable(context) {
    override fun draw(canvas: Canvas) {
        val b = RectF(bounds)
        if (veil) {
            paint.style = Paint.Style.FILL
            paint.color = 0x99FFFFFF.toInt()
            canvas.drawRoundRect(b, 10f * s, 10f * s, paint)
        }
        val r = diameter * s / 2
        val cx = b.centerX()
        val cy = b.centerY()
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE65E54.toInt()
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.16f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = 0xFFFFFFFF.toInt()
        val p = Path().apply {
            moveTo(cx - r * 0.38f, cy + r * 0.02f)
            lineTo(cx - r * 0.1f, cy + r * 0.3f)
            lineTo(cx + r * 0.4f, cy - r * 0.28f)
        }
        canvas.drawPath(p, paint)
    }
}

/**
 * The grey clock of the date page card when the theme has no app.setupwizard.banner.date: ring (outer 318, stroke 27,
 * #E9E9E9) and three hands, centred in the bounds (sizes measured on A11 wz-datetime.png).
 */
internal class ClockFallback(context: Context) : ShapeDrawable(context) {
    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY() + OFFSET_Y * s
        paint.style = Paint.Style.STROKE
        paint.color = 0xFFE9E9E9.toInt()
        paint.strokeWidth = 27f * s
        canvas.drawCircle(cx, cy, (159f - 13.5f) * s, paint)
        paint.strokeWidth = 12f * s
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - 70f * s, cy - 45f * s, cx, cy, paint)
        canvas.drawLine(cx + 90f * s, cy - 57f * s, cx, cy, paint)
        canvas.drawLine(cx, cy, cx, cy + 145f * s, paint)
    }

    private companion object {
        const val OFFSET_Y = 0f
    }
}
