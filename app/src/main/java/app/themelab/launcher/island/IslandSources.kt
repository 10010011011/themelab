package app.themelab.launcher.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** Charging and low-battery alerts. The state present at start is recorded silently, so nothing alerts on start. */
class BatterySource(private val context: Context) {
    private var lastPlugged: Boolean? = null
    private var lowAlerted = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            handle(intent)
        }
    }

    fun start() {
        // Registering returns the sticky battery state at once. It is recorded without an alert.
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let { handle(it) }
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun handle(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else return
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val previous = lastPlugged
        lastPlugged = plugged
        if (previous == null) return
        if (plugged != previous) {
            if (plugged) {
                IslandHub.post(
                    IslandActivity(
                        id = "battery", kind = IslandKind.CHARGING, glyph = Glyph.BOLT,
                        title = "Charging", subtitle = "$pct%", compactText = "$pct%", transientMs = 3500L,
                    ),
                )
            } else {
                IslandHub.remove("battery")
            }
        } else if (!plugged && pct <= 15 && !lowAlerted) {
            lowAlerted = true
            IslandHub.post(
                IslandActivity(
                    id = "battery-low", kind = IslandKind.CHARGING, glyph = Glyph.BOLT,
                    title = "Battery low", subtitle = "$pct% left", compactText = "$pct%", transientMs = 5000L,
                ),
            )
        } else if (pct > 20) {
            lowAlerted = false
        }
    }
}

/** Silent, vibrate and ringer changes. */
class RingerSource(private val context: Context) {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            val (title, subtitle) = when (am.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent" to "Ringer off"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate" to "Ringer off"
                else -> "Ringer" to "Sound on"
            }
            IslandHub.post(
                IslandActivity(
                    id = "ringer", kind = IslandKind.SYSTEM, glyph = Glyph.BELL,
                    title = title, subtitle = subtitle, transientMs = 2200L,
                ),
            )
        }
    }

    fun start() {
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
    }
}

/** Two sample activities (a timer and a music player) so the island can be seen and tuned without real ones. */
class DemoSource {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var pkg: String? = null
    private var seconds = 754
    private var timerRunning = true
    private var playing = true

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (timerRunning) seconds++
            publishTimer()
            handler.postDelayed(this, 1000L)
        }
    }

    fun start(packageName: String) {
        if (running) return
        running = true
        pkg = packageName
        publishTimer()
        publishMedia()
        handler.postDelayed(tick, 1000L)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        IslandHub.remove(TIMER_ID)
        IslandHub.remove(MEDIA_ID)
    }

    fun onAction(activityId: String, actionId: String) {
        if (!running) return
        if (activityId == TIMER_ID && actionId == "toggle") {
            timerRunning = !timerRunning
            publishTimer()
        } else if (activityId == MEDIA_ID && actionId == "toggle") {
            playing = !playing
            publishMedia()
        }
    }

    private fun publishTimer() {
        IslandHub.post(
            IslandActivity(
                id = TIMER_ID, kind = IslandKind.TIMER, glyph = Glyph.TIMER,
                title = "Guitar practice", subtitle = if (timerRunning) "Running" else "Paused",
                compactText = "%d:%02d".format(seconds / 60, seconds % 60),
                actions = listOf(IslandAction("toggle", if (timerRunning) Glyph.PAUSE else Glyph.PLAY, "Pause or resume")),
                pkg = pkg,
            ),
        )
    }

    private fun publishMedia() {
        IslandHub.post(
            IslandActivity(
                id = MEDIA_ID, kind = IslandKind.MEDIA, glyph = Glyph.NOTE,
                title = "Midnight City", subtitle = "M83 (demo)", progress = 0.35f,
                actions = listOf(
                    IslandAction("prev", Glyph.PREV, "Previous"),
                    IslandAction("toggle", if (playing) Glyph.PAUSE else Glyph.PLAY, "Play or pause"),
                    IslandAction("next", Glyph.NEXT, "Next"),
                ),
                pkg = pkg,
            ),
        )
    }

    private companion object {
        const val TIMER_ID = "demo-timer"
        const val MEDIA_ID = "demo-media"
    }
}
