package app.themelab.launcher.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.themelab.launcher.theme.ThemeJson
import java.util.Locale

private val swatches = mapOf(
    "Iris" to 0xFF8361F5, "Blue" to 0xFF438CF7, "Turquoise" to 0xFF18BEAD, "Leaf" to 0xFF73C765,
    "Gold" to 0xFFFFB83E, "Coral" to 0xFFFF765D, "Rose" to 0xFFF068A6, "Graphite" to 0xFF424350,
)

@Composable
fun AccentPicker(label: String, value: Int, reset: String, choose: (Int) -> Unit) {
    val t = LocalLab.current
    var editing by remember { mutableStateOf(false) }
    var code by remember(value) { mutableStateOf(if (value == 0) "" else String.format(Locale.ROOT, "%06X", value and 0xFFFFFF)) }
    val parsed = if (code.length == 6) ThemeJson.color("#$code") else null
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(t.card).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LabText(label, Modifier.weight(1f))
            LabButton(if (editing) "Cancel" else "Hex") { editing = !editing }
        }
        if (editing) {
            fun submit() {
                if (parsed != null) { choose(parsed); editing = false }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    LabField(code, "RRGGBB", { text ->
                        code = text.trim().removePrefix("#").filter { it.digitToIntOrNull(16) != null }.take(6).uppercase(Locale.ROOT)
                    }, onSubmit = ::submit)
                }
                if (parsed != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(30.dp).background(Color(parsed), RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(8.dp))
                    LabButton("Set", filled = true, onClick = ::submit)
                }
            }
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LabButton(reset, value == 0) { choose(0) }
            val options = if (value != 0 && swatches.values.none { it.toInt() == value }) swatches + ("Custom" to value.toLong()) else swatches
            options.forEach { (name, number) ->
                val color = Color(number.toInt())
                val selected = value == number.toInt()
                val corner by animateDpAsState(if (selected) 12.dp else 23.dp, Motion.spatialFast(), label = "swatch")
                val shape = RoundedCornerShape(corner)
                Box(Modifier.size(46.dp).clip(shape).semantics { contentDescription = name }
                    .selectable(selected, role = Role.RadioButton) { choose(number.toInt()) }
                    .border(2.dp, if (selected) t.text else Color.Transparent, shape)
                    .padding(4.dp).background(color, RoundedCornerShape(corner - 4.dp)), contentAlignment = Alignment.Center) {
                    if (selected) LabText("\u2713", color = if (color.luminance() > .35f) Color.Black else Color.White)
                }
            }
        }
    }
}