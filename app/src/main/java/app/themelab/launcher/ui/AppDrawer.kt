package app.themelab.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.system.SystemActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How far the drawer is open. It follows the finger, so half a swipe can be taken back. */
@Stable
class DrawerState(private val scope: CoroutineScope) {
    private val anim = Animatable(0f)
    private var restingOpen = false

    /** 0 is closed, 1 is open. */
    val progress: Float get() = anim.value
    // Derived: the home screen reads these while composing. As plain getters they made it compose on every frame.
    val visible: Boolean by derivedStateOf { anim.value > 0.002f || anim.targetValue > 0f }
    val isOpen: Boolean by derivedStateOf { anim.targetValue > 0.5f }

    /** How far the finger goes for the whole way, in pixels. */
    var travel = 1000f

    /** Open the keyboard as soon as the drawer is there. */
    var searchFirst by mutableStateOf(false)
        private set

    private fun run(block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { block() }
    }

    fun dragBy(dy: Float) = run { anim.snapTo((anim.value - dy / travel).coerceIn(0f, 1f)) }

    /** The finger left with this speed (pixels per second, down is positive): go on in that direction, or to the nearer end. */
    fun settle(velocity: Float) {
        val toOpen = when {
            velocity < -700f -> true
            velocity > 700f -> false
            restingOpen -> anim.value > 0.8f
            else -> anim.value > 0.18f
        }
        go(toOpen, -velocity / travel)
    }

    fun open(search: Boolean = false) {
        searchFirst = search
        go(true, 0f)
    }

    fun close() = go(false, 0f)

    /** Without a movement, for when nobody is looking. */
    fun closeNow() {
        restingOpen = false
        searchFirst = false
        run { anim.snapTo(0f) }
    }

    private fun go(open: Boolean, speed: Float) {
        restingOpen = open
        if (!open) searchFirst = false
        run { anim.animateTo(if (open) 1f else 0f, spring(dampingRatio = 1f, stiffness = 420f), speed) }
    }
}

/** Built and measured, but not on the screen: it neither draws nor takes touches until [shown] says so. */
private fun Modifier.placedWhen(shown: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (shown()) placeable.place(0, 0) }
}

/** Every app, with search. [side] is the narrow version that slides in from the right edge. */
@Composable
fun AppDrawer(
    apps: List<AppInfo>,
    suggested: List<AppInfo>,
    env: ItemEnv,
    state: DrawerState,
    side: Boolean,
    onTap: (AppInfo, Rect?) -> Unit,
    onPress: (AppInfo, Rect) -> Unit,
) {
    val t = LocalLab.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var work by remember { mutableStateOf(false) }
    val hasWork = remember(apps) { apps.any { it.profile != null } }
    val grid = rememberLazyGridState()
    val searching = query.isNotBlank()
    val shown = remember(apps, query, work, hasWork, env.names) {
        val base = if (hasWork && !searching) apps.filter { (it.profile != null) == work } else apps
        AppSearch.filter(base, query) { env.label(it) }
    }
    LaunchedEffect(state.isOpen, state.searchFirst) {
        if (state.isOpen && state.searchFirst) runCatching { searchFocus.requestFocus() }
        if (!state.isOpen) {
            focus.clearFocus()
            query = ""
            work = false
            grid.scrollToItem(0)
        }
    }
    LaunchedEffect(query) { if (searching) grid.scrollToItem(0) }
    val columns = if (side) (env.config.drawerCols - 1).coerceAtLeast(3) else env.config.drawerCols

    if (side) {
        Box(Modifier.fillMaxSize().placedWhen { state.visible }.graphicsLayer { alpha = state.progress }.background(t.scrim).pointerInput(Unit) { detectTapGestures { state.close() } })
    }
    Box(Modifier.fillMaxSize().placedWhen { state.visible }, contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().fillMaxWidth(if (side) 0.84f else 1f).testTag("drawer")
                .onSizeChanged { state.travel = (if (side) it.width else it.height) * 0.62f }
                .graphicsLayer {
                    val p = state.progress
                    if (side) translationX = size.width * (1f - p) else translationY = size.height * 0.35f * (1f - p)
                    alpha = if (side) 1f else (p * 1.6f - 0.25f).coerceIn(0f, 1f)
                }
                .then(if (side) Modifier.clip(t.menuShape) else Modifier)
                .background(t.sheet)
                .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                .statusBarsPadding().navigationBarsPadding().imePadding(),
        ) {
            LabField(
                query, "Search apps", { query = it },
                Modifier.padding(start = 16.dp, end = 16.dp, top = if (side) 14.dp else 40.dp, bottom = 8.dp).focusRequester(searchFocus),
                icon = UiIcons.Search, ime = ImeAction.Search,
                onSubmit = {
                    val best = shown.firstOrNull()
                    if (best != null) onTap(best, null) else if (searching) SystemActions.searchWeb(context, query)
                },
            )
            if (hasWork && !searching) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabButton("Personal", filled = !work) { work = false }
                    LabButton("Work", filled = work) { work = true }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().nestedScroll(rememberPullToClose(state, side))) {
                AppGrid(shown, suggested.takeIf { !searching && !work }.orEmpty(), query, env, columns, grid, onTap, onPress)
                val letters = remember(shown, env.names) { AppSearch.letters(shown) { env.label(it) } }
                if (!searching && !side && letters.size > 8 && maxHeight > 320.dp) {
                    val head = if (suggested.isNotEmpty() && !work) 2 else 0
                    LetterBar(letters, grid, head, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    }
}

@Composable
private fun AppGrid(
    apps: List<AppInfo>,
    suggested: List<AppInfo>,
    query: String,
    env: ItemEnv,
    columns: Int,
    grid: LazyGridState,
    onTap: (AppInfo, Rect?) -> Unit,
    onPress: (AppInfo, Rect) -> Unit,
) {
    val t = LocalLab.current
    val context = LocalContext.current
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize(), grid,
        contentPadding = PaddingValues(start = 10.dp, end = 22.dp, top = 6.dp, bottom = 24.dp),
    ) {
        if (suggested.isNotEmpty()) {
            item(key = "suggested", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth()) {
                    suggested.take(columns).forEach { DrawerApp(it, env, Modifier.weight(1f), onTap, onPress) }
                    repeat(columns - suggested.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            item(key = "line", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(t.text.copy(alpha = 0.1f)))
            }
        }
        items(apps, key = { it.key }) { DrawerApp(it, env, Modifier.animateItem(), onTap, onPress) }
        if (query.isNotBlank()) {
            item(key = "web", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 10.dp)) {
                    if (apps.isEmpty()) Note("No app matches \u201c$query\u201d.")
                    Group {
                        NavRow("Search the web for \u201c$query\u201d", icon = UiIcons.Search) { SystemActions.searchWeb(context, query) }
                        NavRow("Look in the Play Store", icon = UiIcons.Apps) { SystemActions.searchStore(context, query) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerApp(app: AppInfo, env: ItemEnv, modifier: Modifier, onTap: (AppInfo, Rect?) -> Unit, onPress: (AppInfo, Rect) -> Unit) {
    val spot = rememberSpot()
    Box(
        modifier.height(env.iconSize + 42.dp).spot(spot).testTag("drawer:${app.key}")
            .iconPress(env.label(app), if (env.isPaused(app)) "Paused" else null, { onTap(app, spot.rect) }, { onPress(app, spot.rect) }),
        contentAlignment = Alignment.Center,
    ) { AppIcon(app, env, showLabel = true, onWallpaper = false) }
}

/** Pulling down on a list that is at its top pulls the drawer down with it. */
@Composable
private fun rememberPullToClose(state: DrawerState, side: Boolean): NestedScrollConnection = remember(state, side) {
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (side || available.y >= 0f || state.progress >= 1f || source != NestedScrollSource.UserInput) return Offset.Zero
            state.dragBy(available.y)
            return Offset(0f, available.y)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (side || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            state.dragBy(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (side || state.progress >= 1f) return Velocity.Zero
            state.settle(available.y)
            return available
        }
    }
}

/** The alphabet at the edge. Sliding along it jumps through the list, with a large letter beside the finger. */
@Composable
private fun LetterBar(letters: List<Pair<Char, Int>>, grid: LazyGridState, head: Int, modifier: Modifier) {
    val t = LocalLab.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val list by rememberUpdatedState(letters)
    val offset by rememberUpdatedState(head)
    var active by remember { mutableStateOf<Int?>(null) }
    var height by remember { mutableStateOf(1) }
    val current by remember {
        derivedStateOf { list.indexOfLast { it.second + offset <= grid.firstVisibleItemIndex + 1 }.coerceAtLeast(0) }
    }
    fun go(y: Float) {
        val i = (y / height * list.size).toInt().coerceIn(0, list.size - 1)
        if (i == active) return
        active = i
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        scope.launch { grid.scrollToItem(list[i].second + offset) }
    }
    Box(modifier) {
        Column(
            Modifier.align(Alignment.CenterEnd).width(22.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { go(it.y) }, onDragEnd = { active = null }, onDragCancel = { active = null },
                    ) { change, _ ->
                        change.consume()
                        go(change.position.y)
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        go(awaitFirstDown().position.y)
                        do {
                            val e = awaitPointerEvent()
                        } while (e.changes.any { it.pressed })
                        active = null
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEachIndexed { i, (letter, _) ->
                LabText(
                    letter.toString(), size = 10, align = TextAlign.Center, weight = FontWeight.Medium,
                    color = if (i == (active ?: current)) t.accent else t.textDim,
                )
            }
        }
        active?.let { i ->
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(-64.dp.roundToPx(), (height * (i + 0.5f) / list.size - 26.dp.toPx()).roundToInt()) }
                    .size(52.dp).clip(CircleShape).background(t.accent),
                contentAlignment = Alignment.Center,
            ) { LabText(letters.getOrNull(i)?.first?.toString().orEmpty(), size = 24, color = t.onAccent) }
        }
    }
}

/** The thin handle at the right edge that opens the side tray: swipe it in, or tap it. */
@Composable
fun EdgeHandle(state: DrawerState, modifier: Modifier = Modifier) {
    val t = LocalLab.current
    Box(
        modifier.fillMaxHeight(0.5f).width(28.dp)
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { state.settle(tracker.calculateVelocity().x) },
                    onDragCancel = { state.settle(0f) },
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    state.dragBy(amount)
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Open all apps") { state.open() },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(Modifier.padding(end = 4.dp).size(4.dp, 64.dp).clip(CircleShape).background(t.homeText.copy(alpha = 0.5f)))
    }
}
