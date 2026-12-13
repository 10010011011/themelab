package app.themelab.launcher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/** Shared state of one icon or widget drag on the home screen. All positions are in root coordinates. */
class DragController {
    var itemId by mutableStateOf<String?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
    var travel by mutableFloatStateOf(0f)
    var cellW by mutableStateOf(0.dp)
    var cellH by mutableStateOf(0.dp)
    var grab: Offset = Offset.Zero
    var removeLine: Float = 0f
    var suppressTapUntil: Long = 0L

    val active: Boolean get() = itemId != null
    val moved: Boolean get() = travel > 24f

    fun start(id: String, pointerRoot: Offset, grabInItem: Offset) {
        itemId = id
        pointer = pointerRoot
        grab = grabInItem
        travel = 0f
    }

    fun stop() {
        itemId = null
        suppressTapUntil = System.currentTimeMillis() + 350L
    }
}
