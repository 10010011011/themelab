package app.themelab.launcher.ui

import android.animation.ValueAnimator
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.themelab.launcher.Lab
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.theme.GradientPalettes
import app.themelab.launcher.theme.WallpaperFiles
import app.themelab.launcher.wallpaper.GradientRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun HomeWallpaper(c: HomeConfig, pager: PagerState, visible: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (GradientPalettes.exists(c.wallpaper)) {
        val renderer = remember(c) { GradientRenderer(c) }
        val frameTime = remember { mutableLongStateOf(0L) }
        LaunchedEffect(c.wallpaperMotion, lifecycle, visible) {
            if (visible && c.wallpaperMotion && ValueAnimator.areAnimatorsEnabled()) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        frameTime.longValue = SystemClock.elapsedRealtime()
                        delay(42L)
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val offset = if (c.wallpaperMotion && pager.pageCount > 1)
                (pager.currentPage + pager.currentPageOffsetFraction) / (pager.pageCount - 1) else .5f
            renderer.draw(drawContext.canvas.nativeCanvas, size.width, size.height, frameTime.longValue, offset)
        }
        return
    }
    if (c.wallpaper.isNotEmpty()) {
        val context = LocalContext.current
        val packs by Lab.themes.themes.collectAsState()
        val image by produceState<Drawable?>(null, c.wallpaper, packs) {
            value = withContext(Dispatchers.IO) {
                runCatching { WallpaperFiles.load(context, Lab.themes, c.wallpaper) }.getOrNull()
            }
        }
        DisposableEffect(image, visible, lifecycle) {
            val gif = image as? AnimatedImageDrawable
            val observer = LifecycleEventObserver { _, _ ->
                if (visible && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) gif?.start() else gif?.stop()
            }
            if (gif != null) {
                gif.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                lifecycle.addObserver(observer)
            }
            onDispose { lifecycle.removeObserver(observer); gif?.stop() }
        }
        val filter = remember(c.wallpaperSaturation) {
            if (c.wallpaperSaturation == 100) null else ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(c.wallpaperSaturation / 100f) })
        }
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val parallax = c.wallpaperMotion && pager.pageCount > 1
                scaleX = if (parallax) 1.10f else 1f
                scaleY = scaleX
                translationX = if (parallax) {
                    val fraction = (pager.currentPage + pager.currentPageOffsetFraction) / (pager.pageCount - 1)
                    (.5f - fraction.coerceIn(0f, 1f)) * size.width * .095f
                } else 0f
            }.blur(c.wallpaperBlur.dp),
            update = { view ->
                if (view.drawable !== image) view.setImageDrawable(image)
                view.colorFilter = filter
            },
        )
    }
    if (c.wallpaperDim > 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(c.wallpaperDim / 100f)))
}