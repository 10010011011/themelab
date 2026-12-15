package app.themelab.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.island.AnchorMode
import app.themelab.launcher.island.IslandAccessibilityService
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandSettings
import kotlinx.coroutines.delay

/** True when the accessibility service that hosts the island is switched on in system settings. */
fun isIslandServiceEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val me = ComponentName(context, IslandAccessibilityService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

@Composable
fun IslandSettingsScreen(onClose: () -> Unit, onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    val s by IslandHub.settings.collectAsState()
    val screen by IslandHub.screenInfo.collectAsState()
    val context = LocalContext.current
    var serviceOn by remember { mutableStateOf(isIslandServiceEnabled(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            serviceOn = isIslandServiceEnabled(context)
            delay(1000)
        }
    }
    fun change(transform: (IslandSettings) -> IslandSettings) = IslandHub.updateSettings(transform)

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
                "Dynamic Island",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.weight(1f),
            )
            IChip("Done", true, onClose)
        }
        IHeading("Accessibility service")
        Text(
            if (serviceOn) "Accessibility service: on" else "Accessibility service: off",
            color = if (serviceOn) Color(0xFF8BE28B) else Color(0xFFFFB74D),
            fontSize = 15.sp,
        )
        if (!serviceOn) {
            Text(
                "The island is drawn by an accessibility service. It cannot read your screen. Turn on ThemeLab Dynamic Island there. On Android 13 and newer you may first need App info > menu > Allow restricted settings.",
                color = Color(0xFFB0B0B0),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IChip("Open accessibility settings", false, onOpenAccessibility)
                IChip("App info", false, onOpenAppInfo)
            }
        }
        IHeading("Camera detection")
        Text(screen, color = Color(0xFFB0B0B0), fontSize = 13.sp, lineHeight = 18.sp)
        IHeading("Show the island")
        IChipRow(listOf("Island on" to true, "Island off" to false), s.enabled) { v -> change { it.copy(enabled = v) } }
        IHeading("Idle pill around the camera")
        IChipRow(listOf("Idle pill on" to true, "Idle pill off" to false), s.idlePill) { v -> change { it.copy(idlePill = v) } }
        IHeading("Demo activities (a timer and a music player)")
        IChipRow(listOf("Demo on" to true, "Demo off" to false), s.demo) { v -> change { it.copy(demo = v) } }
        IHeading("Haptics")
        IChipRow(listOf("Haptics on" to true, "Haptics off" to false), s.haptics) { v -> change { it.copy(haptics = v) } }
        IHeading("Camera position")
        IChipRow(
            listOf("Auto" to AnchorMode.AUTO, "Center" to AnchorMode.CENTER, "Left" to AnchorMode.LEFT, "Right" to AnchorMode.RIGHT),
            s.anchor,
        ) { v -> change { it.copy(anchor = v) } }
        IStepper("Horizontal offset", s.offsetX, " dp", { change { it.copy(offsetX = (it.offsetX - 1).coerceAtLeast(-60)) } }) {
            change { it.copy(offsetX = (it.offsetX + 1).coerceAtMost(60)) }
        }
        IStepper("Vertical offset", s.offsetY, " dp", { change { it.copy(offsetY = (it.offsetY - 1).coerceAtLeast(-60)) } }) {
            change { it.copy(offsetY = (it.offsetY + 1).coerceAtMost(60)) }
        }
        IStepper("Camera clearance", s.gap, " dp", { change { it.copy(gap = (it.gap - 1).coerceAtLeast(0)) } }) {
            change { it.copy(gap = (it.gap + 1).coerceAtMost(24)) }
        }
        IStepper("Size", s.scale, "%", { change { it.copy(scale = (it.scale - 5).coerceAtLeast(70)) } }) {
            change { it.copy(scale = (it.scale + 5).coerceAtMost(150)) }
        }
        Text(
            "Tap the pill to open the app. Long-press it to expand. Swipe up or sideways to hide it, tap the dot to bring it back.",
            color = Color(0xFF8A8A8A),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

@Composable
private fun IHeading(title: String) {
    Text(title, color = Color(0xFF9A9A9A), fontSize = 13.sp, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
}

@Composable
private fun <T> IChipRow(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) -> IChip(label, value == selected) { onSelect(value) } }
    }
}

@Composable
private fun IChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 15.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color.White else Color(0x33FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun IStepper(label: String, value: Int, suffix: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        IChip("-", false, onMinus)
        Text("$value$suffix", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.width(72.dp))
        IChip("+", false, onPlus)
    }
}
