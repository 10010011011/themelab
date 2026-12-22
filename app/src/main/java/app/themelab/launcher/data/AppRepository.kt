package app.themelab.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.logic.Reconcile
import app.themelab.launcher.theme.IconFactory
import app.themelab.launcher.theme.IconPack
import app.themelab.launcher.theme.IconStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val ICON_DP = 60f

/**
 * Loads launchable apps of every profile off the main thread and keeps them current. It listens through LauncherApps
 * and not to package broadcasts: those also report an app as removed for a moment while it is being updated.
 */
class AppRepository(context: Context, private val iconStyle: () -> IconStyle) {

    private class Cached(val source: String, val style: IconStyle, val icon: ImageBitmap)

    private val app = context.applicationContext
    private val launcherApps = app.getSystemService(LauncherApps::class.java)
    private val users = app.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val mutableState = MutableStateFlow(AppState())
    private val shortcutTick = MutableStateFlow(0)
    private val icons = HashMap<String, Cached>()
    private var pack: Pair<String, IconPack?> = "" to null
    private var started = false

    val state: StateFlow<AppState> = mutableState.asStateFlow()

    /** Goes up when some app changed its shortcuts. */
    val shortcutChanges: StateFlow<Int> = shortcutTick.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = refresh()
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = refresh()
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<android.content.pm.ShortcutInfo>, user: UserHandle) {
            shortcutTick.value++
        }
    }

    fun start() {
        if (started) return
        started = true
        runCatching { launcherApps.registerCallback(callback, Handler(Looper.getMainLooper())) }
        // One reader and a conflated channel: a burst of changes leads to one more load, never to several at once.
        scope.launch { for (request in requests) runCatching { load() }.onSuccess { mutableState.value = it } }
        refresh()
    }

    fun refresh() {
        requests.trySend(Unit)
    }

    /**
     * Whether the app behind a key is on the phone at all, even when it cannot be started right now. Apps of a work
     * profile that is paused or still locked are not listed by Android, but they are not gone.
     */
    fun isInstalled(key: String): Boolean = runCatching {
        val serial = Reconcile.userOf(key)
        val user = if (serial.isEmpty()) Process.myUserHandle() else users.getUserForSerialNumber(serial.toLong()) ?: return false
        if (serial.isNotEmpty() && (users.isQuietModeEnabled(user) || !users.isUserUnlocked(user))) return true
        val info = launcherApps.getApplicationInfo(Reconcile.pkgOf(key), PackageManager.MATCH_UNINSTALLED_PACKAGES, user)
        info != null && info.flags and ApplicationInfo.FLAG_INSTALLED != 0 && info.enabled
    }.getOrDefault(false)

    private fun load(): AppState {
        val me = Process.myUserHandle()
        val density = app.resources.displayMetrics.density
        val px = (density * ICON_DP).toInt().coerceAtLeast(96)
        val style = iconStyle()
        if (pack.first != style.pack) pack = style.pack to IconPack.load(app, style.pack)

        val apps = users.userProfiles.flatMap { user ->
            val profile = if (user == me) null else users.getSerialNumberForUser(user)
            runCatching { launcherApps.getActivityList(null, user) }.getOrDefault(emptyList()).mapNotNull { a ->
                runCatching {
                    AppInfo(
                        label = a.label?.toString()?.ifBlank { null } ?: a.componentName.packageName,
                        component = a.componentName,
                        icon = icon(a, user, profile, style, px),
                        user = user,
                        profile = profile,
                        system = a.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                        suspended = a.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED != 0,
                        category = a.applicationInfo.category,
                    )
                }.getOrNull()
            }
        }
        icons.keys.retainAll(apps.map { it.key }.toSet())
        return AppState(AppSearch.sorted(apps) { it.label }, loaded = true)
    }

    private fun icon(a: LauncherActivityInfo, user: UserHandle, profile: Long?, style: IconStyle, px: Int): ImageBitmap {
        val key = a.componentName.flattenToString() + (profile?.let { "@$it" } ?: "")
        // The path of the APK changes with every update, so it tells when an icon has to be read again.
        val source = a.applicationInfo.sourceDir.orEmpty()
        icons[key]?.let { if (it.source == source && it.style == style) return it.icon }
        val dpi = app.resources.displayMetrics.densityDpi
        val fromPack = pack.second?.icon(a.componentName, dpi)
        val plain = fromPack?.toBitmap(px, px)
            ?: IconFactory.render(a.getIcon(dpi) ?: app.packageManager.defaultActivityIcon, style, px)
        val badged = if (profile == null) {
            plain
        } else {
            app.packageManager.getUserBadgedIcon(BitmapDrawable(app.resources, plain), user).toBitmap(px, px)
        }
        return badged.asImageBitmap().also { icons[key] = Cached(source, style, it) }
    }

    /** Phone, messages, browser and camera when present, then any apps, to fill a new dock. */
    fun defaultDock(all: List<AppInfo>, count: Int = 4): List<String> {
        val pm = app.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        val picked = LinkedHashSet<String>()
        for (intent in intents) {
            val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            // "android" is the system chooser, meaning no single default app.
            if (pkg == null || pkg == "android") continue
            all.firstOrNull { it.pkg == pkg && it.profile == null }?.let { picked += it.key }
        }
        all.filter { it.pkg != app.packageName }.forEach { if (picked.size < count) picked += it.key }
        return picked.take(count)
    }
}
