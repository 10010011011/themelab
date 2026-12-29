package app.themelab.launcher.theme

/**
 * Reactive gradient wallpapers. They are drawn by the launcher and by the optional live wallpaper, so no image is
 * needed and nothing has to be decoded. Pure, so the studio import and the service agree on the colours.
 */
object GradientPalettes {
    /** [colors] are ARGB stops, first and last meant for the edges, the middle two for the moving highlights. */
    data class Palette(val id: String, val label: String, val colors: List<Int>)

    val all = listOf(
        Palette("aurora", "Aurora", listOf(0xFF0B1026.toInt(), 0xFF3B2C7A.toInt(), 0xFF7A5CFF.toInt(), 0xFF19E3C2.toInt())),
        Palette("sunset", "Sunset", listOf(0xFF2A0E3D.toInt(), 0xFF7A2C6B.toInt(), 0xFFFF7A59.toInt(), 0xFFFFC75A.toInt())),
        Palette("ink", "Ink", listOf(0xFF05060A.toInt(), 0xFF15171F.toInt(), 0xFF2E3240.toInt(), 0xFF8E93A6.toInt())),
        Palette("mint", "Mint", listOf(0xFF04231F.toInt(), 0xFF0C5B4C.toInt(), 0xFF2FD6A8.toInt(), 0xFFD8FFEF.toInt())),
        Palette("ember", "Ember", listOf(0xFF1B0604.toInt(), 0xFF4B1A12.toInt(), 0xFFC24A2A.toInt(), 0xFFF3B26A.toInt())),
    )

    const val PREFIX = "gradient:"
    val ids = all.map { PREFIX + it.id }

    fun exists(id: String): Boolean = id.startsWith(PREFIX) && all.any { PREFIX + it.id == id }

    fun of(id: String): Palette = all.firstOrNull { PREFIX + it.id == id } ?: all.first()

    /** Keep each palette recognizable when a theme supplies its own accent. */
    fun stops(id: String, accent: Int): List<Int> {
        val colors = of(id).colors
        if (accent == 0) return colors
        fun channel(shift: Int): Int {
            val base = (colors[2] ushr shift) and 255
            val tint = (accent ushr shift) and 255
            return ((base * 3 + tint * 2) / 5) shl shift
        }
        val highlight = 0xff000000.toInt() or channel(16) or channel(8) or channel(0)
        return listOf(colors[0], colors[1], highlight, colors[3])
    }
}
