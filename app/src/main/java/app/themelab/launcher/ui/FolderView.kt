package app.themelab.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.logic.Area
import app.themelab.launcher.logic.DragOrigin
import app.themelab.launcher.logic.FolderGeometry
import app.themelab.launcher.logic.HomeItem

private fun LayoutCoordinates.area(): Area = positionInRoot().let { Area(it.x, it.y, it.x + size.width, it.y + size.height) }

/** An open folder. Icons can be put in another order inside it; dragging one out of the panel closes it. */
@Composable
fun FolderView(
    folder: HomeItem,
    env: ItemEnv,
    drag: DragController,
    onApp: (AppInfo, Rect) -> Unit,
    onPress: (AppInfo, Rect) -> Unit,
    onRename: () -> Unit,
    onClose: () -> Unit,
) {
    val t = LocalLab.current
    val close by rememberUpdatedState(onClose)
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 520f)) }
    DisposableEffect(folder.id) { onDispose { drag.folder = null } }

    val apps = folder.children.mapNotNull { env.apps[it] }
    // The one in the air leaves its place empty, so the others show where it will go.
    val lifted = drag.item?.ref?.takeIf { drag.busy && drag.phase != DragPhase.PRESSED && drag.origin == DragOrigin.Folder(folder.id) }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = open.value.coerceIn(0f, 1f) }.background(t.scrim)
            .pointerInput(Unit) { detectTapGestures { close() } },
    )
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
        val cols = if (apps.size <= 9) 3 else 4
        val cellW = min(94.dp, (maxWidth - 56.dp) / cols)
        val cellH = env.iconSize + 40.dp
        val rows = (apps.size + cols - 1) / cols
        val cellHPx = with(LocalDensity.current) { cellH.toPx() }
        var panel = remember { arrayOf<LayoutCoordinates?>(null) }
        Column(
            Modifier.graphicsLayer {
                val s = 0.7f + 0.3f * open.value
                scaleX = s
                scaleY = s
                alpha = open.value.coerceIn(0f, 1f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LabText(
                folder.ref.ifBlank { "Folder" },
                Modifier.clip(t.chipShape).clickable(onClickLabel = "Rename", onClick = onRename).padding(horizontal = 20.dp, vertical = 10.dp),
                size = 24, lines = 1,
            )
            Box(
                Modifier.padding(top = 10.dp).heightIn(max = this@BoxWithConstraints.maxHeight * 0.66f).clip(t.menuShape).background(t.card)
                    .testTag("folder").pointerInput(Unit) { detectTapGestures { } }.onGloballyPositioned { panel[0] = it }
                    .verticalScroll(rememberScrollState()).padding(14.dp),
            ) {
                Box(
                    Modifier.size(cellW * cols, cellH * rows).onGloballyPositioned { icons ->
                        val outer = panel[0]?.takeIf { it.isAttached } ?: return@onGloballyPositioned
                        drag.folder = FolderGeometry(folder.id, outer.area(), icons.area(), cols, cellHPx, apps.size)
                    },
                ) {
                    apps.forEachIndexed { index, app ->
                        key(app.key) {
                            if (app.key != lifted) FolderApp(app, env, index, cols, cellW, cellH, onApp, onPress)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderApp(
    app: AppInfo,
    env: ItemEnv,
    index: Int,
    cols: Int,
    cellW: Dp,
    cellH: Dp,
    onApp: (AppInfo, Rect) -> Unit,
    onPress: (AppInfo, Rect) -> Unit,
) {
    val spot = rememberSpot()
    val glide = spring<Dp>(dampingRatio = 0.82f, stiffness = 520f)
    val x by animateDpAsState(cellW * (index % cols), glide, label = "folderX")
    val y by animateDpAsState(cellH * (index / cols), glide, label = "folderY")
    Box(
        Modifier.offset { IntOffset(x.roundToPx(), y.roundToPx()) }.size(cellW, cellH).spot(spot).testTag("infolder:${app.key}")
            .iconPress(env.label(app), if (env.isPaused(app)) "Paused" else null, { onApp(app, spot.rect) }, { onPress(app, spot.rect) }),
        contentAlignment = Alignment.Center,
    ) { AppIcon(app, env, showLabel = true, onWallpaper = false) }
}
