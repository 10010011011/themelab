package app.themelab.launcher.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import app.themelab.launcher.Lab
import app.themelab.launcher.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Alarm scheduling, sound, vibration, and notification for the Own Timer widget.
 * Uses exact alarm clock scheduling when the user allows Alarms & reminders, otherwise falls back to
 * [AlarmManager.setAndAllowWhileIdle] so it wakes Doze without crashing on Android 12+.
 */
object TimerAlert {
    private const val CHANNEL_ID = "timer_done"
    private const val NOTIF_ID = 4101
    private const val REQ_ALARM = 4101
    private const val REQ_STOP = 4102
    private const val REQ_OPEN = 4103
    private const val AUTO_STOP_MS = 20_000L
    private const val PREFS = "timer-alert"
    private const val KEY_LAST_RUNG = "last_rung_ends_at"

    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { appContext?.let(::stop) }
    private var appContext: Context? = null
    private var ringtone: Ringtone? = null

    private val ringingFlow = MutableStateFlow(false)
    val ringing: StateFlow<Boolean> = ringingFlow.asStateFlow()

    fun canScheduleExact(context: Context): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        return alarms.canScheduleExactAlarms()
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun alarmIntent(context: Context, endsAtMs: Long?, label: String): PendingIntent =
        PendingIntent.getBroadcast(
            context.applicationContext,
            REQ_ALARM,
            Intent(context.applicationContext, TimerAlarmReceiver::class.java)
                .putExtra("endsAtMs", endsAtMs ?: 0L)
                .putExtra("label", label),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun openIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context.applicationContext,
            REQ_OPEN,
            Intent(context.applicationContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun stopIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context.applicationContext,
            REQ_STOP,
            Intent(context.applicationContext, TimerStopReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun schedule(context: Context, endsAtMs: Long?, label: String) {
        val app = context.applicationContext
        appContext = app
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent(app, endsAtMs, label)
        if (endsAtMs == null || endsAtMs <= System.currentTimeMillis()) {
            alarms.cancel(pi)
            return
        }
        val scheduledExact = if (canScheduleExact(app)) {
            runCatching {
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(endsAtMs, openIntent(app)), pi)
            }.isSuccess
        } else {
            false
        }
        if (!scheduledExact) {
            runCatching {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAtMs, pi)
            }
        }
    }

    /** Rings, vibrates, and posts a high-priority notification once per [endsAtMs] deadline. */
    @SuppressLint("MissingPermission")
    fun fire(context: Context, endsAtMs: Long, label: String) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (endsAtMs > 0L && prefs.getLong(KEY_LAST_RUNG, 0L) == endsAtMs) return
        if (endsAtMs > 0L) prefs.edit().putLong(KEY_LAST_RUNG, endsAtMs).apply()

        stop(app)
        ringingFlow.value = true

        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            if (uri != null) {
                val r = RingtoneManager.getRingtone(app, uri)
                r?.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                r?.isLooping = true
                r?.play()
                ringtone = r
            }
        }

        runCatching {
            val vm = app.getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 450L, 250L, 450L, 250L), 0))
        }

        postNotification(app, label.ifBlank { "Timer" })

        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, AUTO_STOP_MS)
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        appContext = app
        handler.removeCallbacks(autoStop)
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { app.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel() }
        runCatching { app.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID) }
        ringingFlow.value = false
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(CHANNEL_ID, "Timers", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts when Own timer finishes"
            setSound(null, null) // TimerAlert manages ringtone + vibration directly so Stop cancels both cleanly.
            enableVibration(false)
        }
        nm.createNotificationChannel(ch)
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(context: Context, title: String) {
        if (!canNotify(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(nm)
        val stopAction = Notification.Action.Builder(null, "Stop", stopIntent(context)).build()
        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$title finished")
            .setContentText("Tap Stop to silence the timer.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context))
            .setDeleteIntent(stopIntent(context))
            .addAction(stopAction)
            .build()
        runCatching { nm.notify(NOTIF_ID, notif) }
    }
}

/** Fires Own timer completion alert even when the screen is off or the launcher is in the background. */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Lab.init(context)
        val endsAtMs = intent.getLongExtra("endsAtMs", 0L)
        val label = intent.getStringExtra("label").orEmpty()
        Lab.countdown.onAlarmFired(endsAtMs, label)
    }
}

/** Silences Own timer ringtone and vibration from the notification action or swipe-dismiss. */
class TimerStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TimerAlert.stop(context)
    }
}
