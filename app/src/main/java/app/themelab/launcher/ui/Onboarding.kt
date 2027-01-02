package app.themelab.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.R
import app.themelab.launcher.theme.ThemeLayout
import androidx.compose.foundation.layout.size

/** Shown when ThemeLab is opened but is not the home app yet. */
@Composable
fun Onboarding(onSetDefault: () -> Unit, onOpenSettings: () -> Unit) {
    val t = LocalLab.current
    val current = Lab.store.state.config.themeId
    val themes by Lab.themes.themes.collectAsState()
    var selected by remember { mutableStateOf(current) }
    val pack = themes.firstOrNull { it.id == selected } ?: themes.first()
    var withLayout by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(t.sheet).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(54.dp))
            }
            LabText("ThemeLab", size = 38, weight = FontWeight.Bold)
        }
        LabText(
            "Choose a look for your home screen. You can style the Dynamic Island separately.",
            Modifier.padding(top = 14.dp), size = 16, color = t.textDim,
        )
        Spacer(Modifier.height(14.dp))
        if (themes.size > 1) Note("Swipe to explore ${themes.size} themes")
        ThemeStrip(themes, selected) { selected = it }
        LabText(pack.name, size = 20, weight = FontWeight.SemiBold)
        LabText(if (pack.id == current) "Keep your current wallpaper and settings." else pack.about,
            Modifier.padding(top = 5.dp), size = 14, color = t.textDim)
        if (pack.home != null && pack.id != current) SwitchRow("Include widgets and grid", withLayout, "Your icons stay and move around them.") { withLayout = it }
        Spacer(Modifier.height(28.dp))
        LabButton("Set as home app", filled = true, modifier = Modifier.fillMaxWidth()) {
            if (pack.id != current) {
                Lab.store.updateWithUndo { home ->
                    val next = ThemeLayout.apply(home, pack, withLayout)
                    if (pack.wallpaper != null) next.copy(config = next.config.copy(wallpaper = pack.id)) else next
                }
                Lab.apps.refresh()
            }
            onSetDefault()
        }
        Spacer(Modifier.height(10.dp))
        LabButton("Open home app settings", modifier = Modifier.fillMaxWidth(), onClick = onOpenSettings)
        LabText(
            "No extra permissions are required. Long press the home screen to customise it. Switch back in Android Settings, Apps, Default apps, Home app.",
            Modifier.padding(top = 18.dp), size = 13, color = t.textDim,
        )
    }
}
