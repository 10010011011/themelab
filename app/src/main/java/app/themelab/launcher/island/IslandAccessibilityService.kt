package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent

private const val TAG = "ThemeLabIsland"

/**
 * Hosts the island overlay. Accessibility overlays are allowed above the status bar and into the
 * camera cutout, and need no "display over other apps" permission. The service reads no screen content.
 */
class IslandAccessibilityService : AccessibilityService() {
    private var controller: IslandWindowController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "service connected")
        controller?.stop()
        controller = IslandWindowController(this).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "service unbound")
        controller?.stop()
        controller = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        Log.i(TAG, "service destroyed")
        controller?.stop()
        controller = null
        super.onDestroy()
    }
}
