package app.themelab.launcher.system

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.themelab.launcher.ui.FeedOverlay
import com.google.android.libraries.launcherclient.ILauncherOverlay
import com.google.android.libraries.launcherclient.ILauncherOverlayCallback

/**
 * Google's feed panel, drawn by the Google app over the home screen: it follows the finger and no app is opened.
 * The Google app decides who gets it. Since version 17.82 (December 2026) that is launchers installed as part of the
 * system, or debuggable ones on a debug build of Android. Everyone else is turned away, [available] stays false and
 * the home screen slides in ThemeLab's own page. Nothing here needs the internet permission.
 */
class DiscoverFeed(private val activity: Activity) : FeedOverlay {

    override var available by mutableStateOf(false)
        private set
    override var progress by mutableFloatStateOf(0f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var overlay: ILauncherOverlay? = null
    private var bound = false

    /** Bit 1: the activity is started. Bit 2: it is resumed. */
    private var state = 0

    private val callback = object : ILauncherOverlayCallback.Stub() {
        override fun overlayScrollChanged(value: Float) {
            main.post { progress = value.coerceIn(0f, 1f) }
        }

        override fun overlayStatusChanged(status: Int) {
            main.post {
                available = status and 1 != 0
                if (!available) progress = 0f
            }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            overlay = ILauncherOverlay.Stub.asInterface(service)
            attach()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            overlay = null
            available = false
            progress = 0f
        }

        /** The Google app was updated or removed: this binding never comes back by itself. */
        override fun onBindingDied(name: ComponentName) {
            disconnect()
            connect()
        }

        override fun onNullBinding(name: ComponentName) {
            disconnect()
        }
    }

    fun connect() {
        if (bound || !installed(activity)) return
        var flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
        // Without this, Android 14 and newer stop a tapped story in the panel from opening.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) flags = flags or Context.BIND_ALLOW_ACTIVITY_STARTS
        bound = runCatching {
            activity.bindService(intent(activity.packageName, Process.myUid()), connection, flags)
        }.onFailure { Log.i(TAG, "no overlay service", it) }.getOrDefault(false)
        // Android keeps a record of a refused binding until it is given back.
        if (!bound) runCatching { activity.unbindService(connection) }
    }

    fun disconnect() {
        if (bound) runCatching { activity.unbindService(connection) }
        bound = false
        overlay = null
        available = false
        progress = 0f
    }

    /** The panel is drawn on a window that belongs to this activity, so its token goes to the Google app. */
    fun attach() {
        val o = overlay ?: return
        val lp = activity.window?.attributes?.takeIf { it.token != null } ?: return
        call {
            o.windowAttached2(
                Bundle().apply {
                    putParcelable("layout_params", lp)
                    putParcelable("configuration", activity.resources.configuration)
                    putInt("client_options", OPTION_OVERLAY)
                },
                callback,
            )
            o.setActivityState(state)
        }
    }

    fun detach(changingConfigurations: Boolean) = call { overlay?.windowDetached(changingConfigurations) }

    fun onStart() = setState(state or STARTED)
    fun onStop() = setState(state and STARTED.inv())
    fun onResume() = setState(state or RESUMED)
    fun onPause() = setState(state and RESUMED.inv())

    private fun setState(next: Int) {
        state = next
        call { overlay?.setActivityState(state) }
    }

    override fun startScroll() = call { overlay?.startScroll() }
    override fun scroll(progress: Float) = call { overlay?.onScroll(progress) }
    override fun endScroll() = call { overlay?.endScroll() }

    override fun close() {
        if (progress > 0f) call { overlay?.closeOverlay(ANIMATE) }
    }

    private fun call(block: () -> Unit) {
        runCatching(block).onFailure { Log.i(TAG, "overlay call failed", it) }
    }

    companion object {
        const val GOOGLE = "com.google.android.googlequicksearchbox"
        const val ACTION = "com.android.launcher3.WINDOW_OVERLAY"

        private const val TAG = "ThemeLabFeed"
        private const val STARTED = 1
        private const val RESUMED = 2
        private const val OPTION_OVERLAY = 1
        private const val ANIMATE = 1

        /** The address the Google app expects: who is asking, and which versions of the protocol it speaks. */
        fun intent(pkg: String, uid: Int): Intent =
            Intent(ACTION).setPackage(GOOGLE).setData(Uri.parse("app://$pkg:$uid?v=7&cv=9"))

        fun installed(context: Context): Boolean = runCatching { context.packageManager.getPackageInfo(GOOGLE, 0) }.isSuccess
    }
}
