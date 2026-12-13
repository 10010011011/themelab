package app.themelab.launcher.logic

/** Plain-text storage format for the home layout (no JSON, so it is unit testable on the JVM). */
object HomeCodec {
    private const val HEADER = "themelab-home v1"

    fun encode(state: HomeState): String = buildString {
        appendLine(HEADER)
        appendLine("cols=${state.config.cols}")
        appendLine("rows=${state.config.rows}")
        appendLine("labels=${if (state.config.showLabels) 1 else 0}")
        appendLine("drawer=${state.config.drawer.name}")
        for (i in state.items) {
            val fields = listOf("item", i.kind.name, i.id, i.ref, i.page, i.col, i.row, i.spanX, i.spanY)
            appendLine(fields.joinToString("\t"))
        }
    }

    fun decode(text: String): HomeState? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        var config = HomeConfig()
        val items = ArrayList<HomeItem>()
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            if (line.startsWith("item\t")) {
                val p = line.split('\t')
                if (p.size != 9) continue
                val kind = ItemKind.entries.firstOrNull { it.name == p[1] } ?: continue
                val n = (4..8).map { p[it].toIntOrNull() ?: -1 }
                if (n.any { it < 0 } || n[3] < 1 || n[4] < 1) continue
                items.add(HomeItem(p[2], kind, p[3], n[0], n[1], n[2], n[3], n[4]))
            } else {
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                val key = line.substring(0, eq)
                val value = line.substring(eq + 1).trim()
                config = when (key) {
                    "cols" -> value.toIntOrNull()?.takeIf { it in 3..6 }?.let { config.copy(cols = it) } ?: config
                    "rows" -> value.toIntOrNull()?.takeIf { it in 3..8 }?.let { config.copy(rows = it) } ?: config
                    "labels" -> config.copy(showLabels = value != "0")
                    "drawer" -> DrawerStyle.entries.firstOrNull { it.name == value }?.let { config.copy(drawer = it) } ?: config
                    else -> config
                }
            }
        }
        return HomeState(config, items)
    }
}
