package app.themelab.launcher.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.logic.WidgetLinks
import app.themelab.launcher.logic.WidgetTarget

/** Theme-adaptive container used by extra widgets so every theme gets a native design variation. */
@Composable
fun ThemedCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val t = LocalLab.current
    val base = modifier.fillMaxSize().padding(t.gap)
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    when {
        t.manga -> Box(
            base.drawBehind {
                val drop = 4.dp.toPx()
                val rect = Path().apply { addRect(Rect(0f, 0f, size.width - drop, size.height - drop)) }
                translate(drop, drop) { drawPath(rect, Color(0xFF0B0B0B)) }
                drawPath(rect, Color.White)
                drawPath(rect, Color(0xFF0B0B0B), style = Stroke(2.5.dp.toPx()))
            }.then(clickable),
            contentAlignment = Alignment.Center,
            content = content,
        )
        t.pad -> Box(
            base.background(t.card).border(1.dp, t.border.takeIf { it.alpha > 0f } ?: t.textDim).then(clickable),
            contentAlignment = Alignment.Center,
            content = content,
        )
        else -> Box(
            base.then(t.surface(t.widgetShape, t.card.copy(alpha = if (t.glass) 0.67f else 0.92f))).then(clickable),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** High-contrast foreground text color for cards (e.g. dark ink on white manga panels). */
@Composable
fun themedInk(dim: Boolean = false): Color {
    val t = LocalLab.current
    return when {
        t.manga -> if (dim) Color(0xFF4A4A4A) else Color(0xFF0B0B0B)
        else -> if (dim) t.textDim else t.text
    }
}

/** Resolves installed package names lazily from Lab.apps without blocking composition. */
@Composable
fun rememberInstalledPkgs(): Set<String> {
    val appState by Lab.apps.state.collectAsState()
    return remember(appState.all) { appState.all.map { it.pkg }.toSet() }
}

/** Resolves the music app package this launcher's music widgets should follow (Sonora by default if installed). */
@Composable
fun rememberLinkedMusicPkg(): String? {
    val config = Lab.store.state.config
    val installed = rememberInstalledPkgs()
    return remember(config.widgetApps, installed) {
        WidgetLinks.musicPackage(config.widgetApps, installed)
    }
}

/** Active media session matching the user's linked music app (or any active media when set to Auto). */
@Composable
fun rememberLinkedMusic(): Pair<IslandActivity?, String?> {
    val pkg = rememberLinkedMusicPkg()
    val sessions by IslandHub.mediaSessions.collectAsState()
    val ui by IslandHub.ui.collectAsState()
    val picked = remember(sessions, ui.activities, pkg) {
        WidgetLinks.pickActivity(sessions, pkg)
            ?: if (pkg.isNullOrBlank()) ui.activities.firstOrNull { it.id == app.themelab.launcher.island.MediaLogic.ID } else null
    }
    return picked to pkg
}

fun appLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

/** Helpers to open linked apps cleanly with system fallbacks. */
object WidgetOpeners {
    private fun installedSet(context: Context): Set<String> =
        Lab.apps.state.value.all.map { it.pkg }.toSet()

    fun music(context: Context, links: HomeLinks, preferredPkg: String? = null) {
        val pkg = preferredPkg ?: WidgetLinks.musicPackage(Lab.store.state.config.widgetApps, installedSet(context))
        val launch = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
        if (launch != null) links.open(launch)
        else links.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
    }

    fun weather(context: Context, links: HomeLinks) {
        val configured = Lab.store.state.config.widgetApps[WidgetTarget.WEATHER.id]?.trim().orEmpty()
        if (configured.isNotEmpty()) {
            val intent = context.packageManager.getLaunchIntentForPackage(configured)
            if (intent != null) {
                links.open(intent)
                return
            }
        }
        // Default: Google Weather app -> Google app weather -> Breezy Weather -> weather web search.
        context.packageManager.getLaunchIntentForPackage("com.google.android.apps.weather")?.let {
            links.open(it)
            return
        }
        val googleVelour = Intent("android.intent.action.VIEW", Uri.parse("dynact://velour/weather/ProxyActivity"))
            .setPackage("com.google.android.googlequicksearchbox")
        if (googleVelour.resolveActivity(context.packageManager) != null) {
            links.open(googleVelour)
            return
        }
        context.packageManager.getLaunchIntentForPackage(WidgetLinks.BREEZY_PKG)?.let {
            links.open(it)
            return
        }
        links.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather")))
    }

    fun clock(context: Context, links: HomeLinks) {
        val pkg = WidgetLinks.resolvePkg(WidgetTarget.CLOCK, Lab.store.state.config.widgetApps, installedSet(context))
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
        links.open(intent ?: Intent(AlarmClock.ACTION_SHOW_ALARMS))
    }

    fun calendar(context: Context, links: HomeLinks, atMs: Long = System.currentTimeMillis()) {
        val pkg = WidgetLinks.resolvePkg(WidgetTarget.CALENDAR, Lab.store.state.config.widgetApps, installedSet(context))
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
        links.open(intent ?: calendarAt(atMs))
    }

    fun battery(context: Context, links: HomeLinks) {
        val pkg = WidgetLinks.resolvePkg(WidgetTarget.BATTERY, Lab.store.state.config.widgetApps, installedSet(context))
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
        links.open(intent ?: Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    }

    fun search(context: Context, links: HomeLinks, fallbackDrawer: () -> Unit) {
        val pkg = WidgetLinks.resolvePkg(WidgetTarget.SEARCH, Lab.store.state.config.widgetApps, installedSet(context))
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
        if (intent != null) links.open(intent) else fallbackDrawer()
    }
}
