package app.themelab.launcher.system

/** Where the optional Shizuku link stands. */
enum class ShizukuState { NOT_INSTALLED, NOT_RUNNING, TOO_OLD, NEEDS_PERMISSION, DENIED, READY }

/** Pure parts of the Shizuku link: the state it is in, and the commands that are sent through it. */
object ShizukuStatus {
    const val PACKAGE = "moe.shizuku.privileged.api"

    fun of(installed: Boolean, running: Boolean, preV11: Boolean, granted: Boolean, denied: Boolean): ShizukuState = when {
        running && preV11 -> ShizukuState.TOO_OLD
        running && granted -> ShizukuState.READY
        running && denied -> ShizukuState.DENIED
        running -> ShizukuState.NEEDS_PERMISSION
        installed -> ShizukuState.NOT_RUNNING
        else -> ShizukuState.NOT_INSTALLED
    }

    fun describe(s: ShizukuState): String = when (s) {
        ShizukuState.NOT_INSTALLED -> "Shizuku is not installed. It is optional: it lets ThemeLab switch things on for you, and pause apps in Android itself."
        ShizukuState.NOT_RUNNING -> "Shizuku is installed but not running. Open it and start it (wireless debugging or root)."
        ShizukuState.TOO_OLD -> "The installed Shizuku is too old. Update it."
        ShizukuState.NEEDS_PERMISSION -> "Shizuku is running. Allow ThemeLab to use it."
        ShizukuState.DENIED -> "Shizuku refused ThemeLab. Allow it in the Shizuku app, under authorised apps."
        ShizukuState.READY -> "Shizuku is ready."
    }
}

/**
 * The only commands ThemeLab sends through Shizuku. Each is a fixed argument list (no shell, no quoting). The one thing
 * that varies is a package name, and only a string that is a valid package name gets into a command.
 */
object ShizukuCommands {
    private const val ACCESSIBILITY = "enabled_accessibility_services"
    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    private fun pkg(name: String): String? = name.takeIf { it.length < 256 && PACKAGE.matches(it) }

    fun getAccessibility() = listOf("settings", "get", "secure", ACCESSIBILITY)

    fun putAccessibility(value: String) = listOf("settings", "put", "secure", ACCESSIBILITY, value)

    fun accessibilityOn() = listOf("settings", "put", "secure", "accessibility_enabled", "1")

    fun allowListener(component: String) = listOf("cmd", "notification", "allow_listener", component)

    /** Hides or restores Android's floating heads-up notification pop-ups (notifications stay in the shade). */
    fun setHeadsUp(enabled: Boolean) = listOf("settings", "put", "global", "heads_up_notifications_enabled", if (enabled) "1" else "0")

    /** Lets the app keep running in the background (the island is often stopped by battery saving otherwise). */
    fun keepAlive(pkg: String) = listOf("cmd", "deviceidle", "whitelist", "+$pkg")

    /** Compiles the app's code ahead of time, so that it is not interpreted while it runs. */
    fun compile(own: String) = listOf("cmd", "package", "compile", "-m", "speed", "-f", own)

    /** The scheduled alarms, to read when a running timer ends. */
    fun dumpAlarms() = listOf("dumpsys", "alarm")

    /** The posted notifications, to report how the clock app builds its own. */
    fun dumpNotifications() = listOf("dumpsys", "notification", "--noredact")

    /** What Android's "Allow restricted settings" menu entry does (Android 13 and newer, sideloaded apps). */
    fun allowRestricted(own: String) = listOf("appops", "set", own, "ACCESS_RESTRICTED_SETTINGS", "allow")

    fun allowUsage(own: String) = listOf("appops", "set", own, "GET_USAGE_STATS", "allow")

    fun allowWidgets(own: String) = listOf("appwidget", "grantbind", "--package", own, "--user", "0")

    /** Gives a runtime permission that the manifest asks for. */
    fun grant(own: String, permission: String) = listOf("pm", "grant", own, permission)

    /** Null for anything that is not a package name. */
    fun suspend(target: String): List<String>? = pkg(target)?.let { listOf("pm", "suspend", "--user", "0", it) }

    fun unsuspend(target: String): List<String>? = pkg(target)?.let { listOf("pm", "unsuspend", "--user", "0", it) }

    /** Key 223 is "sleep": it turns the screen off and locks, and never turns it on. */
    fun lockScreen() = listOf("input", "keyevent", "223")

    fun openNotifications() = listOf("cmd", "statusbar", "expand-notifications")

    fun openQuickSettings() = listOf("cmd", "statusbar", "expand-settings")

    /** "pkg/.Class" and "pkg/pkg.Class" name the same component. */
    private fun full(component: String): String {
        val slash = component.indexOf('/')
        if (slash < 0) return component
        val pkg = component.substring(0, slash)
        val cls = component.substring(slash + 1)
        return pkg + "/" + if (cls.startsWith(".")) pkg + cls else cls
    }

    /** The value of enabled_accessibility_services with [component] in it and everything else kept. "null" means none. */
    fun mergeService(current: String, component: String): String {
        val list = current.trim()
            .takeUnless { it.isEmpty() || it == "null" }
            ?.split(':')?.map { it.trim() }?.filter { it.isNotEmpty() }
            .orEmpty()
        return if (list.any { full(it) == full(component) }) list.joinToString(":") else (list + component).joinToString(":")
    }
}
