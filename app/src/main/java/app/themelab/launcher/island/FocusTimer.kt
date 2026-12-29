package app.themelab.launcher.island

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import app.themelab.launcher.logic.FocusSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One shared session across widgets and the island. Only the finish callback needs to run in the background. */
class FocusTimer(context: Context) : IslandHandler {
    private val prefs = context.getSharedPreferences("focus-session", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val handler = Handler(Looper.getMainLooper())
    private val finish = Runnable { sync() }
    private val flow = MutableStateFlow(FocusSession.restore(
        prefs.getInt("minutes", 25), prefs.getLong("end", 0), prefs.getLong("frozen", 0),
        boot >= 0 && prefs.getInt("boot", -1) == boot, SystemClock.elapsedRealtime(),
    ))
    val state = flow.asStateFlow()

    init {
        IslandHub.addHandler(this)
        sync()
    }

    fun toggle() = change(flow.value.toggle(SystemClock.elapsedRealtime()))
    fun reset() = change(flow.value.reset())
    fun nextLength() = change(flow.value.next())

    private fun change(session: FocusSession) {
        if (flow.value == session) return
        flow.value = session
        prefs.edit().putInt("minutes", session.minutes).putLong("end", session.deadline)
            .putLong("frozen", session.frozen).putInt("boot", boot).apply()
        sync()
    }

    fun sync() {
        handler.removeCallbacks(finish)
        val session = flow.value
        if (!session.active) {
            IslandHub.remove(ID)
            return
        }
        val left = session.remaining(SystemClock.elapsedRealtime())
        if (left == 0L) {
            reset()
            IslandHub.alert(IslandActivity("$ID:complete", IslandKind.TIMER, Glyph.CHECK, "Focus complete",
                subtitle = "${session.minutes} minutes", accent = IslandColors.GREEN, transientMs = 3500))
            return
        }
        if (session.running) handler.postDelayed(finish, left)
        val toggle = if (session.running) IslandAction("toggle", Glyph.PAUSE, "Pause") else IslandAction("toggle", Glyph.PLAY, "Resume")
        IslandHub.post(IslandActivity(ID, IslandKind.TIMER, Glyph.TIMER,
            if (session.running) "Focus session" else "Focus paused", accent = IslandColors.PURPLE,
            clock = ClockSpec(System.currentTimeMillis() + left, true, session.running, left),
            actions = listOf(toggle, IslandAction("stop", Glyph.STOP, "End focus session", ActionStyle.NEGATIVE))))
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (activityId != ID || !flow.value.active) return false
        when (actionId) {
            "toggle" -> toggle()
            "stop" -> reset()
            else -> return false
        }
        return true
    }

    companion object { const val ID = "themelab:focus" }
}