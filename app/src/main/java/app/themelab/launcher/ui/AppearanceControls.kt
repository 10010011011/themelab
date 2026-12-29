package app.themelab.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.themelab.launcher.Lab
import android.widget.Toast
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.logic.Appearance
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.TimeFormat
import app.themelab.launcher.logic.DateStyle
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeInk
import app.themelab.launcher.wallpaper.ThemeWallpaper
import app.themelab.launcher.theme.GradientPalettes
import app.themelab.launcher.theme.StudioPreset
import app.themelab.launcher.theme.ThemeSpec
import app.themelab.launcher.theme.WallpaperFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Adjust(title: String, value: Int, range: IntRange, step: Int, unit: String, onChange: (Int) -> Unit) {
    StepRow(title, "$value$unit", { onChange((value - step).coerceIn(range)) }, { onChange((value + step).coerceIn(range)) })
}

@Composable
fun AppearanceControls(c: HomeConfig, themes: List<ThemeSpec>, set: ((HomeConfig) -> HomeConfig) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    LaunchedEffect(note) {
        if (note.isNotEmpty()) {
            Toast.makeText(context, note, Toast.LENGTH_LONG).show()
            note = ""
        }
    }
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            reading = true
            val id = withContext(Dispatchers.IO) {
                runCatching { WallpaperFiles.save(context, WallpaperFiles.read(context, uri)) }.getOrNull()
            }
            if (id != null) set { it.copy(wallpaper = id) }
            note = if (id != null) "Now on your home screen." else "Cannot open this image. Choose a file up to 12 MB."
            reading = false
        }
    }
    val preset = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            reading = true
            val before = IslandHub.settings.value
            val selected = withContext(Dispatchers.IO) {
                runCatching {
                    val json = WallpaperFiles.read(context, uri, 17 * 1024 * 1024).decodeToString()
                    val parsed = requireNotNull(StudioPreset.decode(json, c, before))
                    if (parsed.image != null) parsed.copy(device = parsed.device.copy(wallpaper = WallpaperFiles.embedded(context, parsed.image))) else parsed
                }.getOrNull()
            }
            if (selected == null) note = "Can't read this theme. Select a ThemeLab Studio JSON file."
            else {
                set { selected.device }
                IslandHub.updateSettings { selected.island }
                note = "Applied ${Lab.themes.byId(selected.device.themeId).name} and ${selected.island.islandTheme.label} island."
            }
            reading = false
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val island = IslandHub.settings.value
        val pack = Lab.themes.byId(c.themeId)
        scope.launch {
            reading = true
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val json = StudioPreset.encode(c, island, pack, WallpaperFiles.dataUrl(context, c.wallpaper))
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(json) }
                }.isSuccess
            }
            reading = false
            note = if (success) "Theme exported" else "Cannot save. Check storage and use a JPEG, PNG, GIF or WebP wallpaper."
        }
    }
    Heading("ThemeLab Studio")
    Group {
        NavRow("Import Studio theme", "Apply a design without moving your apps or widgets.", UiIcons.Open) {
            if (!reading) runCatching { preset.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.onFailure { note = "No file picker found." }
        }
        val details = when {
            c.wallpaper.startsWith("wall-") -> "Includes a copy of your selected image. App lists and permissions stay private."
            c.wallpaper.isEmpty() -> "Uses the theme wallpaper instead of copying your system wallpaper."
            else -> "Save your device and island styles to a portable JSON file."
        }
        NavRow("Export Studio theme", details, UiIcons.Save) {
            if (!reading) runCatching { export.launch("ThemeLab-${c.themeId}.json") }.onFailure { note = "No file picker found." }
        }
    }
    if (reading) Note("Working with your theme file...")
    Heading("Appearance")
    Group {
        ChoiceRow(null, listOf("Light" to Appearance.LIGHT, "Dark" to Appearance.DARK, "Auto" to Appearance.AUTO), c.appearance) { a -> set { it.copy(appearance = a) } }
        SwitchRow("Material You colours", c.systemPalette, "Use Android's current system palette.") { on -> set { it.copy(systemPalette = on, accent = 0) } }
        if (!c.systemPalette) AccentPicker("Accent colour", c.accent, "Theme") { color -> set { it.copy(accent = color) } }
        ChoiceRow("Home text", listOf("Auto" to HomeInk.AUTO, "Light" to HomeInk.LIGHT, "Dark" to HomeInk.DARK), c.ink) { ink -> set { it.copy(ink = ink) } }
        if (c.dockBackground) Adjust("Dock opacity", c.dockOpacity, 10..100, 5, "%") { v -> set { it.copy(dockOpacity = v) } }
    }
    Heading("Clock and date")
    Group {
        ChoiceRow("Clock face", ClockFace.entries.map { it.label to it }, c.clockFace) { v -> set { it.copy(clockFace = v) } }
        ChoiceRow("Time format", TimeFormat.entries.map { it.label to it }, c.timeFormat) { v -> set { it.copy(timeFormat = v) } }
        ChoiceRow("Date", DateStyle.entries.map { it.label to it }, c.dateStyle) { v -> set { it.copy(dateStyle = v) } }
        Adjust("Clock size", c.clockScale, 70..120, 5, "%") { v -> set { it.copy(clockScale = v) } }
        if (c.clockFace.resolved(c.themeId) != ClockFace.DIAL) {
            ChoiceRow("Clock weight", listOf("Theme" to 0, "Fine" to 250, "Regular" to 440, "Bold" to 750), c.clockWeight) { v -> set { it.copy(clockWeight = v) } }
        }
    }
    Heading("Wallpaper")
    val choices = listOf("Android" to "") + themes.filter { it.wallpaper != null }.map { it.name to it.id } +
        StudioPreset.extraWalls.map { it.replaceFirstChar(Char::uppercaseChar) to it }
    WallpaperStrip(c, choices) { id -> set { it.copy(wallpaper = id) } }
    Heading("Live gradients")
    WallpaperStrip(c, GradientPalettes.all.map { it.label to GradientPalettes.PREFIX + it.id }) { id ->
        set { it.copy(wallpaper = id, wallpaperMotion = if (GradientPalettes.exists(it.wallpaper)) it.wallpaperMotion else true) }
    }
    Group {
        if (GradientPalettes.exists(c.wallpaper)) {
            SwitchRow("Drift", c.wallpaperMotion, "Move slowly and follow page swipes.") { v -> set { it.copy(wallpaperMotion = v) } }
            NavRow("Set as live wallpaper", "Preview in Android and choose where to use it. Lock screen support depends on your phone.", UiIcons.Wallpaper) {
                if (!ThemeWallpaper.preview(context, c)) note = "No live wallpaper picker was found on this phone."
            }
        }
        NavRow("Choose a photo or GIF", if (c.wallpaper.startsWith("wall-")) "Using your image" else "Animated on the home screen only. Up to 12 MB.", UiIcons.Palette) {
            if (!reading) runCatching { picture.launch(arrayOf("image/*")) }.onFailure { note = "No file picker found." }
        }
        Adjust("Dimming", c.wallpaperDim, 0..80, 5, "%") { v -> set { it.copy(wallpaperDim = v) } }
        if (c.wallpaper.isNotEmpty()) {
            if (!GradientPalettes.exists(c.wallpaper)) {
                Adjust("Blur", c.wallpaperBlur, 0..24, 2, " dp") { v -> set { it.copy(wallpaperBlur = v) } }
                SwitchRow("Parallax", c.wallpaperMotion, "Move with page swipes.") { v -> set { it.copy(wallpaperMotion = v) } }
            }
            Adjust("Saturation", c.wallpaperSaturation, 0..200, 10, "%") { v -> set { it.copy(wallpaperSaturation = v) } }
        }
        val pack = themes.find { it.id == c.wallpaper && it.wallpaper != null }
        if (pack != null) NavRow("Also set on Android", "Replace the system wallpaper with this image, without effects.") {
            scope.launch {
                val applied = withContext(Dispatchers.IO) { Lab.themes.applyWallpaper(pack) }
                note = if (applied) "System wallpaper set." else "Android did not allow a wallpaper change."
            }
        }
    }
}