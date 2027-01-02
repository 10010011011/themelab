package app.themelab.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppState
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.logic.WeatherProvider
import app.themelab.launcher.logic.WidgetLinks
import app.themelab.launcher.logic.WidgetTarget
import app.themelab.launcher.system.Perm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Settings screen for linking apps to widgets (Sonora, Google Weather, etc.), weather API settings, and timed tasks options. */
@Composable
fun WidgetLinksScreen(
    store: HomeStore,
    appState: AppState,
    env: ItemEnv,
    actions: HomeActions,
    initialTarget: WidgetTarget? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = store.state.config
    val installed = remember(appState.all) { appState.all.map { it.pkg }.toSet() }
    val byPkg = remember(appState.all) { appState.all.distinctBy { it.pkg }.associateBy { it.pkg } }
    var picking by remember(initialTarget) { mutableStateOf(initialTarget) }
    var status by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf(WeatherSource.googleApiKey()) }
    var showKey by remember { mutableStateOf(false) }
    val timed by Lab.tasks.timed.collectAsState()

    if (picking != null) {
        val target = picking!!
        var query by remember { mutableStateOf("") }
        val list = remember(appState.all, query) {
            val unique = appState.all.distinctBy { it.pkg }
            AppSearch.filter(AppSearch.sorted(unique) { env.label(it) }, query) { env.label(it) }
        }
        LabPage("Link ${target.label}", onDone = onClose, onBack = { picking = null }, scroll = false) {
            LabField(query, "Search installed apps", { query = it }, Modifier.padding(bottom = 10.dp), icon = UiIcons.Search)
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Group {
                        NavRow(target.defaultNote, "Clear custom link and use automatic selection", UiIcons.Check) {
                            store.update { it.copy(config = it.config.copy(widgetApps = it.config.widgetApps - target.id)) }
                            picking = null
                        }
                    }
                }
                items(list, key = { it.pkg }) { app: AppInfo ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            store.update { it.copy(config = it.config.copy(widgetApps = it.config.widgetApps + (target.id to app.pkg))) }
                            picking = null
                        }.padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(app.icon, null, Modifier.size(36.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            LabText(env.label(app), size = 16, lines = 1)
                            LabText(app.pkg, size = 12, color = LocalLab.current.textDim, lines = 1)
                        }
                        if (config.widgetApps[target.id] == app.pkg) {
                            Icon(UiIcons.Check, "Selected", Modifier.size(20.dp), tint = LocalLab.current.accent)
                        }
                    }
                }
                item { Spacer(Modifier.height(28.dp)) }
            }
        }
        return
    }

    LabPage("Widget & app links", onDone = onClose, onBack = onClose) {
        Heading("Linked apps")
        Group {
            WidgetTarget.entries.forEach { target ->
                val resolved = WidgetLinks.resolvePkg(target, config.widgetApps, installed)
                val explicit = config.widgetApps[target.id]?.takeIf { it.isNotBlank() }
                val value = when {
                    explicit != null -> byPkg[explicit]?.let { env.label(it) } ?: explicit
                    resolved != null -> "Auto: " + (byPkg[resolved]?.let { env.label(it) } ?: appLabel(context, resolved))
                    else -> "Auto"
                }
                NavRow(target.label, target.about, value = value) { picking = target }
            }
        }
        Note("Music widgets default to Sonora when installed, and weather widgets default to Google Weather. Existing theme widget designs stay unchanged.")

        Heading("Weather data")
        Group {
            ChoiceRow(
                "Source",
                WeatherProvider.entries.map { it.label to it.id },
                config.weatherSource,
                "Auto uses Google Weather API if you enter a key below, then Open-Meteo (free, no key), then Breezy Weather.",
            ) { v ->
                store.update { it.copy(config = it.config.copy(weatherSource = v)) }
                WeatherSource.markStale()
            }
            var coords by remember(config.skyPlace) { mutableStateOf(config.skyPlace) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabText("Location coordinates (optional)", size = 15)
                LabText("Leave blank to use approximate device location, or enter e.g. 28.61, 77.21.", size = 12, color = LocalLab.current.textDim)
                LabField(coords, "lat, lon", { coords = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabButton("Save coords") {
                        val trimmed = coords.trim()
                        val changed = trimmed != config.skyPlace.trim()
                        store.update { it.copy(config = it.config.copy(skyPlace = trimmed)) }
                        if (changed) WeatherSource.invalidate() else WeatherSource.markStale()
                        status = if (trimmed.isBlank()) "Using approximate device location." else "Saved location: $trimmed"
                    }
                    LabButton("Allow location") { actions.ask(Perm.LOCATION) }
                    LabButton("Refresh", filled = true) {
                        status = "Refreshing..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                WeatherSource.fetch(context, config.weatherSource, config.skyPlace, forceRefresh = true)
                            }
                            status = when (res) {
                                is WeatherSource.State.Ready -> if (res.stale) {
                                    "Offline or error — kept last reading (${res.report.source}): ${res.report.temp ?: "--"}° ${res.city}"
                                } else {
                                    "Updated (${res.report.source}): ${res.report.temp ?: "--"}° ${res.city}"
                                }
                                WeatherSource.State.NotAllowed -> "Allow location permission or enter lat, lon."
                                WeatherSource.State.NotInstalled -> "Breezy Weather is not installed."
                                WeatherSource.State.Empty -> "No weather data right now (offline or missing API key)."
                            }
                        }
                    }
                }
            }
        }
        if (status.isNotEmpty()) Note(status)
        Group {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabText("Google Weather API key (optional)", size = 15)
                LabText("Stored privately on this device only and never included in backups or theme exports.", size = 12, color = LocalLab.current.textDim)
                LabField(
                    if (showKey) apiKey else apiKey.map { '•' }.joinToString(""),
                    "Paste key for direct Google Weather API",
                    { if (showKey || it.isEmpty()) apiKey = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabButton(if (showKey) "Hide" else "Edit / show") { showKey = !showKey }
                    LabButton("Save key", filled = true) {
                        WeatherSource.setGoogleApiKey(apiKey)
                        status = if (apiKey.isBlank()) "Cleared Google API key (using Open-Meteo / Breezy)." else "Saved Google Weather API key."
                    }
                }
            }
        }

        Heading("Timed tasks & habits")
        Group {
            val locale = LocalConfiguration.current.locales[0]
            val boundary = LocalTime.of(timed.resetMin / 60, timed.resetMin % 60)
                .format(DateTimeFormatter.ofPattern("HH:mm", locale))
            StepRow(
                "Day boundary",
                boundary,
                onLess = { Lab.tasks.setResetMin(timed.resetMin - 60) },
                onMore = { Lab.tasks.setResetMin(timed.resetMin + 60) },
            )
            ChoiceRow(
                "History kept",
                listOf("7d" to 7, "30d" to 30, "90d" to 90, "180d" to 180, "365d" to 365),
                timed.keepDays,
            ) { Lab.tasks.setKeepDays(it) }
        }
    }
}
