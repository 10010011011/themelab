package app.themelab.launcher.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The motion of Material 3 Expressive: springs, not curves. "Spatial" springs move and resize things and may overshoot
 * a little; "effects" springs change colour and opacity and never do. The numbers are Google's expressive scheme.
 */
object Motion {
    fun <T> spatialFast(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)
    fun <T> spatialSlow(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 200f)
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)
}

/** A shape that changes as it is pressed: round at rest, squarer under the finger. */
@Composable
fun pressShape(source: MutableInteractionSource, rest: Dp, pressed: Dp): RoundedCornerShape {
    val down by source.collectIsPressedAsState()
    val corner by animateDpAsState(if (down) pressed else rest, Motion.spatialFast(), label = "corner")
    return RoundedCornerShape(corner.coerceAtLeast(0.dp))
}

/** The floating toolbar: a rounded bar over the content with its actions side by side. */
@Composable
fun FloatingToolbar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val t = LocalLab.current
    Row(
        modifier.shadow(10.dp, RoundedCornerShape(36.dp)).clip(RoundedCornerShape(36.dp)).background(t.card).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One action of a toolbar: an icon over a small label, on a shape that morphs when pressed. */
@Composable
fun ToolButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val t = LocalLab.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val grow by animateFloatAsState(if (down) 1.08f else 1f, Motion.spatialFast(), label = "grow")
    val color = when {
        filled -> t.onAccent
        danger -> t.danger
        else -> t.text
    }
    Column(
        modifier.width(58.dp).graphicsLayer {
            scaleX = grow
            scaleY = grow
        }.alpha(if (enabled) 1f else 0.35f).clip(pressShape(source, 26.dp, 14.dp))
            .background(if (filled) t.accent else t.card)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = color) }
        LabText(label, size = 11, color = color, weight = FontWeight.Medium, lines = 1)
    }
}
