package app.themelab.launcher.island

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max

class IslandCallbacks(
    val onOpen: (IslandActivity) -> Unit,
    val onMode: (IslandMode) -> Unit,
    val onCycle: (Int) -> Unit,
    val onAction: (String, String) -> Unit,
    val onHaptic: () -> Unit,
)

private data class ChipData(val glyph: Glyph?, val text: String)

/** The island itself: a black pill around the camera that grows into a card. */
@Composable
fun IslandOverlay(p: Presentation, settings: IslandSettings, layout: IslandLayout, cb: IslandCallbacks) {
    if (p.kind == PresentationKind.NONE) return
    val scale = settings.scale / 100f
    val width by animateDpAsState(p.widthDp.dp, tween(260), label = "islandW")
    val height by animateDpAsState(p.heightDp.dp, tween(260), label = "islandH")
    val radiusDp = when (p.kind) {
        PresentationKind.DOT -> 0f
        PresentationKind.EXPANDED, PresentationKind.ALERT -> 26f
        else -> layout.pillHeightDp / 2f
    }
    val radius by animateDpAsState(radiusDp.dp, tween(260), label = "islandR")
    val latest by rememberUpdatedState(p)
    val fill = if (p.kind == PresentationKind.DOT) Color.Transparent else Color.Black

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .width(width)
                .height(height)
                .clip(RoundedCornerShape(radius))
                .background(fill)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { off ->
                            val cur = latest
                            when (cur.kind) {
                                PresentationKind.DOT -> cb.onMode(IslandMode.COLLAPSED)
                                PresentationKind.COLLAPSED -> {
                                    val target = if (off.x < size.width / 2f) cur.compact.left else cur.compact.right
                                    if (target != null) cb.onOpen(target)
                                }
                                PresentationKind.EXPANDED -> cur.focused?.let { cb.onOpen(it) }
                                else -> Unit
                            }
                        },
                        onLongPress = {
                            val cur = latest
                            if (cur.kind == PresentationKind.COLLAPSED || cur.kind == PresentationKind.DOT) {
                                cb.onHaptic()
                                cb.onMode(IslandMode.EXPANDED)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    val threshold = 24.dp.toPx()
                    var dx = 0f
                    var dy = 0f
                    detectDragGestures(
                        onDragStart = {
                            dx = 0f
                            dy = 0f
                        },
                        onDragEnd = { swipe(latest, dx, dy, threshold, cb) },
                        onDragCancel = {
                            dx = 0f
                            dy = 0f
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dx += amount.x
                            dy += amount.y
                        },
                    )
                },
        ) {
            Content(p, layout, scale, width.value, cb)
        }
    }
}

private fun swipe(p: Presentation, dx: Float, dy: Float, t: Float, cb: IslandCallbacks) {
    val vertical = abs(dy) >= abs(dx)
    when (p.kind) {
        PresentationKind.EXPANDED ->
            if (vertical) {
                if (dy < -t) cb.onMode(IslandMode.COLLAPSED)
            } else if (abs(dx) > t) {
                cb.onCycle(if (dx < 0) 1 else -1)
            }
        PresentationKind.COLLAPSED ->
            if (vertical) {
                if (dy < -t) cb.onMode(IslandMode.HIDDEN) else if (dy > t) cb.onMode(IslandMode.EXPANDED)
            } else if (abs(dx) > t) {
                cb.onMode(IslandMode.HIDDEN)
            }
        PresentationKind.DOT -> if (max(abs(dx), abs(dy)) > t) cb.onMode(IslandMode.COLLAPSED)
        else -> Unit
    }
}

@Composable
private fun Content(p: Presentation, layout: IslandLayout, scale: Float, widthDp: Float, cb: IslandCallbacks) {
    if (p.kind == PresentationKind.DOT) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        TopRow(p, layout, scale, widthDp)
        when (p.kind) {
            PresentationKind.EXPANDED -> p.focused?.let { Body(it, p, cb) }
            PresentationKind.ALERT -> p.alert?.let { AlertBody(it) }
            else -> Unit
        }
    }
}

private fun chips(p: Presentation): Pair<ChipData, ChipData> = when {
    p.kind == PresentationKind.EXPANDED ->
        ChipData(p.focused?.glyph, "") to ChipData(null, p.focused?.compactText.orEmpty())
    p.kind == PresentationKind.ALERT ->
        ChipData(p.alert?.glyph, "") to ChipData(null, p.alert?.compactText.orEmpty())
    p.count >= 2 ->
        ChipData(p.compact.left?.glyph, p.compact.left?.compactText.orEmpty()) to
            ChipData(p.compact.right?.glyph, p.compact.right?.compactText.orEmpty())
    p.count == 1 ->
        ChipData(p.compact.left?.glyph, "") to ChipData(null, p.compact.right?.compactText.orEmpty())
    else -> ChipData(null, "") to ChipData(null, "")
}

/** The row at the top: one chip left of the camera, one right, and a gap where the camera hole is. */
@Composable
private fun TopRow(p: Presentation, layout: IslandLayout, scale: Float, widthDp: Float) {
    val expanded = p.kind == PresentationKind.EXPANDED
    val inside = !expanded || IslandPresenter.holeInsideCard(layout, p.widthDp)
    val gap = if (layout.hasHole && inside) layout.gapDp else 0f
    val offset = if (expanded) layout.centerShiftDp else 0f
    val leftArea = if (expanded && inside) {
        (widthDp / 2f + offset - gap / 2f).coerceAtLeast(0f)
    } else {
        ((widthDp - gap) / 2f).coerceAtLeast(0f)
    }
    val rightArea = (widthDp - gap - leftArea).coerceAtLeast(0f)
    val (left, right) = chips(p)
    Row(Modifier.fillMaxWidth().height(layout.pillHeightDp.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(leftArea.dp),
            contentAlignment = if (expanded) Alignment.CenterStart else Alignment.Center,
        ) { ChipView(left, scale, Modifier.padding(start = if (expanded) 14.dp else 0.dp)) }
        Spacer(Modifier.width(gap.dp))
        Box(
            Modifier.width(rightArea.dp),
            contentAlignment = if (expanded) Alignment.CenterEnd else Alignment.Center,
        ) { ChipView(right, scale, Modifier.padding(end = if (expanded) 14.dp else 0.dp)) }
    }
}

@Composable
private fun ChipView(c: ChipData, scale: Float, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        c.glyph?.let { GlyphIcon(it, Color.White, Modifier.size((16 * scale).dp)) }
        if (c.text.isNotEmpty()) {
            BasicText(
                c.text,
                style = TextStyle(
                    color = Color.White,
                    fontSize = (12 * scale).sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Body(a: IslandActivity, p: Presentation, cb: IslandCallbacks) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        BasicText(
            a.title,
            modifier = Modifier.height(22.dp),
            style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (a.subtitle.isNotEmpty()) {
            BasicText(
                a.subtitle,
                modifier = Modifier.height(18.dp),
                style = TextStyle(color = Color(0xFFB0B0B0), fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        a.progress?.let { value ->
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x33FFFFFF)))
                Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(Color.White))
            }
        }
        if (a.actions.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                a.actions.forEach { action -> ActionButton(action) { cb.onAction(a.id, action.id) } }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (p.count > 1) {
            Row(
                Modifier.fillMaxWidth().height(14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(p.count) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (i == p.focusIndex) 1f else 0.35f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionButton(action: IslandAction, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp, 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x26FFFFFF))
            .pointerInput(Unit) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(action.glyph, Color.White, Modifier.size(20.dp))
    }
}

@Composable
private fun AlertBody(a: IslandActivity) {
    Box(Modifier.fillMaxWidth().height(IslandPresenter.ALERT_BODY_DP.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                a.title,
                style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
            if (a.subtitle.isNotEmpty()) {
                BasicText(a.subtitle, style = TextStyle(color = Color(0xFFB0B0B0), fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}
