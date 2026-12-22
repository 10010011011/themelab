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
        ShizukuState.NOT_INSTALLED -> "Shizuku is not installed. It is optional: it lets ThemeLab switch things on for you, and later change system settings for themes."
        ShizukuState.NOT_RUNNING -> "Shizuku is installed but not running. Open it and start it (wireless debugging or root)."
        ShizukuState.TOO_OLD -> "The installed Shizuku is too old. Update it."
        ShizukuState.NEEDS_PERMISSION -> "Shizuku is running. Allow ThemeLab to use it."
        ShizukuState.DENIED -> "Shizuku refused ThemeLab. Allow it in the Shizuku app, under authorised apps."
        ShizukuState.READY -> "Shizuku is ready."
    }
}

/**
 * The only commands ThemeLab sends through Shizuku. Each is a fixed argument list (no shell, no quoting), built from
 * ThemeLab's own component names, so nothing a user or another app types can reach a command.
 */
object ShizukuCommands {
    private const val ACCESSIBILITY = "enabled_accessibility_services"

    fun getAccessibility() = listOf("settings", "get", "secure", ACCESSIBILITY)

    fun putAccessibility(value: String) = listOf("settings", "put", "secure", ACCESSIBILITY, value)

    fun accessibilityOn() = listOf("settings", "put", "secure", "accessibility_enabled", "1")

    fun allowListener(component: String) = listOf("cmd", "notification", "allow_listener", component)

    /** Lets the app keep running in the background (the island is often stopped by battery saving otherwise). */
    fun keepAlive(pkg: String) = listOf("cmd", "deviceidle", "whitelist", "+$pkg")

    /** The scheduled alarms, to read when a running timer ends. */
    fun dumpAlarms() = listOf("dumpsys", "alarm")

    /** The posted notifications, to report how the clock app builds its own. */
    fun dumpNotifications() = listOf("dumpsys", "notification", "--noredact")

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
