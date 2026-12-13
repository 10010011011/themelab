package app.themelab.launcher.data

import android.content.Context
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

/** Home layout and settings: observable state, saved to a small text file off the main thread. */
class HomeStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "home.txt")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    private val pending = AtomicReference<String?>(null)

    var state by mutableStateOf(load())
        private set

    private fun load(): HomeState {
        val saved = runCatching { HomeCodec.decode(file.readText()) }.getOrNull()
        return saved ?: HomeState(items = listOf(HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)))
    }

    fun update(transform: (HomeState) -> HomeState) {
        val next = transform(state)
        if (next == state) return
        state = next
        pending.set(HomeCodec.encode(next))
        scope.launch {
            writeLock.withLock {
                val text = pending.getAndSet(null) ?: return@withLock
                runCatching { file.writeText(text) }
            }
        }
    }
}
