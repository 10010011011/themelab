package app.themelab.launcher.island

/** What the user decided for one app. Default follows the switches. */
enum class AppRule(val label: String) {
    DEFAULT("Default"),
    PRIORITY("Priority"),
    SILENT("Silent"),
    IGNORED("Ignored"),
}

/** The per-app rules, kept in the settings as three sets of package names. Pure. */
object AppRules {
    fun of(s: IslandSettings, pkg: String): AppRule = when {
        pkg in s.blocked -> AppRule.IGNORED
        pkg in s.silentApps -> AppRule.SILENT
        pkg in s.liveApps -> AppRule.PRIORITY
        else -> AppRule.DEFAULT
    }

    /** The order a tap on an app goes through. */
    fun next(r: AppRule): AppRule = when (r) {
        AppRule.DEFAULT -> AppRule.PRIORITY
        AppRule.PRIORITY -> AppRule.SILENT
        AppRule.SILENT -> AppRule.IGNORED
        AppRule.IGNORED -> AppRule.DEFAULT
    }

    fun set(s: IslandSettings, pkg: String, r: AppRule): IslandSettings = s.copy(
        liveApps = if (r == AppRule.PRIORITY) s.liveApps + pkg else s.liveApps - pkg,
        silentApps = if (r == AppRule.SILENT) s.silentApps + pkg else s.silentApps - pkg,
        blocked = if (r == AppRule.IGNORED) s.blocked + pkg else s.blocked - pkg,
    )
}
