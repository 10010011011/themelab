package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.themelab.launcher.theme.ThemeIsland
import app.themelab.launcher.Lab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "ThemeLabIsland"

/** The spring in the overlay needs about half a second to settle; the window shrinks after it. */
private const val SETTLE_MS = 650L

/** Screen facts read from the window manager. */
private data class ScreenInfo(
    val widthPx: Int,
    val density: Float,
    val cutout: CutoutRect?,
    val landscape: Boolean,
    val source: String,
    val statusBarPx: Int,
    /** The cutout is the hole itself (read from the display's cutout path), so it needs no correction. */
    val exact: Boolean = false,
)

/** Everything the hub publishes that the window reacts to. */
private data class HubState(
    val ui: IslandUiState,
    val settings: IslandSettings,
    val calibrating: Boolean,
    val editing: Boolean,
    val listenerConnected: Boolean,
)

/**
 * Owns the island's overlay window. The window hugs the pill: it grows at once when the island
 * grows and shrinks after the animation, so touches outside the pill reach the app below.
 */
class IslandWindowController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val imm = service.getSystemService(InputMethodManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val owner = OverlayLifecycleOwner()
    private val battery = BatterySource(service)
    private val ringer = RingerSource(service)
    private val demo = DemoSource()

    private var view: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var job: Job? = null
    private var settle: Runnable? = null
    private var appliedW = 1
    private var appliedH = 1
    private var lastUi = IslandUiState()
    private var lastSettings = IslandSettings()
    private var lastCalibrating = false
    private var lastInfo = ""
    private var lastEditing = false
    private var lastHomeHidesBar = false
    private var lastListenerConnected = false
    private var editor: ComposeView? = null
    private var skipDismiss: String? = null
    private var typingActive = false
    private var typingId: String? = null

    private var presentation by mutableStateOf(Presentation.NONE)
    private var layout by mutableStateOf(IslandGeometry.layout(null, 1080, 2.75f, IslandSettings()))
    private var settingsState by mutableStateOf(IslandSettings())
    private var calibrating by mutableStateOf(false)
    private var look by mutableStateOf(ThemeIsland())
    private var autoReplyId by mutableStateOf<String?>(null)

    /** The app in front hides the status bar: a game or a video. */
    private var fullscreen = false

    private val windowFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
        if (hasFocus && typingActive) showKeyboardSoon()
    }

    private val showKeyboardRunnable = Runnable {
        val v = view ?: return@Runnable
        if (!typingActive) return@Runnable
        val target = v.findFocus() ?: v
        target.requestFocus()
        imm?.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_TIME_CHANGED) Lab.focusTimer.sync()
            recompute()
        }
    }

    private val callbacks = IslandCallbacks(
        onOpen = { open(it) },
        onMode = { IslandHub.setMode(it) },
        onCycle = { IslandHub.cycle(it) },
        onAction = { id, action -> IslandHub.performAction(id, action) },
        // A tapped alert is not dismissed: it expands and stays for a while.
        onDismiss = { id -> if (id == skipDismiss) skipDismiss = null else IslandHub.remove(id) },
        onHaptic = {
            if (lastSettings.haptics) view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        },
        onReply = { id, text -> if (!IslandHub.reply(id, text)) IslandHub.log("the answer could not be sent") },
        onTyping = { id, on ->
            IslandHub.hold(id, on)
            setTyping(on, id)
        },
        onStartReply = { a ->
            skipDismiss = a.id
            autoReplyId = a.id
            IslandHub.expand(a)
            IslandHub.hold(a.id, true)
            setTyping(true, a.id)
        },
    )

    fun start() {
        IslandHub.init(service)
        owner.start()
        val cv = ComposeView(service).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            // A tap anywhere outside the window closes an open card.
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE && lastUi.mode == IslandMode.EXPANDED) {
                    setTyping(false)
                    IslandHub.setMode(IslandMode.COLLAPSED)
                }
                false
            }
            setOnApplyWindowInsetsListener { _, insets ->
                val now = !insets.isVisible(WindowInsets.Type.statusBars())
                if (now != fullscreen) {
                    fullscreen = now
                    handler.post { recompute() }
                }
                insets
            }
            viewTreeObserver.addOnWindowFocusChangeListener(windowFocusListener)
            setContent {
                IslandOverlay(
                    presentation, settingsState, layout, calibrating, look, callbacks,
                    autoReplyId = autoReplyId,
                    onAutoReplyConsumed = { autoReplyId = null },
                )
            }
        }
        val lp = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ThemeLabIsland"
        }
        wm.addView(cv, lp)
        view = cv
        params = lp

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        ContextCompat.registerReceiver(service, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        battery.start()
        ringer.start()
        IslandHub.addHandler(demo)

        // A stale "editing" flag from an earlier run must not open the editor by itself.
        IslandHub.setEditing(false)
        job = scope.launch {
            combine(
                IslandHub.ui,
                IslandHub.settings,
                IslandHub.calibrating,
                combine(IslandHub.editing, IslandHub.homeHidesBar) { ed, home -> ed to home },
                IslandHub.listenerConnected,
            ) { ui, s, cal, (ed, home), connected ->
                HubState(ui, s, cal, ed, connected) to home
            }.collect { (st, home) ->
                handler.post {
                    lastUi = st.ui
                    lastSettings = st.settings
                    lastCalibrating = st.calibrating
                    lastEditing = st.editing
                    lastHomeHidesBar = home
                    lastListenerConnected = st.listenerConnected
                    recompute()
                }
            }
        }
    }

    /** Display size, rotation or cutout may have changed. */
    fun refresh() {
        handler.post { recompute() }
    }

    fun stop() {
        job?.cancel()
        scope.cancel()
        runCatching { service.unregisterReceiver(screenReceiver) }
        battery.stop()
        ringer.stop()
        demo.stop()
        IslandHub.removeHandler(demo)
        handler.removeCallbacksAndMessages(null)
        setTyping(false)
        HeadsUpGuard.restore(service)
        hideEditor()
        view?.let {
            runCatching { it.viewTreeObserver.removeOnWindowFocusChangeListener(windowFocusListener) }
            runCatching { wm.removeViewImmediate(it) }
        }
        view = null
        params = null
        settle = null
        owner.stop()
    }

    /** Size, density, camera cutout and orientation, read through WindowMetrics (API 30+, we need 31). */
    private fun readScreen(): ScreenInfo {
        val dm = service.resources.displayMetrics
        val metrics = runCatching { wm.currentWindowMetrics }
            .onFailure { Log.w(TAG, "currentWindowMetrics unavailable", it) }
            .getOrNull()
        if (metrics == null) {
            val landscape = dm.widthPixels > dm.heightPixels
            return ScreenInfo(dm.widthPixels, dm.density, null, landscape, "Display size only", 0)
        }
        val bounds = metrics.bounds
        val insets = metrics.windowInsets
        val statusBar = runCatching { insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top }.getOrDefault(0)
        // The display's own cutout first (the way Smart Island reads it), with the real shape of the hole; the window insets are the fallback.
        val display = runCatching { CutoutReader.fromDisplay(service, bounds.width(), dm.density) }
            .onFailure { Log.w(TAG, "display cutout unavailable", it) }
            .getOrNull()
        val rect = insets.displayCutout?.boundingRectTop
        val fromInsets = rect?.takeUnless { it.isEmpty }?.let { CutoutRect(it.left, it.top, it.right, it.bottom) }
        val source = when {
            display != null -> "Android reports a camera cutout (${display.source})"
            fromInsets != null -> "Android reports a camera cutout (window insets)"
            else -> "Android reports no camera cutout"
        }
        return ScreenInfo(
            bounds.width(), dm.density, display?.rect ?: fromInsets, bounds.width() > bounds.height(), source, statusBar,
            display?.exact == true,
        )
    }

    private fun recompute() {
        val v = view ?: return
        val s = lastSettings
        val screen = readScreen()
        val locked = keyguard?.isKeyguardLocked == true
        // The home screen of a theme that hides the status bar is not a fullscreen app.
        val covered = fullscreen && !lastHomeHidesBar
        val visible = s.enabled && !screen.landscape && !locked && !lastEditing && !(s.hideFullscreen && covered)
        if (lastUi.mode != IslandMode.EXPANDED) {
            setTyping(false)
            autoReplyId = null
        }
        if (s.enabled && s.demo) demo.start(service.packageName) else demo.stop()
        HeadsUpGuard.sync(service, s.enabled, s.suppressHeadsUp, lastListenerConnected, covered)

        val lay = IslandGeometry.layout(screen.cutout, screen.widthPx, screen.density, s, screen.exact)
        val p = IslandPresenter.present(
            lastUi, s, lay, screen.widthPx / screen.density, visible, System.currentTimeMillis(), lastCalibrating,
        )
        if (typingActive && (p.kind != PresentationKind.EXPANDED || (typingId != null && p.focused?.id != typingId))) {
            setTyping(false)
        }
        val info = describe(screen, lay, s)
        if (info != lastInfo) {
            lastInfo = info
            Log.i(TAG, info)
            IslandHub.setScreenInfo(info)
        }
        look = ThemeIsland(radius = s.islandTheme.radius)
        settingsState = s
        layout = lay
        calibrating = lastCalibrating
        presentation = p
        applyWindow(v, p, lay, screen.density)
        syncEditor(screen)
    }

    private fun showKeyboardSoon() {
        handler.removeCallbacks(showKeyboardRunnable)
        handler.postDelayed(showKeyboardRunnable, 60L)
        handler.postDelayed(showKeyboardRunnable, 220L)
    }

    /** The island never takes the keyboard from the app below, except while an answer is being typed. */
    private fun setTyping(on: Boolean, id: String? = null) {
        typingActive = on
        typingId = if (on) id else null
        if (!on) handler.removeCallbacks(showKeyboardRunnable)
        val lp = params ?: return
        val v = view ?: return
        if (!on) {
            runCatching { imm?.hideSoftInputFromWindow(v.windowToken, 0) }
            v.clearFocus()
        }
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val altFlag = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        val flags = if (on) lp.flags and flag.inv() and altFlag.inv() else lp.flags or flag
        val softMode = if (on) {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }
        if (flags != lp.flags || lp.softInputMode != softMode) {
            lp.flags = flags
            lp.softInputMode = softMode
            runCatching { wm.updateViewLayout(v, lp) }.onFailure { Log.w(TAG, "keyboard focus failed", it) }
        }
        if (on) {
            v.requestFocus()
            showKeyboardSoon()
        }
    }

    private fun describe(screen: ScreenInfo, lay: IslandLayout, s: IslandSettings): String {
        val cut = screen.cutout
        val hole = if (cut == null) {
            "no hole"
        } else {
            val used = if (screen.exact) cut else CutoutShape.hole(cut, screen.density, s.rawCutout)
            val reported = (if (screen.exact) "hole" else "reported") +
                " ${cut.width}x${cut.height} px at x ${cut.left} to ${cut.right}, y ${cut.top} to ${cut.bottom}"
            if (used == cut) reported else "$reported; used ${used.width}x${used.height} px at y ${used.top} to ${used.bottom}"
        }
        val orientation = if (screen.landscape) "landscape, island hidden" else "portrait"
        return "${screen.source} ($hole). Status bar ${(screen.statusBarPx / screen.density).roundToInt()} dp. " +
            "Screen ${screen.widthPx} px at ${"%.2f".format(screen.density)}x, $orientation. " +
            "Pill ${lay.pillHeightDp.roundToInt()} dp high, ${lay.topDp.roundToInt()} dp from the top, " +
            "centre ${lay.centerShiftDp.roundToInt()} dp from the middle."
    }

    private fun applyWindow(v: ComposeView, p: Presentation, lay: IslandLayout, density: Float) {
        val lp = params ?: return
        val shown = p.kind != PresentationKind.NONE
        val targetW = if (shown) (p.widthDp * density).roundToInt().coerceAtLeast(1) else 1
        val targetH = if (shown) (p.heightDp * density).roundToInt().coerceAtLeast(1) else 1
        // The hidden-island dot is centred on the pill row, not stuck to the top edge.
        val dotOffsetDp = if (p.kind == PresentationKind.DOT) max(0f, (lay.pillHeightDp - p.heightDp) / 2f) else 0f
        val x = (p.centerShiftDp * density).roundToInt()
        val y = if (shown) ((lay.topDp + dotOffsetDp) * density).roundToInt() else 0
        // Grow at once so no animation frame is clipped. Shrinking waits until the animation has finished.
        appliedW = max(appliedW, targetW)
        appliedH = max(appliedH, targetH)
        val flags = if (shown) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (lp.x != x || lp.y != y || lp.width != appliedW || lp.height != appliedH || lp.flags != flags) {
            lp.x = x
            lp.y = y
            lp.width = appliedW
            lp.height = appliedH
            lp.flags = flags
            runCatching { wm.updateViewLayout(v, lp) }.onFailure { Log.w(TAG, "updateViewLayout failed", it) }
        }
        settle?.let { handler.removeCallbacks(it) }
        settle = null
        if (appliedW != targetW || appliedH != targetH) {
            val r = Runnable {
                appliedW = targetW
                appliedH = targetH
                lp.width = targetW
                lp.height = targetH
                runCatching { wm.updateViewLayout(v, lp) }
            }
            settle = r
            handler.postDelayed(r, SETTLE_MS)
        }
    }

    /** Opens or closes the full-screen editor to match the hub's flag. */
    private fun syncEditor(screen: ScreenInfo) {
        if (lastEditing && screen.landscape) {
            IslandHub.setEditing(false)
        } else if (lastEditing && editor == null) {
            showEditor(screen)
        } else if (!lastEditing && editor != null) {
            hideEditor()
        }
    }

    /** The editor is a second window that covers the whole screen and takes every touch, which freezes what is behind it. */
    private fun showEditor(screen: ScreenInfo) {
        val density = screen.density
        val cut = screen.cutout?.takeUnless { it.isEmpty }
        val hole = cut?.let { if (screen.exact) it else CutoutShape.hole(it, density, lastSettings.rawCutout) }
        val holeDp = hole?.let { EditorHole(it.centerX / density, it.centerY / density, it.width / density, it.height / density) }
        val start = lastSettings
        val cv = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                IslandEditor(
                    start = start,
                    screenWidthDp = screen.widthPx / density,
                    hole = holeDp,
                    layoutFor = { st -> IslandGeometry.layout(screen.cutout, screen.widthPx, density, st, screen.exact) },
                    onSave = { e ->
                        IslandHub.updateSettings { cur -> IslandEdit.apply(cur, e) }
                        IslandHub.setEditing(false)
                    },
                    onCancel = { IslandHub.setEditing(false) },
                )
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ThemeLabIslandEditor"
        }
        runCatching { wm.addView(cv, lp) }
            .onSuccess { editor = cv }
            .onFailure {
                Log.w(TAG, "editor window failed", it)
                IslandHub.setEditing(false)
            }
    }

    private fun hideEditor() {
        editor?.let { runCatching { wm.removeViewImmediate(it) } }
        editor = null
    }

    /** The owner of the activity opens it (a notification's own intent); otherwise the app is launched. */
    private fun open(a: IslandActivity) {
        // A tap on the pill or on a message peek expands the island first. Only a tap on the open card opens the app.
        val kind = presentation.kind
        val peek = a.kind == IslandKind.MESSAGE || a.kind == IslandKind.NOTIFICATION
        if (kind == PresentationKind.COLLAPSED || (kind == PresentationKind.ALERT && peek)) {
            if (kind == PresentationKind.ALERT) skipDismiss = a.id
            IslandHub.expand(a)
            return
        }
        if (a.id == NotifIndicator.ID) {
            // The marker only says that something waits. The notification shade is where it is read.
            IslandHub.indicatorClear()
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            return
        }
        if (IslandHub.open(a)) return
        val pkg = a.pkg ?: return
        val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
    }
}
