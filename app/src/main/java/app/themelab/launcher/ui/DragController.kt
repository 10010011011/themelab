package app.themelab.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import app.themelab.launcher.logic.Area
import app.themelab.launcher.logic.DragGeometry
import app.themelab.launcher.logic.DragOrigin
import app.themelab.launcher.logic.FolderGeometry
import app.themelab.launcher.logic.HomeItem
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * IDLE, then PRESSED (long press noticed, the menu is open, the finger has not moved), then DRAGGING, then SETTLING
 * (let go, the picture glides to where the item landed).
 */
enum class DragPhase { IDLE, PRESSED, DRAGGING, SETTLING }

/**
 * One drag of an icon, folder, shortcut or widget. There is exactly one for the whole home screen, and it reads the
 * finger at the top of the screen (see [dragOwner]). The items only report the long press. That is what makes moving
 * between pages dependable: a page that scrolls away takes its items' gesture detectors with it, but not this one.
 * All positions are in root coordinates.
 */
@Stable
class DragController {
    var phase by mutableStateOf(DragPhase.IDLE)
        private set
    var item by mutableStateOf<HomeItem?>(null)
        private set
    var origin by mutableStateOf<DragOrigin>(DragOrigin.Outside)
        private set

    /** The id the item has after it landed. The grid leaves it out until the picture has arrived there. */
    var landingId by mutableStateOf<String?>(null)
    var pointer by mutableStateOf(Offset.Zero)
        private set

    /** Where the finger holds the item, from its corner. */
    var grab by mutableStateOf(Offset.Zero)
        private set

    /** A picture of a widget, whose real view cannot be drawn in two places. */
    var picture by mutableStateOf<ImageBitmap?>(null)
        private set

    // Where things are, reported by the layout.
    var grid by mutableStateOf(Area.NONE)
    var dock by mutableStateOf(Area.NONE)
    var folder by mutableStateOf<FolderGeometry?>(null)
    var cell by mutableStateOf(Size.Zero)
    var screenWidth by mutableStateOf(0f)

    /** The lower edge of the Remove and Uninstall targets, which lie over the top of the grid. */
    var barBottom = 0f
    var edge = 0f
    var slop = 24f

    /** The layout is locked: a long press opens menus, but nothing can be moved. */
    var locked = false

    var onStart: () -> Unit = {}
    var onDrop: () -> Unit = {}
    var onCancel: () -> Unit = {}

    private var finger: PointerId? = null
    private var pressedAt = Offset.Zero
    private var last = Offset.Zero
    private val glide = Animatable(Offset.Zero, Offset.VectorConverter)

    /** 1 while it is held, down to 0 when it disappears into a folder or is removed. */
    val presence = Animatable(1f)

    val dragging: Boolean get() = phase == DragPhase.DRAGGING
    val busy: Boolean get() = phase != DragPhase.IDLE

    /** The corner of the picture under the finger. */
    val corner: Offset get() = if (phase == DragPhase.SETTLING) glide.value else pointer - grab

    val geometry: DragGeometry get() = DragGeometry(grid, dock, screenWidth, edge, barBottom, folder)

    /**
     * A long press was noticed on an item. [bounds] is where it is in the grid; without it the item hangs with its
     * middle under the finger, which is right for everything that is not lifted from a cell of its own size.
     */
    fun press(what: HomeItem, from: DragOrigin, bounds: Rect? = null, image: ImageBitmap? = null) {
        // A screen reader opens the menu without a finger on the screen; then there is nothing to drag.
        if (phase != DragPhase.IDLE || finger == null) return
        item = what
        origin = from
        landingId = null
        picture = image
        pressedAt = last
        pointer = last
        grab = if (bounds != null) last - bounds.topLeft else Offset(cell.width * what.spanX / 2f, cell.height * what.spanY / 2f)
        phase = DragPhase.PRESSED
    }

    /** Follows the finger. Called for every touch on the home screen, before anything else sees it. */
    fun handle(event: PointerEvent) {
        if (phase == DragPhase.IDLE || phase == DragPhase.SETTLING) {
            val down = event.changes.firstOrNull { it.id == finger && it.pressed } ?: event.changes.firstOrNull { it.pressed }
            finger = down?.id
            if (down != null) last = down.position
            return
        }
        val change = event.changes.firstOrNull { it.id == finger }
        when {
            change == null -> cancel()
            // Nobody can have consumed an event before this handler, so a consumed one is Android taking the touch away.
            !change.pressed -> if (change.isConsumed) cancel() else release(change.position)
            else -> move(change.position)
        }
        event.changes.forEach { it.consume() }
    }

    private fun move(to: Offset) {
        pointer = to
        last = to
        if (phase == DragPhase.PRESSED && !locked && (to - pressedAt).getDistance() > slop) {
            phase = DragPhase.DRAGGING
            onStart()
        }
    }

    private fun release(at: Offset) {
        pointer = at
        if (phase == DragPhase.DRAGGING) onDrop() else reset()
    }

    private fun cancel() {
        if (phase == DragPhase.DRAGGING) onCancel() else reset()
    }

    /** Glides the picture to its place and ends the drag. [vanish] makes it shrink away there. */
    suspend fun settle(to: Offset, vanish: Boolean = false) {
        val from = pointer - grab
        glide.snapTo(from)
        phase = DragPhase.SETTLING
        try {
            coroutineScope {
                launch { glide.animateTo(to, spring(dampingRatio = 0.86f, stiffness = 520f, visibilityThreshold = Offset(1f, 1f))) }
                if (vanish) launch { presence.animateTo(0f, tween(180)) }
            }
        } finally {
            reset()
            presence.snapTo(1f)
        }
    }

    fun reset() {
        phase = DragPhase.IDLE
        item = null
        landingId = null
        picture = null
    }
}

/** Lets [drag] see every touch first. Goes on the outermost box of the home screen, which is never removed. */
fun Modifier.dragOwner(drag: DragController): Modifier = pointerInput(drag) {
    awaitPointerEventScope {
        while (true) drag.handle(awaitPointerEvent(PointerEventPass.Initial))
    }
}

/**
 * Notices a long press on something that handles its own touches, such as a hosted widget. It only watches; when the
 * press is long enough [dragOwner] consumes what follows, and the widget gets a cancel in place of a click.
 */
fun Modifier.watchLongPress(key: Any?, onLongPress: () -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (c.changedToUpIgnoreConsumed() || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
            true
        }
        if (ended == null) onLongPress()
    }
}
