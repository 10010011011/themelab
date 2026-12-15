package app.themelab.launcher.island

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.Executors

/** Process-wide island state. Sources post activities; the overlay and the settings screen observe. */
object IslandHub {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val expiry = HashMap<String, Runnable>()
    private val settingsFlow = MutableStateFlow(IslandSettings())
    private val uiFlow = MutableStateFlow(IslandUiState())
    private val screenFlow = MutableStateFlow("Screen not measured yet")
    private var file: File? = null
    private var actionHandler: ((String, String) -> Unit)? = null

    val settings: StateFlow<IslandSettings> = settingsFlow.asStateFlow()
    val ui: StateFlow<IslandUiState> = uiFlow.asStateFlow()

    /** What the window manager reported about the camera and the pill, shown in the settings screen. */
    val screenInfo: StateFlow<String> = screenFlow.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "island.txt")
        file = f
        runCatching { IslandSettingsCodec.decode(f.readText()) }.getOrNull()?.let { settingsFlow.value = it }
    }

    fun setScreenInfo(text: String) {
        screenFlow.value = text
    }

    fun updateSettings(transform: (IslandSettings) -> IslandSettings) {
        val next = transform(settingsFlow.value)
        if (next == settingsFlow.value) return
        settingsFlow.value = next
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
            val rest = s.activities.filter { it.id != posted.id }
            // A call always brings a hidden island back.
            val mode = if (posted.kind == IslandKind.CALL && s.mode == IslandMode.HIDDEN) IslandMode.COLLAPSED else s.mode
            s.copy(activities = rest + posted, mode = mode)
        }
        expiry.remove(posted.id)?.let { main.removeCallbacks(it) }
        if (posted.transientMs > 0L) {
            val r = Runnable { remove(posted.id) }
            expiry[posted.id] = r
            main.postDelayed(r, posted.transientMs)
        }
    }

    fun remove(id: String) = onMain {
        expiry.remove(id)?.let { main.removeCallbacks(it) }
        uiFlow.update { s ->
            val rest = s.activities.filter { it.id != id }
            val count = IslandStack.ordered(rest).size
            s.copy(
                activities = rest,
                focus = IslandStack.clampFocus(s.focus, count),
                mode = if (count == 0 && s.mode == IslandMode.EXPANDED) IslandMode.COLLAPSED else s.mode,
            )
        }
    }

    fun setMode(mode: IslandMode) {
        uiFlow.update { it.copy(mode = mode) }
    }

    fun cycle(delta: Int) {
        uiFlow.update { s ->
            s.copy(focus = IslandStack.cycle(s.focus, delta, IslandStack.ordered(s.activities).size))
        }
    }

    fun setActionHandler(handler: ((String, String) -> Unit)?) {
        actionHandler = handler
    }

    fun performAction(activityId: String, actionId: String) {
        actionHandler?.invoke(activityId, actionId)
    }
}
