package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import app.themelab.launcher.Lab
import app.themelab.launcher.PausedActivity

private const val TAG = "ThemeLabIsland"

/**
 * Hosts the island overlay. Accessibility overlays are allowed above the status bar and into the camera cutout, and
 * need no "display over other apps" permission. It is told which app comes to the front, which is how apps that are
 * paused for the day are closed. The only screen it reads is Android's recent apps screen (see [RecentsDismiss]).
 */
class IslandAccessibilityService : AccessibilityService() {
    private var controller: IslandWindowController? = null
    private var stops: List<() -> Unit> = emptyList()
    private var recents: RecentsDismiss? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "service connected")
        Lab.init(applicationContext)
        stopAll()
        controller = IslandWindowController(this).also { it.start() }
        val connections = ConnectivitySource(this).also { it.start() }
        val audioDevices = DeviceSource(this).also { it.start() }
        val dismiss = RecentsDismiss(this).also { it.start() }
        recents = dismiss
        val privacy = PrivacySource(this).also { it.start() }
        val modes = ModeSource(this).also { it.start() }
        val torch = TorchSource().also { it.start() }
        val agenda = AgendaSource(this).also { it.start() }
        stops = listOf(connections::stop, audioDevices::stop, dismiss::stop, privacy::stop, modes::stop, torch::stop, agenda::stop)
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        recents?.onEvent(event)
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || !Lab.pause.isPaused(pkg)) return
        // Home first: otherwise closing the message would lead straight back into the app.
        performGlobalAction(GLOBAL_ACTION_HOME)
        if (PausedActivity.show(this, pkg)) IslandHub.log("closed $pkg: paused for today")
    }

    override fun onInterrupt() = Unit

    private fun stopAll() {
        current = null
        recents = null
        stops.forEach { it() }
        stops = emptyList()
        controller?.stop()
        controller = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "service unbound")
        stopAll()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        Log.i(TAG, "service destroyed")
        stopAll()
        super.onDestroy()
    }

    companion object {
        /** The running service, through which the home screen locks the screen and opens the notification shade. */
        @Volatile
        var current: IslandAccessibilityService? = null
            private set
    }
}
