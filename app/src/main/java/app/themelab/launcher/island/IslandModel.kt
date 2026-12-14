package app.themelab.launcher.island

enum class Glyph { BOLT, NOTE, TIMER, PHONE, BELL, PLAY, PAUSE, NEXT, PREV, STOP, DOT }

/** Higher priority wins the island. Calls beat everything. */
enum class IslandKind(val priority: Int) {
    CALL(70), TIMER(60), LIVE(50), MEDIA(40), NOTIFICATION(30), SYSTEM(20), CHARGING(10)
}

data class IslandAction(val id: String, val glyph: Glyph, val label: String)

data class IslandActivity(
    val id: String,
    val kind: IslandKind,
    val glyph: Glyph,
    val title: String,
    val subtitle: String = "",
    /** Short text shown beside the camera in the compact state, for example 12:34 or 82%. */
    val compactText: String = "",
    val progress: Float? = null,
    val actions: List<IslandAction> = emptyList(),
    /** More than 0 makes this a short-lived alert (charging, silent mode) that auto-dismisses. */
    val transientMs: Long = 0L,
    val postedAt: Long = 0L,
    val pkg: String? = null,
)

enum class IslandMode { COLLAPSED, EXPANDED, HIDDEN }

data class IslandUiState(
    val activities: List<IslandActivity> = emptyList(),
    val mode: IslandMode = IslandMode.COLLAPSED,
    val focus: Int = 0,
)

enum class AnchorMode { AUTO, CENTER, LEFT, RIGHT }

data class IslandSettings(
    val enabled: Boolean = false,
    val idlePill: Boolean = false,
    val demo: Boolean = false,
    val haptics: Boolean = true,
    val anchor: AnchorMode = AnchorMode.AUTO,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    /** Extra clearance on each side of the camera hole, in dp. */
    val gap: Int = 4,
    val scale: Int = 100,
)
