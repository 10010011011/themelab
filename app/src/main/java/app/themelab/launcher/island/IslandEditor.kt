package app.themelab.launcher.island

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt

/** The camera hole in dp, measured from the top left of the screen. */
data class EditorHole(val centerX: Float, val centerY: Float, val width: Float, val height: Float)

private val PanelColor = Color(0xFF1C1C1E)
private val Grey = Color(0xFFB0B0B0)

/**
 * Full-screen editor for where the island sits and how big it is. The screen behind it is frozen: this window takes
 * every touch. A finger drag anywhere moves the pill, two sliders set its width and height, and four buttons nudge it
 * 1 dp. The result goes out through [onSave]; nothing is stored before that.
 */
@Composable
fun IslandEditor(
    start: IslandSettings,
    screenWidthDp: Float,
    hole: EditorHole?,
    layoutFor: (IslandSettings) -> IslandLayout,
    onSave: (IslandEditState) -> Unit,
    onCancel: () -> Unit,
) {
    var edit by remember { mutableStateOf(IslandEdit.from(start)) }
    val density = LocalDensity.current.density

    // The pill as the island lays it out on its own, before the offsets: the editor moves it relative to this.
    val atRest = start.copy(offsetX = 0, offsetY = 0, pillW = edit.pillW, pillH = edit.pillH)
    val base = layoutFor(atRest)
    val pillWidth = IslandPresenter.restingWidthDp(base, atRest)
    val pillHeight = base.pillHeightDp
    val limits = IslandEdit.limits(base, pillWidth, screenWidthDp)
    val left = (screenWidthDp / 2f + base.centerShiftDp + edit.offsetX - pillWidth / 2f)
        .coerceIn(0f, max(0f, screenWidthDp - pillWidth))
    val top = max(0f, base.topDp + edit.offsetY)

    val move = { dx: Float, dy: Float -> edit = IslandEdit.move(edit, dx, dy, limits) }
    val moveNow by rememberUpdatedState(move)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    moveNow(amount.x / density, amount.y / density)
                }
            },
    ) {
        Text(
            "Drag anywhere to move the island",
            color = Grey,
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.Center),
        )
        Box(
            Modifier
                .offset(left.dp, top.dp)
                .size(pillWidth.dp, pillHeight.dp)
                .clip(RoundedCornerShape((pillHeight / 2f).dp))
                .background(Color(0xFFE6E6E6)),
        )
        if (hole != null) {
            // Where Android says the camera is. If it is not on the real hole, drag the pill over the real one.
            Box(
                Modifier
                    .offset((hole.centerX - hole.width / 2f).dp, (hole.centerY - hole.height / 2f).dp)
                    .size(hole.width.dp, hole.height.dp)
                    .border(1.dp, Color(0xFF4DD0E1), CircleShape),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(12.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(PanelColor)
                // The panel takes its own touches, so a drag on it never moves the island.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
                .padding(18.dp),
        ) {
            Text("Edit the island", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text(
                "Drag anywhere to move it. The screen is frozen until you save or cancel.",
                color = Grey,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            EditSlider(
                label = "Width",
                valueText = "${pillWidth.roundToInt()} dp",
                value = pillWidth,
                range = IslandEdit.widthRange(base.gapDp),
                onChange = { edit = edit.copy(pillW = it.roundToInt()) },
            )
            EditSlider(
                label = "Height",
                valueText = "${pillHeight.roundToInt()} dp",
                value = pillHeight,
                range = IslandEdit.MIN_H.toFloat()..IslandEdit.MAX_H.toFloat(),
                onChange = { edit = edit.copy(pillH = it.roundToInt()) },
            )
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Nudge 1 dp", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                ChipButton("←") { moveNow(-1f, 0f) }
                Spacer(Modifier.width(6.dp))
                ChipButton("→") { moveNow(1f, 0f) }
                Spacer(Modifier.width(6.dp))
                ChipButton("↑") { moveNow(0f, -1f) }
                Spacer(Modifier.width(6.dp))
                ChipButton("↓") { moveNow(0f, 1f) }
            }
            Text(
                "x ${edit.offsetX.roundToInt()} dp, y ${edit.offsetY.roundToInt()} dp from the camera",
                color = Grey,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                ChipButton("Reset") { edit = IslandEdit.reset() }
                Spacer(Modifier.weight(1f))
                ChipButton("Cancel") { onCancel() }
                Spacer(Modifier.width(8.dp))
                ChipButton("Save", filled = true) { onSave(edit) }
            }
        }
    }
}

/** A slider drawn by hand: a tap or a drag anywhere on the track sets the value. */
@Composable
private fun EditSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    var trackPx by remember { mutableStateOf(1f) }
    val thumbPx = with(LocalDensity.current) { 26.dp.toPx() }
    val span = (range.endInclusive - range.start).coerceAtLeast(0.001f)
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    fun valueAt(x: Float): Float = range.start + (x / trackPx).coerceIn(0f, 1f) * span

    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Grey, fontSize = 14.sp)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp)
                .height(40.dp)
                .onSizeChanged { trackPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(range) { detectTapGestures { off -> change(valueAt(off.x)) } }
                .pointerInput(range) {
                    detectDragGestures(onDragStart = { off -> change(valueAt(off.x)) }) { c, _ ->
                        c.consume()
                        change(valueAt(c.position.x))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)))
            Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
            Box(
                Modifier
                    .offset { IntOffset((fraction * trackPx - thumbPx / 2f).roundToInt(), 0) }
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun ChipButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = if (filled) Color.Black else Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (filled) Color.White else Color(0x33FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
