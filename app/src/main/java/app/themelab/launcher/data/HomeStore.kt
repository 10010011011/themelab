package app.themelab.launcher.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/** A small text file that is replaced as a whole, so a crash or an empty battery never leaves half of it. */
class SafeFile(context: Context, name: String) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, name))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val pending = AtomicReference<String?>(null)

    fun read(): String? = runCatching { file.readFully().decodeToString() }.getOrNull()

    /** Saves off the main thread. Of several texts that are waiting only the newest is written. */
    fun write(text: String) {
        pending.set(text)
        scope.launch {
            lock.withLock {
                val next = pending.getAndSet(null) ?: return@withLock
                val out = runCatching { file.startWrite() }.getOrNull() ?: return@withLock
                try {
                    out.write(next.encodeToByteArray())
                    file.finishWrite(out)
                } catch (e: Exception) {
                    Log.w("ThemeLab", "could not save", e)
                    file.failWrite(out)
                }
            }
        }
    }
}

/** Home layout and settings: observable state, saved off the main thread. */
class HomeStore(context: Context) {
    private val file = SafeFile(context, "home.txt")
    private var before: HomeState? = null

    var state by mutableStateOf(load())
        private set

    private fun load(): HomeState = file.read()?.let { HomeCodec.decode(it) }
        ?.let { it.copy(pages = it.pageCount) }
        ?: HomeState(items = listOf(HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)))

    fun update(transform: (HomeState) -> HomeState) {
        // The number of pages is kept with the layout, so that empty ones are not forgotten.
        val next = transform(state).let { it.copy(pages = it.pageCount) }
        if (next == state) return
        state = next
        file.write(HomeCodec.encode(next))
    }

    /** Like [update], for a change that the user can take back with [undo]. */
    fun updateWithUndo(transform: (HomeState) -> HomeState) {
        val old = state
        update(transform)
        before = old.takeIf { it != state }
    }

    /** Puts the layout back as it was before the last [updateWithUndo]; settings changed since then stay. */
    fun undo() {
        val old = before ?: return
        before = null
        update { it.copy(items = old.items, dock = old.dock, hidden = old.hidden, removedFromHome = old.removedFromHome, names = old.names, pages = old.pages) }
    }

    fun export(): String = HomeCodec.encode(state)
}
