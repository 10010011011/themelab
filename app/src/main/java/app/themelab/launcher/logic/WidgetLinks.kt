package app.themelab.launcher.logic

import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.island.SessionInfo

/** Categories of ThemeLab widgets whose target or source app the user can customize in Settings. */
enum class WidgetTarget(
    val id: String,
    val label: String,
    val about: String,
    val defaultNote: String,
) {
    MUSIC(
        "music",
        "Music",
        "Music widgets and Sonora card control and open this app",
        "Auto (Sonora if installed)",
    ),
    WEATHER(
        "weather",
        "Weather",
        "Opened when you tap any weather widget",
        "Auto (Google Weather)",
    ),
    CLOCK(
        "clock",
        "Clock & alarms",
        "Opened when you tap a clock or alarm widget",
        "System clock",
    ),
    CALENDAR(
        "calendar",
        "Calendar",
        "Opened when you tap calendar and next-up widgets",
        "System calendar",
    ),
    BATTERY(
        "battery",
        "Battery",
        "Opened when you tap battery widgets",
        "System battery settings",
    ),
    SEARCH(
        "search",
        "Search",
        "Opened by search bar or command bar web mode",
        "System search / drawer",
    ),
    NOTES(
        "notes",
        "Tasks & notes",
        "Optional companion app button on the Tasks widget",
        "None",
    ),
    ;

    companion object {
        fun of(id: String): WidgetTarget? = entries.firstOrNull { it.id == id }
    }
}

enum class WeatherProvider(val id: String, val label: String) {
    AUTO("auto", "Auto"),
    OPEN_METEO("open_meteo", "Open-Meteo"),
    GOOGLE("google", "Google API"),
    BREEZY("breezy", "Breezy Weather"),
    ;

    companion object {
        fun of(id: String): WeatherProvider = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Pure rules for linking widgets to apps and choosing which media session a widget displays. */
object WidgetLinks {
    const val SONORA_PKG = "app.sonora.player"
    const val SONORA_SERVICE = "app.sonora.player.PlaybackService"
    const val BREEZY_PKG = "org.breezyweather"
    val GOOGLE_WEATHER_PKGS = listOf(
        "com.google.android.apps.weather",
        "com.google.android.googlequicksearchbox",
    )

    /** Resolves which package a target should open: explicit user choice if installed, else sensible default. */
    fun resolvePkg(target: WidgetTarget, configured: Map<String, String>, installed: Set<String>): String? {
        val chosen = configured[target.id]?.trim().orEmpty()
        if (chosen.isNotEmpty() && chosen in installed) return chosen
        return when (target) {
            WidgetTarget.MUSIC -> SONORA_PKG.takeIf { it in installed }
            WidgetTarget.WEATHER -> GOOGLE_WEATHER_PKGS.firstOrNull { it in installed } ?: BREEZY_PKG.takeIf { it in installed }
            else -> null
        }
    }

    /** Explicitly linked music package if set, else Sonora when installed, else null (any active player). */
    fun musicPackage(configured: Map<String, String>, installed: Set<String>): String? {
        val chosen = configured[WidgetTarget.MUSIC.id]?.trim().orEmpty()
        if (chosen.isNotEmpty()) return chosen
        return SONORA_PKG.takeIf { it in installed }
    }

    /** Picks the session a music widget should show for [preferredPkg]. Null means auto (follow any active media). */
    fun pickSession(sessions: List<SessionInfo>, preferredPkg: String?, nowElapsed: Long): SessionInfo? {
        if (preferredPkg.isNullOrBlank()) return MediaLogic.choose(sessions, nowElapsed)
        val matching = sessions.filter { it.pkg == preferredPkg }
        if (matching.isEmpty()) return null
        matching.filter { MediaLogic.isLive(it, nowElapsed) }.maxByOrNull { it.lastActive }?.let { return it }
        return matching.maxByOrNull { it.lastActive }
    }

    /** Picks the published [IslandActivity] matching [preferredPkg] (or the first active media activity when blank). */
    fun pickActivity(activities: List<IslandActivity>, preferredPkg: String?): IslandActivity? {
        val media = activities.filter { it.kind == IslandKind.MEDIA }
        if (preferredPkg.isNullOrBlank()) return media.firstOrNull { it.id == MediaLogic.ID } ?: media.firstOrNull()
        val matching = media.filter { it.pkg == preferredPkg }
        return matching.firstOrNull { it.media?.playing == true } ?: matching.firstOrNull()
    }

    /** The target a native widget links to, if any. */
    fun targetForWidget(ref: String): WidgetTarget? = when (ref) {
        "music", "player", "mbgm", "sonora" -> WidgetTarget.MUSIC
        "air", "daycard", "mweather", "weather" -> WidgetTarget.WEATHER
        "clock", "stackclock", "mclock" -> WidgetTarget.CLOCK
        "agenda", "nextup", "mnext", "brief", "board" -> WidgetTarget.CALENDAR
        "battery", "tether", "mpower" -> WidgetTarget.BATTERY
        "search", "command" -> WidgetTarget.SEARCH
        "tasks", "note" -> WidgetTarget.NOTES
        else -> null
    }
}
