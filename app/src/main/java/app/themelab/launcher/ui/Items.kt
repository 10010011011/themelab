package app.themelab.launcher.ui

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.PinnedShortcut
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.widgets.LauncherWidgetView
import app.themelab.launcher.widgets.WidgetController

private val GREY = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private const val BASE_ICON_DP = 54

/** Everything the drawing of an item looks up. A new one is made when any of it changes. */
@Immutable
class ItemEnv(
    val apps: Map<String, AppInfo>,
    val names: Map<String, String>,
    val config: HomeConfig,
    /** Packages that are paused for today. */
    val paused: Set<String>,
    /** Waiting notifications by package. */
    val dots: Map<String, Int>,
    val pinned: Map<String, PinnedShortcut>,
    val widgets: WidgetController?,
    val widgetVersion: Int = 0,
) {
    val iconSize: Dp get() = (BASE_ICON_DP * config.iconScale / 100).dp

    fun label(app: AppInfo): String = names[app.key] ?: app.label
    fun isPaused(app: AppInfo): Boolean = app.pkg in paused || app.suspended
    fun hasDot(pkg: String): Boolean = config.dots && (dots[pkg] ?: 0) > 0
}

/** Remembers where something is on the screen without redrawing it when that changes. */
class Spot {
    var rect: Rect = Rect.Zero
}

@Composable
fun rememberSpot(): Spot = remember { Spot() }

fun Modifier.spot(s: Spot): Modifier = onGloballyPositioned { s.rect = it.boundsInRoot() }

/** Tap and long press for an icon, with the small give of a real button. What happens after a long press is up to [dragOwner]. */
@Composable
fun Modifier.iconPress(name: String, state: String? = null, onTap: () -> Unit, onLongPress: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    var down by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (down) 0.92f else 1f, spring(stiffness = 900f), label = "press")
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .semantics {
            role = Role.Button
            if (state != null) stateDescription = state
            onClick("Open $name") { tap(); true }
            onLongClick("Menu of $name") { long(); true }
        }
        .pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    down = true
                    tryAwaitRelease()
                    down = false
                },
                onTap = { tap() },
                onLongPress = { long() },
            )
        }
}

@Composable
fun IconLabel(text: String, onWallpaper: Boolean) {
    val t = LocalLab.current
    // Over a page of panels a name only reads in a box of its own.
    if (t.manga && onWallpaper) {
        Text(
            text,
            Modifier.padding(top = 1.dp).background(Color.White).border(1.dp, Color.Black).padding(horizontal = 3.dp),
            color = Color.Black, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, style = TextStyle(fontFamily = t.font),
        )
        return
    }
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        color = if (onWallpaper) t.homeText else t.text, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1,
        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        style = if (onWallpaper) TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 5f), fontFamily = t.font) else TextStyle(fontFamily = t.font),
    )
}

/** The picture of an app with its marks: a dot for notifications, grey with an hourglass while it is paused. */
@Composable
fun AppPicture(icon: ImageBitmap, size: Dp, paused: Boolean = false, dot: Boolean = false) {
    val t = LocalLab.current
    Box(Modifier.size(size)) {
        Image(icon, null, Modifier.fillMaxSize().alpha(if (paused) 0.5f else 1f), colorFilter = if (paused) GREY else null)
        if (paused) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(size * 0.36f).clip(CircleShape).background(t.cardHigh),
                contentAlignment = Alignment.Center,
            ) { Icon(UiIcons.Hourglass, null, Modifier.fillMaxSize(0.66f), tint = t.text) }
        } else if (dot) {
            Box(
                Modifier.align(Alignment.TopEnd).size(size * 0.24f).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).padding(1.5.dp)
                    .clip(CircleShape).background(t.accent),
            )
        }
    }
}

@Composable
fun AppIcon(app: AppInfo, env: ItemEnv, showLabel: Boolean, onWallpaper: Boolean, modifier: Modifier = Modifier, size: Dp = env.iconSize) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        AppPicture(app.icon, size, env.isPaused(app), env.hasDot(app.pkg))
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(env.label(app), onWallpaper)
        }
    }
}

/** A folder in one cell: a tile with small pictures of what is in it. */
@Composable
private fun FolderIcon(item: HomeItem, env: ItemEnv, showLabel: Boolean, size: Dp) {
    val t = LocalLab.current
    val inside = item.children.mapNotNull { env.apps[it] }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size)) {
            val n = if (inside.size <= 4) 2 else 3
            Column(
                Modifier.fillMaxSize().clip(t.folderShape).background(t.folder).padding(size * 0.13f),
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (r in 0 until n) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (c in 0 until n) {
                            val app = inside.getOrNull(r * n + c)
                            val side = size * (0.68f / n)
                            if (app != null) Image(app.icon, null, Modifier.size(side), colorFilter = if (env.isPaused(app)) GREY else null) else Spacer(Modifier.size(side))
                        }
                    }
                }
            }
            if (inside.any { env.hasDot(it.pkg) && !env.isPaused(it) }) {
                Box(Modifier.align(Alignment.TopEnd).size(size * 0.22f).clip(CircleShape).background(t.accent))
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(item.ref, onWallpaper = true)
        }
    }
}

/** A folder that was made larger: its apps open with one tap, the last place opens the rest. */
@Composable
private fun BigFolder(item: HomeItem, env: ItemEnv, showLabel: Boolean, onApp: (AppInfo, Rect) -> Unit, onOpen: () -> Unit) {
    val t = LocalLab.current
    val inside = item.children.mapNotNull { env.apps[it] }
    val cols = item.spanX * 3 / 2
    val rows = item.spanY * 3 / 2
    Column(Modifier.fillMaxSize().padding(t.gap)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clip(t.widgetShape).background(t.folder).clickable(onClick = onOpen).padding(10.dp)) {
            val side = min(maxWidth / cols, maxHeight / rows) * 0.8f
            val more = inside.size > cols * rows
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (c in 0 until cols) {
                            val i = r * cols + c
                            val app = inside.getOrNull(i)
                            when {
                                more && i == cols * rows - 1 -> Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                                    LabText("+${inside.size - i}", size = 14, color = t.homeText)
                                }
                                app == null -> Spacer(Modifier.size(side))
                                else -> {
                                    val spot = rememberSpot()
                                    Box(Modifier.spot(spot).clickable(interactionSource = null, indication = null, onClickLabel = "Open ${env.label(app)}") { onApp(app, spot.rect) }) {
                                        AppPicture(app.icon, side, env.isPaused(app), env.hasDot(app.pkg))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(item.ref, onWallpaper = true)
        }
    }
}

/** A widget of another app, or a frame that offers to set it up when Android does not know it any more. */
@Composable
private fun HostedWidget(item: HomeItem, env: ItemEnv, width: Dp, height: Dp, onSetUp: () -> Unit) {
    val t = LocalLab.current
    val controller = env.widgets
    val known = remember(item.widgetId, env.widgetVersion) { controller?.info(item.widgetId) != null }
    if (controller == null || !known) {
        Column(
            Modifier.fillMaxSize().padding(t.gap).clip(t.widgetShape).background(t.folder).border(1.dp, t.homeText.copy(alpha = 0.3f), t.widgetShape)
                .clickable(onClick = onSetUp).padding(10.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(UiIcons.Widgets, null, Modifier.size(24.dp), tint = t.homeText)
            LabText("Tap to set up this widget", Modifier.padding(top = 6.dp), size = 13, color = t.homeText, align = TextAlign.Center, lines = 2)
        }
        return
    }
    key(item.widgetId) {
        AndroidView(
            factory = { controller.view(it, item.widgetId) ?: View(it) },
            modifier = Modifier.fillMaxSize().padding(t.gap).clip(t.widgetShape),
            update = { (it as? LauncherWidgetView)?.fit(width.value - t.gap.value * 2, height.value - t.gap.value * 2) },
        )
    }
}

/** The icon size from the settings, or as much of it as a cell of a small screen has room for. */
private fun fitted(env: ItemEnv, width: Dp, height: Dp, showLabel: Boolean): Dp =
    min(env.iconSize, min(width - 8.dp, height - if (showLabel) 24.dp else 6.dp)).coerceAtLeast(24.dp)

/** What an item looks like, on a page, in the dock or under the finger. */
@Composable
fun ItemContent(
    item: HomeItem,
    env: ItemEnv,
    width: Dp,
    height: Dp,
    showLabel: Boolean = env.config.showLabels,
    onApp: (AppInfo, Rect) -> Unit = { _, _ -> },
    onOpen: () -> Unit = {},
    onSetUp: () -> Unit = {},
) {
    val size = fitted(env, width, height, showLabel)
    when (item.kind) {
        ItemKind.APP -> env.apps[item.ref]?.let { AppIcon(it, env, showLabel, onWallpaper = true, modifier = Modifier.fillMaxSize(), size = size) }
        ItemKind.FOLDER -> if (item.spanX > 1 && item.spanY > 1) BigFolder(item, env, showLabel, onApp, onOpen) else FolderIcon(item, env, showLabel, size)
        ItemKind.SHORTCUT -> {
            val look = env.pinned[item.ref]
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val icon = look?.icon
                if (icon != null) {
                    AppPicture(icon, size, paused = !look.enabled)
                } else {
                    Box(Modifier.size(size).clip(LocalLab.current.folderShape).background(LocalLab.current.folder), contentAlignment = Alignment.Center) {
                        Icon(UiIcons.Open, null, Modifier.size(22.dp), tint = LocalLab.current.homeText)
                    }
                }
                if (showLabel) {
                    Spacer(Modifier.height(5.dp))
                    IconLabel(look?.label ?: "Shortcut", onWallpaper = true)
                }
            }
        }
        ItemKind.WIDGET -> NativeWidget(item.ref, itemId = item.id)
        ItemKind.APPWIDGET -> HostedWidget(item, env, width, height, onSetUp)
    }
}
