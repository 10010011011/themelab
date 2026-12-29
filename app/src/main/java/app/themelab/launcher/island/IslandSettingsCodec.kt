package app.themelab.launcher.island

/** Plain-text storage for the island settings (unit testable on the JVM). */
object IslandSettingsCodec {
    private const val HEADER = "themelab-island v1"

    /** 2: the camera placement was reworked, so offsets saved by older builds no longer fit and are reset. */
    private const val LAYOUT_REV = 2

    private fun flag(b: Boolean) = if (b) 1 else 0

    fun encode(s: IslandSettings): String = buildString {
        appendLine(HEADER)
        appendLine("layoutRev=$LAYOUT_REV")
        appendLine("enabled=${flag(s.enabled)}")
        appendLine("idle=${flag(s.idlePill)}")
        appendLine("demo=${flag(s.demo)}")
        appendLine("haptics=${flag(s.haptics)}")
        appendLine("anchor=${s.anchor.name}")
        appendLine("offsetX=${s.offsetX}")
        appendLine("offsetY=${s.offsetY}")
        appendLine("gap=${s.gap}")
        appendLine("scale=${s.scale}")
        appendLine("pillW=${s.pillW}")
        appendLine("pillH=${s.pillH}")
        appendLine("cardW=${s.cardW}")
        appendLine("cardExtraH=${s.cardExtraH}")
        appendLine("cardRadius=${s.cardRadius}")
        appendLine("cardSide=${s.cardSide}")
        appendLine("rawCutout=${flag(s.rawCutout)}")
        appendLine("timers=${flag(s.showTimers)}")
        appendLine("messages=${flag(s.showMessages)}")
        appendLine("calls=${flag(s.showCalls)}")
        appendLine("media=${flag(s.showMedia)}")
        appendLine("live=${flag(s.showLive)}")
        appendLine("progress=${flag(s.showProgress)}")
        appendLine("indicator=${flag(s.showIndicator)}")
        appendLine("other=${flag(s.showOther)}")
        appendLine("popMessages=${flag(s.popMessages)}")
        appendLine("active=${flag(s.showActive)}")
        appendLine("connections=${flag(s.showConnections)}")
        appendLine("keepDevices=${flag(s.keepDevices)}")
        appendLine("wideLive=${flag(s.wideLive)}")
        appendLine("keepCharging=${flag(s.keepCharging)}")
        appendLine("showUnlock=${flag(s.showUnlock)}")
        appendLine("showRinger=${flag(s.showRinger)}")
        appendLine("recentsTapHome=${flag(s.recentsTapHome)}")
        appendLine("islandTheme=${s.islandTheme.name}")
        appendLine("islandAccent=${s.islandAccent}")
        appendLine("glassyIsland=${flag(s.glassyIsland)}")
        appendLine("alertMs=${s.alertMs}")
        appendLine("bubbleSide=${s.bubbleSide.name}")
        appendLine("mediaArt=${flag(s.mediaArt)}")
        appendLine("camera=${flag(s.showCamera)}")
        appendLine("torch=${flag(s.showTorch)}")
        appendLine("modes=${flag(s.showModes)}")
        appendLine("calendar=${flag(s.showCalendar)}")
        appendLine("reply=${flag(s.reply)}")
        appendLine("suppressHeadsUp=${flag(s.suppressHeadsUp)}")
        appendLine("hideFullscreen=${flag(s.hideFullscreen)}")
        appendLine("idleInfo=${flag(s.idleInfo)}")
        appendLine("blocked=${s.blocked.sorted().joinToString(",")}")
        appendLine("liveApps=${s.liveApps.sorted().joinToString(",")}")
        appendLine("silentApps=${s.silentApps.sorted().joinToString(",")}")
    }

    private fun packages(value: String): Set<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun decode(text: String): IslandSettings? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        var s = IslandSettings()
        var rev = 1
        for (line in lines.drop(1)) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq)
            val value = line.substring(eq + 1).trim()
            val n = value.toIntOrNull()
            s = when (key) {
                "layoutRev" -> { rev = n ?: 1; s }
                "enabled" -> s.copy(enabled = value == "1")
                "cardW" -> n?.let { s.copy(cardW = if (it <= 0) 0 else it.coerceIn(IslandCard.MIN_W, IslandCard.MAX_W)) } ?: s
                "cardExtraH" -> n?.let { s.copy(cardExtraH = it.coerceIn(0, IslandCard.MAX_EXTRA_H)) } ?: s
                "cardRadius" -> n?.let { s.copy(cardRadius = if (it <= 0) 0 else it.coerceIn(IslandCard.MIN_RADIUS, IslandCard.MAX_RADIUS)) } ?: s
                "cardSide" -> n?.let { s.copy(cardSide = it.coerceIn(IslandCard.MIN_SIDE, IslandCard.MAX_SIDE)) } ?: s
                "idle" -> s.copy(idlePill = value == "1")
                "demo" -> s.copy(demo = value == "1")
                "haptics" -> s.copy(haptics = value != "0")
                "anchor" -> AnchorMode.entries.firstOrNull { it.name == value }?.let { s.copy(anchor = it) } ?: s
                "offsetX" -> n?.let { s.copy(offsetX = it.coerceIn(-60, 60)) } ?: s
                "offsetY" -> n?.let { s.copy(offsetY = it.coerceIn(-60, 60)) } ?: s
                "gap" -> n?.let { s.copy(gap = it.coerceIn(0, 24)) } ?: s
                "scale" -> n?.let { s.copy(scale = it.coerceIn(70, 150)) } ?: s
                "pillW" -> n?.let { s.copy(pillW = if (it > 0) it.coerceIn(IslandEdit.MIN_W, IslandEdit.MAX_W) else 0) } ?: s
                "pillH" -> n?.let { s.copy(pillH = if (it > 0) it.coerceIn(IslandEdit.MIN_H, IslandEdit.MAX_H) else 0) } ?: s
                "rawCutout" -> s.copy(rawCutout = value == "1")
                "timers" -> s.copy(showTimers = value != "0")
                "messages" -> s.copy(showMessages = value != "0")
                "calls" -> s.copy(showCalls = value != "0")
                "media" -> s.copy(showMedia = value != "0")
                "live" -> s.copy(showLive = value != "0")
                "progress" -> s.copy(showProgress = value == "1")
                "indicator" -> s.copy(showIndicator = value != "0")
                "other" -> s.copy(showOther = value == "1")
                "popMessages" -> s.copy(popMessages = value == "1")
                "active" -> s.copy(showActive = value != "0")
                "connections" -> s.copy(showConnections = value != "0")
                "wideLive" -> s.copy(wideLive = value != "0")
                "keepDevices" -> s.copy(keepDevices = value != "0")
                "keepCharging" -> s.copy(keepCharging = value != "0")
                "showUnlock" -> s.copy(showUnlock = value != "0")
                "showRinger" -> s.copy(showRinger = value != "0")
                "recentsTapHome" -> s.copy(recentsTapHome = value == "1")
                "islandTheme" -> IslandTheme.entries.firstOrNull { it.name == value }?.let { s.copy(islandTheme = it) } ?: s
                "islandAccent" -> n?.let { s.copy(islandAccent = it) } ?: s
                "glassyIsland" -> s.copy(glassyIsland = value == "1")
                "alertMs" -> n?.let { s.copy(alertMs = it.coerceIn(1500, 8000)) } ?: s
                "bubbleSide" -> Side.entries.firstOrNull { it.name == value }?.let { s.copy(bubbleSide = it) } ?: s
                "mediaArt" -> s.copy(mediaArt = value != "0")
                "camera" -> s.copy(showCamera = value != "0")
                "torch" -> s.copy(showTorch = value != "0")
                "modes" -> s.copy(showModes = value != "0")
                "calendar" -> s.copy(showCalendar = value != "0")
                "reply" -> s.copy(reply = value != "0")
                "suppressHeadsUp" -> s.copy(suppressHeadsUp = value != "0")
                "hideFullscreen" -> s.copy(hideFullscreen = value != "0")
                "idleInfo" -> s.copy(idleInfo = value == "1")
                "blocked" -> s.copy(blocked = packages(value))
                "liveApps" -> s.copy(liveApps = packages(value))
                "silentApps" -> s.copy(silentApps = packages(value))
                else -> s
            }
        }
        return if (rev < LAYOUT_REV) s.copy(offsetX = 0, offsetY = 0) else s
    }
}
