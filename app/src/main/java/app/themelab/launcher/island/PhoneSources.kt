package app.themelab.launcher.island

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AgendaEvent
import app.themelab.launcher.system.Torch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Battery saver and aeroplane mode, each as a short pop-up when it changes. Do Not Disturb comes from the notification listener. */
class ModeSource(private val context: Context) {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> post(SystemEvents.Mode.AIRPLANE, i.getBooleanExtra("state", false))
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED ->
                    post(SystemEvents.Mode.SAVER, context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
            }
        }
    }

    private fun post(mode: SystemEvents.Mode, on: Boolean) = IslandHub.post(SystemEvents.mode(mode, on))

    fun start() {
        val filter = IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED).apply { addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
    }
}

/** The flashlight while it is on, with a button that turns it off. */
class TorchSource : IslandHandler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun start() {
        IslandHub.addHandler(this)
        scope.launch { Torch.on.collect { on -> if (on) IslandHub.post(SystemEvents.torch()) else IslandHub.remove(SystemEvents.TORCH_ID) } }
    }

    fun stop() {
        scope.cancel()
        IslandHub.removeHandler(this)
        IslandHub.remove(SystemEvents.TORCH_ID)
    }

    override fun onAction(activityId: String, actionId: String): Boolean = activityId == SystemEvents.TORCH_ID && Torch.set(false)

    /** A tap on the open card turns it off too: there is no app behind it. */
    override fun onOpen(activity: IslandActivity): Boolean = activity.id == SystemEvents.TORCH_ID && Torch.set(false)
}

/** What of the calendar belongs on the island. Pure. */
object AgendaLogic {
    const val LEAD_MS = 10 * 60_000L
    private const val AFTER_MS = 60_000L

    /** The event that starts within ten minutes, or has just started. */
    fun due(events: List<AgendaEvent>, now: Long): AgendaEvent? =
        events.filter { !it.allDay && it.begin - now <= LEAD_MS && now - it.begin < AFTER_MS }.minByOrNull { it.begin }

    /** When to look again: when the next event comes within reach, or the current one is over. */
    fun wakeIn(events: List<AgendaEvent>, now: Long): Long? =
        events.filter { !it.allDay }.flatMap { listOf(it.begin - LEAD_MS, it.begin + AFTER_MS) }.filter { it > now }.minOrNull()?.let { it - now }

    fun activity(e: AgendaEvent): IslandActivity = IslandActivity(
        id = SystemEvents.AGENDA_PREFIX + e.id, kind = IslandKind.LIVE, glyph = Glyph.CALENDAR, title = e.title,
        subtitle = e.place.ifBlank { "Starts soon" }, clock = ClockSpec(e.begin, countDown = true),
        accent = if (e.color != 0) IslandColors.readable(e.color, IslandColors.BLUE) else IslandColors.BLUE,
    )
}

/** Counts down to the next calendar event from ten minutes before. Needs the calendar permission. */
class AgendaSource(private val context: Context) : IslandHandler {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var shown: AgendaEvent? = null
    private val again = Runnable { publish() }

    fun start() {
        IslandHub.addHandler(this)
        scope.launch { Lab.agenda.events.collect { publish() } }
    }

    fun stop() {
        scope.cancel()
        main.removeCallbacks(again)
        IslandHub.removeHandler(this)
        shown?.let { IslandHub.remove(SystemEvents.AGENDA_PREFIX + it.id) }
    }

    private fun publish() {
        main.removeCallbacks(again)
        val events = Lab.agenda.events.value
        val now = System.currentTimeMillis()
        val due = AgendaLogic.due(events, now)
        if (due?.id != shown?.id) shown?.let { IslandHub.remove(SystemEvents.AGENDA_PREFIX + it.id) }
        if (due != null && due != shown) IslandHub.post(AgendaLogic.activity(due))
        shown = due
        AgendaLogic.wakeIn(events, now)?.let { main.postDelayed(again, it + 500L) }
    }

    override fun onOpen(activity: IslandActivity): Boolean {
        val e = shown?.takeIf { activity.id == SystemEvents.AGENDA_PREFIX + it.id } ?: return false
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
