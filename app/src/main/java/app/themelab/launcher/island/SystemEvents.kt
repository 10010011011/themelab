package app.themelab.launcher.island

/** Pop-ups and indicators for things the phone does by itself: connections and the camera. Pure. */
object SystemEvents {
    const val CAMERA_ID = "sys:camera"
    const val CONN_PREFIX = "conn:"
    const val CONNECT_POPUP_MS = 3_500L

    /** The same kind of connection is announced at most this often, so a flapping link does not keep popping up. */
    const val COOLDOWN_MS = 20_000L

    enum class Link { WIFI, BLUETOOTH, HEADPHONES }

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

    /** A short pop-up, like the charging one. [name] is the device when Android tells it. */
    fun connected(link: Link, name: String): IslandActivity {
        val (key, title) = when (link) {
            Link.WIFI -> "wifi" to "Wi-Fi connected"
            Link.BLUETOOTH -> "bluetooth" to "Bluetooth connected"
            Link.HEADPHONES -> "headphones" to "Headphones connected"
        }
        return IslandActivity(
            id = CONN_PREFIX + key, kind = IslandKind.SYSTEM,
            glyph = if (link == Link.HEADPHONES) Glyph.NOTE else Glyph.CHECK,
            title = title, subtitle = name.trim(), transientMs = CONNECT_POPUP_MS,
            accent = if (link == Link.HEADPHONES) IslandColors.WHITE else IslandColors.BLUE,
        )
    }

    /** A quiet indicator for as long as a camera is in use. */
    fun camera(): IslandActivity = IslandActivity(
        id = CAMERA_ID, kind = IslandKind.SYSTEM, glyph = Glyph.DOT, title = "Camera in use", accent = IslandColors.GREEN,
    )
}
