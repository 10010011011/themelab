package app.themelab.launcher.island

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/**
 * A quiet indicator while some app uses a camera. Android tells every app when a camera becomes unavailable,
 * which is when another app opens it. The microphone is not listed: Android gives no app a way to see
 * that another app records.
 */
class PrivacySource(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val camera = context.getSystemService(CameraManager::class.java)
    private val busy = HashSet<String>()
    private var shown = false
    private var started = false

    private val callback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            busy.add(cameraId)
            publish()
        }

        override fun onCameraAvailable(cameraId: String) {
            busy.remove(cameraId)
            publish()
        }
    }

    fun start() {
        if (started) return
        started = true
        runCatching { camera.registerAvailabilityCallback(callback, main) }
            .onFailure { IslandHub.log("camera events unavailable: ${it.javaClass.simpleName}") }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { camera.unregisterAvailabilityCallback(callback) }
        busy.clear()
        publish()
    }

    private fun publish() {
        val inUse = busy.isNotEmpty()
        if (inUse == shown) return
        shown = inUse
        if (inUse) IslandHub.post(SystemEvents.camera()) else IslandHub.remove(SystemEvents.CAMERA_ID)
    }
}
