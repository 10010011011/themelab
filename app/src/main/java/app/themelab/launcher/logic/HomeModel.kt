package app.themelab.launcher.logic

enum class ItemKind { APP, WIDGET }

enum class DrawerStyle { SWIPE_UP, SIDE_TRAY, NONE }

data class HomeItem(
    val id: String,
    val kind: ItemKind,
    val ref: String,
    val page: Int,
    val col: Int,
    val row: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
)

data class GridSpec(val cols: Int, val rows: Int)

data class Slot(val page: Int, val col: Int, val row: Int)

data class HomeConfig(
    val cols: Int = 4,
    val rows: Int = 6,
    val showLabels: Boolean = true,
    val drawer: DrawerStyle = DrawerStyle.SWIPE_UP,
) {
    val grid: GridSpec get() = GridSpec(cols, rows)
}

data class HomeState(
    val config: HomeConfig = HomeConfig(),
    val items: List<HomeItem> = emptyList(),
)
