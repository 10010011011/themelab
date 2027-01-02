package app.themelab.launcher.theme

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Finds the theme packs that ship with the app. Adding a theme means adding a folder to assets/themes:
 * nothing here, and no other code, has to change. See docs/THEMES.md.
 */
class ThemeRepository(context: Context) {
    private val app = context.applicationContext
    private val listFlow = MutableStateFlow(listOf(ThemeSpec.STOCK))
    private val problemFlow = MutableStateFlow<List<String>>(emptyList())

    val themes: StateFlow<List<ThemeSpec>> = listFlow.asStateFlow()

    /** Mistakes found in theme.json files, for whoever is making one. Shown in the theme screen. */
    val problems: StateFlow<List<String>> = problemFlow.asStateFlow()

    /** Reads every pack. Not for the main thread. */
    fun load() {
        val found = ArrayList<ThemeSpec>()
        val problems = ArrayList<String>()
        // Some asset managers list files but not nested directories. Probe the bundled IDs as well.
        val bundled = ThemeSpec.baseIds.drop(1)
        val folders = runCatching { app.assets.list(ROOT) }.getOrNull().orEmpty()
        for (name in (bundled + folders).distinct()) {
            val text = runCatching { app.assets.open("$ROOT/$name/theme.json").bufferedReader().use { it.readText() } }
                .onFailure { if (name in bundled) problems += "$name: ${it.message}" }.getOrNull() ?: continue
            val parsed = ThemeJson.parse(text, "$ROOT/$name")
            problems += parsed.problems.map { "$name: $it" }
            parsed.spec?.let { spec -> if (found.none { it.id == spec.id }) found += spec else problems += "$name: the id ${spec.id} is taken" }
        }
        problems.forEach { Log.w("ThemeLabThemes", it) }
        listFlow.value = listOf(ThemeSpec.STOCK) + found.sortedWith(compareBy<ThemeSpec> {
            ThemeSpec.baseIds.indexOf(it.id).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
        }.thenBy { it.name.lowercase() })
        problemFlow.value = problems
    }

    fun byId(id: String): ThemeSpec = listFlow.value.firstOrNull { it.id == id } ?: ThemeSpec.STOCK

    fun picture(spec: ThemeSpec, file: String?): ImageBitmap? = file?.let {
        runCatching { app.assets.open("${spec.dir}/$it").use { s -> BitmapFactory.decodeStream(s) }?.asImageBitmap() }.getOrNull()
    }

    fun font(spec: ThemeSpec): FontFamily = if (spec.type.monospace) FontFamily.Monospace else spec.type.font?.let {
        // The weights are asked for one by one, so that a variable font is not stuck at its lightest.
        runCatching {
            FontFamily(
                listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
                    Font(
                        "${spec.dir}/$it", app.assets, weight,
                        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
                    )
                },
            )
        }.getOrNull()
    } ?: FontFamily.Default

    /** Sets the theme's wallpaper. Not for the main thread. False when it has none or Android refuses. */
    fun applyWallpaper(spec: ThemeSpec): Boolean {
        val file = spec.wallpaper ?: return false
        return runCatching { app.assets.open("${spec.dir}/$file").use { WallpaperManager.getInstance(app).setStream(it) } }.isSuccess
    }

    private companion object {
        const val ROOT = "themes"
    }
}
