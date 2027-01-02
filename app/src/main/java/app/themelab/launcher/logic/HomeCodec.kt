package app.themelab.launcher.logic

/**
 * Plain-text storage format for the home layout (no JSON, so it is unit testable on the JVM).
 * Lines and keys that a version does not know are skipped, so files from older and newer builds both load.
 */
object HomeCodec {
    private const val HEADER = "themelab-home v1"
    private const val SHORT = 9
    private const val LONG = 11

    private fun flag(b: Boolean) = if (b) 1 else 0

    private fun itemLine(tag: String, i: HomeItem): String {
        val fields = arrayListOf<Any>(tag, i.kind.name, Esc.enc(i.id), Esc.enc(i.ref), i.page, i.col, i.row, i.spanX, i.spanY)
        if (i.widgetId != 0 || i.children.isNotEmpty()) {
            fields += i.widgetId
            fields += i.children.joinToString("|") { Esc.enc(it) }
        }
        return fields.joinToString("\t")
    }

    fun encode(state: HomeState): String = buildString {
        val c = state.config
        appendLine(HEADER)
        appendLine("cols=${c.cols}")
        appendLine("rows=${c.rows}")
        appendLine("labels=${flag(c.showLabels)}")
        appendLine("drawer=${c.drawer.name}")
        appendLine("iconScale=${c.iconScale}")
        appendLine("drawerCols=${c.drawerCols}")
        appendLine("dockBg=${flag(c.dockBackground)}")
        appendLine("locked=${flag(c.locked)}")
        appendLine("dots=${flag(c.dots)}")
        appendLine("suggest=${flag(c.suggestions)}")
        appendLine("newApps=${flag(c.addNewApps)}")
        appendLine("swipeDown=${c.swipeDown.name}")
        appendLine("doubleTap=${c.doubleTap.name}")
        appendLine("theme=${c.themeId}")
        if (c.dockSlots > 0) appendLine("dockSlots=${c.dockSlots}")
        if (c.skyPlace.isNotEmpty()) appendLine("skyPlace=${Esc.enc(c.skyPlace)}")
        if (c.fetchName.isNotEmpty()) appendLine("fetchName=${Esc.enc(c.fetchName)}")
        if (c.commandMode.isNotEmpty()) appendLine("commandMode=${c.commandMode}")
        if (c.reminders.isNotEmpty()) appendLine("reminders=${Esc.enc(c.reminders)}")
        if (c.osName.isNotEmpty()) appendLine("osName=${Esc.enc(c.osName)}")
        if (c.chipApp.isNotEmpty()) appendLine("chipApp=${Esc.enc(c.chipApp)}")
        if (c.orbitMask.isNotEmpty()) appendLine("orbitMask=${c.orbitMask}")
        appendLine("allAppsOnHome=${flag(c.showAllAppsOnHome)}")
        appendLine("orbitAll=${flag(c.orbitAll)}")
        if (c.weatherSource != "auto") appendLine("weatherSource=${Esc.enc(c.weatherSource)}")
        if (c.panelTrigger.isNotEmpty()) appendLine("panelTrigger=${c.panelTrigger}")
        if (c.panelFlip.isNotEmpty()) appendLine("panelFlip=${c.panelFlip}")
        if (c.panelMinutes > 0) appendLine("panelMinutes=${c.panelMinutes}")
        appendLine("accent=${c.accent}")
        appendLine("systemPalette=${flag(c.systemPalette)}")
        appendLine("appearance=${c.appearance.name}")
        appendLine("ink=${c.ink.name}")
        appendLine("clockScale=${c.clockScale}")
        appendLine("clockWeight=${c.clockWeight}")
        appendLine("clockFace=${c.clockFace.name}")
        appendLine("timeFormat=${c.timeFormat.name}")
        appendLine("dateStyle=${c.dateStyle.name}")
        appendLine("dockOpacity=${c.dockOpacity}")
        appendLine("wallpaper=${Esc.enc(c.wallpaper)}")
        appendLine("wallpaperDim=${c.wallpaperDim}")
        appendLine("wallpaperBlur=${c.wallpaperBlur}")
        appendLine("wallpaperSaturation=${c.wallpaperSaturation}")
        appendLine("wallpaperMotion=${flag(c.wallpaperMotion)}")
        appendLine("iconShape=${c.iconShape}")
        appendLine("iconLook=${c.iconLook}")
        appendLine("iconPack=${c.iconPack}")
        appendLine("autoPages=${flag(c.autoRemovePages)}")
        appendLine("taskbar=${flag(c.taskbar)}")
        appendLine("leftPage=${c.leftPage.name}")
        // Only needed for empty pages at the end; the items say the rest.
        if (state.pages > HomeLayout.pageCount(state.items)) appendLine("pages=${state.pages}")
        if (state.mainPage > 0) appendLine("mainPage=${state.mainPage}")
        state.items.forEach { appendLine(itemLine("item", it)) }
        state.dock?.let { dock ->
            appendLine("dockSet=1")
            dock.forEach { appendLine(itemLine("dock", it)) }
        }
        state.hidden.sorted().forEach { appendLine("hidden\t${Esc.enc(it)}") }
        state.removedFromHome.sorted().forEach { appendLine("removed\t${Esc.enc(it)}") }
        state.names.toSortedMap().forEach { (key, name) -> appendLine("name\t${Esc.enc(key)}\t${Esc.enc(name)}") }
        c.widgetApps.toSortedMap().forEach { (target, pkg) -> if (pkg.isNotBlank()) appendLine("widgetApp\t${Esc.enc(target)}\t${Esc.enc(pkg)}") }
    }

    private fun item(line: String): HomeItem? {
        val p = line.split('\t')
        if (p.size != SHORT && p.size != LONG) return null
        val kind = ItemKind.entries.firstOrNull { it.name == p[1] } ?: return null
        val n = (4..8).map { p[it].toIntOrNull() ?: -1 }
        if (n.any { it < 0 } || n[3] < 1 || n[4] < 1) return null
        val children = p.getOrNull(10).orEmpty().split('|').filter { it.isNotEmpty() }.map { Esc.dec(it) }
        if (kind == ItemKind.FOLDER && children.isEmpty()) return null
        return HomeItem(
            Esc.dec(p[2]), kind, Esc.dec(p[3]), n[0], n[1], n[2], n[3], n[4],
            children = children, widgetId = p.getOrNull(9)?.toIntOrNull() ?: 0,
        )
    }

    private fun option(c: HomeConfig, key: String, value: String): HomeConfig {
        val n = value.toIntOrNull()
        fun gesture(old: GestureAction) = GestureAction.entries.firstOrNull { it.name == value } ?: old
        return when (key) {
            "cols" -> n?.takeIf { it in 3..6 }?.let { c.copy(cols = it) } ?: c
            "rows" -> n?.takeIf { it in 3..16 }?.let { c.copy(rows = it) } ?: c
            "labels" -> c.copy(showLabels = value != "0")
            "drawer" -> DrawerStyle.entries.firstOrNull { it.name == value }?.let { c.copy(drawer = it) } ?: c
            "iconScale" -> n?.let { c.copy(iconScale = it.coerceIn(70, 130)) } ?: c
            "drawerCols" -> n?.let { c.copy(drawerCols = it.coerceIn(3, 6)) } ?: c
            "dockBg" -> c.copy(dockBackground = value != "0")
            "locked" -> c.copy(locked = value == "1")
            "dots" -> c.copy(dots = value != "0")
            "suggest" -> c.copy(suggestions = value != "0")
            "newApps" -> c.copy(addNewApps = value == "1")
            "swipeDown" -> c.copy(swipeDown = gesture(c.swipeDown))
            "doubleTap" -> c.copy(doubleTap = gesture(c.doubleTap))
            "theme" -> c.copy(themeId = value.ifEmpty { "stock" })
            "dockSlots" -> n?.let { c.copy(dockSlots = it.coerceIn(0, 8)) } ?: c
            "skyPlace" -> c.copy(skyPlace = Esc.dec(value))
            "fetchName" -> c.copy(fetchName = Esc.dec(value))
            "commandMode" -> c.copy(commandMode = value)
            "reminders" -> c.copy(reminders = Esc.dec(value))
            "osName" -> c.copy(osName = Esc.dec(value))
            "chipApp" -> c.copy(chipApp = Esc.dec(value))
            "orbitMask" -> c.copy(orbitMask = value)
            "allAppsOnHome" -> c.copy(showAllAppsOnHome = value != "0" && value != "false")
            "orbitAll" -> c.copy(orbitAll = value == "true" || value == "1")
            "weatherSource" -> c.copy(weatherSource = WeatherProvider.of(Esc.dec(value)).id)
            "panelTrigger" -> c.copy(panelTrigger = value)
            "panelFlip" -> c.copy(panelFlip = value)
            "panelMinutes" -> n?.let { c.copy(panelMinutes = it.coerceIn(0, 240)) } ?: c
            "accent" -> n?.let { c.copy(accent = it) } ?: c
            "systemPalette" -> c.copy(systemPalette = value == "1")
            "appearance" -> Appearance.entries.firstOrNull { it.name == value }?.let { c.copy(appearance = it) } ?: c
            "ink" -> HomeInk.entries.firstOrNull { it.name == value }?.let { c.copy(ink = it) } ?: c
            "clockScale" -> n?.let { c.copy(clockScale = it.coerceIn(70, 120)) } ?: c
            "clockWeight" -> n?.let { c.copy(clockWeight = if (it == 0) 0 else it.coerceIn(100, 900)) } ?: c
            "clockFace" -> ClockFace.entries.find { it.name == value }?.let { c.copy(clockFace = it) } ?: c
            "timeFormat" -> TimeFormat.entries.find { it.name == value }?.let { c.copy(timeFormat = it) } ?: c
            "dateStyle" -> DateStyle.entries.find { it.name == value }?.let { c.copy(dateStyle = it) } ?: c
            "dockOpacity" -> n?.let { c.copy(dockOpacity = it.coerceIn(10, 100)) } ?: c
            "wallpaper" -> c.copy(wallpaper = Esc.dec(value))
            "wallpaperDim" -> n?.let { c.copy(wallpaperDim = it.coerceIn(0, 80)) } ?: c
            "wallpaperBlur" -> n?.let { c.copy(wallpaperBlur = it.coerceIn(0, 24)) } ?: c
            "wallpaperSaturation" -> n?.let { c.copy(wallpaperSaturation = it.coerceIn(0, 200)) } ?: c
            "wallpaperMotion" -> c.copy(wallpaperMotion = value == "1")
            "iconShape" -> c.copy(iconShape = value)
            "iconLook" -> c.copy(iconLook = value)
            "iconPack" -> c.copy(iconPack = value)
            "autoPages" -> c.copy(autoRemovePages = value == "1")
            "taskbar" -> c.copy(taskbar = value != "0")
            "leftPage" -> LeftPage.entries.firstOrNull { it.name == value }?.let { c.copy(leftPage = it) } ?: c
            else -> c
        }
    }

    fun decode(text: String): HomeState? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        var config = HomeConfig()
        val items = ArrayList<HomeItem>()
        val dock = ArrayList<HomeItem>()
        val hidden = LinkedHashSet<String>()
        val removedFromHome = LinkedHashSet<String>()
        val names = LinkedHashMap<String, String>()
        val widgetApps = LinkedHashMap<String, String>()
        var hasAllAppsOnHome = false
        var hasOrbitAll = false
        var dockSet = false
        var pages = 1
        var mainPage = 0
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            when {
                line.startsWith("item\t") -> item(line)?.let { items += it }
                line.startsWith("dock\t") -> item(line)?.let { dock += it }
                line.startsWith("hidden\t") -> hidden += Esc.dec(line.substringAfter('\t'))
                line.startsWith("removed\t") -> removedFromHome += Esc.dec(line.substringAfter('\t'))
                line.startsWith("name\t") -> {
                    val p = line.split('\t')
                    if (p.size == 3) names[Esc.dec(p[1])] = Esc.dec(p[2])
                }
                line.startsWith("widgetApp\t") -> {
                    val p = line.split('\t')
                    if (p.size == 3) {
                        val pkg = Esc.dec(p[2]).trim()
                        if (pkg.isNotEmpty()) widgetApps[Esc.dec(p[1])] = pkg
                    }
                }
                else -> {
                    val eq = line.indexOf('=')
                    if (eq <= 0) continue
                    val key = line.substring(0, eq)
                    val value = line.substring(eq + 1).trim()
                    when (key) {
                        "dockSet" -> dockSet = value == "1"
                        "pages" -> pages = value.toIntOrNull()?.coerceIn(1, 100) ?: 1
                        "mainPage" -> mainPage = value.toIntOrNull()?.coerceIn(0, 99) ?: 0
                        "allAppsOnHome" -> {
                            hasAllAppsOnHome = true
                            config = option(config, key, value)
                        }
                        "orbitAll" -> {
                            hasOrbitAll = true
                            config = option(config, key, value)
                        }
                        else -> config = option(config, key, value)
                    }
                }
            }
        }
        // Saved layouts from before these settings existed must not flood the home screen on upgrade.
        if (!hasAllAppsOnHome) config = config.copy(showAllAppsOnHome = false)
        if (!hasOrbitAll) config = config.copy(orbitAll = false)
        if (widgetApps.isNotEmpty()) config = config.copy(widgetApps = widgetApps)
        return HomeState(config, items, if (dockSet) dock else null, hidden, removedFromHome, names, pages, mainPage)
    }
}
