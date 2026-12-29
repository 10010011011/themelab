package app.themelab.launcher.wallpaper

import android.animation.ValueAnimator
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.compose.runtime.snapshotFlow
import app.themelab.launcher.Lab
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.theme.GradientPalettes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ThemeWallpaper : WallpaperService() {
    companion object {
        private const val PREFS = "live-gradient"

        /** Keep the last explicitly selected gradient if the user later switches to a launcher-only photo. */
        fun preview(context: Context, config: HomeConfig): Boolean {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("id", config.wallpaper).putInt("accent", config.accent)
                .putInt("dim", config.wallpaperDim).putInt("saturation", config.wallpaperSaturation)
                .putBoolean("motion", config.wallpaperMotion).apply()
            val component = ComponentName(context, ThemeWallpaper::class.java)
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            return runCatching { context.startActivity(intent) }.isSuccess ||
                runCatching { context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }.isSuccess
        }
    }

    override fun onCreateEngine(): Engine = GradientEngine()

    private inner class GradientEngine : Engine() {
        private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        private val handler = Handler(Looper.getMainLooper())
        private var monitor: Job? = null
        private var offset = .5f
        private var ready = false
        private var active = false
        private var drift = false
        private var renderer: GradientRenderer? = null
        private val draw = Runnable { frame() }

        override fun onVisibilityChanged(visible: Boolean) {
            active = visible
            monitor?.cancel()
            handler.removeCallbacks(draw)
            if (!visible) return
            monitor = scope.launch {
                snapshotFlow { Lab.store.state.config }.collect { home ->
                    val config = if (GradientPalettes.exists(home.wallpaper)) home else {
                        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        HomeConfig(wallpaper = prefs.getString("id", null) ?: "gradient:aurora",
                            accent = prefs.getInt("accent", 0), wallpaperDim = prefs.getInt("dim", 0),
                            wallpaperSaturation = prefs.getInt("saturation", 100), wallpaperMotion = prefs.getBoolean("motion", true))
                    }
                    drift = config.wallpaperMotion && ValueAnimator.areAnimatorsEnabled()
                    renderer = GradientRenderer(config.copy(wallpaperMotion = drift))
                    frame()
                }
            }
        }

        override fun onOffsetsChanged(x: Float, y: Float, stepX: Float, stepY: Float, pixelsX: Int, pixelsY: Int) {
            offset = x
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            ready = width > 0 && height > 0
            frame()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) = frame()

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            ready = false
            handler.removeCallbacks(draw)
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            active = false
            handler.removeCallbacks(draw)
            scope.cancel()
            super.onDestroy()
        }

        private fun frame() {
            handler.removeCallbacks(draw)
            if (!active || !ready) return
            val brush = renderer ?: return
            val holder = surfaceHolder
            val canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull()
                ?: runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                brush.draw(canvas, canvas.width.toFloat(), canvas.height.toFloat(), SystemClock.elapsedRealtime(), offset)
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
            if (drift) handler.postDelayed(draw, 42L)
        }
    }
}