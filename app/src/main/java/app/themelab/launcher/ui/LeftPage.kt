package app.themelab.launcher.ui

import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.system.Perm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs

/** Google's own feed panel, for the phones on which the Google app lets this launcher have it. */
interface FeedOverlay {
    /** The Google app has accepted us and can draw its panel. Compose state. */
    val available: Boolean

    /** How far Google's panel is out, 0 to 1, as it reports it. Compose state. */
    val progress: Float

    fun startScroll()
    fun scroll(progress: Float)
    fun endScroll()
    fun close()
}

/** ThemeLab's own panel on the left. */
@Stable
class LeftPanel(private val scope: CoroutineScope) {
    val progress = Animatable(0f)
    var open by mutableStateOf(false)
        private set
    // Derived, so that a swipe does not compose the home screen again on every frame.
    val visible: Boolean by derivedStateOf { open || progress.value > 0.001f }

    fun drag(p: Float) {
        scope.launch { progress.snapTo(p.coerceIn(0f, 1f)) }
    }

    fun settle(show: Boolean) {
        open = show
        scope.launch { progress.animateTo(if (show) 1f else 0f, spring(dampingRatio = 0.88f, stiffness = 420f)) }
    }

    fun close() = settle(false)
}

/**
 * A swipe to the right that starts on the first page. It is read before the pager sees it, so a swipe to the left
 * still turns the pages and a swipe to the right on the first page goes to the left panel.
 */
fun Modifier.swipeFromFirstPage(
    enabled: () -> Boolean,
    onStart: () -> Unit,
    onMove: (Float) -> Unit,
    onEnd: (progress: Float, velocityX: Float) -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!enabled()) return@awaitEachGesture
        val speed = VelocityTracker()
        var claimed = false
        var progress = 0f
        // Added up step by step: this layer slides while the finger moves, so two positions taken at different times
        // are measured from different places.
        var moved = Offset.Zero
        speed.addPosition(down.uptimeMillis, moved)
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            // Consumed before it came here: something else (a drag of an icon) owns this finger.
            if (c.isConsumed) break
            if (!c.pressed) {
                if (claimed) c.consume()
                break
            }
            moved += c.position - c.previousPosition
            speed.addPosition(c.uptimeMillis, moved)
            if (!claimed) {
                val slop = viewConfiguration.touchSlop
                if (abs(moved.y) > slop && abs(moved.y) >= abs(moved.x)) break
                if (moved.x < -slop) break
                if (moved.x > slop && moved.x > abs(moved.y) * 1.2f) {
                    if (!enabled()) break
                    claimed = true
                    onStart()
                }
            }
            if (claimed) {
                progress = (moved.x / size.width).coerceIn(0f, 1f)
                onMove(progress)
                c.consume()
            }
        }
        if (claimed) onEnd(progress, speed.calculateVelocity().x)
    }
}

const val OPEN_AT = 0.35f
private const val FLING = 900f

/** True when a swipe that ends here should open what it was pulling in. */
fun swipeOpens(progress: Float, velocityX: Float): Boolean = velocityX > FLING || (progress > OPEN_AT && velocityX > -FLING)

/**
 * The page on the left when Google's panel cannot be had: what is going on now, from what is on the phone.
 * ThemeLab has no internet permission, so there is no news here. A swipe never opens another app; the button does.
 */
@Composable
fun GlancePanel(
    panel: LeftPanel,
    env: ItemEnv,
    apps: List<AppInfo>,
    actions: HomeActions,
    /** Google's feed was asked for, but Google will not give it to this launcher: say so. */
    explainDiscover: Boolean,
    onSearch: () -> Unit,
    onOpenApp: (AppInfo) -> Unit,
    onAsk: (Perm) -> Unit,
) {
    val t = LocalLab.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val events by Lab.agenda.events.collectAsState()
    val island by IslandHub.ui.collectAsState()
    val dots by IslandHub.dots.collectAsState()
    val launches by Lab.launches.book.collectAsState()
    val now = remember(panel.open) { System.currentTimeMillis() }
    val hour = remember(now) { Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        in 18..22 -> "Good evening"
        else -> "Good night"
    }
    val battery = remember(now) {
        context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    }
    val byPkg = remember(apps) { apps.distinctBy { it.pkg }.associateBy { it.pkg } }
    val byKey = remember(apps) { apps.associateBy { it.key } }

    Column(
        Modifier.fillMaxSize()
            .graphicsLayer { translationX = (panel.progress.value - 1f) * size.width }
            .background(t.sheet)
            .pointerInput(Unit) { detectTapGestures { } }
            .swipeLeftToClose(panel)
            .testTag("glance")
            .statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp)) {
            LabText(greeting, size = 36, weight = FontWeight.Bold, lines = 1)
            LabText(SimpleDateFormat("EEEE, d MMMM", locale).format(Date(now)), size = 16, color = t.textDim)
        }
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(t.cardHigh).clickable { panel.close(); onSearch() }.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(UiIcons.Search, null, Modifier.size(20.dp), tint = t.textDim)
            LabText("Search apps", Modifier.padding(start = 14.dp), size = 16, color = t.textDim)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(Modifier.weight(1f), t.accent) {
                LabText(battery?.let { "$it%" } ?: "\u2013", size = 34, color = t.onAccent, weight = FontWeight.Bold, lines = 1)
                LabText("Battery", size = 13, color = t.onAccent)
            }
            Card(Modifier.weight(1f)) {
                val waiting = dots.values.sum()
                LabText("$waiting", size = 34, weight = FontWeight.Bold, lines = 1)
                LabText(if (waiting == 1) "Notification" else "Notifications", size = 13, color = t.textDim, lines = 1)
            }
        }
        val next = events.firstOrNull { it.end > now }
        Card(Modifier.fillMaxWidth()) {
            LabText("Next up", size = 13, color = t.textDim, weight = FontWeight.Medium)
            when {
                next != null -> {
                    LabText(next.title, size = 20, weight = FontWeight.SemiBold, lines = 2)
                    val pattern = if (next.allDay) "EEE d MMM" else "EEE HH:mm"
                    LabText(SimpleDateFormat(pattern, locale).format(Date(next.begin)) + if (next.place.isNotBlank()) " \u00b7 ${next.place}" else "", size = 14, color = t.textDim, lines = 1)
                }
                Lab.agenda.allowed() -> LabText("Nothing in your calendar soon", size = 16)
                else -> LabButton("Show calendar events") { onAsk(Perm.CALENDAR) }
            }
        }
        island.activities.firstOrNull { it.kind == IslandKind.MEDIA }?.let { music ->
            Card(Modifier.fillMaxWidth()) {
                LabText("Now playing", size = 13, color = t.textDim, weight = FontWeight.Medium)
                LabText(music.title, size = 18, weight = FontWeight.SemiBold, lines = 1)
                LabText(music.subtitle, size = 14, color = t.textDim, lines = 1)
            }
        }
        val waiting = dots.keys.mapNotNull { byPkg[it] }.take(5)
        if (waiting.isNotEmpty()) AppRow("Waiting for you", waiting, env) { panel.close(); onOpenApp(it) }
        val often = remember(launches, byKey) { launches.top(5, now) { it in byKey }.mapNotNull { byKey[it] } }
        if (often.isNotEmpty()) AppRow("Often used", often, env) { panel.close(); onOpenApp(it) }
        Card(Modifier.fillMaxWidth()) {
            LabText("Google feed", size = 18, weight = FontWeight.SemiBold)
            if (explainDiscover) {
                LabText(
                    "Google shows its feed only in launchers that are built into the phone, so this page is ThemeLab's own.",
                    Modifier.padding(top = 4.dp), size = 13, color = t.textDim,
                )
            }
            Row(Modifier.padding(top = 12.dp)) {
                LabButton("Open Google", filled = true) { actions.openGoogle() }
            }
        }
        Spacer(Modifier.height(24.dp))
        LabText("Swipe left to go back", Modifier.fillMaxWidth(), size = 12, color = t.textDim, align = TextAlign.Center)
    }
}

@Composable
private fun Card(modifier: Modifier, color: androidx.compose.ui.graphics.Color = LocalLab.current.card, content: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(30.dp)).background(color).padding(20.dp)) { content() }
}

@Composable
private fun AppRow(title: String, apps: List<AppInfo>, env: ItemEnv, onOpen: (AppInfo) -> Unit) {
    val t = LocalLab.current
    Card(Modifier.fillMaxWidth()) {
        LabText(title, size = 13, color = t.textDim, weight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            apps.forEach { app ->
                Column(Modifier.width(52.dp).clickable { onOpen(app) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(app.icon, env.label(app), Modifier.size(44.dp))
                    LabText(env.label(app), size = 11, lines = 1, align = TextAlign.Center)
                }
            }
            repeat(5 - apps.size) { Spacer(Modifier.width(52.dp)) }
        }
    }
}

private fun Modifier.swipeLeftToClose(panel: LeftPanel): Modifier = pointerInput(panel) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val speed = VelocityTracker()
        var claimed = false
        var progress = 1f
        var moved = Offset.Zero
        speed.addPosition(down.uptimeMillis, moved)
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) {
                if (claimed) c.consume()
                break
            }
            moved += c.position - c.previousPosition
            speed.addPosition(c.uptimeMillis, moved)
            if (!claimed) {
                val slop = viewConfiguration.touchSlop
                if (abs(moved.y) > slop && abs(moved.y) >= abs(moved.x)) break
                if (moved.x < -slop && -moved.x > abs(moved.y) * 1.2f) claimed = true
            }
            if (claimed) {
                progress = (1f + moved.x / size.width).coerceIn(0f, 1f)
                panel.drag(progress)
                c.consume()
            }
        }
        if (claimed) {
            val v = speed.calculateVelocity().x
            panel.settle(!(v < -FLING || (progress < 1f - OPEN_AT && v < FLING)))
        }
    }
}
