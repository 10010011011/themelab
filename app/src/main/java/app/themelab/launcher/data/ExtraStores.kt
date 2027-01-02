package app.themelab.launcher.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.themelab.launcher.island.ActionStyle
import app.themelab.launcher.island.ClockSpec
import app.themelab.launcher.island.Glyph
import app.themelab.launcher.island.IslandAction
import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandColors
import app.themelab.launcher.island.IslandHandler
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.logic.CountdownLogic
import app.themelab.launcher.logic.CountdownState
import app.themelab.launcher.logic.DayClock
import app.themelab.launcher.logic.Habit
import app.themelab.launcher.logic.HabitLogic
import app.themelab.launcher.logic.PlainTask
import app.themelab.launcher.logic.SandboxCodec
import app.themelab.launcher.logic.SandboxData
import app.themelab.launcher.logic.TaskCodec
import app.themelab.launcher.logic.TimedLogic
import app.themelab.launcher.logic.TimedState
import app.themelab.launcher.logic.TimedTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZoneId
import java.util.UUID

/**
 * Plain checklist tasks + timed tasks (play/pause only, no reset, 05:00 default day boundary,
 * 7–365 day history, timestamp persistence, Dynamic Island live count-up).
 */
class TaskStore(context: Context) : IslandHandler {
    private val plainFile = SafeFile(context, "tasks.txt")
    private val timedFile = SafeFile(context, "timed_tasks.txt")

    private val plainFlow = MutableStateFlow(plainFile.read()?.let { TaskCodec.decodePlain(it) }.orEmpty())
    val plain: StateFlow<List<PlainTask>> = plainFlow.asStateFlow()

    private val timedFlow = MutableStateFlow(timedFile.read()?.let { TaskCodec.decodeTimed(it) } ?: TimedState())
    val timed: StateFlow<TimedState> = timedFlow.asStateFlow()

    init {
        IslandHub.addHandler(this)
        syncIsland()
    }

    // ---- Plain tasks ----
    private fun savePlain(next: List<PlainTask>) {
        plainFlow.value = next
        plainFile.write(TaskCodec.encodePlain(next))
    }

    fun addPlain(text: String) {
        val clean = text.trim()
        if (clean.isNotEmpty()) savePlain(plainFlow.value + PlainTask(UUID.randomUUID().toString(), clean, false))
    }

    fun togglePlain(id: String) = savePlain(plainFlow.value.map { if (it.id == id) it.copy(done = !it.done) else it })
    fun removePlain(id: String) = savePlain(plainFlow.value.filterNot { it.id == id })
    fun clearDonePlain() = savePlain(plainFlow.value.filterNot { it.done })

    // ---- Timed tasks ----
    private fun saveTimed(transform: (TimedState) -> TimedState) {
        val next = transform(timedFlow.value)
        if (next == timedFlow.value) return
        timedFlow.value = next
        timedFile.write(TaskCodec.encodeTimed(next))
        syncIsland()
    }

    private fun pruned(state: TimedState, nowMs: Long): TimedState {
        val today = DayClock.dayKey(nowMs, state.resetMin, ZoneId.systemDefault())
        return state.copy(tasks = state.tasks.map { TimedLogic.prune(it, state.keepDays, today) })
    }

    fun addTimed(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        saveTimed { it.copy(tasks = it.tasks + TimedTask(UUID.randomUUID().toString(), clean)) }
    }

    fun removeTimed(id: String) = saveTimed { it.copy(tasks = it.tasks.filterNot { t -> t.id == id }) }

    /** Play or pause only — no reset. */
    fun toggleTimed(id: String) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        saveTimed { s ->
            pruned(
                s.copy(
                    tasks = s.tasks.map { t ->
                        when {
                            t.id != id -> t
                            t.runningSince == null -> TimedLogic.start(t, now)
                            else -> TimedLogic.pause(t, now, s.resetMin, zone)
                        }
                    },
                ),
                now,
            )
        }
    }

    fun setResetMin(minutes: Int) = saveTimed { it.copy(resetMin = DayClock.normalizeReset(minutes)) }

    fun setKeepDays(days: Int) = saveTimed { s ->
        pruned(s.copy(keepDays = DayClock.normalizeKeepDays(days)), System.currentTimeMillis())
    }

    fun clearHistory() = saveTimed { TimedLogic.clearHistory(it) }

    fun syncIsland() {
        val state = timedFlow.value
        val running = state.tasks.firstOrNull { it.runningSince != null }
        if (running == null) {
            IslandHub.remove(ISLAND_ID)
            return
        }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = DayClock.dayKey(now, state.resetMin, zone)
        val elapsedToday = TimedLogic.msForDay(running, today, now, state.resetMin, zone)
        val baseMs = now - elapsedToday
        IslandHub.post(
            IslandActivity(
                id = ISLAND_ID,
                kind = IslandKind.TIMER,
                glyph = Glyph.TIMER,
                title = running.name,
                subtitle = "Timed task",
                accent = IslandColors.BLUE,
                clock = ClockSpec(baseMs = baseMs, countDown = false, running = true, frozenMs = elapsedToday),
                actions = listOf(IslandAction("pause:${running.id}", Glyph.PAUSE, "Pause")),
            ),
        )
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (activityId != ISLAND_ID) return false
        if (actionId.startsWith("pause:")) {
            val id = actionId.removePrefix("pause:")
            val task = timedFlow.value.tasks.firstOrNull { it.id == id } ?: return true
            if (task.runningSince != null) toggleTimed(id)
            return true
        }
        return false
    }

    companion object {
        const val ISLAND_ID = "themelab:timed"
    }
}

/** Custom standalone countdown timer ("Own timer"), persisted via wall-clock deadline and shown on the Island. */
class CountdownStore(context: Context) : IslandHandler {
    private val file = SafeFile(context, "countdown.txt")
    private val handler = Handler(Looper.getMainLooper())
    private val finishCheck = Runnable { syncIsland() }
    private val flow = MutableStateFlow(file.read()?.let { CountdownLogic.decode(it) } ?: CountdownState())
    val state: StateFlow<CountdownState> = flow.asStateFlow()

    init {
        IslandHub.addHandler(this)
        syncIsland()
    }

    private fun save(next: CountdownState) {
        flow.value = next
        file.write(CountdownLogic.encode(next))
        syncIsland()
    }

    fun setMinutes(minutes: Int) = save(CountdownLogic.setDuration(flow.value, minutes * 60_000L))
    fun adjustMinutes(delta: Int) = save(CountdownLogic.adjustMinutes(flow.value, delta))
    fun setLabel(label: String) = save(flow.value.copy(label = label.trim().take(28)))
    fun toggle() = save(CountdownLogic.startOrPause(flow.value, System.currentTimeMillis()))
    fun reset() = save(CountdownLogic.reset(flow.value))

    fun syncIsland() {
        handler.removeCallbacks(finishCheck)
        val s = flow.value
        if (!s.active) {
            IslandHub.remove(ISLAND_ID)
            return
        }
        val now = System.currentTimeMillis()
        val left = s.remaining(now)
        if (s.running && left <= 0L) {
            val title = s.label.ifBlank { "Timer" }
            flow.value = CountdownLogic.reset(s)
            file.write(CountdownLogic.encode(flow.value))
            IslandHub.remove(ISLAND_ID)
            IslandHub.alert(
                IslandActivity(
                    id = "$ISLAND_ID:done",
                    kind = IslandKind.TIMER,
                    glyph = Glyph.CHECK,
                    title = "$title finished",
                    subtitle = CountdownLogic.format(s.durationMs),
                    accent = IslandColors.GREEN,
                    transientMs = 4_000L,
                ),
            )
            return
        }
        if (s.running) handler.postDelayed(finishCheck, left.coerceAtLeast(100L))
        val toggleAct = if (s.running) IslandAction("toggle", Glyph.PAUSE, "Pause") else IslandAction("toggle", Glyph.PLAY, "Resume")
        IslandHub.post(
            IslandActivity(
                id = ISLAND_ID,
                kind = IslandKind.TIMER,
                glyph = Glyph.TIMER,
                title = s.label.ifBlank { if (s.running) "Timer" else "Timer paused" },
                subtitle = if (s.running) "Countdown" else "Paused",
                accent = IslandColors.ORANGE,
                clock = ClockSpec(baseMs = now + left, countDown = true, running = s.running, frozenMs = left),
                actions = listOf(toggleAct, IslandAction("reset", Glyph.STOP, "Reset", ActionStyle.NEGATIVE)),
            ),
        )
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        if (activityId != ISLAND_ID) return false
        when (actionId) {
            "toggle" -> toggle()
            "reset" -> reset()
            else -> return false
        }
        return true
    }

    companion object {
        const val ISLAND_ID = "themelab:timer"
    }
}

/** Daily habits keyed by the same customizable day boundary as Timed Tasks. */
class HabitStore(context: Context, private val resetMin: () -> Int) {
    private val file = SafeFile(context, "habits.txt")
    private val flow = MutableStateFlow(file.read()?.let { HabitLogic.decode(it) }.orEmpty())
    val items: StateFlow<List<Habit>> = flow.asStateFlow()

    private fun save(next: List<Habit>) {
        flow.value = next
        file.write(HabitLogic.encode(next))
    }

    fun add(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) save(flow.value + Habit(UUID.randomUUID().toString(), clean))
    }

    fun toggleToday(id: String) {
        val today = DayClock.dayKey(System.currentTimeMillis(), resetMin(), ZoneId.systemDefault())
        save(flow.value.map { h -> if (h.id == id) HabitLogic.prune(HabitLogic.toggle(h, today), 365, today) else h })
    }

    fun remove(id: String) = save(flow.value.filterNot { it.id == id })
}

/** Per-widget sticky note storage. */
class NoteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("notes-widget", Context.MODE_PRIVATE)
    private val tickFlow = MutableStateFlow(0)
    val version: StateFlow<Int> = tickFlow.asStateFlow()

    fun get(id: String): String = prefs.getString("note:$id", "").orEmpty()

    fun set(id: String, text: String) {
        prefs.edit().putString("note:$id", text).apply()
        tickFlow.value++
    }
}

/** Per-widget isolated Web Sandbox code and settings. */
class SandboxStore(context: Context) {
    private val file = SafeFile(context, "sandboxes.txt")
    private val flow = MutableStateFlow(file.read()?.let { SandboxCodec.decode(it) }.orEmpty())
    val items: StateFlow<Map<String, SandboxData>> = flow.asStateFlow()

    fun get(id: String): SandboxData = flow.value[id] ?: SandboxData(id = id)

    fun save(data: SandboxData) {
        val next = flow.value + (data.id to data)
        flow.value = next
        file.write(SandboxCodec.encode(next))
    }

    fun togglePause(id: String) {
        val cur = get(id)
        save(cur.copy(paused = !cur.paused))
    }

    fun toggleWeb(id: String) {
        val cur = get(id)
        save(cur.copy(allowWeb = !cur.allowWeb))
    }
}
