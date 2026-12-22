package app.themelab.launcher.data

import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind

/** One text file with the layout, the home settings and the island settings. Pure. */
object Backup {
    private const val HEADER = "themelab-backup v1"
    private const val MARK = "=== "

    class Content(val home: HomeState?, val island: String?)

    fun pack(home: String, island: String): String = "$HEADER\n${MARK}home\n${home.trim()}\n${MARK}island\n${island.trim()}\n"

    /** Null when the text is not a ThemeLab backup. */
    fun unpack(text: String): Content? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val parts = LinkedHashMap<String, StringBuilder>()
        var part: StringBuilder? = null
        for (line in lines.drop(1)) {
            if (line.startsWith(MARK)) part = parts.getOrPut(line.removePrefix(MARK).trim()) { StringBuilder() } else part?.appendLine(line)
        }
        val home = parts["home"]?.toString()?.let { HomeCodec.decode(it) }
        val island = parts["island"]?.toString()
        return if (home == null && island == null) null else Content(home, island)
    }

    /**
     * Widget ids only mean something on the phone, and in the installation, that made them. An id that [known] does not
     * tie to the same widget is dropped, and the widget shows as a frame that can be set up again.
     */
    fun withLiveWidgets(state: HomeState, known: (id: Int, provider: String) -> Boolean): HomeState = state.copy(
        items = state.items.map { if (it.kind == ItemKind.APPWIDGET && !known(it.widgetId, it.ref)) it.copy(widgetId = 0) else it },
    )
}
