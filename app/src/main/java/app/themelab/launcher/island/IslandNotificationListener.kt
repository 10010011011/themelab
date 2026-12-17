package app.themelab.launcher.island

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Copies what the island needs out of a StatusBarNotification into plain values for [NotifClassifier]. */
internal object NotificationSnapshots {
    fun from(context: Context, sbn: StatusBarNotification, ranking: NotificationListenerService.Ranking?): NotifSnapshot {
        val n = sbn.notification
        val x = n.extras
        fun text(key: String): String? = x.getCharSequence(key)?.toString()
        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val messages = style?.messages.orEmpty().map { m ->
            NotifMessage(m.person?.name?.toString(), m.text?.toString().orEmpty(), m.timestamp)
        }
        val buttons = n.actions.orEmpty().mapIndexed { i, a ->
            NotifButton(i, a.title?.toString().orEmpty(), a.remoteInputs?.any { it.allowFreeFormInput } == true)
        }
        val flags = n.flags
        val template = text(Notification.EXTRA_TEMPLATE).orEmpty()
        return NotifSnapshot(
            key = sbn.key,
            pkg = sbn.packageName,
            appLabel = label(context, sbn.packageName),
            postTimeMs = sbn.postTime,
            ongoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 || (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
            groupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            category = n.category,
            title = text(Notification.EXTRA_TITLE) ?: text(Notification.EXTRA_TITLE_BIG),
            text = text(Notification.EXTRA_TEXT) ?: text(Notification.EXTRA_BIG_TEXT),
            whenMs = n.`when`,
            chrono = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER),
            chronoCountDown = x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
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

    override fun onCreate() {
        super.onCreate()
        IslandHub.init(applicationContext)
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
        media = MediaSource(this, ComponentName(this, IslandNotificationListener::class.java)).also { it.start() }
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        val ranking = runCatching { currentRanking }.getOrNull()
        // What is already running when the listener connects (a timer, navigation) shows at once, without peeks.
        handler?.post { active.forEach { process(it, ranking, seeding = true) } }
        IslandHub.log("notification listener connected, ${active.size} active")
    }

    override fun onListenerDisconnected() {
        IslandHub.setListenerConnected(false)
        stopSources()
        runCatching { NotificationListenerService.requestRebind(ComponentName(this, IslandNotificationListener::class.java)) }
        super.onListenerDisconnected()
    }

    private fun stopSources() {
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
    }

    private fun process(sbn: StatusBarNotification, rankingMap: RankingMap?, seeding: Boolean) {
        try {
            val ranking = rankingMap?.let { m -> Ranking().takeIf { r -> m.getRanking(sbn.key, r) } }
            val snap = NotificationSnapshots.from(applicationContext, sbn, ranking)
            val verdict = NotifClassifier.classify(
                snap, IslandHub.settings.value, packageName, System.currentTimeMillis(), allowPeek = !seeding,
            )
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
        } catch (e: Exception) {
            IslandHub.log("error on ${sbn.packageName}: ${e.javaClass.simpleName}")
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
        return send(pi, "action $actionId")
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
        const val PICTURE_PX = 96
        val QUIET = listOf("system notification", "group summary", "media notification")
    }
}
