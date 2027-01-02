package app.themelab.launcher.ui

import kotlinx.coroutines.delay
import app.themelab.launcher.logic.PanelDeck
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.data.PanelStore
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.PanelFlip
import app.themelab.launcher.logic.PanelTrigger
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.system.Perm
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The Manga theme: pages of panels that turn behind the home screen, widgets drawn as lettering boxes and balloons.

private val INK = Color(0xFF0B0B0B)

private class PanelPage(val image: ImageBitmap?, val index: Int)

/** The page of panels behind everything; a new [index] brings the next one in the way [flip] says. */
@Composable
fun MangaWallpaper(files: List<File>, index: Int, flip: PanelFlip) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        var shown by remember { mutableStateOf<PanelPage?>(null) }
        var leaving by remember { mutableStateOf<PanelPage?>(null) }
        val turn = remember { Animatable(1f) }
        LaunchedEffect(files, index, width, height) {
            val file = if (files.isEmpty()) null else files[index % files.size]
            val bitmap = file?.let { withContext(Dispatchers.IO) { PanelStore.decode(it, width, height) } }
            val next = PanelPage(bitmap?.asImageBitmap(), index)
            if (shown != null && flip != PanelFlip.NONE) {
                leaving = shown
                turn.snapTo(0f)
                shown = next
                turn.animateTo(1f, tween(if (flip == PanelFlip.PAGE) 480 else 200, easing = FastOutSlowInEasing))
            } else {
                shown = next
                turn.snapTo(1f)
            }
            leaving = null
        }
        shown?.let { Picture(it, Modifier.fillMaxSize()) }
        leaving?.let { old ->
            // The old page swings away on its left edge, darkening as it turns, as a page of a book does.
            Picture(
                old,
                Modifier.fillMaxSize().graphicsLayer {
                    if (flip == PanelFlip.PAGE) {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -92f * turn.value
                        cameraDistance = 14f * density
                    } else {
                        alpha = 1f - turn.value
                    }
                }.drawWithContent {
                    drawContent()
                    if (flip == PanelFlip.PAGE) drawRect(Color.Black, alpha = 0.45f * turn.value)
                },
            )
        }
    }
}

@Composable
private fun Picture(page: PanelPage, modifier: Modifier) {
    if (page.image != null) Image(page.image, null, modifier, contentScale = ContentScale.Crop)
    else Canvas(modifier) { samplePage(page.index) }
}

/** A page of our own to turn before the user has added any: gutters, speed lines and screentone. */
private fun DrawScope.samplePage(index: Int) {
    drawRect(Color.White)
    val cuts = listOf(floatArrayOf(0.34f, 0.66f, 0.55f), floatArrayOf(0.25f, 0.6f, 0.4f), floatArrayOf(0.42f, 0.72f, 0.62f))[index.mod(3)]
    val gutter = size.width * 0.02f
    val rows = listOf(0f to cuts[0], cuts[0] to cuts[1], cuts[1] to 1f)
    // Inside buildList, "size" would mean the list's.
    val w = size.width
    val h = size.height
    val panels = buildList {
        rows.forEachIndexed { i, (a, b) ->
            if (i == 1) {
                add(Rect(0f, a * h, cuts[2] * w, b * h))
                add(Rect(cuts[2] * w, a * h, w, b * h))
            } else add(Rect(0f, a * h, w, b * h))
        }
    }
    panels.forEachIndexed { i, outer ->
        val r = outer.deflate(gutter)
        clipRect(r.left, r.top, r.right, r.bottom) {
            when ((i + index).mod(3)) {
                0 -> {
                    val centre = Offset(r.left + r.width * 0.55f, r.top + r.height * 0.45f)
                    for (n in 0 until 90) {
                        val a = n * 2 * PI.toFloat() / 90
                        val from = size.width * (0.18f + (n * 37 % 11) * 0.012f)
                        drawLine(
                            INK, Offset(centre.x + cos(a) * from, centre.y + sin(a) * from),
                            Offset(centre.x + cos(a) * size.height, centre.y + sin(a) * size.height), 1.5f + n % 4,
                        )
                    }
                }
                1 -> {
                    val step = size.width / 42
                    var y = r.top
                    var row = 0
                    while (y < r.bottom) {
                        var x = r.left + if (row % 2 == 0) 0f else step / 2
                        val radius = step * 0.38f * ((y - r.top) / r.height)
                        while (x < r.right) {
                            drawCircle(INK, radius, Offset(x, y))
                            x += step
                        }
                        y += step * 0.86f
                        row++
                    }
                }
                else -> {
                    var x = r.left - r.height
                    while (x < r.right) {
                        drawLine(Color(0xFF9A9A9A), Offset(x, r.bottom), Offset(x + r.height, r.top), 2f)
                        x += size.width / 60
                    }
                }
            }
        }
        drawRect(INK, Offset(r.left, r.top), Size(r.width, r.height), style = Stroke(5f))
    }
}

private enum class Balloon { BOX, SPEECH, BURST }

private fun DrawScope.balloon(shape: Balloon, w: Float, h: Float): Path = when (shape) {
    Balloon.BOX -> Path().apply { addRect(Rect(0f, 0f, w, h)) }
    Balloon.SPEECH -> {
        val round = minOf(w, h) * 0.42f
        val body = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h * 0.86f), CornerRadius(round))) }
        val tail = Path().apply {
            moveTo(w * 0.22f, h * 0.8f)
            lineTo(w * 0.12f, h)
            lineTo(w * 0.42f, h * 0.82f)
            close()
        }
        Path.combine(PathOperation.Union, body, tail)
    }
    Balloon.BURST -> Path().apply {
        val spikes = 16
        for (i in 0 until spikes * 2) {
            val a = i * PI.toFloat() / spikes
            val r = if (i % 2 == 0) 1f else 0.8f
            val x = w / 2 + cos(a) * w / 2 * r
            val y = h / 2 + sin(a) * h / 2 * r
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** A white lettering box with a heavy rule and a hard shadow, which reads over any page of panels. */
@Composable
private fun LetterBox(modifier: Modifier, shape: Balloon, label: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val gap = LocalLab.current.gap
    Box(
        modifier.fillMaxSize().padding(gap).drawBehind {
            val drop = 4.dp.toPx()
            val path = balloon(shape, size.width - drop, size.height - drop)
            translate(drop, drop) { drawPath(path, INK) }
            drawPath(path, Color.White)
            drawPath(path, INK, style = Stroke(2.5.dp.toPx()))
        }.clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun bangers(): FontFamily {
    val assets = LocalContext.current.assets
    return remember { FontFamily(Font("themes/manga/Bangers.ttf", assets)) }
}

@Composable
private fun Ink(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    family: FontFamily? = null,
    color: Color = INK,
    lines: Int = 1,
    align: TextAlign? = null,
) {
    val unit = with(LocalDensity.current) { size.dp.toSp() }
    Text(
        text, modifier, color = color, fontSize = unit, lineHeight = unit * 1.1f, maxLines = lines, softWrap = lines > 1,
        overflow = TextOverflow.Ellipsis, textAlign = align, fontFamily = family, style = LocalTextStyle.current,
    )
}

/** White lettering on a black tab, as a chapter heading. */
@Composable
private fun Tab(text: String, size: Float) {
    Ink(text, size, Modifier.background(INK).padding(horizontal = 7.dp, vertical = 2.dp), bangers(), Color.White)
}

@Composable
fun MangaClockWidget(modifier: Modifier = Modifier) {
    val links = LocalLinks.current
    val context = LocalContext.current
    val now = rememberMinute()
    val use24 = uses24()
    val version by PanelStore.version.collectAsState()
    val empty = remember(version) { PanelStore.list(context).isEmpty() }
    val date = now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
    val hour = if (use24) "%02d".format(now.hour) else ((now.hour + 11) % 12 + 1).toString()
    LetterBox(modifier, Balloon.BOX, "Alarms", { links.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            val h = maxHeight.value
            val big = minOf(h * 0.66f, maxWidth.value * 0.24f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Ink("$hour:${"%02d".format(now.minute)}", big, family = bangers())
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Tab("CHAPTER ${now.dayOfYear}", (h * 0.13f).coerceAtMost(18f))
                    Ink(date, (h * 0.15f).coerceAtMost(20f), family = bangers())
                    if (empty) Ink("ADD YOUR PANELS ›", 13f, Modifier.clickable { links.panels() })
                }
            }
        }
    }
}

@Composable
fun MangaWeatherWidget(modifier: Modifier = Modifier) {
    val links = LocalLinks.current
    val context = LocalContext.current
    val weather = rememberWeather()
    val report = (weather as? WeatherSource.State.Ready)?.report
    val open: () -> Unit = {
        when (weather) {
            WeatherSource.State.NotInstalled -> links.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/breezy-weather/breezy-weather")))
            WeatherSource.State.NotAllowed -> links.ask(Perm.WEATHER)
            else -> context.packageManager.getLaunchIntentForPackage(WeatherSource.PACKAGE)?.let(links.open)
        }
        Unit
    }
    LetterBox(modifier, Balloon.SPEECH, "Weather", open) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            val h = maxHeight.value
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Ink(report?.temp?.let { "$it°!" } ?: "??°", h * 0.36f, family = bangers())
                val line = when (weather) {
                    is WeatherSource.State.Ready -> weather.report.text.ifBlank { weather.report.code.replace('_', ' ') } + "…"
                    WeatherSource.State.NotInstalled -> "Get Breezy Weather!"
                    WeatherSource.State.NotAllowed -> "Let me see the sky!"
                    WeatherSource.State.Empty -> "Open Breezy Weather…"
                }
                Ink(line, (h * 0.12f).coerceIn(10f, 15f), lines = 2, align = TextAlign.Center)
            }
        }
    }
}

@Composable
fun MangaPowerWidget(modifier: Modifier = Modifier) {
    val links = LocalLinks.current
    val charge = rememberCharge()
    val shout = when {
        charge.charging -> "ZAP!!"
        charge.percent <= 15 -> "LOW…!"
        else -> "POWER"
    }
    LetterBox(modifier, Balloon.BURST, "Battery", { links.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val h = minOf(maxHeight.value, maxWidth.value)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Ink("${charge.percent}%", h * 0.26f, family = bangers())
                Ink(shout, h * 0.15f, family = bangers())
            }
        }
    }
}

@Composable
fun MangaNextWidget(modifier: Modifier = Modifier) {
    val links = LocalLinks.current
    val now = rememberMinute()
    val use24 = uses24()
    val events by Lab.agenda.events.collectAsState()
    LaunchedEffect(now) { Lab.agenda.refresh() }
    val allowed = Lab.agenda.allowed()
    val time = System.currentTimeMillis()
    val next = events.filter { !it.allDay && it.begin > time }.minByOrNull { it.begin }
    val line = next?.let {
        val at = Instant.ofEpochMilli(it.begin).atZone(ZoneId.systemDefault())
        SkyMath.clock(at.hour * 60 + at.minute, use24) + "  " + it.title
    } ?: if (allowed) "Nothing… for now." else "Tap to show your calendar"
    LetterBox(modifier, Balloon.BOX, "Calendar", { if (allowed) links.open(calendarAt(next?.begin ?: time)) else links.ask(Perm.CALENDAR) }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.Center) {
            Tab("NEXT CHAPTER", 12f)
            Ink(line, 16f, Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
fun MangaBgmWidget(modifier: Modifier = Modifier) {
    val links = LocalLinks.current
    val connected by IslandHub.listenerConnected.collectAsState()
    val island by IslandHub.ui.collectAsState()
    val music = island.activities.firstOrNull { it.id == MediaLogic.ID }
    val playing = music?.media?.playing == true
    fun toggle() {
        when {
            music != null -> IslandHub.performAction(music.id, "toggle")
            !connected -> links.ask(Perm.NOTIFICATIONS)
            else -> links.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
        }
    }
    LetterBox(modifier, Balloon.BOX, "Player", { if (music != null) IslandHub.open(music) else toggle() }) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Tab("♪ BGM", 12f)
                val title = music?.title ?: if (connected) "Silence…" else "Tap to hear"
                Ink(title + music?.subtitle?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(), 15f, Modifier.padding(top = 3.dp))
            }
            Box(
                Modifier.size(42.dp).background(INK, CircleShape).clickable { toggle() }
                    .semantics { contentDescription = if (playing) "Pause" else "Play" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(15.dp)) {
                    val u = size.width / 16f
                    if (playing) {
                        drawRect(Color.White, Offset(3 * u, 2 * u), Size(3.5f * u, 12 * u))
                        drawRect(Color.White, Offset(9.5f * u, 2 * u), Size(3.5f * u, 12 * u))
                    } else {
                        drawPath(Path().apply { moveTo(4 * u, 2 * u); lineTo(15 * u, 8 * u); lineTo(4 * u, 14 * u); close() }, Color.White)
                    }
                }
            }
        }
    }
}

/** The page showing, and the means to change it. */
class Panels(val files: List<File>, val page: Int, val turn: () -> Unit)

/**
 * Holds the page and turns it as [config] asks: on coming back to the home screen ([inView] false then true, or the
 * app having been left), or on a timer. Touches and swipes are reported by [pageTurns].
 */
@Composable
fun rememberPanels(config: HomeConfig, inView: Boolean): Panels {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PanelStore.seedBundled(context) } }
    val version by PanelStore.version.collectAsState()
    val files = remember(version) { PanelStore.list(context) }
    val deck = remember { PanelDeck() }
    // With nothing added there are still three pages of our own to turn between.
    val count = if (files.isEmpty()) 3 else files.size
    var page by remember(count) { mutableIntStateOf(deck.next(count)) }
    val trigger = PanelTrigger.of(config.panelTrigger)
    var away by remember { mutableStateOf(false) }
    fun back() {
        away = false
        if (trigger == PanelTrigger.RETURN) page = deck.next(count)
    }
    // Compose stands still while another app is in front, so leaving is noted in the event itself, not by watching state.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { away = true }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (away && inView) back() }
    LaunchedEffect(inView) {
        if (!inView) away = true else if (away) back()
    }
    val owner = LocalLifecycleOwner.current
    val minutes = config.panelMinutes.takeIf { it > 0 } ?: 5
    LaunchedEffect(trigger, minutes, count, owner) {
        if (trigger != PanelTrigger.TIMER) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(minutes * 60_000L)
                page = deck.next(count)
            }
        }
    }
    return Panels(files, page) { page = deck.next(count) }
}

/** Watches fingers on their way past, taking nothing from them, and turns the page on a touch or a swipe. */
@Composable
fun pageTurns(trigger: PanelTrigger, enabled: Boolean, turn: () -> Unit): Modifier {
    val now by rememberUpdatedState(Triple(trigger, enabled, turn))
    return Modifier.pointerInput(Unit) {
        var last = 0L
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val (mode, on, next) = now
            if (!on) return@awaitEachGesture
            // A double tap or a quick run of touches turns one page, not a flicker of them.
            fun once() {
                if (down.uptimeMillis - last < 600) return
                last = down.uptimeMillis
                next()
            }
            if (mode == PanelTrigger.TOUCH) once()
            if (mode != PanelTrigger.SWIPE) return@awaitEachGesture
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop * 3) {
                    once()
                    break
                }
                if (!change.pressed) break
            }
        }
    }
}

/** How and when the pages turn, and where they come from. */
@Composable
fun PanelSettings(
    count: Int,
    config: HomeConfig,
    edit: ((HomeConfig) -> HomeConfig) -> Unit,
    onAdd: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    val t = LocalLab.current
    val trigger = PanelTrigger.of(config.panelTrigger)
    Box(Modifier.fillMaxSize().background(t.scrim).clickable(interactionSource = null, indication = null, onClick = onDone)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(8.dp)
                .background(t.sheet).border(2.5.dp, INK).clickable(interactionSource = null, indication = null) {}.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LabText(if (count == 0) "Manga panels · none added yet" else "Manga panels · $count pages", Modifier.padding(8.dp))
            ChoiceRow("Turn the page", PanelTrigger.entries.map { it.label to it }, trigger) { choice -> edit { it.copy(panelTrigger = choice.id) } }
            if (trigger == PanelTrigger.TIMER) {
                ChoiceRow("Every", listOf("1 min" to 1, "5 min" to 5, "30 min" to 30), config.panelMinutes.takeIf { it > 0 } ?: 5) { minutes ->
                    edit { it.copy(panelMinutes = minutes) }
                }
            }
            ChoiceRow("Transition", PanelFlip.entries.map { it.label to it }, PanelFlip.of(config.panelFlip)) { choice -> edit { it.copy(panelFlip = choice.id) } }
            Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorButton("Add zip or pictures", onAdd)
                if (count > 0) EditorButton("Remove all", onClear)
                EditorButton("Done", onDone)
            }
        }
    }
}
