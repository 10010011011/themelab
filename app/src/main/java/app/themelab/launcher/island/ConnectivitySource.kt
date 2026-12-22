package app.themelab.launcher.island

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Announces a Wi-Fi network, a Bluetooth audio device or a headset that connects, with a short pop-up.
 * What is already connected when the service starts is not news. Without the Nearby devices permission Bluetooth is
 * read from the audio outputs, so a device that carries no audio (a watch) is not seen; with it, [BluetoothSource]
 * takes over and knows names and battery levels.
 */
class ConnectivitySource(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val last = HashMap<SystemEvents.Link, Long>()
    private var armedAt = 0L
    private var started = false

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            announce(SystemEvents.Link.WIFI, "")
        }
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            for (d in addedDevices) {
                if (!d.isSink) continue
                val link = SystemEvents.linkOfAudioType(d.type) ?: continue
                if (link == SystemEvents.Link.BLUETOOTH && BluetoothSource.allowed(context)) continue
                announce(link, d.productName?.toString().orEmpty())
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        // Both callbacks first report what is connected right now; that is ignored for a moment.
        armedAt = SystemClock.elapsedRealtime() + ARM_MS
        runCatching {
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            connectivity.registerNetworkCallback(request, wifi, main)
        }.onFailure { IslandHub.log("Wi-Fi events unavailable: ${it.javaClass.simpleName}") }
        runCatching { audio.registerAudioDeviceCallback(devices, main) }
            .onFailure { IslandHub.log("headset events unavailable: ${it.javaClass.simpleName}") }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { connectivity.unregisterNetworkCallback(wifi) }
        runCatching { audio.unregisterAudioDeviceCallback(devices) }
    }

    private fun announce(link: SystemEvents.Link, name: String) {
        val now = SystemClock.elapsedRealtime()
        if (now < armedAt) return
        if (!SystemEvents.shouldAnnounce(last[link] ?: 0L, now)) return
        last[link] = now
        if (!IslandHub.settings.value.showConnections) return
        IslandHub.post(SystemEvents.connected(link, name))
    }

    private companion object {
        const val ARM_MS = 2_500L
    }
}
