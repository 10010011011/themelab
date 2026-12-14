package app.themelab.launcher.island

/** Plain-text storage for the island settings (unit testable on the JVM). */
object IslandSettingsCodec {
    private const val HEADER = "themelab-island v1"

    fun encode(s: IslandSettings): String = buildString {
        appendLine(HEADER)
        appendLine("enabled=${if (s.enabled) 1 else 0}")
        appendLine("idle=${if (s.idlePill) 1 else 0}")
        appendLine("demo=${if (s.demo) 1 else 0}")
        appendLine("haptics=${if (s.haptics) 1 else 0}")
        appendLine("anchor=${s.anchor.name}")
        appendLine("offsetX=${s.offsetX}")
        appendLine("offsetY=${s.offsetY}")
        appendLine("gap=${s.gap}")
        appendLine("scale=${s.scale}")
    }

    fun decode(text: String): IslandSettings? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        var s = IslandSettings()
        for (line in lines.drop(1)) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq)
            val value = line.substring(eq + 1).trim()
            val n = value.toIntOrNull()
            s = when (key) {
                "enabled" -> s.copy(enabled = value == "1")
                "idle" -> s.copy(idlePill = value == "1")
                "demo" -> s.copy(demo = value == "1")
                "haptics" -> s.copy(haptics = value != "0")
                "anchor" -> AnchorMode.entries.firstOrNull { it.name == value }?.let { s.copy(anchor = it) } ?: s
                "offsetX" -> n?.let { s.copy(offsetX = it.coerceIn(-60, 60)) } ?: s
                "offsetY" -> n?.let { s.copy(offsetY = it.coerceIn(-60, 60)) } ?: s
                "gap" -> n?.let { s.copy(gap = it.coerceIn(0, 24)) } ?: s
                "scale" -> n?.let { s.copy(scale = it.coerceIn(70, 150)) } ?: s
                else -> s
            }
        }
        return s
    }
}
