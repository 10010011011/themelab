package app.themelab.launcher.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import app.themelab.launcher.Lab
import app.themelab.launcher.logic.PauseBook
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState
import app.themelab.launcher.system.ShizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * "Pause for today". Works in three layers, each as far as it is allowed to:
 *
 * 1. Always: ThemeLab greys the icon out and does not open the app.
 * 2. With notification access its notifications wait until the pause is over; with the accessibility service the app
 *    is also closed when it is opened from somewhere else.
 * 3. Strict (off by default, needs Shizuku): Android itself suspends the app. Only Shizuku can lift that again, so it
 *    is never used without asking, and what could not be released is tried again whenever Shizuku comes back.
 */
class PauseManager(context: Context) {
    private val app = context.applicationContext
    private val file = SafeFile(app, "paused.txt")
    private val prefs = app.getSharedPreferences("pause", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val flow = MutableStateFlow(file.read()?.let { PauseBook.decode(it) } ?: PauseBook())
    private val strictFlow = MutableStateFlow(prefs.getBoolean(STRICT, false))

    val book: StateFlow<PauseBook> = flow.asStateFlow()
    val strict: StateFlow<Boolean> = strictFlow.asStateFlow()

    fun start() {
        tick()
        scope.launch { ShizukuBridge.state.filter { it == ShizukuState.READY }.collect { release() } }
    }

    fun isPaused(pkg: String): Boolean = flow.value.isPaused(pkg, System.currentTimeMillis())

    /** When the pause of a package ends, or null when it is not paused. */
    fun endOf(pkg: String): Long? = flow.value.until[pkg]?.takeIf { it > System.currentTimeMillis() }

    /** Pausing these could lock the user out of the phone, or out of the switch that undoes it. */
    fun canPause(pkg: String): Boolean = pkg != app.packageName && pkg !in KEEP &&
        pkg != runCatching { app.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()

    fun setStrict(on: Boolean) {
        prefs.edit().putBoolean(STRICT, on).apply()
        strictFlow.value = on
        if (on) suspend(flow.value.until.keys) else releaseAll()
    }

    fun pauseToday(pkgs: Collection<String>) {
        val now = System.currentTimeMillis()
        val allowed = pkgs.filter { canPause(it) }.distinct()
        if (allowed.isEmpty()) return
        change { it.prune(now).pause(allowed, PauseBook.endOfToday(now, ZoneId.systemDefault())) }
        if (strictFlow.value) suspend(allowed)
    }

    fun resume(pkgs: Collection<String>) {
        change { it.resume(pkgs) }
        release()
    }

    /** Ends pauses that ran out, and sets the alarm for the next one. Cheap; called whenever the home screen shows. */
    fun tick() {
        change { it.prune(System.currentTimeMillis()) }
        release()
    }

    private fun change(transform: (PauseBook) -> PauseBook) {
        val next = transform(flow.value)
        if (next != flow.value) {
            flow.value = next
            file.write(next.encode())
        }
        schedule(next)
    }

    /** No exact alarm: a pause that ends a few minutes late does no harm, and it saves asking for a permission. */
    private fun schedule(book: PauseBook) {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(app, 1, Intent(app, PauseReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val end = book.nextEnd(System.currentTimeMillis())
        if (end == null) alarms.cancel(intent) else runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, intent) }
    }

    private fun suspend(pkgs: Collection<String>) {
        for (pkg in pkgs) {
            val command = ShizukuCommands.suspend(pkg) ?: continue
            ShizukuBridge.async(command) { if (it.code == 0) change { b -> b.copy(suspended = b.suspended + pkg) } }
        }
    }

    private fun release() = unsuspend(flow.value.toRelease(System.currentTimeMillis()))

    private fun releaseAll() = unsuspend(flow.value.suspended)

    private fun unsuspend(pkgs: Collection<String>) {
        if (pkgs.isEmpty() || ShizukuBridge.state.value != ShizukuState.READY) return
        for (pkg in pkgs) {
            val command = ShizukuCommands.unsuspend(pkg) ?: continue
            ShizukuBridge.async(command) { if (it.code == 0) change { b -> b.copy(suspended = b.suspended - pkg) } }
        }
    }

    private companion object {
        const val STRICT = "strict"
        val KEEP = setOf("android", "com.android.settings", "com.android.systemui", "com.google.android.dialer", "com.android.phone", ShizukuStatus.PACKAGE)
    }
}

/** Wakes up when a pause runs out. */
class PauseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Lab.init(context)
        Lab.pause.tick()
    }
}
