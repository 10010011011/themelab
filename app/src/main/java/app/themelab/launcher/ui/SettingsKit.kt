package app.themelab.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The building blocks of every settings screen, so they all look and behave the same. */
@Composable
fun LabPage(
    title: String,
    onDone: () -> Unit,
    onBack: (() -> Unit)? = null,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalLab.current
    Column(
        Modifier.fillMaxSize().background(t.sheet).pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = if (t.oneUi) 76.dp else 40.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                RoundButton(UiIcons.Back, "Back", onBack)
                Spacer(Modifier.width(12.dp))
            }
            LabText(title, Modifier.weight(1f).semantics { heading() }, size = if (t.expressive) 33 else 28,
                weight = if (t.glass) FontWeight.SemiBold else FontWeight.Bold, lines = 2,
                align = if (t.oneUi) TextAlign.Center else null)
            LabButton("Done", filled = true, onClick = onDone)
        }
        val body = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp)
        Column(if (scroll) body.verticalScroll(rememberScrollState()) else body) {
            content()
            if (scroll) Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalLab.current
    Box(modifier.size(40.dp).clip(CircleShape).background(t.cardHigh).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(20.dp), tint = t.text)
    }
}

@Composable
fun LabButton(label: String, filled: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalLab.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 8.dp else t.chipRadius, spring(dampingRatio = 0.6f, stiffness = 900f), label = "buttonShape")
    LabText(
        label,
        modifier.then(t.surface(RoundedCornerShape(corner.coerceAtLeast(0.dp)), if (filled) t.accent else t.cardHigh))
            .clickable(interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        color = if (filled) t.onAccent else t.text, weight = FontWeight.Medium, align = TextAlign.Center, lines = 1,
    )
}

@Composable
fun Heading(text: String) {
    LabText(
        text, Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        size = 13, color = LocalLab.current.textDim, weight = FontWeight.Medium,
    )
}

@Composable
fun Note(text: String, color: Color = LocalLab.current.textDim) {
    LabText(text, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), size = 13, color = color)
}

/** Rows that belong together, each on its own surface (Material 3 Expressive's segmented list). */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) {
    val t = LocalLab.current
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(t.cardShape), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CompositionLocalProvider(LocalInGroup provides true) { content() }
    }
}

private val LocalInGroup = compositionLocalOf { false }

@Composable
private fun Modifier.segment(): Modifier =
    if (LocalInGroup.current) clip(RoundedCornerShape(6.dp)).background(LocalLab.current.card) else this

@Composable
private fun Words(title: String, about: String?, modifier: Modifier) {
    Column(modifier) {
        LabText(title, size = 16)
        if (!about.isNullOrEmpty()) LabText(about, size = 13, color = LocalLab.current.textDim)
    }
}

@Composable
fun SwitchRow(title: String, value: Boolean, about: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val t = LocalLab.current
    Row(
        Modifier.fillMaxWidth().segment().alpha(if (enabled) 1f else 0.45f)
            .toggleable(value, enabled, Role.Switch) { onChange(it) }
            .heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(title, about, Modifier.weight(1f).padding(end = 14.dp))
        Switch(
            value, onCheckedChange = null, enabled = enabled,
            thumbContent = if (value) ({ Icon(UiIcons.Check, null, Modifier.size(SwitchDefaults.IconSize)) }) else null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = t.onAccent, checkedTrackColor = t.accent, checkedBorderColor = t.accent, checkedIconColor = t.accent,
                uncheckedThumbColor = t.textDim, uncheckedTrackColor = t.cardHigh, uncheckedBorderColor = t.cardHigh,
            ),
        )
    }
}

@Composable
fun NavRow(title: String, about: String? = null, icon: ImageVector? = null, value: String = "", onClick: () -> Unit) {
    val t = LocalLab.current
    Row(
        Modifier.fillMaxWidth().segment().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = t.textDim)
            Spacer(Modifier.width(16.dp))
        }
        Words(title, about, Modifier.weight(1f))
        if (value.isNotEmpty()) LabText(value, Modifier.padding(start = 10.dp), size = 14, color = t.textDim, lines = 1)
        Icon(UiIcons.Forward, null, Modifier.padding(start = 6.dp).size(20.dp), tint = t.textDim)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceRow(title: String?, options: List<Pair<String, T>>, selected: T, about: String? = null, onSelect: (T) -> Unit) {
    val t = LocalLab.current
    Column(Modifier.fillMaxWidth().segment().padding(horizontal = 18.dp, vertical = 12.dp)) {
        if (title != null) {
            Words(title, about, Modifier)
            Spacer(Modifier.height(10.dp))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            options.forEach { (label, value) ->
                val on = value == selected
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val corner by animateDpAsState(when {
                    pressed && t.expressive -> 5.dp
                    on || t.glass -> 22.dp
                    else -> 9.dp
                }, Motion.spatialFast(), label = "choiceShape")
                val pad by animateDpAsState(if (t.expressive && (on || pressed)) 20.dp else 14.dp, Motion.spatialFast(), label = "choiceWidth")
                LabText(
                    label,
                    t.surface(RoundedCornerShape(corner.coerceAtLeast(0.dp)), if (on) t.accent else t.cardHigh)
                        .clickable(source, indication = androidx.compose.material3.ripple(), role = Role.RadioButton) { onSelect(value) }
                        .padding(horizontal = pad, vertical = 10.dp),
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) t.onAccent else t.text, lines = 1,
                )
            }
        }
    }
}

@Composable
fun StepRow(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
    val t = LocalLab.current
    Row(Modifier.fillMaxWidth().segment().heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LabText(title, Modifier.weight(1f), size = 16)
        StepButton("\u2212", "Less", onLess)
        LabText(value, Modifier.width(72.dp), align = TextAlign.Center, color = t.text, lines = 1)
        StepButton("+", "More", onMore)
    }
}

@Composable
private fun StepButton(sign: String, label: String, onClick: () -> Unit) {
    val t = LocalLab.current
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(t.cardHigh).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LabText(sign, size = 18) }
}

/** A row that says how something stands, with one thing to do about it. */
@Composable
fun StatusRow(title: String, about: String, good: Boolean, state: String, action: String? = null, onAction: () -> Unit = {}) {
    val t = LocalLab.current
    Column(Modifier.fillMaxWidth().segment().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LabText(title, Modifier.weight(1f), size = 16)
            Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(if (good) t.good else t.warn))
            LabText(state, size = 13, color = if (good) t.good else t.warn, lines = 1)
        }
        LabText(about, Modifier.padding(top = 4.dp), size = 13, color = t.textDim)
        if (action != null) LabButton(action, filled = !good, modifier = Modifier.padding(top = 10.dp), onClick = onAction)
    }
}

/** One line of text input in the theme's look. */
@Composable
fun LabField(
    value: String,
    hint: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    ime: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
) {
    val t = LocalLab.current
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = modifier.fillMaxWidth(),
        textStyle = TextStyle(color = t.text, fontSize = 17.sp, fontFamily = t.font),
        cursorBrush = SolidColor(t.accent),
        keyboardOptions = KeyboardOptions(imeAction = ime),
        keyboardActions = KeyboardActions { onSubmit() },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().clip(t.cardShape).background(t.text.copy(alpha = 0.11f)).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(icon, null, Modifier.size(20.dp), tint = t.textDim)
                    Spacer(Modifier.width(12.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) LabText(hint, size = 17, color = t.textDim, lines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    Icon(UiIcons.Close, "Clear", Modifier.size(20.dp).clip(CircleShape).clickable { onChange("") }, tint = t.textDim)
                }
            }
        },
    )
}
