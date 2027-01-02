package app.themelab.launcher.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.themelab.launcher.Lab
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.logic.Board
import app.themelab.launcher.logic.DotFont
import app.themelab.launcher.logic.Face
import app.themelab.launcher.logic.FetchFormat
import app.themelab.launcher.logic.Reminders
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.SystemActions
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

// The Launchpad theme: a console card, a signal line and a dot board on grid paper, under a dark header.
// Places are written in the design's own units, on a screen 390 wide, and scaled to the room a widget has.

private val ORANGE = Color(0xFFE96A24)
private val RED = Color(0xFFDC4A2F)
private val RUST = Color(0xFF76362A)
private val DARK = Color(0xFF2E2D2B)
private val PAPER = Color(0xFFF1EFEA)
private val FRAME = Color(0xFF8E8C87)
private const val TERMUX = "com.termux"
private const val BREEZY = "https://github.com/breezy-weather/breezy-weather"

private fun Modifier.at(x: Float, y: Float, s: Float): Modifier = offset((x * s).dp, (y * s).dp)

/** Text whose size follows the widget, with the design's letter spacing. */
@Composable
private fun Type(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = LocalLab.current.text,
    weight: FontWeight = FontWeight.SemiBold,
    spacing: Float = 0f,
) {
    val unit = with(LocalDensity.current) { size.dp.toSp() }
    Text(
        text, modifier, color = color, fontSize = unit, lineHeight = unit * 1.2f, fontWeight = weight,
        letterSpacing = unit * spacing, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    )
}

/** A small spaced caption in the muted ink. */
@Composable
private fun Caption(text: String, s: Float, modifier: Modifier = Modifier, spacing: Float = 0.24f) {
    Type(text, 9f * s, modifier, LocalLab.current.textDim, FontWeight.Medium, spacing)
}

private fun nextAlarm(context: Context): Long? = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime

/** Free memory and the next alarm. */
private fun figures(context: Context): Pair<Long, Long?> {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    return memory.availMem to nextAlarm(context)
}

private fun clockOf(ms: Long, use24: Boolean): String {
    val time = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return SkyMath.clock(time.hour * 60 + time.minute, use24)
}

@Composable
private fun PixelFace(mood: Face.Mood, blink: Boolean, wink: Boolean, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "Face" }) {
        val cell = size.width / Face.SIZE
        Face.cells(mood, blink, wink).forEach { (x, y) ->
            drawRect(RUST, Offset(x * cell, y * cell), Size(cell * 0.95f, cell * 0.95f))
        }
    }
}

/** Blinks now and then. It keeps the beat to itself, so the card around it is left alone. */
@Composable
private fun BlinkingFace(mood: Face.Mood, wink: Boolean, modifier: Modifier) {
    val beat = rememberBeat(500)
    PixelFace(mood, beat % 9 == 8, wink, modifier)
}

/** Twenty dots across, the red one moving on every three seconds. */
@Composable
private fun SecondsRow(s: Float) {
    val beat = rememberBeat(1_000)
    val lit = remember(beat) { LocalTime.now().second / 3 }
    Canvas(Modifier.fillMaxSize()) {
        val u = s.dp.toPx()
        for (i in 0 until 20) {
            val x = size.width / 2 + (i - 9.5f) * 18.2f * u - 4.5f * u
            drawRoundRect(if (i == lit) RED else Color(0x29504E4A), Offset(x, 229 * u), Size(9 * u, 9 * u), CornerRadius(2 * u))
        }
    }
}

private enum class Key { PREVIOUS, PLAY, PAUSE, NEXT }

private fun DrawScope.transport(key: Key, color: Color) {
    val u = size.width / 16f
    fun triangle(from: Float, to: Float) = drawPath(
        Path().apply {
            moveTo(from * u, 2 * u)
            lineTo(to * u, 8 * u)
            lineTo(from * u, 14 * u)
            close()
        },
        color,
    )
    fun bar(x: Float, w: Float) = drawRect(color, Offset(x * u, 2 * u), Size(w * u, 12 * u))
    when (key) {
        Key.PREVIOUS -> {
            bar(3f, 2f)
            triangle(14f, 5f)
        }
        Key.PLAY -> triangle(4f, 14f)
        Key.PAUSE -> {
            bar(4f, 3f)
            bar(9f, 3f)
        }
        Key.NEXT -> {
            triangle(2f, 11f)
            bar(11f, 2f)
        }
    }
}

@Composable
private fun TransportKey(key: Key, label: String, x: Float, s: Float, onClick: () -> Unit) {
    val t = LocalLab.current
    val dark = key == Key.PAUSE || key == Key.PLAY
    Box(
        Modifier.at(x, 256f, s).size((37 * s).dp, (32 * s).dp).border(1.dp, FRAME)
            .background(if (dark) DARK else Color.Transparent).clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Canvas(Modifier.size((16 * s).dp)) { transport(key, if (dark) PAPER else t.text) } }
}

/** The card at the top: time, weather, the phone's figures, reminders and the player. */
@Composable
fun ConsoleWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val now = rememberMinute()
    val use24 = uses24()
    val charge = rememberCharge()
    val (free, alarm) = rememberReading<Pair<Long, Long?>>(0L to null, 20_000, Unit) { figures(context) }
    val weather = rememberWeather()
    val connected by IslandHub.listenerConnected.collectAsState()
    val island by IslandHub.ui.collectAsState()
    val dots by IslandHub.dots.collectAsState()
    val music = island.activities.firstOrNull { it.id == MediaLogic.ID }
    var wink by remember { mutableStateOf(false) }
    LaunchedEffect(wink) {
        if (wink) {
            delay(900)
            wink = false
        }
    }
    val waiting = if (connected) dots.values.sum() else 0
    val reminders = Reminders.list(t.reminders)
    val shown = reminders.take(if (waiting > 0) 2 else 3)

    fun player(action: String) {
        when {
            music != null -> IslandHub.performAction(music.id, action)
            !connected -> links.ask(Perm.NOTIFICATIONS)
            else -> links.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().then(rememberArrival("console", 0))) {
        val s = minOf(maxWidth / 362.dp, maxHeight / 296.dp).coerceIn(0.5f, 1.6f)
        val cardWidth = maxWidth
        Box(Modifier.fillMaxWidth().height((296 * s).dp).border(1.dp, t.border)) {
            // The header's name and date lie under the card's top edge.
            Box(
                Modifier.size((140 * s).dp, (34 * s).dp).clickable(onClickLabel = "Rename") {
                    links.name(Naming("Name on the header", t.osName, "LAUNCH.OS") { name -> links.edit { it.copy(osName = name.trim()) } })
                },
            )
            Box(
                Modifier.align(Alignment.TopEnd).size((110 * s).dp, (34 * s).dp)
                    .clickable(onClickLabel = "Calendar") { links.open(calendarAt(System.currentTimeMillis())) },
            )

            Type(
                SkyMath.clock(now.hour * 60 + now.minute, use24), 53f * s,
                Modifier.at(11f, 50f, s).clickable { links.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
            )
            BlinkingFace(Face.mood(charge.percent, charge.charging), wink, Modifier.at(200f, 63f, s).size((42 * s).dp).clickable { wink = true })
            Column(Modifier.align(Alignment.TopEnd).padding(end = (12 * s).dp).offset(y = (56 * s).dp), horizontalAlignment = Alignment.End) {
                @Composable
                fun figure(label: String, value: String, onClick: () -> Unit) {
                    Column(Modifier.height((31 * s).dp).clickable(onClick = onClick), horizontalAlignment = Alignment.End) {
                        Caption(label, s, spacing = 0.3f)
                        Type(value, 12f * s)
                    }
                }
                figure("BATT", "${charge.percent}%") { links.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                figure("RAM", FetchFormat.gigabytes(free) + " FREE") {}
                figure("ALARM", alarm?.let { clockOf(it, use24) } ?: "NONE") { links.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }

            val ready = weather as? WeatherSource.State.Ready
            val report = ready?.report
            val act: () -> Unit = when (weather) {
                WeatherSource.State.NotInstalled -> ({ links.open(Intent(Intent.ACTION_VIEW, Uri.parse(BREEZY))) })
                WeatherSource.State.NotAllowed -> ({ links.ask(Perm.WEATHER) })
                else -> ({
                    context.packageManager.getLaunchIntentForPackage(WeatherSource.PACKAGE)?.let(links.open)
                    Unit
                })
            }
            val headline = when (weather) {
                is WeatherSource.State.Ready -> weather.report.text.ifBlank { weather.report.code.replace('_', ' ') }
                WeatherSource.State.NotInstalled -> "needs Breezy Weather"
                WeatherSource.State.NotAllowed -> "tap to allow weather"
                WeatherSource.State.Empty -> "open Breezy Weather"
            }
            fun degrees(value: Int?) = if (value == null) "--" else "$value°"
            Row(Modifier.at(11f, 112f, s).clickable(onClick = act)) {
                Type(degrees(report?.temp), 32f * s)
                Column(Modifier.padding(start = (9 * s).dp, top = (3 * s).dp).width((140 * s).dp)) {
                    Type(headline.uppercase(Locale.ENGLISH), 11f * s, spacing = 0.08f)
                    if (report != null) {
                        Caption("H ${degrees(report.today?.high)}  L ${degrees(report.today?.low)}  ${report.wind}", s, spacing = 0.12f)
                        Caption(ready.city.uppercase(Locale.ENGLISH), s)
                    }
                }
            }

            Box(Modifier.at(0f, 157f, s).fillMaxWidth().height(1.dp).background(t.border))
            Column(Modifier.at(12f, 162f, s).width(cardWidth - (24 * s).dp)) {
                @Composable
                fun line(key: String, value: String, onClick: () -> Unit) {
                    Row(Modifier.fillMaxWidth().height((19 * s).dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
                        Caption(key, s, Modifier.width((72 * s).dp))
                        Type(value, 11f * s, weight = FontWeight.Medium)
                    }
                }
                shown.forEachIndexed { i, text ->
                    val more = if (i == shown.lastIndex && reminders.size > shown.size) "  +${reminders.size - shown.size}" else ""
                    line("NOTE", text + more) {
                        links.name(Naming("Reminder (empty removes it)", text, "Reminder") { new ->
                            links.edit { it.copy(reminders = Reminders.put(it.reminders, i, new)) }
                        })
                    }
                }
                if (waiting > 0) {
                    line("HELD", if (waiting == 1) "1 NOTIFICATION WAITING" else "$waiting NOTIFICATIONS WAITING") {
                        SystemActions.openNotifications(context)
                    }
                }
            }
            Box(
                Modifier.at(12f, 221f, s).height((23 * s).dp).clickable {
                    links.name(Naming("New reminder", "", "Reminder") { new -> links.edit { it.copy(reminders = Reminders.add(it.reminders, new)) } })
                },
                contentAlignment = Alignment.CenterStart,
            ) { Caption("+ REMINDER", s) }

            Box(Modifier.at(0f, 246f, s).fillMaxWidth().height(1.dp).background(t.border))
            val playing = music?.media?.playing == true
            TransportKey(Key.PREVIOUS, "Previous", 10f, s) { player("prev") }
            TransportKey(if (playing) Key.PAUSE else Key.PLAY, if (playing) "Pause" else "Play", 54f, s) { player("toggle") }
            TransportKey(Key.NEXT, "Next", 98f, s) { player("next") }
            Column(
                Modifier.at(154f, 256f, s).width(cardWidth - (166 * s).dp).clickable {
                    if (music != null) IslandHub.open(music) else player("toggle")
                },
            ) {
                val title = music?.title ?: if (connected) "Nothing playing" else "Music controls"
                val artist = music?.subtitle ?: if (connected) "Play opens your music app" else "Tap to allow"
                Type(title.uppercase(Locale.ENGLISH), 11f * s, spacing = 0.08f)
                Caption(artist.uppercase(Locale.ENGLISH), s, spacing = 0.1f)
            }
        }
    }
}

/** What is live right now, else how things stand. */
@Composable
fun SignalWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val links = LocalLinks.current
    val connected by IslandHub.listenerConnected.collectAsState()
    val island by IslandHub.ui.collectAsState()
    val dots by IslandHub.dots.collectAsState()
    val live = island.activities.firstOrNull { it.id != MediaLogic.ID }
    val line = when {
        !connected -> "TAP TO ALLOW NOTIFICATIONS"
        live != null -> listOf(live.title, live.subtitle).filter { it.isNotBlank() }.joinToString(" · ").uppercase(Locale.ENGLISH)
        dots.values.sum() > 0 -> "NO NEW NOTIFICATIONS"
        else -> "NO NOTIFICATIONS"
    }
    BoxWithConstraints(
        modifier.fillMaxSize().then(rememberArrival("signal", 60)).clickable {
            when {
                !connected -> links.ask(Perm.NOTIFICATIONS)
                live != null -> IslandHub.open(live)
                else -> SystemActions.openNotifications(context)
            }
        },
    ) {
        val s = (maxWidth / 362.dp).coerceIn(0.5f, 1.6f)
        Caption(line, s, Modifier.padding(top = (8 * s).dp), spacing = 0.28f)
    }
}

/** A dot number that assembles from the top whenever it changes. */
private fun DrawScope.number(text: String, top: Float, pitch: Float, side: Float, color: Color, shown: Float) {
    val (dots, columns) = DotFont.layout(text)
    val left = size.width / 2 - ((columns - 1) * pitch + side) / 2
    dots.forEach { (x, y) ->
        val alpha = (shown * 1.6f - y / 5f * 0.6f).coerceIn(0f, 1f)
        drawRoundRect(color.copy(alpha = alpha), Offset(left + x * pitch, top + y * pitch), Size(side, side), CornerRadius(side * 0.22f))
    }
}

/** Minutes to the next event in dots, seconds running along a row of them, and a chip for one app. */
@Composable
fun BoardWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val now = rememberMinute()
    val use24 = uses24()
    val events by Lab.agenda.events.collectAsState()
    LaunchedEffect(now) { Lab.agenda.refresh() }
    val alarm = rememberReading<Long?>(null, 30_000, Unit) { nextAlarm(context) }
    var skip by remember { mutableIntStateOf(0) }
    val allowed = Lab.agenda.allowed()
    val reading = remember(now, events, skip, alarm, use24) {
        Board.read(
            System.currentTimeMillis(), events.filter { !it.allDay }.map { Board.Event(it.begin, it.title) }, skip, alarm,
            ZoneId.systemDefault(), use24,
        )
    }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(reading.big) {
        shown.snapTo(0f)
        shown.animateTo(1f, tween(700))
    }
    val termux = remember { context.packageManager.getLaunchIntentForPackage(TERMUX) != null }
    val app = t.chipApp.ifBlank { if (termux) "Termux" else "Apps" }

    BoxWithConstraints(modifier.fillMaxSize().then(rememberArrival("board", 120))) {
        val s = minOf(maxWidth / 362.dp, maxHeight / 436.dp).coerceIn(0.4f, 1.6f)
        Canvas(Modifier.fillMaxSize()) {
            val u = (s.dp).toPx()
            val arm = 12 * u
            val ink = Color(0xFF77756F)
            val w = 2.dp.toPx()
            val edge = w / 2
            for (x in listOf(edge, size.width - edge)) for (y in listOf(edge, size.height - edge)) {
                val dx = if (x < size.width / 2) arm else -arm
                val dy = if (y < size.height / 2) arm else -arm
                drawPath(
                    Path().apply {
                        moveTo(x + dx, y)
                        lineTo(x, y)
                        lineTo(x, y + dy)
                    },
                    ink, style = Stroke(w),
                )
            }
            number(reading.small, 53 * u, 8.2f * u, 6.6f * u, ORANGE, shown.value)
            number(reading.big, 106 * u, 20.6f * u, 16.6f * u, RED, shown.value)
        }
        SecondsRow(s)
        Type(
            if (allowed) reading.line else "TAP TO ALLOW CALENDAR", 10.5f * s,
            Modifier.at(8f, 6f, s).padding(end = (16 * s).dp).clickable {
                if (allowed) links.open(calendarAt(System.currentTimeMillis())) else links.ask(Perm.CALENDAR)
            }.padding(vertical = (5 * s).dp),
            spacing = 0.18f,
        )
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (45 * s).dp).size((200 * s).dp, (175 * s).dp)
                .clickable(onClickLabel = "Show the next event") { skip++ },
        )
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = (15 * s).dp, bottom = (5 * s).dp)
                .border(1.dp, t.border).background(PAPER.copy(alpha = 0.92f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size((34 * s).dp).clickable(onClickLabel = "Choose the app") {
                    links.name(Naming("App for this button", t.chipApp, app) { name -> links.edit { it.copy(chipApp = name.trim()) } })
                }.semantics { contentDescription = "Choose the app" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size((10 * s).dp)) {
                    drawRect(t.text, style = Stroke(1.dp.toPx()))
                    drawRect(t.text, Offset(size.width * 0.3f, size.height * 0.3f), Size(size.width * 0.4f, size.height * 0.4f))
                }
            }
            Box(
                Modifier.height((34 * s).dp).clickable {
                    // With nothing chosen and no Termux, the chip just opens the search.
                    if ((t.chipApp.isBlank() && !termux) || !links.launch(app)) links.search()
                }.padding(end = (11 * s).dp),
                contentAlignment = Alignment.Center,
            ) { Type(app.uppercase(Locale.ENGLISH), 11f * s, spacing = 0.16f) }
        }
    }
}

/** The dark bar with its orange rule across the top of the Launchpad home. */
@Composable
fun BoxScope.PadHeader() {
    val t = LocalLab.current
    val now = rememberMinute()
    val date = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
    }
    BoxWithConstraints(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
        val k = maxWidth / 390.dp
        Column {
            Box(Modifier.fillMaxWidth().height((47 * k).dp).background(DARK)) {
                Type(
                    t.osName.ifBlank { "LAUNCH.OS" }.uppercase(Locale.ENGLISH), 11f * k,
                    Modifier.align(Alignment.BottomStart).padding(start = (14 * k).dp, bottom = (7 * k).dp), PAPER, spacing = 0.45f,
                )
                Box(Modifier.align(Alignment.BottomEnd).padding(end = (24 * k).dp, bottom = (6 * k).dp).background(ORANGE).padding(horizontal = (7 * k).dp)) {
                    Type(date, 10f * k, color = t.text, weight = FontWeight.Bold, spacing = 0.14f)
                }
            }
            Box(Modifier.fillMaxWidth().height((3 * k).dp).background(ORANGE))
        }
    }
}

/** The theme's texture, tiled pixel for pixel over everything under it. It takes no touches. */
@Composable
fun TextureOverlay() {
    val pack = LocalLab.current.pack
    val brush = remember(pack.dir, pack.texture) {
        Lab.themes.picture(pack, pack.texture)?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) }
    } ?: return
    Canvas(Modifier.fillMaxSize()) { drawRect(brush) }
}

/**
 * The system bars for Launchpad: dark icons on its paper, and no status bar while [hide] holds, which is on the home
 * screen itself. A swipe from the top still shows it, with light icons for the dark header.
 */
@Composable
fun PadBars(pad: Boolean, hide: Boolean) {
    val view = LocalView.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var hidden by remember { mutableStateOf(false) }
    var styled by remember { mutableStateOf(false) }
    // Tells the island that this missing status bar is the home screen's own doing, only while the home is in front.
    LifecycleResumeEffect(hide) {
        IslandHub.setHomeHidesBar(hide)
        onPauseOrDispose { IslandHub.setHomeHidesBar(false) }
    }
    LaunchedEffect(pad, hide, focused) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val bars = WindowCompat.getInsetsController(window, view)
        if (pad || styled) {
            bars.isAppearanceLightNavigationBars = pad
            bars.isAppearanceLightStatusBars = pad && !hide
            styled = pad
        }
        if (hide) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.statusBars())
            hidden = true
        } else if (hidden) {
            bars.show(WindowInsetsCompat.Type.statusBars())
            hidden = false
        }
    }
}
