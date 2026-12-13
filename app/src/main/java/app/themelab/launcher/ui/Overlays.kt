package app.themelab.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.logic.DrawerStyle
import app.themelab.launcher.logic.HomeConfig

/** Small centered menu with a scrim. Tapping outside dismisses it. */
@Composable
fun ContextMenu(title: String, entries: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(260.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1B1B1B))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = 8.dp),
        ) {
            Text(
                title,
                color = Color(0xFF9A9A9A),
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            entries.forEach { (label, action) ->
                Text(
                    label,
                    color = Color.White,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { action() }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
fun HomeSettings(config: HomeConfig, onChange: (HomeConfig) -> Unit, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
            .background(Color(0xF2101010))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Home settings",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Done",
                color = Color.Black,
                fontSize = 16.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
        Section("Columns")
        ChipRow(listOf("3" to 3, "4" to 4, "5" to 5), config.cols) { onChange(config.copy(cols = it)) }
        Section("Rows")
        ChipRow(listOf("5" to 5, "6" to 6, "7" to 7), config.rows) { onChange(config.copy(rows = it)) }
        Section("App labels")
        ChipRow(listOf("Show" to true, "Hide" to false), config.showLabels) { onChange(config.copy(showLabels = it)) }
        Section("App drawer")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Swipe-up drawer", config.drawer == DrawerStyle.SWIPE_UP) {
                onChange(config.copy(drawer = DrawerStyle.SWIPE_UP))
            }
            Chip("Side tray", config.drawer == DrawerStyle.SIDE_TRAY) {
                onChange(config.copy(drawer = DrawerStyle.SIDE_TRAY))
            }
            Chip("No drawer (all apps on home)", config.drawer == DrawerStyle.NONE) {
                onChange(config.copy(drawer = DrawerStyle.NONE))
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        color = Color(0xFF9A9A9A),
        fontSize = 13.sp,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun <T> ChipRow(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) -> Chip(label, value == selected) { onSelect(value) } }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 15.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color.White else Color(0x33FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}
