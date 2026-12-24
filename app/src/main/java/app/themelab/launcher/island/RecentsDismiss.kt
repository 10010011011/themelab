package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import app.themelab.launcher.HomeRole
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A tap beside the cards on the recent apps screen goes home. The stock launcher does that; with any other home app
 * Android's recent apps screen ignores such a tap. While that screen is in front, clear windows are laid over its
 * empty parts and nowhere else. Only that screen's layout is read, only for where its cards and buttons are.
 */
class RecentsDismiss(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = service.getSystemService(WindowManager::class.java)
    private val recents: String? by lazy { recentsPackage() }
    private val catchers = ArrayList<View>()
    private var areas: List<Area> = emptyList()
    private var watching = false
    private var started = false
    private val check = Runnable { check() }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = clear()
    }

    fun start() {
        if (started) return
        started = true
        ContextCompat.registerReceiver(service, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun stop() {
        if (!started) return
        started = false
        main.removeCallbacksAndMessages(null)
        clear()
        runCatching { service.unregisterReceiver(screenOff) }
    }

    fun onEvent(event: AccessibilityEvent) {
        if (!started) return
        when (event.eventType) {
            // The cards are moving: get out of the way, and look again once they rest.
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (!watching) return
                removeWindows()
                soon(SCROLL_MS)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            -> soon(SETTLE_MS)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (watching && !main.hasCallbacks(check)) soon(SETTLE_MS)
        }
    }

    private fun soon(ms: Long) {
        main.removeCallbacks(check)
        main.postDelayed(check, ms)
    }

    private fun check() {
        val wanted = recents
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        if (wanted == null || root == null || root.packageName?.toString() != wanted ||
            !IslandHub.settings.value.recentsTapHome || !HomeRole.isDefault(service)
        ) {
            clear()
            return
        }
        // Only the recent apps screen itself, not that launcher's settings.
        if (root.findAccessibilityNodeInfosByViewId("$wanted:id/overview_panel").isNullOrEmpty()) {
            clear()
            return
        }
        watch(true)
        show(emptyAreas(root))
        // Looked at again even without an event, so a window can never outlive the screen it belongs to.
        soon(RECHECK_MS)
    }

    private fun emptyAreas(root: AccessibilityNodeInfo): List<Area> {
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val screen = Area(bounds.left, bounds.top + bars.top, bounds.right, bounds.bottom - bars.bottom)
        val density = service.resources.displayMetrics.density
        val margin = (MARGIN_DP * density).roundToInt()
        val used = ArrayList<Area>()
        var cards = false
        var seen = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_DEPTH || seen++ > MAX_NODES || !node.isVisibleToUser) return
            val r = Rect()
            node.getBoundsInScreen(r)
            val whole = r.width() >= screen.width * 0.95f && r.height() >= screen.height * 0.8f
            val something = node.isClickable || node.isLongClickable || !node.contentDescription.isNullOrEmpty() || !node.text.isNullOrEmpty()
            if (something && !whole && !r.isEmpty) {
                used += Area(r.left - margin, r.top - margin, r.right + margin, r.bottom + margin)
                if (r.height() > screen.height * 0.3f) cards = true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        // Without a card in sight the screen was not understood (or is empty); then nothing is covered.
        if (!cards) return emptyList()
        val min = (MIN_DP * density).roundToInt()
        return BlankAreas.compute(screen, used, min, min)
    }

    @SuppressLint("ClickableViewAccessibility") // The windows stand for empty space; a screen reader has Back and Home.
    private fun show(next: List<Area>) {
        if (next == areas && catchers.size == next.size) return
        removeWindows()
        areas = next
        val slop = ViewConfiguration.get(service).scaledTouchSlop
        for (a in next) {
            var x = 0f
            var y = 0f
            val view = View(service)
            view.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        x = e.rawX
                        y = e.rawY
                    }
                    MotionEvent.ACTION_UP ->
                        if (abs(e.rawX - x) <= slop && abs(e.rawY - y) <= slop && e.eventTime - e.downTime < TAP_MS) goHome()
                }
                true
            }
            val lp = WindowManager.LayoutParams(
                a.width, a.height, a.left, a.top,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            lp.gravity = Gravity.TOP or Gravity.LEFT
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            lp.title = "ThemeLabRecents"
            runCatching { wm.addView(view, lp) }.onSuccess { catchers += view }
        }
    }

    private fun goHome() {
        val front = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        clear()
        // Checked once more: a tap must never throw the person out of an app.
        if (front == null || front == recents) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    }

    private fun removeWindows() {
        catchers.forEach { runCatching { wm.removeViewImmediate(it) } }
        catchers.clear()
        areas = emptyList()
    }

    private fun clear() {
        main.removeCallbacks(check)
        removeWindows()
        watch(false)
    }

    /** Scrolling and content changes are only asked for while the recent apps screen is in front. */
    private fun watch(on: Boolean) {
        if (watching == on) return
        val info: AccessibilityServiceInfo = service.serviceInfo ?: return
        val extra = AccessibilityEvent.TYPE_VIEW_SCROLLED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        info.eventTypes = if (on) info.eventTypes or extra else info.eventTypes and extra.inv()
        service.serviceInfo = info
        watching = on
    }

    /** The app that draws the recent apps screen: part of the phone's system, named in its own settings. */
    private fun recentsPackage(): String? {
        val res = Resources.getSystem()
        @SuppressLint("DiscouragedApi")
        val id = res.getIdentifier("config_recentsComponentName", "string", "android")
        val name = if (id != 0) runCatching { res.getString(id) }.getOrNull() else null
        return name?.let { ComponentName.unflattenFromString(it)?.packageName }
    }

    private companion object {
        const val SETTLE_MS = 250L
        const val SCROLL_MS = 350L
        const val RECHECK_MS = 700L
        const val TAP_MS = 500L
        const val MARGIN_DP = 6f
        const val MIN_DP = 28f
        const val MAX_DEPTH = 14
        const val MAX_NODES = 200
    }
}
