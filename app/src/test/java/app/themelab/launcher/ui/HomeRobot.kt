package app.themelab.launcher.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppShortcut
import app.themelab.launcher.data.AppState
import app.themelab.launcher.logic.GestureAction
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.LeftPage
import app.themelab.launcher.logic.Slot
import app.themelab.launcher.widgets.WidgetEntry

/** Takes notes of what the home screen asks for. */
class NotingActions : HomeActions() {
    val notes = ArrayList<String>()
    var offers: (AppInfo) -> List<AppShortcut> = { emptyList() }
    var fakeFeed: FeedOverlay? = null
    // Like the real activity: there is only a panel while the left page is set to Discover.
    override val feed: FeedOverlay? get() = fakeFeed?.takeIf { Lab.store.state.config.leftPage == LeftPage.DISCOVER }

    override fun launch(app: AppInfo, from: Rect?) { notes += "launch ${app.label}" }
    override fun appInfo(app: AppInfo) { notes += "info ${app.label}" }
    override fun uninstall(app: AppInfo) { notes += "uninstall ${app.label}" }
    override suspend fun shortcuts(app: AppInfo): List<AppShortcut> = offers(app)
    override fun startShortcut(s: AppShortcut, from: Rect?) { notes += "shortcut ${s.label}" }
    override fun gesture(g: GestureAction): String? { notes += "gesture $g"; return null }
    override fun addWidget(e: WidgetEntry, spanX: Int, spanY: Int, slot: Slot?, replaces: String?) { notes += "widget ${e.label} $spanX x $spanY" }
}

/** A finger on the real home screen, with made-up apps. Time only passes when a test says so. */
class HomeRobot(val rule: ComposeContentTestRule) {
    val actions = NotingActions()
    val store get() = Lab.store

    fun key(name: String): String = component(name).flattenToString()
    fun id(name: String): String = HomeLayout.appId(key(name))
    fun icon(name: String, page: Int, col: Int, row: Int) = HomeItem(id(name), ItemKind.APP, key(name), page, col, row)
    private fun component(name: String) = ComponentName("com.test.${name.lowercase().filter { it.isLetterOrDigit() }}", "com.test.Main")

    fun app(name: String, color: Int = COLORS[Math.floorMod(name.hashCode(), COLORS.size)]) = AppInfo(name, component(name), picture(name, color), category = 4)

    fun start(apps: List<AppInfo>, items: List<HomeItem>, dock: List<HomeItem> = emptyList(), config: HomeConfig = HomeConfig(showAllAppsOnHome = false)) {
        store.update { HomeState(config, items, dock) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ThemeLabTheme {
                Box(Modifier.fillMaxSize().background(WALLPAPER)) { HomeRoot(AppState(apps, loaded = true), store, 0, actions) }
            }
        }
        pass(600)
    }

    /** Lets time pass in steps of a frame. Work on other threads (reading a list) gets a moment too. */
    fun pass(ms: Long) {
        repeat(3) {
            rule.mainClock.advanceTimeBy(ms / 3)
            Thread.sleep(15)
            rule.waitForIdle()
        }
    }

    private val screen: SemanticsNodeInteraction get() = rule.onNodeWithTag("home")

    fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Built at all, even when it is not on the screen (a neighbouring page, the drawer that waits for its first swipe). */
    fun exists(tag: String): Boolean = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** On the screen. */
    fun shown(tag: String): Boolean = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().any { it.layoutInfo.isPlaced }
    fun middle(tag: String): Offset = bounds(tag).center

    /** The middle of a cell on the page that is showing. */
    fun cell(col: Int, row: Int): Offset {
        val g = bounds("pager")
        val c = store.state.config
        return Offset(g.left + (col + 0.5f) * g.width / c.cols, g.top + (row + 0.5f) * g.height / c.rows)
    }

    fun hold(at: Offset) {
        screen.performTouchInput { down(at) }
        pass(700)
    }

    /** Moves in small steps, as a finger does. */
    fun drag(from: Offset, to: Offset, steps: Int = 12) {
        for (i in 1..steps) {
            screen.performTouchInput { moveTo(from + (to - from) * (i / steps.toFloat())) }
            rule.mainClock.advanceTimeBy(16)
        }
    }

    fun let() {
        screen.performTouchInput { up() }
        pass(900)
    }

    fun tap(at: Offset) {
        screen.performTouchInput { down(at) }
        rule.mainClock.advanceTimeBy(40)
        screen.performTouchInput { up() }
        pass(600)
    }

    fun place(name: String): Slot? = store.state.items.firstOrNull { it.ref == key(name) }?.let { Slot(it.page, it.col, it.row) }

    companion object {
        private val COLORS = intArrayOf(0xFFE4572E.toInt(), 0xFF17BEBB.toInt(), 0xFFFFC914.toInt(), 0xFF76B041.toInt(), 0xFF5B8DEF.toInt(), 0xFFB565D9.toInt(), 0xFFEF6F9C.toInt())
        val WALLPAPER = Brush.linearGradient(listOf(Color(0xFF26364A), Color(0xFF3C5468), Color(0xFF8A7A6B)))

        fun picture(name: String, color: Int) = Bitmap.createBitmap(168, 168, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = color
            c.drawRoundRect(0f, 0f, 168f, 168f, 52f, 52f, p)
            p.color = android.graphics.Color.WHITE
            p.textSize = 84f
            p.textAlign = Paint.Align.CENTER
            p.isFakeBoldText = true
            c.drawText(name.take(1), 84f, 114f, p)
        }.asImageBitmap()
    }
}
