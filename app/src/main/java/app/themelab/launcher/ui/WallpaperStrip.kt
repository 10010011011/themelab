package app.themelab.launcher.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.theme.GradientPalettes
import app.themelab.launcher.theme.StudioPreset
import app.themelab.launcher.wallpaper.GradientRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WallpaperStrip(c: HomeConfig, options: List<Pair<String, String>>, select: (String) -> Unit) {
    val t = LocalLab.current
    val context = LocalContext.current
    val list = rememberLazyListState()
    val corner = RoundedCornerShape(18.dp)
    LaunchedEffect(c.wallpaper, options) {
        val index = options.indexOfFirst { it.second == c.wallpaper }
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
    }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it.second }) { (name, id) ->
            val active = c.wallpaper == id
            Column(Modifier.width(89.dp).clickable { select(id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(89.dp, 112.dp).border(2.dp, if (active) t.accent else Color.Transparent, corner)
                    .padding(5.dp).clip(RoundedCornerShape(14.dp)).background(t.cardHigh), contentAlignment = Alignment.Center) {
                    when {
                        id.isEmpty() -> Icon(UiIcons.Wallpaper, null, tint = t.textDim)
                        GradientPalettes.exists(id) -> {
                            val art = remember(id, c.accent) { GradientRenderer(HomeConfig(wallpaper = id, accent = c.accent)) }
                            Canvas(Modifier.fillMaxSize()) { art.draw(drawContext.canvas.nativeCanvas, size.width, size.height, 0) }
                        }
                        else -> {
                            val bitmap by produceState<ImageBitmap?>(null, id) {
                                value = withContext(Dispatchers.IO) {
                                    if (id in StudioPreset.extraWalls) {
                                        runCatching {
                                            context.assets.open("walls/$id.jpg").use { input ->
                                                BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                                            }
                                        }.getOrNull()
                                    } else {
                                        val pack = Lab.themes.byId(id)
                                        Lab.themes.picture(pack, pack.preview)
                                    }
                                }
                            }
                            bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                    if (active) Icon(UiIcons.Check, "Selected", Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .background(t.accent, RoundedCornerShape(12.dp)).size(21.dp).padding(3.dp), tint = t.onAccent)
                }
                LabText(name, size = 12, color = if (active) t.accent else t.text, lines = 2, align = TextAlign.Center)
            }
        }
    }
}