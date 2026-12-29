package app.themelab.launcher.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.ContextCompat

/** Charging and low-battery alerts. The state present at start is recorded silently, so nothing alerts on start. */
class BatterySource(private val context: Context) {
    private var lastPlugged: Boolean? = null
    private var lastCharge = -1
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
        IslandHub.remove(SystemEvents.CHARGING_ID)
        lastPlugged = null
        lastCharge = -1
    }

    private fun handle(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else return
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val previous = lastPlugged
        lastPlugged = plugged
        if (plugged && (previous != true || lastCharge != pct)) IslandHub.post(SystemEvents.charging(pct))
        lastCharge = pct
        if (previous == null) return
        if (plugged != previous) {
            if (plugged) {
                IslandHub.remove("battery-low")
                if (!IslandHub.settings.value.keepCharging) IslandHub.alert(SystemEvents.charging(pct).copy(id = "battery", transientMs = 3500L))
            } else {
                IslandHub.remove("battery")
                IslandHub.remove(SystemEvents.CHARGING_ID)
            }
        } else if (!plugged && pct <= 15 && !lowAlerted) {
            lowAlerted = true
            IslandHub.alert(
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
    private val audio = context.getSystemService(AudioManager::class.java)
    private var previous: Int? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val mode = audio?.ringerMode ?: return
            val event = SystemEvents.ringer(previous, mode)
            previous = mode
            if (!isInitialStickyBroadcast && event != null && IslandHub.settings.value.showRinger) IslandHub.alert(event)
        }
    }

    fun start() {
        previous = audio?.ringerMode
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
    }
}

/**
 * Two sample activities (a timer and a music player) so the island can be seen and tuned without real ones.
 * The island draws the clock and the playback position itself, so nothing is posted every second.
 */
class DemoSource : IslandHandler {
    private var running = false
    private var pkg: String? = null
    private var timerBase = 0L
    private var timerFrozen = -1L
    private var musicPosition = 71_000L
    private var musicAt = 0L
    private var playing = true

    fun start(packageName: String) {
        if (running) return
        running = true
        pkg = packageName
        timerBase = System.currentTimeMillis() - 754_000L
        timerFrozen = -1L
        musicPosition = 71_000L
        musicAt = SystemClock.elapsedRealtime()
        playing = true
        publishTimer()
        publishMedia()
    }

    fun stop() {
        if (!running) return
        running = false
        IslandHub.remove(TIMER_ID)
        IslandHub.remove(MEDIA_ID)
    }

    private fun currentPosition(): Long {
        val moved = if (playing) SystemClock.elapsedRealtime() - musicAt else 0L
        return (musicPosition + moved).coerceIn(0L, DURATION_MS)
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (!running) return false
        if (activityId == TIMER_ID && actionId == "toggle") {
            val now = System.currentTimeMillis()
            if (timerFrozen >= 0L) {
                timerBase = now - timerFrozen
                timerFrozen = -1L
            } else {
                timerFrozen = now - timerBase
            }
            publishTimer()
            return true
        }
        if (activityId == MEDIA_ID) {
            if (actionId == "toggle") {
                musicPosition = currentPosition()
                musicAt = SystemClock.elapsedRealtime()
                playing = !playing
                publishMedia()
                return true
            }
            if (actionId == "prev" || actionId == "next") {
                musicPosition = 0L
                musicAt = SystemClock.elapsedRealtime()
                publishMedia()
                return true
            }
            if (actionId.startsWith("seek:")) {
                musicPosition = actionId.removePrefix("seek:").toLongOrNull()?.coerceIn(0L, DURATION_MS) ?: musicPosition
                musicAt = SystemClock.elapsedRealtime()
                publishMedia()
                return true
            }
        }
        return false
    }

    private fun publishTimer() {
        val paused = timerFrozen >= 0L
        IslandHub.post(
            IslandActivity(
                id = TIMER_ID, kind = IslandKind.TIMER, glyph = Glyph.TIMER,
                title = "Guitar practice", subtitle = if (paused) "Paused" else "Running",
                clock = ClockSpec(timerBase, countDown = false, running = !paused, frozenMs = timerFrozen.coerceAtLeast(0L)),
                actions = listOf(IslandAction("toggle", if (paused) Glyph.PLAY else Glyph.PAUSE, "Pause or resume")),
                pkg = pkg,
            ),
        )
    }

    private fun publishMedia() {
        IslandHub.post(
            IslandActivity(
                id = MEDIA_ID, kind = IslandKind.MEDIA, glyph = Glyph.NOTE,
                title = "Midnight City", subtitle = "M83 (demo)",
                media = MediaSpec(playing, musicPosition, DURATION_MS, 1f, musicAt, seekable = true),
                actions = MediaLogic.controls(16L or 32L, playing),
                pkg = pkg,
            ),
        )
    }

    private companion object {
        const val TIMER_ID = "demo-timer"
        const val MEDIA_ID = "demo-media"
        const val DURATION_MS = 215_000L
    }
}

/** Short-lived sample activities for the preview buttons in the settings screen. */
object IslandSamples : IslandHandler {
    private const val PREFIX = "sample:"

    fun post(which: String) {
        val now = System.currentTimeMillis()
        val a = when (which) {
            "message" -> IslandActivity(
                id = PREFIX + "message", kind = IslandKind.MESSAGE, glyph = Glyph.MESSAGE, title = "Alex",
                subtitle = "Messages", body = "Are we still on for dinner tonight? I booked a table for 7:30.",
                transientMs = 6_000L, accent = IslandColors.GREEN, reply = true,
            )
            "call" -> IslandActivity(
                id = PREFIX + "call", kind = IslandKind.CALL, glyph = Glyph.PHONE, title = "Sam Rivera",
                subtitle = "Incoming call",
                actions = listOf(
                    IslandAction("decline", Glyph.HANGUP, "Decline", ActionStyle.NEGATIVE, text = true),
                    IslandAction("answer", Glyph.PHONE, "Answer", ActionStyle.POSITIVE, text = true),
                ),
                accent = IslandColors.GREEN, autoExpand = true, lifetimeMs = 15_000L,
            )
            "timer" -> IslandActivity(
                id = PREFIX + "timer", kind = IslandKind.TIMER, glyph = Glyph.TIMER, title = "Pasta",
                subtitle = "Clock", clock = ClockSpec(now + 5 * 60_000L, countDown = true),
                actions = listOf(IslandAction("pause", Glyph.PAUSE, "Pause"), IslandAction("stop", Glyph.STOP, "Stop")),
                lifetimeMs = 20_000L,
            )
            "navigation" -> IslandActivity(
                id = PREFIX + "nav", kind = IslandKind.NAVIGATION, glyph = Glyph.NAV,
                title = "Turn left onto Elm Street", subtitle = "12 min \u00b7 5.0 km", compactText = "12 min",
                progress = 0.4f, accent = IslandColors.BLUE, lifetimeMs = 20_000L,
            )
            else -> return
        }
        IslandHub.post(a)
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (!activityId.startsWith(PREFIX)) return false
        IslandHub.remove(activityId)
        return true
    }

    override fun onReply(activityId: String, text: String): Boolean = activityId.startsWith(PREFIX)
}
