package app.themelab.launcher.island

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import app.themelab.launcher.Lab
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Reads the Chronometer out of a notification's custom views. Clock apps draw their timers and stopwatches
 * there, not in the notification's extras, so without this a running timer would not be seen at all.
 */
internal object RemoteChrono {
    class Found(val wallBaseMs: Long, val countDown: Boolean, val texts: List<String>)

    fun find(context: Context, n: Notification): Found? {
        val views = listOfNotNull(n.contentView, n.bigContentView, n.headsUpContentView)
        for (rv in views) {
            val found = runCatching {
                val root = rv.apply(context, FrameLayout(context))
                var chrono: Chronometer? = null
                val texts = ArrayList<String>()
                fun walk(v: View) {
                    if (v is Chronometer) {
                        if (chrono == null) chrono = v
                    } else if (v is TextView) {
                        val t = v.text?.toString()?.trim().orEmpty()
                        if (t.isNotEmpty()) texts += t
                    }
                    if (v is ViewGroup) {
                        for (i in 0 until v.childCount) walk(v.getChildAt(i))
                    }
                }
                walk(root)
                chrono?.let { c ->
                    // The chronometer counts on the elapsed-realtime clock; the island uses the wall clock.
                    val wall = System.currentTimeMillis() + (c.base - SystemClock.elapsedRealtime())
                    Found(wall, c.isCountDown, texts.take(2))
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }
}

/** Copies what the island needs out of a StatusBarNotification into plain values for [NotifClassifier]. */
internal object NotificationSnapshots {
    fun from(context: Context, sbn: StatusBarNotification, ranking: NotificationListenerService.Ranking?): NotifSnapshot {
        val n = sbn.notification
        val x = n.extras
        fun text(key: String): String? = x.getCharSequence(key)?.toString()
        fun firstText(vararg v: String?): String? = v.firstOrNull { !it.isNullOrBlank() }
        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val messages = style?.messages.orEmpty().map { m ->
            NotifMessage(m.person?.name?.toString(), m.text?.toString().orEmpty(), m.timestamp)
        }
        val baseButtons = n.actions.orEmpty().mapIndexed { i, a ->
            NotifButton(i, a.title?.toString().orEmpty(), a.actionIntent != null && a.remoteInputs?.any { it.allowFreeFormInput } == true)
        }
        val buttons = if (baseButtons.any { it.reply }) {
            baseButtons
        } else {
            val wearReply = runCatching {
                Notification.WearableExtender(n).actions.mapIndexedNotNull { i, a ->
                    val canReply = a.actionIntent != null && a.remoteInputs?.any { it.allowFreeFormInput } == true
                    if (canReply) NotifButton(i, a.title?.toString().orEmpty(), reply = true, wear = true) else null
                }
            }.getOrDefault(emptyList())
            baseButtons + wearReply
        }
        val flags = n.flags
        val ongoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 || (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val template = text(Notification.EXTRA_TEMPLATE).orEmpty()
        val extrasChrono = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val remote = if (!extrasChrono && (ongoing || n.category == Notification.CATEGORY_ALARM || n.category == "stopwatch")) {
            RemoteChrono.find(context, n)
        } else {
            null
        }
        return NotifSnapshot(
            key = sbn.key,
            pkg = sbn.packageName,
            appLabel = label(context, sbn.packageName),
            postTimeMs = sbn.postTime,
            ongoing = ongoing,
            groupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            category = n.category,
            title = firstText(text(Notification.EXTRA_TITLE), text(Notification.EXTRA_TITLE_BIG), remote?.texts?.getOrNull(0)),
            text = firstText(text(Notification.EXTRA_TEXT), text(Notification.EXTRA_BIG_TEXT), remote?.texts?.getOrNull(1)),
            whenMs = remote?.wallBaseMs ?: n.`when`,
            chrono = extrasChrono || remote != null,
            chronoCountDown = remote?.countDown ?: x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
            progress = x.getInt(Notification.EXTRA_PROGRESS),
            progressMax = x.getInt(Notification.EXTRA_PROGRESS_MAX),
            indeterminate = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
            mediaSession = x.containsKey(Notification.EXTRA_MEDIA_SESSION) || template.endsWith("MediaStyle"),
            callType = x.getInt("android.callType", 0),
            messaging = style != null,
            conversationTitle = style?.conversationTitle?.toString(),
            groupConversation = style?.isGroupConversation == true,
            messages = messages,
            buttons = buttons,
            callAnswer = hasIntent(x, "android.answerIntent"),
            callDecline = hasIntent(x, "android.declineIntent"),
            callHangUp = hasIntent(x, "android.hangUpIntent"),
            promoted = x.getBoolean("android.requestPromotedOngoing"),
            shortText = text("android.shortCriticalText"),
            color = n.color,
            importance = ranking?.importance ?: NotifSnapshot.UNKNOWN_IMPORTANCE,
            suppressed = ranking != null && !ranking.matchesInterruptionFilter(),
        )
    }

    /** A short description of how a notification is built, for the log when it has no text. */
    fun structure(sbn: StatusBarNotification): String {
        val n = sbn.notification
        val keys = n.extras.keySet().map { it.removePrefix("android.") }.sorted().joinToString(",")
        val views = listOf(n.contentView != null, n.bigContentView != null, n.headsUpContentView != null)
            .joinToString("/") { if (it) "y" else "n" }
        return "extras $keys; views $views; category ${n.category}; flags ${n.flags}".take(200)
    }

    private fun hasIntent(x: Bundle, key: String): Boolean =
        runCatching { BundleCompat.getParcelable(x, key, PendingIntent::class.java) != null }.getOrDefault(false)

    private fun label(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}

/**
 * Turns notifications into island activities: timers and stopwatches from the clock app, messages, calls,
 * navigation, live updates. The decisions are made by [NotifClassifier]; this class only reads the system
 * notification, loads its picture and runs its buttons.
 */
class IslandNotificationListener : NotificationListenerService(), IslandHandler {

    private class Entry(val routes: Map<String, String>, val notification: Notification)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val shown = ConcurrentHashMap<String, String>()
    private val lastPeek = ConcurrentHashMap<String, Long>()
    private val artVersion = AtomicInteger(0)
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var media: MediaSource? = null
    private var pauses: Job? = null

    /** Notifications that put a dot on their app's icon: notification key to package. */
    private val badges = ConcurrentHashMap<String, String>()

    /** When the running timer of a clock app ends, as Android's alarm list says, and when that was looked up. */
    private var timerLookup = 0L
    private var timerEnd: Long? = null

    override fun onCreate() {
        super.onCreate()
        Lab.init(applicationContext)
        val t = HandlerThread("island-notifications")
        t.start()
        worker = t
        handler = Handler(t.looper)
    }

    override fun onDestroy() {
        stopSources()
        worker?.quitSafely()
        worker = null
        handler = null
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandHub.setListenerConnected(true)
        IslandHub.addHandler(this)
        onInterruptionFilterChanged(currentInterruptionFilter)
        media = MediaSource(this, ComponentName(this, IslandNotificationListener::class.java)).also { it.start() }
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        val ranking = runCatching { currentRanking }.getOrNull()
        // What is already running when the listener connects (a timer, navigation) shows at once, without peeks.
        handler?.post { active.forEach { process(it, ranking, seeding = true) } }
        // An app that is paused now has its waiting notifications held back too.
        pauses = CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            Lab.pause.book.collect { runCatching { activeNotifications }.getOrNull().orEmpty().forEach { n -> holdBack(n) } }
        }
        IslandHub.log("notification listener connected, ${active.size} active")
    }

    override fun onListenerDisconnected() {
        IslandHub.setListenerConnected(false)
        HeadsUpGuard.restore(applicationContext)
        stopSources()
        runCatching { NotificationListenerService.requestRebind(ComponentName(this, IslandNotificationListener::class.java)) }
        super.onListenerDisconnected()
    }

    private fun stopSources() {
        IslandHub.remove(SystemEvents.MODE_PREFIX + SystemEvents.Mode.SILENCE.name)
        pauses?.cancel()
        pauses = null
        badges.clear()
        IslandHub.removeHandler(this)
        media?.stop()
        media = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        val n = sbn ?: return
        handler?.post { process(n, rankingMap, seeding = false) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        val id = "n:" + n.key
        entries.remove(id)
        shown.remove(n.key)
        IslandPayloads.setArt(id, null)
        IslandHub.remove(id)
        IslandHub.indicatorRemove(n.key)
        if (badges.remove(n.key) != null) publishDots()
    }

    /** Do Not Disturb was switched on or off, by hand or by a schedule. */
    override fun onInterruptionFilterChanged(interruptionFilter: Int) {
        val mode = SystemEvents.Mode.SILENCE
        if (interruptionFilter == INTERRUPTION_FILTER_ALL || interruptionFilter == INTERRUPTION_FILTER_UNKNOWN) {
            IslandHub.remove(SystemEvents.MODE_PREFIX + mode.name)
        } else IslandHub.post(SystemEvents.mode(mode, true))
    }

    private fun publishDots() = IslandHub.setDots(badges.values.groupingBy { it }.eachCount())

    /**
     * Snoozes a notification of a paused app until the pause is over; Android then shows it again by itself. Ongoing
     * ones are left alone: a call or a running navigation must not vanish.
     */
    private fun holdBack(sbn: StatusBarNotification): Boolean {
        val end = Lab.pause.endOf(sbn.packageName) ?: return false
        if (!sbn.isClearable) return false
        val held = runCatching { snoozeNotification(sbn.key, (end - System.currentTimeMillis()).coerceAtLeast(1_000L)) }.isSuccess
        if (held) IslandHub.log("hold back ${sbn.packageName}: paused for today")
        return held
    }

    /**
     * What is left of a running timer that the clock app does not say in its notification. Android's list of alarms
     * knows it, and reading that needs Shizuku. Looked up at most every ten seconds.
     */
    private fun timerLeft(pkg: String): Long? {
        val now = SystemClock.elapsedRealtime()
        if (ShizukuBridge.state.value != ShizukuState.READY) return null
        if (now - timerLookup > LOOKUP_MS) {
            timerLookup = now
            timerEnd = ClockDumps.timerEnd(ShizukuBridge.run(ShizukuCommands.dumpAlarms()).out, pkg, now)
        }
        return timerEnd?.let { it - now }?.takeIf { it > 0L }
    }

    private fun process(sbn: StatusBarNotification, rankingMap: RankingMap?, seeding: Boolean) {
        try {
            if (holdBack(sbn)) return
            val ranking = rankingMap?.let { m -> Ranking().takeIf { r -> m.getRanking(sbn.key, r) } }
            val snap = NotificationSnapshots.from(applicationContext, sbn, ranking)
            if (snap.title.isNullOrBlank() && snap.text.isNullOrBlank() && !snap.chrono && !snap.mediaSession &&
                !snap.groupSummary && snap.pkg != packageName && (snap.ongoing || snap.category == "alarm")
            ) {
                IslandHub.log("no text in ${snap.appLabel}: ${NotificationSnapshots.structure(sbn)}")
            }
            var verdict = NotifClassifier.classify(
                snap, IslandHub.settings.value, packageName, System.currentTimeMillis(), allowPeek = !seeding,
            )
            // A clock app whose notification says nothing readable still gets its timer on the island.
            if (ClockFallback.needed(snap, IslandHub.settings.value, verdict)) {
                IslandHub.log("${snap.appLabel}: timer without readable time, shown all the same")
                verdict = ClockFallback.show(snap, timerLeft(snap.pkg), System.currentTimeMillis())
            }
            val id = "n:" + sbn.key
            when (verdict) {
                is Verdict.Skip -> {
                    // A notification that stopped qualifying (the app changed it) leaves the island.
                    if (entries.remove(id) != null) {
                        IslandHub.remove(id)
                        IslandPayloads.setArt(id, null)
                    }
                    if (QUIET.none { verdict.reason.startsWith(it) }) {
                        IslandHub.log("skip ${snap.appLabel}: ${verdict.reason}")
                    }
                }
                is Verdict.Show -> publish(sbn, snap, verdict.classified)
            }
            updateIndicator(sbn, snap, seeding)
            val dot = NotifIndicator.dot(snap, ranking?.canShowBadge() != false, packageName)
            val before = if (dot) badges.put(sbn.key, sbn.packageName) else badges.remove(sbn.key)
            if (dot != (before != null)) publishDots()
        } catch (e: Exception) {
            IslandHub.log("error on ${sbn.packageName}: ${e.javaClass.simpleName}")
        }
    }

    /** Ordinary notifications leave a marker on the island (a count and the app names), never their text. */
    private fun updateIndicator(sbn: StatusBarNotification, snap: NotifSnapshot, seeding: Boolean) {
        val counts = NotifIndicator.counts(snap, IslandHub.settings.value, packageName)
        if (!counts) {
            IslandHub.indicatorRemove(sbn.key)
        } else if (!seeding) {
            // What already waits when the listener connects is not news; only later arrivals count.
            IslandPayloads.appIcon(applicationContext, snap.pkg)
            IslandHub.indicatorAdd(sbn.key, NotifIndicator.Entry(snap.pkg, snap.appLabel, snap.postTimeMs))
        }
    }

    private fun publish(sbn: StatusBarNotification, snap: NotifSnapshot, c: Classified) {
        val a = c.activity
        if (a.transientMs > 0L) {
            if (shown[sbn.key] == c.signature) {
                IslandHub.log("skip ${snap.appLabel}: same as before")
                return
            }
            if (a.kind == IslandKind.NOTIFICATION) {
                val now = SystemClock.elapsedRealtime()
                val last = lastPeek[snap.pkg] ?: 0L
                if (now - last < COOLDOWN_MS) {
                    IslandHub.log("skip ${snap.appLabel}: too soon after the last one")
                    return
                }
                lastPeek[snap.pkg] = now
            }
        }
        shown[sbn.key] = c.signature
        IslandPayloads.setArt(a.id, loadPicture(sbn))
        IslandPayloads.appIcon(applicationContext, snap.pkg)
        entries[a.id] = Entry(c.routes, sbn.notification)
        IslandHub.log("show ${snap.appLabel}: ${a.kind.name.lowercase()} \"${a.title}\"")
        IslandHub.post(a.copy(artVersion = artVersion.incrementAndGet()))
    }

    /** The notification's own picture: the sender's avatar, a call picture, a turn arrow. Null when it has none. */
    private fun loadPicture(sbn: StatusBarNotification): Bitmap? {
        val n = sbn.notification
        val person = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)?.messages?.lastOrNull()?.person?.icon
        }.getOrNull()
        val fromPerson = person?.let { icon ->
            runCatching { icon.toIcon(this).loadDrawable(this)?.toBitmap(PICTURE_PX, PICTURE_PX) }.getOrNull()
        }
        if (fromPerson != null) return fromPerson
        return runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(PICTURE_PX, PICTURE_PX) }.getOrNull()
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        val e = entries[activityId] ?: return false
        val route = e.routes[actionId] ?: return false
        val n = e.notification
        val pi: PendingIntent? = when {
            route.startsWith("btn:") -> n.actions?.getOrNull(route.removePrefix("btn:").toIntOrNull() ?: -1)?.actionIntent
            route == "call:answer" -> extraIntent(n, "android.answerIntent")
            route == "call:decline" -> extraIntent(n, "android.declineIntent")
            route == "call:hangup" -> extraIntent(n, "android.hangUpIntent")
            else -> null
        }
        return send(pi, "action $actionId") || callDirectly(actionId)
    }

    /** The phone app's button did not work. With the phone permission Android itself answers or ends the call. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION") // Meant for exactly this; the replacement is only for the default phone app.
    private fun callDirectly(actionId: String): Boolean {
        if (actionId !in CALL_ACTIONS || checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return false
        val telecom = getSystemService(TelecomManager::class.java) ?: return false
        return runCatching { if (actionId == "answer") telecom.acceptRingingCall() else telecom.endCall() }.isSuccess
    }

    /** Fills in the notification's own answer field, the way the notification shade does. */
    override fun onReply(activityId: String, text: String): Boolean {
        val e = entries[activityId] ?: return false
        val route = e.routes["reply"] ?: return false
        val action = when {
            route.startsWith("reply:wear:") -> {
                val idx = route.removePrefix("reply:wear:").toIntOrNull() ?: return false
                runCatching { Notification.WearableExtender(e.notification).actions.getOrNull(idx) }.getOrNull()
            }
            route.startsWith("reply:") -> {
                val idx = route.removePrefix("reply:").toIntOrNull() ?: return false
                e.notification.actions?.getOrNull(idx)
            }
            else -> null
        } ?: return false
        val inputs = action.remoteInputs ?: return false
        val pi = action.actionIntent ?: return false
        val freeForm = inputs.filter { it.allowFreeFormInput }
        if (freeForm.isEmpty()) return false
        val results = Bundle().apply { freeForm.forEach { putCharSequence(it.resultKey, text) } }
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, results)
        RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return try {
            pi.send(this, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            IslandHub.log("reply failed: the app cancelled it")
            false
        } catch (e: Exception) {
            IslandHub.log("reply failed: ${e.javaClass.simpleName}")
            false
        }
    }

    override fun onOpen(activity: IslandActivity): Boolean {
        val e = entries[activity.id] ?: return false
        return send(e.notification.contentIntent, "open")
    }

    private fun extraIntent(n: Notification, key: String): PendingIntent? =
        runCatching { BundleCompat.getParcelable(n.extras, key, PendingIntent::class.java) }.getOrNull()

    private fun send(pi: PendingIntent?, what: String): Boolean {
        if (pi == null) return false
        return try {
            pi.send()
            true
        } catch (e: PendingIntent.CanceledException) {
            IslandHub.log("$what failed: the app cancelled it")
            false
        } catch (e: Exception) {
            IslandHub.log("$what failed: ${e.javaClass.simpleName}")
            false
        }
    }

    private companion object {
        const val COOLDOWN_MS = 3_000L
        const val LOOKUP_MS = 10_000L
        val CALL_ACTIONS = setOf("answer", "decline", "hangup")
        const val PICTURE_PX = 96
        val QUIET = listOf("system notification", "group summary", "media notification")
    }
}
