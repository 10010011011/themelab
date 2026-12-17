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
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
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
)

/**
 * Owns the island's overlay window. The window hugs the pill: it grows at once when the island
 * grows and shrinks after the animation, so touches outside the pill reach the app below.
 */
class IslandWindowController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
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

    private var presentation by mutableStateOf(Presentation.NONE)
    private var layout by mutableStateOf(IslandGeometry.layout(null, 1080, 2.75f, IslandSettings()))
    private var settingsState by mutableStateOf(IslandSettings())
    private var calibrating by mutableStateOf(false)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            recompute()
        }
    }

    private val callbacks = IslandCallbacks(
        onOpen = { open(it) },
        onMode = { IslandHub.setMode(it) },
        onCycle = { IslandHub.cycle(it) },
        onAction = { id, action -> IslandHub.performAction(id, action) },
        onDismiss = { IslandHub.remove(it) },
        onHaptic = {
            if (lastSettings.haptics) view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        },
    )

    fun start() {
        IslandHub.init(service)
        owner.start()
        val cv = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            // A tap anywhere outside the window closes an open card.
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE && lastUi.mode == IslandMode.EXPANDED) {
                    IslandHub.setMode(IslandMode.COLLAPSED)
                }
                false
            }
            setContent { IslandOverlay(presentation, settingsState, layout, calibrating, callbacks) }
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
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        ContextCompat.registerReceiver(service, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        battery.start()
        ringer.start()
        IslandHub.addHandler(demo)

        job = scope.launch {
            combine(IslandHub.ui, IslandHub.settings, IslandHub.calibrating) { ui, s, cal -> Triple(ui, s, cal) }
                .collect { (ui, s, cal) ->
                    handler.post {
                        lastUi = ui
                        lastSettings = s
                        lastCalibrating = cal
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
        view?.let { runCatching { wm.removeViewImmediate(it) } }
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
        val rect = insets.displayCutout?.boundingRectTop
        val cutout = rect?.takeUnless { it.isEmpty }?.let { CutoutRect(it.left, it.top, it.right, it.bottom) }
        val statusBar = runCatching { insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top }.getOrDefault(0)
        val source = if (cutout != null) "Android reports a camera cutout" else "Android reports no camera cutout"
        return ScreenInfo(bounds.width(), dm.density, cutout, bounds.width() > bounds.height(), source, statusBar)
    }

    private fun recompute() {
        val v = view ?: return
        val s = lastSettings
        val screen = readScreen()
        val locked = keyguard?.isKeyguardLocked == true
        val visible = s.enabled && !screen.landscape && !locked
        if (s.enabled && s.demo) demo.start(service.packageName) else demo.stop()

        val lay = IslandGeometry.layout(screen.cutout, screen.widthPx, screen.density, s)
        val p = IslandPresenter.present(
            lastUi, s, lay, screen.widthPx / screen.density, visible, System.currentTimeMillis(), lastCalibrating,
        )
        val info = describe(screen, lay, s)
        if (info != lastInfo) {
            lastInfo = info
            Log.i(TAG, info)
            IslandHub.setScreenInfo(info)
        }
        settingsState = s
        layout = lay
        calibrating = lastCalibrating
        presentation = p
        applyWindow(v, p, lay, screen.density)
    }

    private fun describe(screen: ScreenInfo, lay: IslandLayout, s: IslandSettings): String {
        val cut = screen.cutout
        val hole = if (cut == null) {
            "no hole"
        } else {
            val used = CutoutShape.hole(cut, screen.density, s.rawCutout)
            val reported = "reported ${cut.width}x${cut.height} px at x ${cut.left} to ${cut.right}, y ${cut.top} to ${cut.bottom}"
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

    /** The owner of the activity opens it (a notification's own intent); otherwise the app is launched. */
    private fun open(a: IslandActivity) {
        if (IslandHub.open(a)) return
        val pkg = a.pkg ?: return
        val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
    }
}
