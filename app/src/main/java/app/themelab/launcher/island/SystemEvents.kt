package app.themelab.launcher.island

import kotlin.math.roundToInt

/** Pop-ups and indicators for things the phone does by itself: connections, modes, the camera and the microphone. Pure. */
object SystemEvents {
    const val CAMERA_ID = "sys:camera"
    const val MIC_ID = "sys:mic"
    const val TORCH_ID = "sys:torch"
    const val RINGER_ID = "ringer"
    const val CHARGING_ID = "power:charger"
    const val MODE_PREFIX = "mode:"
    const val AGENDA_PREFIX = "agenda:"
    const val CONN_PREFIX = "conn:"
    const val CONNECT_POPUP_MS = 3_500L
    private const val MODE_POPUP_MS = 2_200L

    /** The same kind of connection is announced at most this often, so a flapping link does not keep popping up. */
    const val COOLDOWN_MS = 20_000L

    enum class Link { WIFI, BLUETOOTH, HEADPHONES }

    enum class Mode { SILENCE, SAVER, AIRPLANE }

    /**
     * What an audio output that was just added is. The numbers are the AudioDeviceInfo.TYPE_ constants:
     * 7 and 8 Bluetooth call and music, 23 hearing aid, 26 and 27 Bluetooth LE; 3, 4 and 22 wired and USB headsets.
     */
    fun linkOfAudioType(type: Int): Link? = when (type) {
        7, 8, 23, 26, 27 -> Link.BLUETOOTH
        3, 4, 22 -> Link.HEADPHONES
        else -> null
    }

    fun shouldAnnounce(lastMs: Long, nowMs: Long): Boolean = lastMs == 0L || nowMs - lastMs >= COOLDOWN_MS

    fun charging(percent: Int): IslandActivity {
        val pct = percent.coerceIn(0, 100)
        return IslandActivity(CHARGING_ID, IslandKind.CHARGING, Glyph.BOLT, if (pct == 100) "Charged" else "Charging",
            subtitle = "Battery $pct%", compactText = "$pct%", accent = IslandColors.GREEN)
    }

    /** A short pop-up, like the charging one. [name] is the device when Android tells it, [battery] its charge. */
    fun connected(link: Link, name: String, battery: Int? = null): IslandActivity {
        val (key, title) = when (link) {
            Link.WIFI -> "wifi" to "Wi-Fi connected"
            Link.BLUETOOTH -> "bluetooth" to "Bluetooth connected"
            Link.HEADPHONES -> "headphones" to "Headphones connected"
        }
        return IslandActivity(
            id = CONN_PREFIX + key, kind = IslandKind.SYSTEM,
            glyph = when (link) {
                Link.WIFI -> Glyph.WIFI
                Link.BLUETOOTH -> Glyph.BLUETOOTH
                Link.HEADPHONES -> Glyph.HEADPHONES
            },
            title = title, subtitle = name.trim(), compactText = battery?.let { "$it%" }.orEmpty(), transientMs = CONNECT_POPUP_MS,
            accent = if (link == Link.HEADPHONES) IslandColors.WHITE else IslandColors.BLUE,
        )
    }

    /** A quiet indicator for as long as a camera is in use. */
    fun camera(): IslandActivity = IslandActivity(
        id = CAMERA_ID, kind = IslandKind.SYSTEM, glyph = Glyph.DOT, title = "Camera in use", accent = IslandColors.GREEN,
    )

    /** The same for the microphone. Android does not say which app it is. */
    fun microphone(): IslandActivity = IslandActivity(
        id = MIC_ID, kind = IslandKind.SYSTEM, glyph = Glyph.MIC, title = "Microphone in use", accent = IslandColors.ORANGE,
    )

    fun torch(level: Int = 1, maxLevel: Int = 1): IslandActivity {
        val pct = if (maxLevel > 1) (100f * level / maxLevel).roundToInt().coerceIn(1, 100) else null
        return IslandActivity(
            id = TORCH_ID, kind = IslandKind.SYSTEM, glyph = Glyph.TORCH, title = "Flashlight",
            subtitle = pct?.let { "Brightness $it% \u00b7 slide to adjust" } ?: "On",
            compactText = pct?.let { "$it%" } ?: "On", progress = pct?.div(100f),
            actions = listOf(IslandAction("off", Glyph.DOT, "Turn off", text = true)), accent = IslandColors.BLUE,
        )
    }

    fun torchLevel(action: String, maxLevel: Int): Int? {
        if (maxLevel < 2 || !action.startsWith("level:")) return null
        val pct = action.substringAfter(':').toIntOrNull()?.takeIf { it in 1..100 } ?: return null
        return (pct * 0.01f * maxLevel).roundToInt().coerceIn(1, maxLevel)
    }

    /** RINGER_MODE_SILENT, VIBRATE and NORMAL. Ignore unknown OEM values. */
    fun ringer(previous: Int?, current: Int): IslandActivity? {
        if (previous == null || previous == current) return null
        val (tag, icon, accent) = when (current) {
            0 -> Triple("Silent", Glyph.BELL_OFF, IslandColors.RED)
            1 -> Triple("Vibrate", Glyph.BELL, IslandColors.ORANGE)
            2 -> Triple("Ring", Glyph.VOLUME, IslandColors.GREEN)
            else -> return null
        }
        return IslandActivity(RINGER_ID, IslandKind.SYSTEM, icon, tag, compactText = tag, accent = accent, transientMs = MODE_POPUP_MS)
    }

    /** A mode of the phone that was switched on or off. */
    fun mode(mode: Mode, on: Boolean): IslandActivity {
        val (title, glyph, accent) = when (mode) {
            Mode.SILENCE -> Triple("Do Not Disturb", Glyph.MOON, IslandColors.PURPLE)
            Mode.SAVER -> Triple("Battery saver", Glyph.BATTERY, IslandColors.ORANGE)
            Mode.AIRPLANE -> Triple("Aeroplane mode", Glyph.PLANE, IslandColors.ORANGE)
        }
        return IslandActivity(
            id = MODE_PREFIX + mode.name, kind = IslandKind.SYSTEM, glyph = glyph, title = title, subtitle = if (on) "On" else "Off",
            compactText = if (on) "On" else "Off", transientMs = if (on) 0L else MODE_POPUP_MS, accent = if (on) accent else IslandColors.WHITE,
        )
    }
}
