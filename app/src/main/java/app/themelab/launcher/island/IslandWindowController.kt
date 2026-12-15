package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Surface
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

/**
 * Owns the island's overlay window. The window always hugs the pill: it grows at once when the
 * island grows and shrinks after the animation, so touches outside the pill reach the app below.
 */
class IslandWindowController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val displays = service.getSystemService(DisplayManager::class.java)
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
    private var shownW = 1
    private var shownH = 1
    private var lastUi = IslandUiState()
    private var lastSettings = IslandSettings()

    private var presentation by mutableStateOf(Presentation.NONE)
    private var layout by mutableStateOf(IslandGeometry.layout(null, 1080, 2.75f, IslandSettings()))
    private var settingsState by mutableStateOf(IslandSettings())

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
            setContent { IslandOverlay(presentation, settingsState, layout, callbacks) }
        }
        val lp = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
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
        }
        ContextCompat.registerReceiver(service, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        battery.start()
        ringer.start()
        IslandHub.setActionHandler { id, action -> demo.onAction(id, action) }

        job = scope.launch {
            combine(IslandHub.ui, IslandHub.settings) { ui, s -> ui to s }.collect { (ui, s) ->
                handler.post {
                    lastUi = ui
                    lastSettings = s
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
        IslandHub.setActionHandler(null)
        settle?.let { handler.removeCallbacks(it) }
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null
        params = null
        owner.stop()
    }

    private fun recompute() {
        val v = view ?: return
        val s = lastSettings
        val display = displays.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        val density = metrics.density
        val cutout = display.cutout?.boundingRectTop?.takeUnless { it.isEmpty }
            ?.let { CutoutRect(it.left, it.top, it.right, it.bottom) }
        val landscape = display.rotation == Surface.ROTATION_90 || display.rotation == Surface.ROTATION_270
        val locked = keyguard?.isKeyguardLocked == true
        val visible = s.enabled && !landscape && !locked

        if (s.enabled && s.demo) demo.start(service.packageName) else demo.stop()

        val lay = IslandGeometry.layout(cutout, metrics.widthPixels, density, s)
        val p = IslandPresenter.present(lastUi, s, lay, metrics.widthPixels / density, visible)
        settingsState = s
        layout = lay
        presentation = p
        applyWindow(v, p, lay, density)
    }

    private fun applyWindow(v: ComposeView, p: Presentation, lay: IslandLayout, density: Float) {
        val lp = params ?: return
        val shown = p.kind != PresentationKind.NONE
        val targetW = if (shown) (p.widthDp * density).roundToInt().coerceAtLeast(1) else 1
        val targetH = if (shown) (p.heightDp * density).roundToInt().coerceAtLeast(1) else 1
        // The hidden-island dot is centred on the pill row, not stuck to the top edge.
        val dotOffsetDp = if (p.kind == PresentationKind.DOT) max(0f, (lay.pillHeightDp - p.heightDp) / 2f) else 0f
        lp.x = (p.centerShiftDp * density).roundToInt()
        lp.y = if (shown) ((lay.topDp + dotOffsetDp) * density).roundToInt() else 0
        lp.flags = if (shown) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        // Grow at once so the animation is never clipped; shrink after it has finished.
        lp.width = max(targetW, shownW)
        lp.height = max(targetH, shownH)
        runCatching { wm.updateViewLayout(v, lp) }
        shownW = lp.width
        shownH = lp.height
        settle?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            lp.width = targetW
            lp.height = targetH
            runCatching { wm.updateViewLayout(v, lp) }
            shownW = targetW
            shownH = targetH
        }
        settle = r
        handler.postDelayed(r, SETTLE_MS)
    }

    private fun open(a: IslandActivity) {
        val pkg = a.pkg ?: return
        val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
    }

    private companion object {
        const val SETTLE_MS = 340L
    }
}
