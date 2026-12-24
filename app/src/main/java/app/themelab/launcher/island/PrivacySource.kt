package app.themelab.launcher.island

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper

/**
 * Quiet indicators while some app uses a camera or the microphone. Android tells every app when a camera becomes
 * unavailable, which is when another app opens it, and it lists the recordings that run on the phone with the app's
 * name removed. So the island can say that something records, but not what; no permission is needed for either.
 */
class PrivacySource(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val camera = context.getSystemService(CameraManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val busy = HashSet<String>()
    private var started = false

    private val cameras = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            busy.add(cameraId)
            show(SystemEvents.CAMERA_ID, true) { SystemEvents.camera() }
        }

        override fun onCameraAvailable(cameraId: String) {
            busy.remove(cameraId)
            show(SystemEvents.CAMERA_ID, busy.isNotEmpty()) { SystemEvents.camera() }
        }
    }

    private val recordings = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) = microphone(configs.orEmpty())
    }

    private val shown = HashSet<String>()

    fun start() {
        if (started) return
        started = true
        runCatching { camera.registerAvailabilityCallback(cameras, main) }
            .onFailure { IslandHub.log("camera events unavailable: ${it.javaClass.simpleName}") }
        runCatching {
            audio.registerAudioRecordingCallback(recordings, main)
            microphone(audio.activeRecordingConfigurations)
        }.onFailure { IslandHub.log("microphone events unavailable: ${it.javaClass.simpleName}") }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { camera.unregisterAvailabilityCallback(cameras) }
        runCatching { audio.unregisterAudioRecordingCallback(recordings) }
        busy.clear()
        shown.toList().forEach { IslandHub.remove(it) }
        shown.clear()
    }

    /** A recording that Android has silenced hears nothing, so it does not count. */
    private fun microphone(active: List<AudioRecordingConfiguration>) =
        show(SystemEvents.MIC_ID, active.any { !it.isClientSilenced }) {
            // Timed from now, so the island shows how long the recording has run.
            SystemEvents.microphone().copy(clock = ClockSpec(System.currentTimeMillis(), countDown = false))
        }

    private fun show(id: String, on: Boolean, activity: () -> IslandActivity) {
        if (on == id in shown) return
        if (on) {
            shown += id
            IslandHub.post(activity())
        } else {
            shown -= id
            IslandHub.remove(id)
        }
    }
}
