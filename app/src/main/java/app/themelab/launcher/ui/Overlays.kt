package app.themelab.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.AppShortcut
import kotlin.math.roundToInt

/** One line of a menu, or one of the round buttons on top of it. */
data class MenuEntry(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/** What a long press offers: a few quick buttons, what the app itself offers, and the rest as lines. */
class MenuSpec(
    val title: String,
    val subtitle: suspend () -> String = { "" },
    val quick: List<MenuEntry> = emptyList(),
    val lines: List<MenuEntry> = emptyList(),
    /** The app's own shortcuts. They are read when the menu opens, so they are always current. */
    val shortcuts: suspend () -> List<AppShortcut> = { emptyList() },
    val onShortcut: (AppShortcut) -> Unit = {},
    /** A long press on a shortcut lifts it, to put it on the home screen. */
    val onShortcutPress: (AppShortcut) -> Unit = {},
)

/** A menu that grows out of the item it belongs to, on whichever side has room. */
@Composable
fun AnchoredMenu(anchor: Rect, spec: MenuSpec, onDismiss: () -> Unit) {
    val t = LocalLab.current
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 620f)) }
    val dismiss by rememberUpdatedState(onDismiss)
    var pivot by remember { mutableStateOf(TransformOrigin.Center) }
    val bars = WindowInsets.systemBars
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = open.value.coerceIn(0f, 1f) }.background(t.scrim)
            .pointerInput(Unit) { detectTapGestures { dismiss() } },
    )
    Layout(
        content = {
            Box(
                Modifier.graphicsLayer {
                    alpha = open.value.coerceIn(0f, 1f)
                    val s = 0.82f + 0.18f * open.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = pivot
                },
            ) { MenuCard(spec) }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val margin = 12.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val top = bars.getTop(this) + margin
        val bottom = constraints.maxHeight - bars.getBottom(this) - margin
        val card = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = (bottom - top).coerceAtLeast(0)))
        val w = constraints.maxWidth
        val x = (anchor.center.x - card.width / 2f).roundToInt().coerceIn(margin, (w - card.width - margin).coerceAtLeast(margin))
        val below = anchor.bottom.roundToInt() + gap
        val above = anchor.top.roundToInt() - gap - card.height
        val y = when {
            below + card.height <= bottom -> below
            above >= top -> above
            else -> ((top + bottom - card.height) / 2).coerceAtLeast(top)
        }
        layout(w, constraints.maxHeight) {
            pivot = TransformOrigin(
                ((anchor.center.x - x) / card.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                if (y == below) 0f else if (y == above) 1f else 0.5f,
            )
            card.place(x, y)
        }
    }
}

@Composable
private fun MenuCard(spec: MenuSpec) {
    val t = LocalLab.current
    val shortcuts by produceState(emptyList<AppShortcut>(), spec) { value = runCatching { spec.shortcuts() }.getOrDefault(emptyList()) }
    val subtitle by produceState("", spec) { value = runCatching { spec.subtitle() }.getOrDefault("") }
    Column(
        Modifier.width(272.dp).clip(t.menuShape).background(t.card).pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState()).padding(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LabText(spec.title, Modifier.weight(1f), size = 14, color = t.textDim, weight = FontWeight.Medium, lines = 1)
            if (subtitle.isNotEmpty()) LabText(subtitle, Modifier.padding(start = 8.dp), size = 13, color = t.textDim, lines = 1)
        }
        if (spec.quick.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                spec.quick.forEach { q ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(t.cardHigh).clickable { q.onClick() }.padding(vertical = 11.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(q.icon, null, Modifier.size(22.dp), tint = if (q.danger) t.danger else t.text)
                        Spacer(Modifier.height(5.dp))
                        LabText(q.label, size = 12, lines = 1, align = TextAlign.Center, color = if (q.danger) t.danger else t.text)
                    }
                }
            }
        }
        shortcuts.forEach { s ->
            val press by rememberUpdatedState(spec.onShortcutPress)
            val tap by rememberUpdatedState(spec.onShortcut)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .pointerInput(s.id) { detectTapGestures(onLongPress = { press(s) }, onTap = { tap(s) }) }
                    .heightIn(min = 48.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s.icon != null) Image(s.icon, null, Modifier.size(28.dp)) else Icon(UiIcons.Open, null, Modifier.size(22.dp), tint = t.textDim)
                LabText(s.label, Modifier.padding(start = 14.dp), size = 16, lines = 1)
            }
        }
        if (shortcuts.isNotEmpty() && spec.lines.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).height(1.dp).background(t.cardHigh))
        }
        spec.lines.forEach { line ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { line.onClick() }.heightIn(min = 46.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(line.icon, null, Modifier.size(20.dp), tint = if (line.danger) t.danger else t.textDim)
                LabText(line.label, Modifier.padding(start = 16.dp), size = 16, lines = 1, color = if (line.danger) t.danger else t.text)
            }
        }
    }
}

/** A small question in the middle of the screen. */
@Composable
fun LabDialog(title: String, text: String, onDismiss: () -> Unit, content: @Composable () -> Unit = {}, buttons: @Composable () -> Unit) {
    val t = LocalLab.current
    val dismiss by rememberUpdatedState(onDismiss)
    Box(
        Modifier.fillMaxSize().background(t.scrim).pointerInput(Unit) { detectTapGestures { dismiss() } }.imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(24.dp).width(320.dp).clip(t.menuShape).background(t.card).pointerInput(Unit) { detectTapGestures { } }.padding(22.dp)) {
            LabText(title, size = 20)
            if (text.isNotEmpty()) LabText(text, Modifier.padding(top = 8.dp), size = 14, color = t.textDim)
            content()
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { buttons() }
        }
    }
}

/** Gives an app or a folder another name. */
@Composable
fun NameDialog(title: String, start: String, hint: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(start) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LabDialog(
        title, "", onDismiss,
        content = { LabField(name, hint, { name = it.take(40) }, Modifier.padding(top = 14.dp).focusRequester(focus), onSubmit = { onSave(name) }) },
    ) {
        LabButton("Cancel", onClick = onDismiss)
        LabButton("Save", filled = true) { onSave(name) }
    }
}
