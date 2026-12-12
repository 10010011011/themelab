package app.themelab.launcher.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.logic.AppSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val ICON_DP = 56f
private const val DOCK_SIZE = 4

/** Loads launchable apps off the main thread and keeps them current when packages change. */
class AppRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutableState = MutableStateFlow(AppState())
    private var receiver: BroadcastReceiver? = null

    val state: StateFlow<AppState> = mutableState.asStateFlow()

    fun start() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(appContext, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
        refresh()
    }

    fun stop() {
        receiver?.let { appContext.unregisterReceiver(it) }
        receiver = null
        scope.cancel()
    }

    fun refresh() {
        scope.launch { mutableState.value = load() }
    }

    private fun load(): AppState {
        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        val px = (appContext.resources.displayMetrics.density * ICON_DP).toInt().coerceAtLeast(96)

        val apps = resolved.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            runCatching {
                AppInfo(
                    label = ri.loadLabel(pm)?.toString() ?: ai.packageName,
                    component = ComponentName(ai.packageName, ai.name),
                    icon = ri.loadIcon(pm).toBitmap(px, px).asImageBitmap(),
                )
            }.getOrNull()
        }
        val all = AppSearch.sorted(apps) { it.label }
        return AppState(all = all, dock = pickDock(pm, all))
    }

    /** Phone, messages, browser, camera when present, then any apps to fill the dock. */
    private fun pickDock(pm: PackageManager, all: List<AppInfo>): List<AppInfo> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        val picked = LinkedHashMap<String, AppInfo>()
        for (intent in intents) {
            val pkg = resolvePackage(pm, intent) ?: continue
            val app = all.firstOrNull { it.component.packageName == pkg } ?: continue
            picked.putIfAbsent(app.key, app)
        }
        for (app in all) {
            if (picked.size >= DOCK_SIZE) break
            picked.putIfAbsent(app.key, app)
        }
        return picked.values.take(DOCK_SIZE)
    }

    private fun resolvePackage(pm: PackageManager, intent: Intent): String? {
        val ri = if (Build.VERSION.SDK_INT >= 33) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, 0)
        }
        val name = ri?.activityInfo?.packageName ?: return null
        // "android" is the system chooser, meaning no single default app.
        return if (name == "android") null else name
    }
}
