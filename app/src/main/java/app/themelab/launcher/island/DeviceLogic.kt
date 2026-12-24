package app.themelab.launcher.island

/** What connected audio devices, the hotspot and an unlock look like on the island. Pure. */
object DeviceLogic {
    const val PREFIX = "device:"
    const val HOTSPOT_ID = "sys:hotspot"
    const val UNLOCK_ID = "sys:unlock"
    private const val UNLOCK_MS = 1_500L
    private val EARBUD_NAMES = Regex("(?i)(buds|pods|airdopes|earbud|tws|wf-)")

    fun id(link: SystemEvents.Link): String = PREFIX + link.name.lowercase()

    fun glyph(link: SystemEvents.Link, name: String): Glyph =
        if (link == SystemEvents.Link.BLUETOOTH && EARBUD_NAMES.containsMatchIn(name)) Glyph.EARBUDS else Glyph.HEADPHONES

    fun batteryColor(level: Int?): Int = when {
        level == null -> IslandColors.GREEN
        level <= 10 -> IslandColors.RED
        level <= 20 -> IslandColors.ORANGE
        else -> IslandColors.GREEN
    }

    /** The activity that stays for as long as the device does: a battery ring beside the camera. */
    fun status(link: SystemEvents.Link, name: String, battery: Int?, since: Long): IslandActivity {
        val title = name.ifBlank { if (link == SystemEvents.Link.HEADPHONES) "Headphones" else "Bluetooth audio" }
        return IslandActivity(
            id = id(link), kind = IslandKind.DEVICE, glyph = glyph(link, name), title = title,
            subtitle = if (battery == null) "Connected" else "Connected \u00b7 battery $battery%",
            compactText = if (battery == null) "On" else "",
            progress = battery?.let { it / 100f },
            actions = listOfNotNull(
                IslandAction("sound", Glyph.DOT, "Settings", text = true).takeIf { link == SystemEvents.Link.BLUETOOTH },
                IslandAction("hide", Glyph.DOT, "Hide", text = true),
            ),
            accent = batteryColor(battery), postedAt = since,
        )
    }

    fun hotspot(): IslandActivity = IslandActivity(
        id = HOTSPOT_ID, kind = IslandKind.SYSTEM, glyph = Glyph.HOTSPOT, title = "Hotspot", subtitle = "Sharing your connection",
        compactText = "On", accent = IslandColors.GREEN,
    )

    fun unlock(): IslandActivity = IslandActivity(
        id = UNLOCK_ID, kind = IslandKind.SYSTEM, glyph = Glyph.LOCK, title = "Unlocked", transientMs = UNLOCK_MS, accent = IslandColors.WHITE,
    )
}
