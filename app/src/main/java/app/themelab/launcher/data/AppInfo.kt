package app.themelab.launcher.data

import android.content.ComponentName
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.graphics.ImageBitmap

data class AppInfo(
    val label: String,
    val component: ComponentName,
    val icon: ImageBitmap,
    val user: UserHandle = Process.myUserHandle(),
    /** Serial number of a second profile (work, clone, private space); null for the owner's own apps. */
    val profile: Long? = null,
    /** Part of the system image, so it cannot be uninstalled. */
    val system: Boolean = false,
    /** Android holds it suspended: Digital Wellbeing, a work policy or a strict pause. */
    val suspended: Boolean = false,
    /** ApplicationInfo.category, or -1. */
    val category: Int = -1,
) {
    val pkg: String get() = component.packageName
    val key: String get() = component.flattenToString() + (profile?.let { "@$it" } ?: "")
}

data class AppState(
    val all: List<AppInfo> = emptyList(),
    /** False until the first list has been read, so an empty list is never taken for "everything was uninstalled". */
    val loaded: Boolean = false,
)

/** One entry of an app's own long-press menu, such as "New chat" or "Search". */
data class AppShortcut(
    val id: String,
    val pkg: String,
    val label: String,
    val icon: ImageBitmap?,
    val user: UserHandle,
    val info: ShortcutInfo? = null,
)

/** A shortcut that is pinned to the home screen, as Android describes it now. */
data class PinnedShortcut(val label: String, val icon: ImageBitmap?, val enabled: Boolean)
