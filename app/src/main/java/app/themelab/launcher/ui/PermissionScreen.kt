package app.themelab.launcher.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.Lab
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.Permissions
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuState
import app.themelab.launcher.system.ShizukuStatus
import kotlinx.coroutines.delay

/** The permissions that are given right now, read again every second because they change in other screens. */
@Composable
fun rememberPermissions(): Set<Perm> {
    val context = LocalContext.current
    var given by remember { mutableStateOf(Perm.entries.filter { Permissions.has(context, it) }.toSet()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            ShizukuBridge.refresh()
            given = Perm.entries.filter { Permissions.has(context, it) }.toSet()
        }
    }
    return given
}

/** Every permission with its reason, its state and the one thing to do about it. */
@Composable
fun PermissionScreen(actions: HomeActions, onClose: () -> Unit) {
    val context = LocalContext.current
    val given = rememberPermissions()
    val shizuku by ShizukuBridge.state.collectAsState()
    var message by remember { mutableStateOf("") }
    LaunchedEffect(Perm.CALENDAR in given) { Lab.agenda.refresh() }

    LabPage("Permissions", onDone = onClose) {
        Note("The home screen works without any of these. Each one switches on what is written beside it, and can be taken back at any time.")
        Heading("Recommended")
        Group { Perm.entries.filter { it.main }.forEach { Row(it, it in given, actions) } }

        // Android 13 and newer keep these two from sideloaded apps until the user allows it in one well hidden place.
        if (Build.VERSION.SDK_INT >= 33 && (Perm.NOTIFICATIONS !in given || Perm.ACCESSIBILITY !in given)) {
            Group {
                StatusRow(
                    "\u201cRestricted setting\u201d?",
                    "Android blocks notification access and accessibility for apps that were not installed from a store. Try to switch it on once, then open App info, tap the three dots at the top right and choose Allow restricted settings.",
                    good = false, state = "If Android refuses", action = "Open App info",
                ) { runCatching { context.startActivity(Permissions.appDetails(context)) } }
            }
        }

        Heading("Optional")
        Group { Perm.entries.filter { !it.main && (it != Perm.WEATHER || WeatherSource.installed(context)) }.forEach { Row(it, it in given, actions) } }
        Note("Widgets need no switch here: Android asks the first time you add one of another app. Adding a backup file or a wallpaper opens Android's own picker, so no access to your files is needed.")

        Heading("Shizuku (optional)")
        Group {
            val (label, act) = when (shizuku) {
                ShizukuState.NOT_INSTALLED -> "Get Shizuku" to { ShizukuBridge.openShizuku(context) }
                ShizukuState.NEEDS_PERMISSION -> "Allow ThemeLab" to { ShizukuBridge.requestPermission() }
                ShizukuState.READY -> "Allow everything above" to {
                    message = "Working\u2026"
                    // Another app's permission cannot be given while that app is not there.
                    val names = Perm.runtimeNames.filter { it != WeatherSource.PERMISSION || WeatherSource.installed(context) }
                    ShizukuBridge.enableEverything(context, names) { message = it }
                }
                else -> "Open Shizuku" to { ShizukuBridge.openShizuku(context) }
            }
            StatusRow(
                "Shizuku", ShizukuStatus.describe(shizuku), good = shizuku == ShizukuState.READY,
                state = if (shizuku == ShizukuState.READY) "Ready" else "Off", action = label, onAction = act,
            )
        }
        if (message.isNotEmpty()) Note(message)
        Note("With Shizuku, ThemeLab can give itself the permissions above in one step, add widgets without the question, lock the screen, and pause apps in Android itself. Everything else works without it.")
    }
}

@Composable
private fun Row(p: Perm, on: Boolean, actions: HomeActions) {
    StatusRow(
        p.title, p.why, good = on, state = if (on) "On" else "Off",
        action = if (on) null else if (p.runtime != null || p == Perm.HOME) "Allow" else "Open settings",
    ) { actions.ask(p) }
}
