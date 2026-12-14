package app.themelab.launcher.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent

/**
 * Hosts the island overlay. Accessibility overlays are allowed above the status bar and into the
 * camera cutout, and need no "display over other apps" permission. The service reads no screen content.
 */
class IslandAccessibilityService : AccessibilityService() {
    private var controller: IslandWindowController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        controller?.stop()
        controller = IslandWindowController(this).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.refresh()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        controller?.stop()
        controller = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        controller?.stop()
        controller = null
        super.onDestroy()
    }
}
