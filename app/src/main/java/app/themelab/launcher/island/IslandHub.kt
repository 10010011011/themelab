package app.themelab.launcher.island

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** Runs island actions and opens activities for the source that owns them. Return true when handled. */
interface IslandHandler {
    fun onAction(activityId: String, actionId: String): Boolean = false
    fun onOpen(activity: IslandActivity): Boolean = false
    fun onReply(activityId: String, text: String): Boolean = false
}

/** Process-wide island state. Sources post activities; the overlay and the settings screen observe. */
object IslandHub {
    private const val TAG = "ThemeLabIsland"
    private const val PREVIEW_KEY = "preview"
    private const val EDIT_TIMEOUT_MS = 300_000L
    private const val EXPAND_ALERT_MS = 20_000L
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val expiry = HashMap<String, Runnable>()
    private val handlers = CopyOnWriteArrayList<IslandHandler>()
    private val settingsFlow = MutableStateFlow(IslandSettings())
    private val uiFlow = MutableStateFlow(IslandUiState())
    private val screenFlow = MutableStateFlow("Screen not measured yet")
    private val calibratingFlow = MutableStateFlow(false)
    private val diagFlow = MutableStateFlow<List<String>>(emptyList())
    private val listenerFlow = MutableStateFlow(false)
    private val editingFlow = MutableStateFlow(false)
    private val dotsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val mediaSessionsFlow = MutableStateFlow<List<IslandActivity>>(emptyList())
    private val editTimeout = Runnable { editingFlow.value = false }

    /** Ordinary notifications that wait, by notification key. Main thread only. */
    private val indicator = LinkedHashMap<String, NotifIndicator.Entry>()
    private var file: File? = null

    val settings: StateFlow<IslandSettings> = settingsFlow.asStateFlow()
    val ui: StateFlow<IslandUiState> = uiFlow.asStateFlow()

    /** All active media sessions published by [MediaSource], for widgets linked to a specific app (e.g. Sonora). */
    val mediaSessions: StateFlow<List<IslandActivity>> = mediaSessionsFlow.asStateFlow()

    fun setMediaSessions(list: List<IslandActivity>) {
        mediaSessionsFlow.value = list
    }

    /** What the window manager reported about the camera and the pill, shown in the settings screen. */
    val screenInfo: StateFlow<String> = screenFlow.asStateFlow()

    /** While true the island shows a light pill so the camera hole can be lined up with it. */
    val calibrating: StateFlow<Boolean> = calibratingFlow.asStateFlow()

    /** The last few decisions about notifications, newest first, for the settings screen. */
    val diag: StateFlow<List<String>> = diagFlow.asStateFlow()

    /** True while the notification listener is connected. */
    val listenerConnected: StateFlow<Boolean> = listenerFlow.asStateFlow()

    /** True while the island editor is open: the island hides and a full-screen editor takes its place. */
    val editing: StateFlow<Boolean> = editingFlow.asStateFlow()

    private val homeHidesBarFlow = MutableStateFlow(false)

    /** True while the home screen is in front and has hidden the status bar itself. */
    val homeHidesBar: StateFlow<Boolean> = homeHidesBarFlow.asStateFlow()

    fun setHomeHidesBar(on: Boolean) {
        homeHidesBarFlow.value = on
    }

    /** How many notifications wait for each package, for the dots on the icons. Empty without notification access. */
    val dots: StateFlow<Map<String, Int>> = dotsFlow.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "island.txt")
        file = f
        runCatching { IslandSettingsCodec.decode(f.readText()) }.getOrNull()?.let { settingsFlow.value = it }
        handlers.add(IslandSamples)
    }

    fun setScreenInfo(text: String) {
        screenFlow.value = text
    }

    fun setCalibrating(on: Boolean) {
        calibratingFlow.value = on
    }

    fun setListenerConnected(on: Boolean) {
        listenerFlow.value = on
        if (!on) dotsFlow.value = emptyMap()
    }

    fun setDots(counts: Map<String, Int>) {
        dotsFlow.value = counts
    }

    /** The settings as text, for a backup. */
    fun export(): String = IslandSettingsCodec.encode(settingsFlow.value)

    fun import(text: String) {
        IslandSettingsCodec.decode(text)?.let { s -> updateSettings { s } }
    }

    /** The activities that the settings let through, in the order they are shown. Every count and position goes by these. */
    private fun shown(all: List<IslandActivity>, settings: IslandSettings = settingsFlow.value): List<IslandActivity> =
        IslandStack.ordered(all.filter { IslandStack.allowed(it, settings) })

    /** Opens or closes the island editor. It closes itself after a few minutes, so it can never hold the screen. */
    fun setEditing(on: Boolean) {
        main.removeCallbacks(editTimeout)
        editingFlow.value = on
        if (on) main.postDelayed(editTimeout, EDIT_TIMEOUT_MS)
    }

    /** Notes a decision in the log and in the list shown in the settings screen. The same line twice in a row is kept once. */
    fun log(line: String) {
        Log.i(TAG, line)
        diagFlow.update { old -> if (old.firstOrNull() == line) old else (listOf(line) + old).take(30) }
    }

    fun updateSettings(transform: (IslandSettings) -> IslandSettings) {
        val previous = settingsFlow.value
        val next = transform(previous)
        if (next == previous) return
        settingsFlow.value = next
        uiFlow.update { s ->
            if (s.mode != IslandMode.EXPANDED) return@update s
            val after = shown(s.activities, next)
            s.copy(
                focus = IslandStack.keepFocus(shown(s.activities, previous), after, s.focus),
                mode = if (after.isEmpty()) IslandMode.COLLAPSED else s.mode,
            )
        }
        if (!next.showIndicator) indicatorClear()
        val f = file ?: return
        val text = IslandSettingsCodec.encode(next)
        io.execute { runCatching { f.writeText(text) } }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    /** Adds or replaces an activity by id. Alerts remove themselves after their duration. */
    fun post(activity: IslandActivity) = onMain {
        val posted = if (activity.postedAt == 0L) activity.copy(postedAt = SystemClock.elapsedRealtime()) else activity
        uiFlow.update { s ->
            val isNew = s.activities.none { it.id == posted.id }
            val all = s.activities.filter { it.id != posted.id } + posted
            var mode = s.mode
            var focus = s.focus
            // A call always brings a hidden island back.
            if (posted.kind == IslandKind.CALL && mode == IslandMode.HIDDEN) mode = IslandMode.COLLAPSED
            if (mode == IslandMode.EXPANDED) {
                val after = shown(all)
                focus = IslandStack.keepFocus(shown(s.activities), after, s.focus)
                if (after.isEmpty()) mode = IslandMode.COLLAPSED
            } else if (posted.autoExpand && isNew && posted.transientMs == 0L && IslandStack.allowed(posted, settingsFlow.value)) {
                mode = IslandMode.EXPANDED
                focus = shown(all).indexOfFirst { it.id == posted.id }.coerceAtLeast(0)
            }
            s.copy(activities = all, mode = mode, focus = focus)
        }
        expiry.remove(posted.id)?.let { main.removeCallbacks(it) }
        val life = if (posted.transientMs > 0L) posted.transientMs else posted.lifetimeMs
        if (life > 0L) {
            val r = Runnable { remove(posted.id) }
            expiry[posted.id] = r
            main.postDelayed(r, life)
        }
    }

    /** A short pop-up, kept for the duration the person chose instead of a fixed one. */
    fun alert(activity: IslandActivity) = post(
        if (activity.transientMs > 0L) activity.copy(transientMs = settingsFlow.value.alertMs.toLong()) else activity,
    )

    fun remove(id: String) = onMain {
        expiry.remove(id)?.let { main.removeCallbacks(it) }
        uiFlow.update { s ->
            val rest = s.activities.filter { it.id != id }
            val after = shown(rest)
            s.copy(
                activities = rest,
                focus = if (s.mode == IslandMode.EXPANDED) IslandStack.keepFocus(shown(s.activities), after, s.focus)
                    else IslandStack.clampFocus(s.focus, after.size),
                mode = if (after.isEmpty() && s.mode == IslandMode.EXPANDED) IslandMode.COLLAPSED else s.mode,
            )
        }
    }

    /** Notes an ordinary notification that waits. Only a count and app names ever reach the island. */
    fun indicatorAdd(key: String, entry: NotifIndicator.Entry) = onMain {
        if (!settingsFlow.value.showIndicator) return@onMain
        indicator[key] = entry
        publishIndicator()
    }

    fun indicatorRemove(key: String) = onMain {
        if (indicator.remove(key) != null) publishIndicator()
    }

    fun indicatorClear() = onMain {
        if (indicator.isNotEmpty()) {
            indicator.clear()
            publishIndicator()
        }
    }

    /** Shows the marker for a few seconds, for the settings screen. */
    fun indicatorPreview(pkg: String) = onMain {
        indicator[PREVIEW_KEY] = NotifIndicator.Entry(pkg, "Example", SystemClock.elapsedRealtime())
        publishIndicator()
        main.postDelayed({ indicatorRemove(PREVIEW_KEY) }, 8_000L)
    }

    private fun publishIndicator() {
        val a = NotifIndicator.activity(indicator.values.toList())
        if (a == null) remove(NotifIndicator.ID) else post(a)
    }

    /** Expands an activity's card. A short-lived alert (a message peek) stays as a normal activity for a while so its card can stay open. */
    fun expand(activity: IslandActivity) = onMain {
        val a = IslandStack.promoted(activity, EXPAND_ALERT_MS)
        if (a != activity) post(a)
        uiFlow.update { s ->
            val index = shown(s.activities).indexOfFirst { it.id == a.id }
            s.copy(mode = IslandMode.EXPANDED, focus = index.coerceAtLeast(0))
        }
    }

    /** While an answer is being typed its message must not go away; afterwards it stays for as long as a tapped one. */
    fun hold(id: String, typing: Boolean) = onMain {
        val r = expiry.remove(id)?.also { main.removeCallbacks(it) }
        if (!typing && uiFlow.value.activities.any { it.id == id }) {
            val end = r ?: Runnable { remove(id) }
            expiry[id] = end
            main.postDelayed(end, EXPAND_ALERT_MS)
        }
    }

    fun setMode(mode: IslandMode) {
        uiFlow.update { it.copy(mode = mode, focus = if (mode == IslandMode.EXPANDED) it.focus else 0) }
    }

    fun cycle(delta: Int) {
        uiFlow.update { s ->
            s.copy(focus = IslandStack.cycle(s.focus, delta, shown(s.activities).size))
        }
    }

    fun addHandler(handler: IslandHandler) {
        if (!handlers.contains(handler)) handlers.add(handler)
    }

    fun removeHandler(handler: IslandHandler) {
        handlers.remove(handler)
    }

    fun performAction(activityId: String, actionId: String): Boolean =
        handlers.any { h -> runCatching { h.onAction(activityId, actionId) }.getOrDefault(false) }

    /** Sends an answer to a message, and puts the message away when that worked. */
    fun reply(activityId: String, text: String): Boolean {
        val sent = text.isNotBlank() && handlers.any { h -> runCatching { h.onReply(activityId, text.trim()) }.getOrDefault(false) }
        if (sent) remove(activityId)
        return sent
    }

    /** Lets the owner of an activity open it (a notification's own intent, a player's session). */
    fun open(activity: IslandActivity): Boolean =
        handlers.any { h -> runCatching { h.onOpen(activity) }.getOrDefault(false) }
}
