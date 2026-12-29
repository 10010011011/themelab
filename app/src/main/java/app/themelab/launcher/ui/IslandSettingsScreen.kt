package app.themelab.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.island.AnchorMode
import app.themelab.launcher.island.AppRule
import app.themelab.launcher.island.AppRules
import app.themelab.launcher.island.ClockDumps
import app.themelab.launcher.island.HeadsUpGuard
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandSamples
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandTheme
import app.themelab.launcher.island.Side
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class IslandPage(val title: String) {
    MAIN("Dynamic Island"), SHOWS("What it shows"), APPS("App rules"), PLACE("Position and size"), CARD("Opened island size"), HELP("Something missing?"),
}

@Composable
fun IslandSettingsScreen(onClose: () -> Unit, onPermissions: () -> Unit) {
    val s by IslandHub.settings.collectAsState()
    var page by remember { mutableStateOf(IslandPage.MAIN) }
    val given = rememberPermissions()
    fun change(transform: (IslandSettings) -> IslandSettings) = IslandHub.updateSettings(transform)

    // The placement guide never stays on after the screen is closed.
    DisposableEffect(Unit) { onDispose { IslandHub.setCalibrating(false) } }
    BackHandler(enabled = page != IslandPage.MAIN) { page = IslandPage.MAIN }
    LabPage(page.title, onDone = onClose, onBack = if (page == IslandPage.MAIN) null else ({ page = IslandPage.MAIN }), scroll = page != IslandPage.APPS) {
        when (page) {
            IslandPage.MAIN -> Main(s, given, ::change, onPermissions) { page = it }
            IslandPage.SHOWS -> Shows(s, given, ::change, onPermissions)
            IslandPage.APPS -> Rules(s)
            IslandPage.PLACE -> Place(s, Perm.ACCESSIBILITY in given, ::change)
            IslandPage.CARD -> CardSize(s, ::change)
            IslandPage.HELP -> Help()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Main(
    s: IslandSettings,
    given: Set<Perm>,
    change: ((IslandSettings) -> IslandSettings) -> Unit,
    onPermissions: () -> Unit,
    onPage: (IslandPage) -> Unit,
) {
    val context = LocalContext.current
    Group {
        SwitchRow("Show the island", s.enabled) { v -> change { it.copy(enabled = v) } }
        StatusRow(
            "Accessibility service", "Draws the island and supports optional Recents gestures.",
            good = Perm.ACCESSIBILITY in given, state = if (Perm.ACCESSIBILITY in given) "On" else "Off",
            action = if (Perm.ACCESSIBILITY in given) null else "Turn on", onAction = onPermissions,
        )
        StatusRow(
            "Notification access", "Brings music, timers, calls and messages. Nothing is stored or sent.",
            good = Perm.NOTIFICATIONS in given, state = if (Perm.NOTIFICATIONS in given) "On" else "Off",
            action = if (Perm.NOTIFICATIONS in given) null else "Turn on", onAction = onPermissions,
        )
    }
    Heading("Island style")
    IslandStylePreview(s)
    Group {
        ChoiceRow(null, IslandTheme.entries.map { it.label to it }, s.islandTheme) { style ->
            change { it.copy(islandTheme = style, glassyIsland = style == IslandTheme.GLASS, islandAccent = 0) }
        }
        AccentPicker("Island accent", s.islandAccent, "Default") { color -> change { it.copy(islandAccent = color) } }
        SwitchRow("Glass finish", s.glassyIsland, "A translucent surface with a light rim. Off during calibration.") { v -> change { it.copy(glassyIsland = v) } }
        SwitchRow("Album art in the pill", s.mediaArt, "Use a music note instead when switched off.") { v -> change { it.copy(mediaArt = v) } }
        ChoiceRow("Second activity", listOf("Auto" to Side.AUTO, "Left" to Side.LEFT, "Right" to Side.RIGHT), s.bubbleSide,
            "The bubble avoids your camera when a side has too little space.") { v -> change { it.copy(bubbleSide = v) } }
        StepRow("Alert duration", "${s.alertMs / 1000f} s",
            { change { it.copy(alertMs = (it.alertMs - 250).coerceAtLeast(1500)) } },
            { change { it.copy(alertMs = (it.alertMs + 250).coerceAtMost(8000)) } })
    }
    Group {
        NavRow("What it shows", "Music, calls, timers, calendar, privacy dots", UiIcons.Island) { onPage(IslandPage.SHOWS) }
        NavRow("App rules", "Priority, silent or never, for each app", UiIcons.Apps) { onPage(IslandPage.APPS) }
        NavRow("Position and size", "Line it up with your camera", UiIcons.Resize) { onPage(IslandPage.PLACE) }
        NavRow("Opened island size", "Width, height and corners of the open card", UiIcons.Tune) { onPage(IslandPage.CARD) }
        NavRow("Something missing?", "What was shown or skipped, and why", UiIcons.Info) { onPage(IslandPage.HELP) }
    }
    Group {
        SwitchRow("Long pill for live activities", s.wideLive, "Music, timers, calls and alerts. Turn off if it hides status icons.") { v ->
            change { it.copy(wideLive = v) }
        }
        SwitchRow("Keep a pill when nothing is on", s.idlePill) { v -> change { it.copy(idlePill = v) } }
        SwitchRow("Date and battery on it", s.idleInfo, enabled = s.idlePill) { v -> change { it.copy(idleInfo = v) } }
        SwitchRow("Hide in full-screen apps", s.hideFullscreen, "Games and videos that hide the status bar.") { v -> change { it.copy(hideFullscreen = v) } }
        SwitchRow("Haptics", s.haptics) { v -> change { it.copy(haptics = v) } }
        SwitchRow("Tap beside recent apps to go home", s.recentsTapHome,
            "Checks the layout of supported system launchers for empty space. Requires ThemeLab as home and accessibility access.") { v ->
            change { it.copy(recentsTapHome = v) }
        }
    }
    Heading("Focus timer")
    NativeWidget("session", Modifier.fillMaxWidth().height(98.dp))
    Note("Tap the duration to change it before you start. Add Focus timer from Widgets to control it from home.")
    Heading("Try it")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Message" to "message", "Call" to "call", "Timer" to "timer", "Navigation" to "navigation").forEach { (label, id) ->
            LabButton(label) { IslandSamples.post(id) }
        }
        LabButton("Marker") { IslandHub.indicatorPreview(context.packageName) }
    }
    Group { SwitchRow("Demo activities", s.demo, "A timer and a music player that stay, to tune the island with.") { v -> change { it.copy(demo = v) } } }
    Note("Tap the pill to open it, tap the open card to go to the app, and tap beside it to close it. Swipe up to hide it; the small dot brings it back. With one music player, swipe sideways to skip tracks.")
}

@Composable
private fun Shows(s: IslandSettings, given: Set<Perm>, change: ((IslandSettings) -> IslandSettings) -> Unit, onPermissions: () -> Unit) {
    if (Perm.NOTIFICATIONS !in given) {
        Group { NavRow("Notification access is off", "The first group needs it", UiIcons.Shield, onClick = onPermissions) }
    }
    Heading("From your apps")
    Group {
        SwitchRow("Music and video", s.showMedia) { v -> change { it.copy(showMedia = v) } }
        SwitchRow("Calls", s.showCalls) { v -> change { it.copy(showCalls = v) } }
        SwitchRow("Timers and alarms", s.showTimers) { v -> change { it.copy(showTimers = v) } }
        SwitchRow("Navigation and live updates", s.showLive) { v -> change { it.copy(showLive = v) } }
        SwitchRow("Messages", s.showMessages) { v -> change { it.copy(showMessages = v) } }
        SwitchRow("Messages pop up", s.popMessages, "Off: they only count in the marker, unless the app has priority.", enabled = s.showMessages) { v ->
            change { it.copy(popMessages = v) }
        }
        SwitchRow("Reply from the island", s.reply, "Quick answers and a text field right from a message.", enabled = s.showMessages) { v -> change { it.copy(reply = v) } }
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val shizuku by ShizukuBridge.state.collectAsState()
        val direct = remember(shizuku) { HeadsUpGuard.canWriteDirectly(ctx) }
        val canHide = direct || shizuku == ShizukuState.READY
        SwitchRow(
            "Hide duplicate system pop-up",
            s.suppressHeadsUp,
            when {
                canHide -> "Hides Android's floating pop-up while the island is on. Notifications stay in the shade."
                else -> "Needs one-time permission via Shizuku or adb (pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS)."
            },
        ) { v ->
            change { it.copy(suppressHeadsUp = v) }
            if (v && !direct && shizuku == ShizukuState.READY) {
                scope.launch(Dispatchers.IO) {
                    ShizukuBridge.run(ShizukuCommands.grant(ctx.packageName, android.Manifest.permission.WRITE_SECURE_SETTINGS))
                    withContext(Dispatchers.Main) {
                        HeadsUpGuard.sync(ctx, s.enabled, true, IslandHub.listenerConnected.value, false)
                    }
                }
            }
        }
        SwitchRow("Marker for other notifications", s.showIndicator, "Only how many wait, never their text.") { v -> change { it.copy(showIndicator = v) } }
        SwitchRow("Show their text too", s.showOther) { v -> change { it.copy(showOther = v) } }
        SwitchRow("Apps at work", s.showActive, "A quiet chip while an app works in the background.") { v -> change { it.copy(showActive = v) } }
        SwitchRow("Downloads and uploads", s.showProgress, "As a card with a progress bar.") { v -> change { it.copy(showProgress = v) } }
    }
    Heading("From the phone")
    Group {
        SwitchRow(
            "Calendar", s.showCalendar,
            if (Perm.CALENDAR in given) "Counts down from ten minutes before an event." else "Needs the calendar permission.",
        ) { v -> change { it.copy(showCalendar = v) }; if (v && Perm.CALENDAR !in given) onPermissions() }
        SwitchRow(
            "Connections", s.showConnections,
            if (Perm.NEARBY in given) "Wi-Fi, headphones and Bluetooth, with name and battery." else "Wi-Fi, headphones and Bluetooth. Allow Nearby devices to see names and battery.",
        ) { v -> change { it.copy(showConnections = v) } }
        SwitchRow("Keep connected devices", s.keepDevices, "Show earbuds and headphones until disconnected, with battery when available.") { v -> change { it.copy(keepDevices = v) } }
        SwitchRow("Keep charging status", s.keepCharging, "Show the changing battery level while plugged in.") { v -> change { it.copy(keepCharging = v) } }
        SwitchRow("Unlock indicator", s.showUnlock) { v -> change { it.copy(showUnlock = v) } }
        SwitchRow("Ringer alerts", s.showRinger, "Silent, vibrate and ring.") { v -> change { it.copy(showRinger = v) } }
        SwitchRow("Camera and microphone in use", s.showCamera, "A green or orange dot while any app uses them.") { v -> change { it.copy(showCamera = v) } }
        SwitchRow("Flashlight", s.showTorch, "Drag to dim on supported Android 13+ phones.") { v -> change { it.copy(showTorch = v) } }
        SwitchRow("Do Not Disturb, battery saver, aeroplane mode", s.showModes, "Stay on the island until turned off.") { v -> change { it.copy(showModes = v) } }
    }
}

/** One rule per app: Default (follows the switches), Priority, Silent or Ignored. */
@Composable
private fun Rules(s: IslandSettings) {
    val t = LocalLab.current
    val state by Lab.apps.state.collectAsState()
    val apps = remember(state.all) { state.all.distinctBy { it.pkg } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Note("Tap an app to change its rule. Default follows the switches. Priority always pops up, and its ongoing notifications become live cards. Silent never pops up. Ignored never shows.")
        }
        items(apps, key = { it.pkg }) { app ->
            val rule = AppRules.of(s, app.pkg)
            Row(
                Modifier.fillMaxWidth().clickable { IslandHub.updateSettings { st -> AppRules.set(st, app.pkg, AppRules.next(AppRules.of(st, app.pkg))) } }
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(app.icon, null, Modifier.size(38.dp))
                LabText(app.label, Modifier.weight(1f).padding(horizontal = 14.dp), size = 16, lines = 1)
                LabText(
                    rule.label, size = 14,
                    color = when (rule) {
                        AppRule.PRIORITY -> Color(0xFF64B5F6)
                        AppRule.SILENT -> t.warn
                        AppRule.IGNORED -> t.danger
                        AppRule.DEFAULT -> t.textDim
                    },
                )
            }
        }
        item { Box(Modifier.size(32.dp)) }
    }
}

@Composable
private fun Place(s: IslandSettings, serviceOn: Boolean, change: ((IslandSettings) -> IslandSettings) -> Unit) {
    val screen by IslandHub.screenInfo.collectAsState()
    val guide by IslandHub.calibrating.collectAsState()
    Group {
        NavRow("Open the editor", if (serviceOn) "Drag the island into place and set its size" else "Turn on the accessibility service first", UiIcons.Resize) {
            if (serviceOn) IslandHub.setEditing(true)
        }
        SwitchRow("Placement guide", guide, "Shows a light pill. The black camera hole should sit in its middle.") { IslandHub.setCalibrating(it) }
    }
    Group {
        StepRow("Horizontal offset", "${s.offsetX} dp", { change { it.copy(offsetX = (it.offsetX - 1).coerceAtLeast(-60)) } }) { change { it.copy(offsetX = (it.offsetX + 1).coerceAtMost(60)) } }
        StepRow("Vertical offset", "${s.offsetY} dp", { change { it.copy(offsetY = (it.offsetY - 1).coerceAtLeast(-60)) } }) { change { it.copy(offsetY = (it.offsetY + 1).coerceAtMost(60)) } }
        StepRow("Camera clearance", "${s.gap} dp", { change { it.copy(gap = (it.gap - 1).coerceAtLeast(0)) } }) { change { it.copy(gap = (it.gap + 1).coerceAtMost(24)) } }
        StepRow("Size", "${s.scale}%", { change { it.copy(scale = (it.scale - 5).coerceAtLeast(70)) } }) { change { it.copy(scale = (it.scale + 5).coerceAtMost(150)) } }
    }
    Group {
        ChoiceRow(
            "Camera position", listOf("Auto" to AnchorMode.AUTO, "Center" to AnchorMode.CENTER, "Left" to AnchorMode.LEFT, "Right" to AnchorMode.RIGHT), s.anchor,
        ) { v -> change { it.copy(anchor = v) } }
        ChoiceRow(
            "Camera shape", listOf("Smart" to false, "As reported" to true), s.rawCutout,
            "Smart corrects phones that report the camera as a tall box from the top edge.",
        ) { v -> change { it.copy(rawCutout = v) } }
    }
    Note(screen)
}

@Composable
private fun Help() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diag by IslandHub.diag.collectAsState()
    val connected by IslandHub.listenerConnected.collectAsState()
    val shizuku by ShizukuBridge.state.collectAsState()
    var said by remember { mutableStateOf("") }
    Note(if (connected) "The notification listener is connected." else "The notification listener is not connected. If notification access is on, switch it off and on again.")
    Column(Modifier.padding(vertical = 6.dp)) {
        LabButton("Copy a report") {
            said = "Working\u2026"
            scope.launch {
                // The dump says how the clock app builds its notifications. It needs Shizuku; without it the log alone still helps.
                val dump = withContext(Dispatchers.IO) { if (shizuku == ShizukuState.READY) ShizukuBridge.run(ShizukuCommands.dumpNotifications()).out else "" }
                val report = withContext(Dispatchers.Default) { ClockDumps.report(diag, dump) }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("ThemeLab report", report))
                said = "Copied. It holds the lines below" + if (dump.isNotEmpty()) " and the clock app's own notifications." else "."
            }
        }
        if (said.isNotEmpty()) Note(said)
    }
    Heading("Latest decisions")
    if (diag.isEmpty()) Note("Nothing yet. Every notification that is shown or skipped is listed here with the reason.")
    diag.forEach { LabText(it, Modifier.padding(horizontal = 4.dp, vertical = 3.dp), size = 13, color = LocalLab.current.textDim) }
}
