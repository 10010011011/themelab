package app.themelab.launcher.island

/** Narrow package gate first. Never use class names from arbitrary third-party applications. */
object RecentsMatch {
    private val packages = setOf(
        "com.google.android.apps.nexuslauncher", "com.android.launcher3", "com.android.systemui",
        "com.sec.android.app.launcher", "com.miui.home", "com.oppo.launcher", "com.coloros.launcher",
        "com.android.launcher", "net.oneplus.launcher", "com.nothing.launcher", "com.motorola.launcher3",
        "com.huawei.android.launcher", "com.bbk.launcher2", "com.transsion.XOSLauncher",
    )
    private val aliases = setOf("com.oneplus.launcher", "com.oplus.launcher", "com.mi.android.globallauncher",
        "com.vivo.launcher", "com.transsion.hilauncher")
    val cards = setOf("recent_task_view", "task_view", "snapshot")
    private val hints = cards + setOf(
        "overview_panel", "recents_view", "recents_container", "clear_all", "clear_all_button",
        "btn_clear_all", "overview_actions_view", "handy_mode_recents_view",
    )
    private val RECENTS_CLASS_HINT = Regex("recent(?:s|tasks?|apps?)|overview|taskswitcher|multitasking", RegexOption.IGNORE_CASE)
    private val SETTINGS_CLASS_HINT = Regex("settings?|dialog|preference|popup|notification(?:shade|panel)|statusbar", RegexOption.IGNORE_CASE)

    fun candidate(pkg: String, configured: String?) = pkg.isNotEmpty() && (pkg == configured || pkg in packages || pkg in aliases)
    fun excluded(classes: String) = SETTINGS_CLASS_HINT.containsMatchIn(classes)

    fun matches(classes: String, ids: Set<String>, launcher: Boolean = false): Boolean {
        if (excluded(classes)) return false
        // A clear-all control alone can be the notification shade, even inside SystemUI.
        val useful = ids.intersect(hints)
        return RECENTS_CLASS_HINT.containsMatchIn(classes) || useful.any { launcher || !it.contains("clear_all") }
    }
}