package app.themelab.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.ShortcutRank
import app.themelab.launcher.logic.ShortcutRef
import app.themelab.launcher.logic.ShortcutRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The entries apps put in their own long-press menu: Search and Inbox for Reddit, New chat for Claude and so on.
 * Android shows them to the current home app only, so there are none until ThemeLab is the home app.
 */
class ShortcutRepository(context: Context) {
    private val app = context.applicationContext
    private val launcherApps = app.getSystemService(LauncherApps::class.java)
    private val users = app.getSystemService(UserManager::class.java)
    private val pinnedFlow = MutableStateFlow<Map<String, PinnedShortcut>>(emptyMap())

    /** What Android was last told to pin, by package and profile. */
    private val told = HashMap<Pair<String, Long>, Set<String>>()

    /** What the shortcuts on the home screen look like, by [ShortcutRef]. */
    val pinned: StateFlow<Map<String, PinnedShortcut>> = pinnedFlow.asStateFlow()

    fun allowed(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    private fun picture(info: ShortcutInfo): ImageBitmap? = runCatching {
        launcherApps.getShortcutIconDrawable(info, app.resources.displayMetrics.densityDpi)?.toBitmap(ICON_PX, ICON_PX)?.asImageBitmap()
    }.getOrNull()

    private fun query(user: UserHandle, build: ShortcutQuery.() -> Unit): List<ShortcutInfo> =
        if (!allowed()) emptyList() else runCatching { launcherApps.getShortcuts(ShortcutQuery().apply(build), user) }.getOrNull().orEmpty()

    private fun nameOf(info: ShortcutInfo): String = (info.shortLabel ?: info.longLabel ?: info.id).toString()

    suspend fun of(a: AppInfo): List<AppShortcut> = withContext(Dispatchers.IO) {
        val flags = ShortcutQuery.FLAG_MATCH_MANIFEST or ShortcutQuery.FLAG_MATCH_DYNAMIC
        val own = query(a.user) { setPackage(a.pkg).setActivity(a.component).setQueryFlags(flags) }
        // Some apps attach their shortcuts to another activity than the one with the icon.
        val all = own.ifEmpty { query(a.user) { setPackage(a.pkg).setQueryFlags(flags) } }.filter { it.isEnabled }
        val byId = all.associateBy { it.id }
        ShortcutRules.pick(all.map { ShortcutRank(it.id, it.isDeclaredInManifest, it.rank) }).mapNotNull { byId[it] }.map {
            AppShortcut(it.id, it.`package`, nameOf(it), picture(it), a.user, it)
        }
    }

    fun start(s: AppShortcut, from: Rect?, options: Bundle?): Boolean = runCatching {
        val info = s.info
        if (info != null) launcherApps.startShortcut(info, from, options) else launcherApps.startShortcut(s.pkg, s.id, from, options, s.user)
    }.isSuccess

    fun start(ref: ShortcutRef, from: Rect?, options: Bundle?): Boolean = runCatching {
        launcherApps.startShortcut(ref.pkg, ref.id, from, options, userOf(ref))
    }.isSuccess

    fun refOf(s: AppShortcut): ShortcutRef = ShortcutRef(s.pkg, s.id, serial(s.user))

    fun serial(user: UserHandle): Long = users.getSerialNumberForUser(user)

    private fun userOf(ref: ShortcutRef): UserHandle = users.getUserForSerialNumber(ref.user) ?: Process.myUserHandle()

    /**
     * Tells Android which shortcuts are on the home screen and reads how they look now. Android replaces the whole list
     * of a package each time, so it always gets the complete one; [dropped] are packages whose last shortcut went away.
     *
     * Android answers every pin with "the shortcuts changed", which is also when this is called. So it only pins when
     * the list is another one than before; without that the two would call each other for ever.
     */
    suspend fun syncPins(state: HomeState, dropped: Set<String> = emptySet()) = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext
        val refs = (state.items + state.dock.orEmpty()).filter { it.kind == ItemKind.SHORTCUT }.mapNotNull { ShortcutRef.decode(it.ref) }
        val looks = HashMap<String, PinnedShortcut>()
        for ((owner, group) in refs.groupBy { it.pkg to it.user }) {
            val user = userOf(group.first())
            val ids = group.map { it.id }.distinct()
            if (told[owner] != ids.toSet()) {
                told[owner] = ids.toSet()
                runCatching { launcherApps.pinShortcuts(owner.first, ids, user) }
            }
            val found = query(user) { setPackage(owner.first).setShortcutIds(ids).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED) }.associateBy { it.id }
            for (ref in group) {
                val info = found[ref.id] ?: continue
                looks[ref.encode()] = PinnedShortcut(nameOf(info), picture(info), info.isEnabled)
            }
        }
        for (pkg in dropped - refs.map { it.pkg }.toSet()) {
            told.keys.removeAll { it.first == pkg }
            runCatching { launcherApps.pinShortcuts(pkg, emptyList(), Process.myUserHandle()) }
        }
        pinnedFlow.value = looks
    }

    private companion object {
        const val ICON_PX = 144
    }
}
