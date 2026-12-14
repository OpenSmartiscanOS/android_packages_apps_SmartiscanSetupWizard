package org.smartiscan.setupwizard.pages

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import org.smartiscan.sdk.theme.ThemeManager

/**
 * A11 MovieView (spec-a 6.3): a TextureView plus a looping MediaPlayer on a theme video (key
 * app.setupwizard.video.*, ThemeManager.openVideo). Differences from A11: the player prepares asynchronously, and
 * [active] (only the visible page, only between onResume and onPause) decides whether a player exists at all, so a
 * page that becomes active again starts from 0.
 */
internal class MovieView(context: Context, private val key: String) : TextureView(context), TextureView.SurfaceTextureListener {
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var active = false

    init { surfaceTextureListener = this }

    /** True if the current theme has this video (opens and closes it). */
    fun available(): Boolean {
        val afd = ThemeManager.from(context).openVideo(key) ?: return false
        runCatching { afd.close() }
        return true
    }

    fun setActive(a: Boolean) {
        if (a == active) return
        active = a
        if (a) start() else stop()
    }

    /** Theme changed: drop the player and start again with the new theme's video (if active). */
    fun reload() {
        stop()
        if (active) start()
    }

    private fun start() {
        val s = surface ?: return
        if (!active || player != null) return
        val afd = ThemeManager.from(context).openVideo(key) ?: return
        val mp = MediaPlayer()
        try {
            mp.setDataSource(afd)
            mp.setSurface(s)
            mp.isLooping = true
            mp.setOnPreparedListener { if (player === it && active) { keepScreenOn = true; it.start() } }
            mp.setOnErrorListener { p, _, _ -> if (player === p) stop(); true }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            player = null
            mp.release()
        } finally {
            runCatching { afd.close() }
        }
    }

    private fun stop() {
        keepScreenOn = false
        player?.let { runCatching { it.reset() }; it.release() }
        player = null
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        surface = Surface(st)
        start()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        stop()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
}
