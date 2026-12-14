package org.smartiscan.setupwizard.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.pages.lock.SetupSessionHolder

/**
 * The enrolment picture of A11 FrontFingerprintAnimView (SettingsSmartisan, R2 = Darwin arrays): the outline
 * `app.setupwizard.fp.bg` with 16 transparent pieces `app.setupwizard.fp.progress` (636 x 636 design px). Each
 * piece is revealed by a growing circle (centre [X]/[Y], full radius [R]) while a blue light bubble travels
 * over it. Without the theme pictures the code-drawn [FingerprintArt] shows (no progress).
 */
internal class FingerprintProgressView(context: Context) : View(context) {
    private val themes = ThemeManager.from(context)
    private val fallback = FingerprintArt(context, size = 275f)
    private val bg: Drawable? = themes.getDrawable(KEY_BG)
    private var frames: List<Bitmap>? = null
    private val main = Handler(Looper.getMainLooper())

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF0000.toInt() }
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val decel = DecelerateInterpolator()
    private val accDec = AccelerateDecelerateInterpolator()
    private val src = Rect()
    private val dst = Rect()

    /** Pieces 1..[shown] are complete; [batchFrom]..[shown] (1-based) are the ones of the running batch. */
    private var shown = 0
    private var batchFrom = 1
    private val start = LongArray(PIECES)

    init {
        if (bg != null && themes.getFrameCount(KEY_PROGRESS) == PIECES) {
            SetupSessionHolder.io.execute {
                val list = (0 until PIECES).map { i -> bitmapOf(themes.getFrame(KEY_PROGRESS, i)) }
                if (list.all { it != null }) main.post { frames = list.map { it!! }; invalidate() }
            }
        }
    }

    private fun bitmapOf(d: Drawable?): Bitmap? {
        if (d == null) return null
        if (d is BitmapDrawable) return d.bitmap
        val w = d.intrinsicWidth.coerceAtLeast(1)
        val h = d.intrinsicHeight.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, w, h); d.draw(Canvas(it)) }
    }

    /** Whether the theme pictures are used (otherwise the fallback outline). */
    val themed get() = bg != null && frames != null

    /** [done] of [total] HAL steps: A11 step = floor(done * 16 / total), 16 when complete. */
    fun setProgress(done: Int, total: Int) {
        if (total <= 0 || done <= 0) { if (done <= 0) reset(); return }
        val target = if (done >= total) PIECES else (done * PIECES / total).coerceAtMost(PIECES)
        if (target <= shown) return
        val now = SystemClock.uptimeMillis()
        batchFrom = shown + 1
        for (k in batchFrom..target) start[k - 1] = now + if (k == batchFrom) 0L else BATCH_GAP
        shown = target
        invalidate()
    }

    fun reset() {
        shown = 0
        batchFrom = 1
        invalidate()
    }

    /** Milliseconds until the running animation has ended. */
    fun pendingMs(): Long {
        if (!themed || shown == 0) return 0L
        val now = SystemClock.uptimeMillis()
        var end = now
        for (k in batchFrom..shown) {
            val r = RATE[k - 1]
            end = maxOf(end, start[k - 1] + maxOf(OVERLAY_DELAY + (r * 600).toLong(), (r * 700).toLong()))
        }
        return end - now
    }

    override fun onDraw(canvas: Canvas) {
        val list = frames
        if (bg == null || list == null) {
            fallback.setBounds(0, 0, width, height)
            fallback.draw(canvas)
            return
        }
        bg.setBounds(0, 0, width, height)
        bg.draw(canvas)
        val scale = width / ART
        val now = SystemClock.uptimeMillis()
        var running = false
        for (idx in 0 until shown) {
            val bmp = list[idx]
            src.set(0, 0, bmp.width, bmp.height)
            dst.set(0, 0, width, height)
            if (idx + 1 < batchFrom) {
                canvas.drawBitmap(bmp, src, dst, null)
                continue
            }
            val rate = RATE[idx]
            val t0 = start[idx]
            val t = (now - t0 - OVERLAY_DELAY).toFloat()
            val full = R[idx] * scale
            val radius = if (t <= 0f) 0f else full * (0.2f + 0.8f * (t / (rate * 600)).coerceAtMost(1f))
            if (t < rate * 600) running = true
            if (radius > 0f) {
                val a = (255 * decel.getInterpolation((t / (rate * 100)).coerceIn(0f, 1f))).toInt()
                val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
                maskPaint.alpha = a
                canvas.drawCircle(X[idx] * scale, Y[idx] * scale, radius, maskPaint)
                canvas.drawBitmap(bmp, src, dst, piecePaint)
                canvas.restoreToCount(save)
            }
            val u = (now - t0).toFloat() / (rate * 700)
            if (u in 0f..1f) {
                running = true
                val maxR = 0.8f * R[idx] * scale
                val r = R[idx] * scale * (0.2f + 0.6f * accDec.getInterpolation(u))
                val rb = if (r < 0.6f * maxR) (r - 0.2f * maxR) / (0.4f * maxR) else (maxR - r) / (0.4f * maxR)
                if (rb > 0f && r > 0f) drawBubble(canvas, X[idx] * scale, Y[idx] * scale, r, rb.coerceAtMost(1f))
            } else if (u < 0f) running = true
        }
        if (running) postInvalidateOnAnimation()
    }

    private fun drawBubble(canvas: Canvas, cx: Float, cy: Float, r: Float, rate: Float) {
        bubblePaint.shader = RadialGradient(0f, 0f, r, GRADIENT, null, Shader.TileMode.CLAMP)
        bubblePaint.alpha = (rate * 76.5f).toInt()
        canvas.save()
        canvas.translate(cx, cy)
        canvas.drawCircle(0f, 0f, r, bubblePaint)
        canvas.restore()
    }

    companion object {
        const val KEY_BG = "app.setupwizard.fp.bg"
        const val KEY_PROGRESS = "app.setupwizard.fp.progress"
        const val PIECES = 16
        private const val ART = 636f
        private const val BATCH_GAP = 300L
        private const val OVERLAY_DELAY = 100L
        private val BUBBLE = 0xFF61B4FF.toInt()
        private val GRADIENT = IntArray(10) { if (it < 9) BUBBLE else 0x0061B4FF }
        // A11 BaseFingerprintAnimView rateArr and arrays.xml darwin_front_fingerprint_* (636 px square)
        private val RATE = floatArrayOf(0.55f, 0.52f, 0.57f, 0.804f, 0.611f, 0.765f, 0.772f, 0.781f, 0.763f, 0.752f,
            0.825f, 0.878f, 0.666f, 0.8f, 0.743f, 0.925f)
        private val X = floatArrayOf(303f, 344f, 279f, 316f, 351f, 323f, 311f, 249f, 322f, 388f, 267f, 363f, 232f, 423f, 336f, 230f)
        private val Y = floatArrayOf(333f, 319f, 311f, 263f, 316f, 245f, 385f, 310f, 245f, 379f, 395f, 220f, 281f, 298f, 417f, 288f)
        private val R = floatArrayOf(88f, 79f, 127f, 133f, 135f, 139f, 176f, 165f, 178f, 156f, 178f, 156f, 162f, 190f, 210f, 260f)
    }
}
