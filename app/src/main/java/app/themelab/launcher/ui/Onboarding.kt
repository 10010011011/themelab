package app.themelab.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Shown when ThemeLab is opened but is not the home app yet. */
@Composable
fun Onboarding(onSetDefault: () -> Unit, onOpenSettings: () -> Unit) {
    val t = LocalLab.current
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0B)).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(24.dp))
        LabText("ThemeLab", size = 40, weight = FontWeight.Light)
        LabText(
            "Make ThemeLab your home app. It replaces your current launcher, so the theme runs on the real home screen.",
            Modifier.padding(top = 12.dp), size = 16, color = t.textDim,
        )
        Spacer(Modifier.height(28.dp))
        Point(UiIcons.Touch, "Drag anything anywhere", "Icons, folders and widgets, across pages and into the dock.")
        Point(UiIcons.Widgets, "Every widget on your phone", "With previews, setup and resizing.")
        Point(UiIcons.Island, "Dynamic Island", "Music, timers, calls and more around the camera.")
        Spacer(Modifier.height(28.dp))
        LabButton("Set as home app", filled = true, modifier = Modifier.fillMaxWidth(), onClick = onSetDefault)
        Spacer(Modifier.height(10.dp))
        LabButton("Open home app settings", modifier = Modifier.fillMaxWidth(), onClick = onOpenSettings)
        LabText(
            "You can switch back any time in Settings, Apps, Default apps, Home app. No permission is needed to start.",
            Modifier.padding(top = 18.dp), size = 13, color = t.textDim,
        )
    }
}

@Composable
private fun Point(icon: ImageVector, title: String, text: String) {
    val t = LocalLab.current
    Row(Modifier.padding(vertical = 9.dp)) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(22.dp), tint = t.text)
        Column(Modifier.padding(start = 16.dp)) {
            LabText(title, size = 16)
            LabText(text, size = 14, color = t.textDim)
        }
    }
}
