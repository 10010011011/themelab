package app.themelab.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.island.AnchorMode
import app.themelab.launcher.island.AppRule
import app.themelab.launcher.island.AppRules
import app.themelab.launcher.island.IslandAccessibilityService
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandSamples
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuState
import app.themelab.launcher.system.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** True when the accessibility service that hosts the island is switched on in system settings. */
fun isIslandServiceEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val me = ComponentName(context, IslandAccessibilityService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

/** True when this app is allowed to read notifications (timers, messages, calls and music come through them). */
fun isNotificationAccessEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun openNotificationAccess(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@Composable
fun IslandSettingsScreen(onClose: () -> Unit, onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    val s by IslandHub.settings.collectAsState()
    val screen by IslandHub.screenInfo.collectAsState()
    val diag by IslandHub.diag.collectAsState()
    val connected by IslandHub.listenerConnected.collectAsState()
    val guide by IslandHub.calibrating.collectAsState()
    val shizuku by ShizukuBridge.state.collectAsState()
    var shizukuMessage by remember { mutableStateOf("") }
    val context = LocalContext.current
    var serviceOn by remember { mutableStateOf(isIslandServiceEnabled(context)) }
    var accessOn by remember { mutableStateOf(isNotificationAccessEnabled(context)) }
    var showApps by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        ShizukuBridge.init(context)
        while (true) {
            ShizukuBridge.refresh()
            serviceOn = isIslandServiceEnabled(context)
            accessOn = isNotificationAccessEnabled(context)
            delay(1000)
        }
    }
    // The placement guide never stays on after the screen is closed.
    DisposableEffect(Unit) { onDispose { IslandHub.setCalibrating(false) } }
    fun change(transform: (IslandSettings) -> IslandSettings) = IslandHub.updateSettings(transform)

    if (showApps) {
        IslandAppsScreen(onBack = { showApps = false })
        return
    }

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
        IHeading("Show the island")
        IChipRow(listOf("Island on" to true, "Island off" to false), s.enabled) { v -> change { it.copy(enabled = v) } }
        IHeading("Demo activities (a timer and a music player)")
        IChipRow(listOf("Demo on" to true, "Demo off" to false), s.demo) { v -> change { it.copy(demo = v) } }
        IHeading("Preview")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IChip("Message", false) { IslandSamples.post("message") }
            IChip("Call", false) { IslandSamples.post("call") }
            IChip("Timer", false) { IslandSamples.post("timer") }
            IChip("Navigation", false) { IslandSamples.post("navigation") }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IChip("Notification marker", false) { IslandHub.indicatorPreview(context.packageName) }
        }

        IHeading("Notification access")
        Text(
            when {
                !accessOn -> "Notification access: off"
                connected -> "Notification access: on, connected"
                else -> "Notification access: on, connecting"
            },
            color = if (accessOn) Color(0xFF8BE28B) else Color(0xFFFFB74D),
            fontSize = 15.sp,
        )
        if (!accessOn) {
            Text(
                "Timers, messages, calls and music reach the island through notifications. Turn on ThemeLab Dynamic Island in notification access. The island only draws what a notification says; it does not store or send it. On Android 13 and newer you may first need App info > menu > Allow restricted settings.",
                color = Color(0xFFB0B0B0),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IChip("Open notification access", false) { openNotificationAccess(context) }
                IChip("App info", false, onOpenAppInfo)
            }
        }

        IHeading("Shizuku (optional)")
        Text(
            ShizukuStatus.describe(shizuku),
            color = if (shizuku == ShizukuState.READY) Color(0xFF8BE28B) else Color(0xFFB0B0B0),
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (shizuku) {
                ShizukuState.NOT_INSTALLED -> IChip("Get Shizuku", false) { ShizukuBridge.openShizuku(context) }
                ShizukuState.NOT_RUNNING, ShizukuState.TOO_OLD, ShizukuState.DENIED ->
                    IChip("Open Shizuku", false) { ShizukuBridge.openShizuku(context) }
                ShizukuState.NEEDS_PERMISSION -> IChip("Allow ThemeLab", true) { ShizukuBridge.requestPermission() }
                ShizukuState.READY -> IChip("Turn on island and notification access", true) {
                    shizukuMessage = "Working..."
                    ShizukuBridge.enableIsland(context) { shizukuMessage = it }
                }
            }
        }
        if (shizukuMessage.isNotEmpty()) {
            Text(shizukuMessage, color = Color(0xFFB0B0B0), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
        }

        IHeading("What the island shows")
        IToggleRow("Timers and stopwatches", s.showTimers) { v -> change { it.copy(showTimers = v) } }
        IToggleRow("Messages", s.showMessages) { v -> change { it.copy(showMessages = v) } }
        IToggleRow("Calls", s.showCalls) { v -> change { it.copy(showCalls = v) } }
        IToggleRow("Music and video", s.showMedia) { v -> change { it.copy(showMedia = v) } }
        IToggleRow("Navigation and live updates", s.showLive) { v -> change { it.copy(showLive = v) } }
        IToggleRow("Downloads and uploads", s.showProgress) { v -> change { it.copy(showProgress = v) } }
        IToggleRow("Marker for other notifications", s.showIndicator) { v -> change { it.copy(showIndicator = v) } }
        IToggleRow("Show the text of other notifications", s.showOther) { v -> change { it.copy(showOther = v) } }
        IToggleRow("Messages pop up", s.popMessages) { v -> change { it.copy(popMessages = v) } }
        IToggleRow("Quiet chip for apps working in the background", s.showActive) { v -> change { it.copy(showActive = v) } }
        IToggleRow("Wi-Fi, Bluetooth and headphone connections", s.showConnections) { v -> change { it.copy(showConnections = v) } }
        IToggleRow("Camera in use", s.showCamera) { v -> change { it.copy(showCamera = v) } }
        IHeading("Apps")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IChip("App rules (${s.liveApps.size} priority, ${s.silentApps.size} silent, ${s.blocked.size} ignored)", false) { showApps = true }
        }

        IHeading("Camera detection")
        Text(screen, color = Color(0xFFB0B0B0), fontSize = 13.sp, lineHeight = 18.sp)
        IHeading("Camera shape")
        IChipRow(listOf("Smart" to false, "As reported" to true), s.rawCutout) { v -> change { it.copy(rawCutout = v) } }
        Text(
            "Smart corrects phones that report the camera as a tall rectangle from the top edge. Try As reported if the pill sits wrong.",
            color = Color(0xFF8A8A8A),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
        IHeading("Camera position")
        IChipRow(
            listOf("Auto" to AnchorMode.AUTO, "Center" to AnchorMode.CENTER, "Left" to AnchorMode.LEFT, "Right" to AnchorMode.RIGHT),
            s.anchor,
        ) { v -> change { it.copy(anchor = v) } }
        IHeading("Edit position and size")
        if (serviceOn) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IChip("Open the editor", true) { IslandHub.setEditing(true) }
            }
            Text(
                "Freezes the screen. Drag anywhere to move the island, set its width and height with two sliders, and nudge it 1 dp at a time.",
                color = Color(0xFF8A8A8A),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            Text(
                "Turn on the accessibility service above to open the editor.",
                color = Color(0xFF8A8A8A),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        IHeading("Placement guide")
        IChipRow(listOf("Guide on" to true, "Guide off" to false), guide) { v -> IslandHub.setCalibrating(v) }
        Text(
            "Guide on shows a light pill. The black camera hole should sit in its middle. Use the offsets below to line it up.",
            color = Color(0xFF8A8A8A),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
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

        IHeading("Idle pill around the camera")
        IChipRow(listOf("Idle pill on" to true, "Idle pill off" to false), s.idlePill) { v -> change { it.copy(idlePill = v) } }
        IHeading("Haptics")
        IChipRow(listOf("Haptics on" to true, "Haptics off" to false), s.haptics) { v -> change { it.copy(haptics = v) } }

        IHeading("Recent decisions")
        if (diag.isEmpty()) {
            Text(
                "Nothing yet. Notifications the island shows or skips are listed here, with the reason.",
                color = Color(0xFF8A8A8A),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        } else {
            diag.forEach { line ->
                Text(line, color = Color(0xFFB0B0B0), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        Text(
            "Tap the pill to expand it, then tap the open card to open the app. Swipe up to hide it, tap the dot to bring it back. With one music player, swipe sideways to skip tracks. Tap outside an open card to close it.",
            color = Color(0xFF8A8A8A),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

private data class AppRow(val pkg: String, val label: String)

private fun loadApps(context: Context): List<AppRow> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .map { AppRow(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != context.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

/** One rule per app: Default (follows the switches), Priority, Silent or Ignored. */
@Composable
private fun IslandAppsScreen(onBack: () -> Unit) {
    val s by IslandHub.settings.collectAsState()
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppRow>>(emptyList()) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.Default) { loadApps(context) } }
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
            .background(Color(0xF2101010))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "App rules",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.weight(1f),
            )
            IChip("Back", true, onBack)
        }
        Text(
            "Tap an app to go through its rules. Default follows the switches. Priority always pops up, even for silent notifications, and its ongoing notifications become live cards. Silent never pops up: it only counts in the marker and shows as a quiet chip. Ignored never shows on the island.",
            color = Color(0xFFB0B0B0),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(apps, key = { it.pkg }) { app ->
                AppRuleRow(app, AppRules.of(s, app.pkg)) {
                    IslandHub.updateSettings { st -> AppRules.set(st, app.pkg, AppRules.next(AppRules.of(st, app.pkg))) }
                }
            }
        }
    }
}

@Composable
private fun AppRuleRow(app: AppRow, rule: AppRule, onClick: () -> Unit) {
    val context = LocalContext.current
    val icon = remember(app.pkg) {
        runCatching { context.packageManager.getApplicationIcon(app.pkg).toBitmap(72, 72).asImageBitmap() }.getOrNull()
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Spacer(Modifier.size(36.dp))
        }
        Text(
            app.label,
            color = Color.White,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(
            rule.label,
            color = when (rule) {
                AppRule.PRIORITY -> Color(0xFF64B5F6)
                AppRule.SILENT -> Color(0xFFFFD54F)
                AppRule.IGNORED -> Color(0xFFFF8A80)
                AppRule.DEFAULT -> Color(0xFF9A9A9A)
            },
            fontSize = 14.sp,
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
private fun IToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        IChip("On", value) { onChange(true) }
        Spacer(Modifier.width(6.dp))
        IChip("Off", !value) { onChange(false) }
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
