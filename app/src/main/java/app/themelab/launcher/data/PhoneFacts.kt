package app.themelab.launcher.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.CalendarContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

data class AgendaEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val place: String = "",
    val color: Int = 0,
)

/** The next calendar events, for the clock, the calendar widget and the island. Empty without the calendar permission. */
class Agenda(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flow = MutableStateFlow<List<AgendaEvent>>(emptyList())
    private var watching = false

    val events: StateFlow<List<AgendaEvent>> = flow.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    fun allowed(): Boolean = app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun refresh() {
        if (!allowed()) {
            flow.value = emptyList()
            return
        }
        if (!watching) {
            watching = runCatching { app.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }.isSuccess
        }
        scope.launch { flow.value = runCatching { read() }.getOrDefault(emptyList()) }
    }

    private fun read(): List<AgendaEvent> {
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + LOOK_AHEAD_MS)
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val out = ArrayList<AgendaEvent>()
        app.contentResolver.query(uri, columns, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext() && out.size < MAX) {
                if (c.getInt(7) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED || c.getLong(3) <= now) continue
                out += AgendaEvent(
                    c.getLong(0), c.getString(1).orEmpty().ifBlank { "Busy" }, c.getLong(2), c.getLong(3),
                    c.getInt(4) == 1, c.getString(5).orEmpty(), c.getInt(6),
                )
            }
        }
        return out
    }

    private companion object {
        const val LOOK_AHEAD_MS = 36 * 3_600_000L
        const val MAX = 8
    }
}

/** How long apps were on the screen today. Needs usage access, which the user gives in system settings. */
class ScreenTime(context: Context) {
    private val app = context.applicationContext

    fun allowed(): Boolean {
        val ops = app.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName) == AppOpsManager.MODE_ALLOWED
    }

    /** Minutes today, or null when it is not known. */
    suspend fun minutesToday(pkg: String): Int? = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext null
        val stats = app.getSystemService(UsageStatsManager::class.java) ?: return@withContext null
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        runCatching {
            // Android's own daily totals do not start at midnight, so the time is added up from what happened today.
            val all = stats.queryEvents(start, now)
            val event = UsageEvents.Event()
            val screens = ArrayList<ScreenEvent>()
            while (all.getNextEvent(event)) {
                if (event.packageName != pkg) continue
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> screens += ScreenEvent(event.timeStamp, event.className.orEmpty(), true)
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                        screens += ScreenEvent(event.timeStamp, event.className.orEmpty(), false)
                }
            }
            (ScreenEvent.total(screens, now) / 60_000L).toInt()
        }.getOrNull()
    }
}

/** A screen of an app came to the front or left it. */
data class ScreenEvent(val at: Long, val screen: String, val shown: Boolean) {
    companion object {
        /** How long at least one screen was in front. A change from one screen of the app to the next is no break. */
        fun total(events: List<ScreenEvent>, now: Long): Long {
            val open = HashSet<String>()
            var since = 0L
            var sum = 0L
            for (e in events) {
                if (e.shown) {
                    if (open.isEmpty()) since = e.at
                    open += e.screen
                } else if (open.remove(e.screen) && open.isEmpty()) {
                    sum += e.at - since
                }
            }
            return if (open.isEmpty()) sum else sum + now - since
        }
    }
}
