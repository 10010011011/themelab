package app.themelab.launcher.island

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Announces a Wi-Fi network that connects, keeps a marker while the phone's hotspot is on, and shows an open padlock
 * when the phone is unlocked. What is already connected when the service starts is not news.
 */
class ConnectivitySource(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var lastWifi = 0L
    private var armedAt = 0L
    private var started = false

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val now = SystemClock.elapsedRealtime()
            if (now < armedAt || !SystemEvents.shouldAnnounce(lastWifi, now)) return
            lastWifi = now
            if (IslandHub.settings.value.showConnections) IslandHub.alert(SystemEvents.connected(SystemEvents.Link.WIFI, ""))
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT ->
                    if (IslandHub.settings.value.showUnlock && keyguard?.isDeviceSecure == true) IslandHub.alert(DeviceLogic.unlock())
                HOTSPOT_CHANGED ->
                    if (intent.getIntExtra("wifi_state", 0) == HOTSPOT_ON) {
                        IslandHub.post(DeviceLogic.hotspot())
                    } else {
                        IslandHub.remove(DeviceLogic.HOTSPOT_ID)
                    }
            }
        }
    }

    private val opener = object : IslandHandler {
        override fun onOpen(activity: IslandActivity): Boolean {
            if (activity.id != DeviceLogic.HOTSPOT_ID) return false
            return open(context, Intent("android.settings.TETHER_SETTINGS")) || open(context, Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
    }

    fun start() {
        if (started) return
        started = true
        // The network callback first reports what is connected right now; that is ignored for a moment.
        armedAt = SystemClock.elapsedRealtime() + ARM_MS
        runCatching {
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            connectivity.registerNetworkCallback(request, wifi, main)
        }.onFailure { IslandHub.log("Wi-Fi events unavailable: ${it.javaClass.simpleName}") }
        IslandHub.addHandler(opener)
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(HOTSPOT_CHANGED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { connectivity.unregisterNetworkCallback(wifi) }
        runCatching { context.unregisterReceiver(receiver) }
        IslandHub.removeHandler(opener)
        IslandHub.remove(DeviceLogic.HOTSPOT_ID)
    }

    private companion object {
        const val ARM_MS = 2_500L
        /** Not in the public API, but every app may listen to it. 13 means the hotspot is on. */
        const val HOTSPOT_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        const val HOTSPOT_ON = 13
    }
}

private fun open(context: Context, intent: Intent): Boolean =
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/**
 * Earbuds, headphones and Bluetooth speakers. A connection pops up once, then stays on the island with its battery
 * level until it goes away. What is connected is read from the audio outputs, so it is right also after a restart of
 * the service. Names and battery levels need the Nearby devices permission.
 */
class DeviceSource(private val context: Context) : IslandHandler {
    private data class Device(val name: String, val address: String)

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val present = HashMap<SystemEvents.Link, Device>()
    private val posted = HashMap<SystemEvents.Link, IslandActivity>()
    private val hidden = HashSet<SystemEvents.Link>()
    private val announced = HashMap<SystemEvents.Link, Long>()
    private val levels = HashMap<String, Int>()
    private var armed = false
    private var started = false
    private val refresh = Runnable { refresh() }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = later(SETTLE_MS)
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = later(GONE_MS)
    }

    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val device = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            val address = device.address
            when (i.action) {
                BATTERY_CHANGED -> {
                    levels[address] = i.getIntExtra(BATTERY_LEVEL, -1)
                    refresh()
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> main.postDelayed({ announceSilent(device) }, SETTLE_MS * 2)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    levels.remove(address)
                    later(GONE_MS)
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        IslandHub.addHandler(this)
        runCatching { audio.registerAudioDeviceCallback(devices, main) }
            .onFailure { IslandHub.log("headset events unavailable: ${it.javaClass.simpleName}") }
        val filter = IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply {
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BATTERY_CHANGED)
        }
        // These come from the Bluetooth app and not from the system itself, so the receiver has to be open. Only Android may send them.
        ContextCompat.registerReceiver(context, bluetooth, filter, ContextCompat.RECEIVER_EXPORTED)
        // What is connected now gets its place on the island without a pop-up.
        refresh()
        armed = true
        scope.launch { IslandHub.settings.map { it.keepDevices }.distinctUntilChanged().collect { refresh() } }
    }

    fun stop() {
        if (!started) return
        started = false
        armed = false
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        runCatching { audio.unregisterAudioDeviceCallback(devices) }
        runCatching { context.unregisterReceiver(bluetooth) }
        IslandHub.removeHandler(this)
        posted.keys.toList().forEach { IslandHub.remove(DeviceLogic.id(it)) }
        posted.clear()
        present.clear()
    }

    private fun later(ms: Long) {
        main.removeCallbacks(refresh)
        main.postDelayed(refresh, ms)
    }

    private fun outputs(): Map<SystemEvents.Link, Device> {
        val found = HashMap<SystemEvents.Link, Device>()
        for (d in audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            val link = SystemEvents.linkOfAudioType(d.type) ?: continue
            // A wired headset is listed under the phone's own name, so it gets none.
            val name = if (link == SystemEvents.Link.BLUETOOTH) d.productName?.toString()?.trim().orEmpty() else ""
            if (found[link]?.address.isNullOrEmpty()) found[link] = Device(name, d.address)
        }
        return found
    }

    private fun refresh() {
        if (!started) return
        val settings = IslandHub.settings.value
        val now = runCatching { outputs() }.getOrNull() ?: return
        for (link in SystemEvents.Link.entries) {
            val device = now[link]
            if (device == null) {
                present.remove(link)
                hidden.remove(link)
                if (posted.remove(link) != null) IslandHub.remove(DeviceLogic.id(link))
                continue
            }
            val battery = if (link == SystemEvents.Link.BLUETOOTH) batteryOf(device) else null
            val previous = present.put(link, device)
            val isNew = previous == null || (device.address.isNotEmpty() && previous.address != device.address)
            if (isNew) hidden.remove(link)
            val time = SystemClock.elapsedRealtime()
            if (isNew && armed && settings.showConnections && SystemEvents.shouldAnnounce(announced[link] ?: 0L, time)) {
                announced[link] = time
                IslandHub.alert(SystemEvents.connected(link, device.name, battery))
            }
            if (!settings.keepDevices || link in hidden) {
                if (posted.remove(link) != null) IslandHub.remove(DeviceLogic.id(link))
                continue
            }
            val activity = DeviceLogic.status(link, device.name, battery, posted[link]?.postedAt ?: time)
            if (posted.put(link, activity) != activity) IslandHub.post(activity)
        }
    }

    private fun allowed(): Boolean =
        context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The level Android last reported; for a device that was already connected, what Android still remembers. */
    @SuppressLint("MissingPermission", "DiscouragedPrivateApi", "PrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
    private fun batteryOf(device: Device): Int? {
        levels[device.address]?.takeIf { it in 0..100 }?.let { return it }
        if (!allowed()) return null
        return runCatching {
            val bonded = context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            val match = bonded.firstOrNull { it.address == device.address } ?: bonded.firstOrNull { (it.alias ?: it.name) == device.name }
            // Not part of the public API; where Android refuses, the level arrives with the next report instead.
            match?.let { it.javaClass.getMethod("getBatteryLevel").invoke(it) as? Int }
        }.getOrNull()?.takeIf { it in 0..100 }
    }

    /** A Bluetooth device that carries no audio (a watch, a keyboard) only says that it connected. */
    @SuppressLint("MissingPermission") // The message that leads here only arrives with the permission.
    private fun announceSilent(device: BluetoothDevice) {
        if (!started || !allowed() || !IslandHub.settings.value.showConnections) return
        val name = runCatching { device.alias ?: device.name }.getOrNull().orEmpty()
        if (present[SystemEvents.Link.BLUETOOTH] != null) return
        IslandHub.alert(SystemEvents.connected(SystemEvents.Link.BLUETOOTH, name))
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (activityId == MediaLogic.ID && actionId == "output") return outputPicker()
        val link = SystemEvents.Link.entries.firstOrNull { DeviceLogic.id(it) == activityId } ?: return false
        when (actionId) {
            "hide" -> {
                hidden.add(link)
                refresh()
            }
            "sound" -> open(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
        return true
    }

    override fun onOpen(activity: IslandActivity): Boolean {
        if (activity.kind != IslandKind.DEVICE) return false
        return open(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    /** Android's own list of places the music can play, from System UI, or from Settings where that is missing. */
    private fun outputPicker(): Boolean {
        val dialog = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").setPackage("com.android.systemui")
        val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
        return open(context, panel) || runCatching { context.sendBroadcast(dialog) }.isSuccess
    }

    private companion object {
        const val SETTLE_MS = 1_400L
        const val GONE_MS = 300L
        const val BATTERY_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    }
}
