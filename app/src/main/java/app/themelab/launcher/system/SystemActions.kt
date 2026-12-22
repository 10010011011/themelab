package app.themelab.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import app.themelab.launcher.island.IslandAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** Things the phone does for the home screen. Each tries the ways that are open right now, best one first. */
object SystemActions {

    private fun global(action: Int): Boolean = IslandAccessibilityService.current?.performGlobalAction(action) == true

    private fun viaShizuku(command: List<String>): Boolean {
        if (ShizukuBridge.state.value != ShizukuState.READY) return false
        ShizukuBridge.async(command)
        return true
    }

    /** The way launchers have always opened the shade. It needs only the EXPAND_STATUS_BAR permission. */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun statusBar(context: Context, method: String): Boolean = runCatching {
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(context.getSystemService("statusbar"))
    }.isSuccess

    fun openNotifications(context: Context): Boolean =
        global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) || statusBar(context, "expandNotificationsPanel") ||
            viaShizuku(ShizukuCommands.openNotifications())

    fun openQuickSettings(context: Context): Boolean =
        global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) || statusBar(context, "expandSettingsPanel") ||
            viaShizuku(ShizukuCommands.openQuickSettings())

    /** Locks the way the power button does, so the fingerprint reader still works afterwards. False when nothing allows it. */
    fun lockScreen(): Boolean = global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) || viaShizuku(ShizukuCommands.lockScreen())

    /** Whether [lockScreen] can work, for the settings screen. */
    fun canLock(): Boolean = IslandAccessibilityService.current != null || ShizukuBridge.state.value == ShizukuState.READY

    /** Android's own uninstall question. */
    fun uninstall(context: Context, pkg: String, user: UserHandle): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).putExtra(Intent.EXTRA_USER, user).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    fun searchWeb(context: Context, text: String): Boolean {
        val tries = listOf(
            Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", text),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(text))),
        )
        return tries.any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    fun searchStore(context: Context, text: String): Boolean {
        val tries = listOf("market://search?q=", "https://play.google.com/store/search?q=").map { Intent(Intent.ACTION_VIEW, Uri.parse(it + Uri.encode(text))) }
        return tries.any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}

/** The flashlight. Neither seeing nor switching it needs the camera permission. */
object Torch {
    private val flow = MutableStateFlow(false)
    private val io = Executors.newSingleThreadExecutor()
    private var camera: CameraManager? = null
    private var id: String? = null

    val on: StateFlow<Boolean> = flow.asStateFlow()

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (id == null || cameraId == id) {
                id = cameraId
                flow.value = enabled
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == id) flow.value = false
        }
    }

    fun init(context: Context) {
        if (camera != null) return
        val manager = context.applicationContext.getSystemService(CameraManager::class.java) ?: return
        camera = manager
        // Listing cameras talks to the camera service, which can be slow right after a boot.
        io.execute {
            id = runCatching {
                manager.cameraIdList.firstOrNull { c ->
                    val facts = manager.getCameraCharacteristics(c)
                    facts.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        facts.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
            }.getOrNull()
            runCatching { manager.registerTorchCallback(callback, Handler(Looper.getMainLooper())) }
        }
    }

    /** False when the phone has no flashlight or a camera app is using it. */
    fun toggle(): Boolean = set(!flow.value)

    fun set(enabled: Boolean): Boolean {
        val c = id ?: return false
        return runCatching { camera?.setTorchMode(c, enabled) }.isSuccess
    }
}
