package app.themelab.launcher.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.themelab.launcher.theme.ThemeIsland
import app.themelab.launcher.island.Glyph
import app.themelab.launcher.island.DeviceLogic
import app.themelab.launcher.island.SystemEvents
import app.themelab.launcher.island.IslandAction
import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandCallbacks
import app.themelab.launcher.island.IslandCard
import app.themelab.launcher.island.IslandGeometry
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.island.IslandMode
import app.themelab.launcher.island.IslandOverlay
import app.themelab.launcher.island.IslandPresenter
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandUiState
import app.themelab.launcher.island.MediaSpec
import kotlin.math.roundToInt

/** An isolated sample, usable before notification or accessibility access is enabled. */
@Composable
fun IslandStylePreview(s: IslandSettings) {
    val t = LocalLab.current
    var split by remember { mutableStateOf(true) }
    val music = remember {
        IslandActivity("style:music", IslandKind.MEDIA, Glyph.NOTE, "Sample", media = MediaSpec(true, 0, 0, 1f, SystemClock.elapsedRealtime()))
    }
    val device = remember { DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "Buds", 82, 0L) }
    val sample = s.copy(showMedia = true, keepDevices = true, offsetX = 0, offsetY = 0, anchor = app.themelab.launcher.island.AnchorMode.AUTO)
    val state = IslandUiState(if (split) listOf(music, device) else listOf(music))
    val quiet = remember { IslandCallbacks({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> }) }
    val density = LocalDensity.current.density
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(t.widgetShape).background(Brush.linearGradient(listOf(t.accent, t.cardHigh, t.folder))),
        contentAlignment = Alignment.Center,
    ) {
        val layout = IslandGeometry.layout(null, (maxWidth.value * density).roundToInt(), density, sample).copy(gapDp = 30f + s.gap * 2)
        val p = IslandPresenter.present(state, sample, layout, maxWidth.value, true)
        Box(Modifier.fillMaxWidth().padding(vertical = 22.dp).height(p.heightDp.dp)) {
            IslandOverlay(p, sample, layout, false, ThemeIsland(radius = s.islandTheme.radius), quiet)
        }
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Toggle second preview activity") { split = !split })
    }
}

/** How big the island is when it is open, with the real card as a preview. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardSize(s: IslandSettings, change: ((IslandSettings) -> IslandSettings) -> Unit) {
    val screen = (LocalWindowInfo.current.containerSize.width / LocalDensity.current.density).roundToInt().coerceAtLeast(1)
    val automatic = IslandGeometry.expandedWidthDp(screen.toFloat(), s.scale).roundToInt()
    val width = if (s.cardW > 0) s.cardW.coerceAtMost(screen - 8) else automatic
    val radius = if (s.cardRadius > 0) s.cardRadius else s.islandTheme.radius

    CardPreview(s, screen)
    Heading("Ready-made sizes")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IslandCard.presets(screen).forEach { (name, apply) ->
            LabButton(name, filled = apply(s) == s) { change(apply) }
        }
    }
    Heading("Or set each one")
    Group {
        StepRow(
            "Width", if (s.cardW > 0) "$width dp" else "Auto",
            { change { it.copy(cardW = (width - 8).coerceAtLeast(IslandCard.MIN_W)) } },
        ) { change { it.copy(cardW = (width + 8).coerceAtMost(minOf(screen - 8, IslandCard.MAX_W))) } }
        StepRow(
            "Extra height", "${s.cardExtraH} dp",
            { change { it.copy(cardExtraH = (it.cardExtraH - 8).coerceAtLeast(0)) } },
        ) { change { it.copy(cardExtraH = (it.cardExtraH + 8).coerceAtMost(IslandCard.MAX_EXTRA_H)) } }
        StepRow(
            "Corners", if (s.cardRadius > 0) "$radius dp" else "Theme",
            { change { it.copy(cardRadius = (radius - 4).coerceAtLeast(IslandCard.MIN_RADIUS)) } },
        ) { change { it.copy(cardRadius = (radius + 4).coerceAtMost(IslandCard.MAX_RADIUS)) } }
        StepRow(
            "Side padding", "${s.cardSide} dp",
            { change { it.copy(cardSide = (it.cardSide - 2).coerceAtLeast(IslandCard.MIN_SIDE)) } },
        ) { change { it.copy(cardSide = (it.cardSide + 2).coerceAtMost(IslandCard.MAX_SIDE)) } }
    }
    Note("The preview is the card as the island draws it. The width stops 4 dp short of each side of the screen.")
}

@Composable
private fun CardPreview(s: IslandSettings, screenDp: Int) {
    val t = LocalLab.current
    val density = LocalDensity.current
    val sample = remember {
        IslandActivity(
            id = "preview", kind = IslandKind.MEDIA, glyph = Glyph.NOTE, title = "Clair de Lune", subtitle = "Debussy",
            media = MediaSpec(true, 42_000L, 300_000L, 1f, SystemClock.elapsedRealtime()),
            actions = listOf(
                IslandAction("prev", Glyph.PREV, "Previous"), IslandAction("toggle", Glyph.PAUSE, "Pause"), IslandAction("next", Glyph.NEXT, "Next"),
            ),
        )
    }
    val layout = IslandGeometry.layout(null, (screenDp * density.density).roundToInt(), density.density, s.copy(offsetX = 0, offsetY = 0))
    val p = IslandPresenter.present(IslandUiState(listOf(sample), IslandMode.EXPANDED), s, layout, screenDp.toFloat(), visible = true)
    val quiet = remember { IslandCallbacks({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> }) }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("cardPreview")) {
        val k = maxWidth.value / screenDp
        // The box is the screen's width made smaller, so the card keeps its share of it.
        Box(
            Modifier.fillMaxWidth().height(((p.heightDp + 24) * k).dp).clip(RoundedCornerShape((24 * k).dp))
                .background(t.card),
        ) {
            Box(
                Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true).requiredWidth(screenDp.dp).height((p.heightDp + 24).dp)
                    .graphicsLayer {
                        scaleX = k
                        scaleY = k
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    .padding(top = 12.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.requiredWidth(screenDp.dp).height(p.heightDp.dp).background(Color.Transparent)) {
                    IslandOverlay(p, s, layout, false, ThemeIsland(radius = s.islandTheme.radius), quiet)
                }
            }
            // The preview is a picture: a finger on it scrolls the page like anywhere else.
            Box(Modifier.matchParentSize().pointerInput(Unit) {})
        }
    }
}
