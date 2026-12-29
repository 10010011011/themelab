package app.themelab.launcher.island

/** What stands on the far side of the camera, beyond the usual clock, text or ring. */
enum class Trail { AUTO, WAVE, BATTERY, CAPSULE }

data class ActivityLook(
    val trail: Trail = Trail.AUTO,
    /** The text of a capsule, or the percentage beside a battery. */
    val value: String = "",
    /** A short-lived alert drawn as a plain pill instead of a card. */
    val slim: Boolean = false,
    /** A word in place of the icon of a slim alert. */
    val label: String = "",
    /** A voice wave in place of the icon: something is recording. */
    val waveLeft: Boolean = false,
    /** Replaces the activity's own glyph. */
    val glyph: Glyph? = null,
)

/** How particular activities look in the compact pill. Pure, so sizes and drawing always agree. */
object IslandStyle {
    // "12 min" anywhere; "55m" and "1h 20m" only after "in", because a lone "m" may mean metres.
    private val MINUTES = Regex(
        "(?<![\\d.,:])\\d{1,3}\\s?mins?\\b|(?<=\\bin )(?:\\d{1,2}h(?:\\s?\\d{1,2}m)?|\\d{1,3}m)\\b", RegexOption.IGNORE_CASE,
    )

    private val PLAIN = ActivityLook()

    fun of(a: IslandActivity): ActivityLook = when {
        a.id == SystemEvents.CHARGING_ID -> ActivityLook(Trail.BATTERY, a.compactText, label = a.title)
        a.id == "battery" -> ActivityLook(Trail.BATTERY, a.compactText, slim = true, label = "Charging")
        a.id == "battery-low" -> ActivityLook(Trail.BATTERY, a.compactText, slim = true, label = "Low")
        a.id == DeviceLogic.UNLOCK_ID || a.id == SystemEvents.RINGER_ID -> ActivityLook(slim = true)
        a.kind == IslandKind.CALL && !a.autoExpand -> ActivityLook(Trail.WAVE)
        a.id == SystemEvents.MIC_ID -> ActivityLook(waveLeft = true)
        a.kind == IslandKind.TIMER && a.accent == IslandColors.RED -> ActivityLook(waveLeft = true)
        a.kind == IslandKind.TIMER && a.clock?.running == false -> ActivityLook(glyph = Glyph.PAUSE)
        // A delivery or a ride without a clock of its own: the minutes it names, in a capsule.
        a.kind == IslandKind.LIVE && a.clock == null -> minutes(a)?.let { ActivityLook(Trail.CAPSULE, it) } ?: PLAIN
        else -> PLAIN
    }

    private fun minutes(a: IslandActivity): String? =
        listOf(a.compactText, a.title, a.subtitle).firstNotNullOfOrNull { MINUTES.find(it)?.value }
}
