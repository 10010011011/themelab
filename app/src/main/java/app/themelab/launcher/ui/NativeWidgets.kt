package app.themelab.launcher.ui

import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AgendaEvent
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandPayloads
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.logic.WidgetSpec
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.TimeFormat
import app.themelab.launcher.logic.DateStyle
import app.themelab.launcher.island.IslandFormat
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.mutableLongStateOf
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.SystemActions
import app.themelab.launcher.system.Torch
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NativeWidgetSpec(val ref: String, val label: String, val about: String, val spanX: Int, val spanY: Int) {
    val spec: WidgetSpec get() = WidgetSpec(0, 0, targetCols = spanX, targetRows = spanY, resizeX = true, resizeY = true)
}

/** Widgets drawn by the launcher itself, in the theme's colours. A theme can place them, so nothing is added by hand. */
object NativeWidgets {
    val all = listOf(
        NativeWidgetSpec("clock", "Clock", "Time, date and your next event", 4, 2),
        NativeWidgetSpec("agenda", "Calendar", "What comes next", 4, 2),
        NativeWidgetSpec("music", "Music", "What is playing, with controls", 4, 1),
        NativeWidgetSpec("battery", "Battery", "Charge level", 2, 2),
        NativeWidgetSpec("search", "Search", "Apps and the web", 4, 1),
        NativeWidgetSpec("controls", "Quick actions", "Flashlight, notifications, lock and quick settings", 4, 1),
        NativeWidgetSpec("session", "Focus timer", "5 to 45 minutes with pause and resume on the island", 4, 1),
        NativeWidgetSpec("brief", "Daily brief", "Your next event and battery at a glance", 4, 1),
        NativeWidgetSpec("sky", "Sky timeline", "Twelve hours of sky around now", 4, 1),
        NativeWidgetSpec("daycard", "Day and weather", "Date, weather from Breezy Weather and the sun", 2, 3),
        NativeWidgetSpec("fetch", "System card", "This phone, the way a terminal would list it", 2, 3),
        NativeWidgetSpec("command", "Command bar", "Open apps, search or ask from one line", 4, 1),
        NativeWidgetSpec("stackclock", "Stacked clock", "Hours over minutes, with the date", 2, 3),
        NativeWidgetSpec("air", "Weather card", "Weather now, from Breezy Weather", 2, 2),
        NativeWidgetSpec("tether", "Battery line", "Battery as one line", 2, 1),
        NativeWidgetSpec("nextup", "Next up", "Your next calendar event", 4, 1),
        NativeWidgetSpec("player", "Player card", "What is playing, with a play button", 4, 1),
        NativeWidgetSpec("mclock", "Chapter clock", "Time and date in a manga narration box", 4, 2),
        NativeWidgetSpec("mweather", "Weather balloon", "The weather, spoken", 2, 2),
        NativeWidgetSpec("mpower", "Power burst", "Battery as a shout", 2, 2),
        NativeWidgetSpec("mnext", "Next chapter", "Your next calendar event", 4, 1),
        NativeWidgetSpec("mbgm", "Background music", "What is playing, with a play button", 4, 1),
        NativeWidgetSpec("console", "Console card", "Clock, weather, phone figures, reminders and music in one card", 4, 6),
        NativeWidgetSpec("signal", "Signal line", "What is live right now, or how many notifications wait", 4, 1),
        NativeWidgetSpec("board", "Dot board", "Minutes to your next event in dots, with an app chip", 4, 8),
        // Extra optional widgets (never added to any theme by default; addable from Widget Picker).
        NativeWidgetSpec("sonora", "Sonora player", "Dedicated music card for Sonora or your linked music app", 4, 2),
        NativeWidgetSpec("weather", "Weather card", "Weather from Open-Meteo, Google Weather API, or Breezy", 4, 2),
        NativeWidgetSpec("tasks", "Tasks & timed", "Plain tasks and play/pause timed tasks with 05:00 day boundary", 4, 4),
        NativeWidgetSpec("timer", "Own timer", "Custom countdown timer synced with the Dynamic Island", 4, 2),
        NativeWidgetSpec("sandbox", "Web Sandbox", "Isolated HTML/CSS/JS mini-app, game, or pixel art widget", 4, 4),
        NativeWidgetSpec("habits", "Habit streaks", "Daily habits with 7-day dots using your timed day boundary", 4, 2),
        NativeWidgetSpec("note", "Quick note", "Simple scratchpad sticky note right on your home screen", 2, 2),
    )

    fun label(ref: String): String = all.firstOrNull { it.ref == ref }?.label ?: ref
}

@Composable
fun NativeWidget(ref: String, modifier: Modifier = Modifier, itemId: String = "", preview: Boolean = false) {
    when (ref) {
        "clock" -> BoxWithConstraints(modifier.fillMaxSize()) {
            val t = LocalLab.current
            val widthFactor = if (t.focus || t.clockFace == ClockFace.SPLIT) .23f else .255f
            val room = if (t.clockFace == ClockFace.STACKED || t.clockFace == ClockFace.DIAL) .42f else .48f
            val size = (min(maxHeight * room, maxWidth * widthFactor).value * t.clockScale).coerceIn(24f, 120f)
            val center = t.alignClock
            BigClock(Modifier.align(if (center) Alignment.Center else Alignment.CenterStart)
                .padding(horizontal = if (center) 6.dp else 16.dp), timeSize = size.sp)
        }
        "agenda" -> AgendaWidget(modifier)
        "music" -> MusicWidget(modifier)
        "battery" -> BatteryWidget(modifier)
        "search" -> SearchWidget(modifier)
        "controls" -> ControlsWidget(modifier)
        "session" -> SessionWidget(modifier)
        "brief" -> DailyBrief(modifier)
        "sky" -> SkyWidget(modifier)
        "daycard" -> DayCardWidget(modifier)
        "fetch" -> FetchWidget(modifier)
        "command" -> CommandBar(modifier)
        "console" -> ConsoleWidget(modifier)
        "signal" -> SignalWidget(modifier)
        "stackclock" -> StackClockWidget(modifier)
        "air" -> AirWidget(modifier)
        "tether" -> TetherWidget(modifier)
        "nextup" -> NextUpWidget(modifier)
        "player" -> PlayerWidget(modifier)
        "mclock" -> MangaClockWidget(modifier)
        "mweather" -> MangaWeatherWidget(modifier)
        "mpower" -> MangaPowerWidget(modifier)
        "mnext" -> MangaNextWidget(modifier)
        "mbgm" -> MangaBgmWidget(modifier)
        "board" -> BoardWidget(modifier)
        "sonora" -> SonoraWidget(modifier)
        "weather" -> WeatherCardWidget(modifier)
        "tasks" -> TasksWidget(modifier)
        "timer" -> OwnTimerWidget(modifier)
        "sandbox" -> SandboxWidget(itemId, preview = preview, modifier = modifier)
        "habits" -> HabitsWidget(modifier)
        "note" -> QuickNoteWidget(itemId, modifier)
    }
}

@Composable
internal fun Tile(modifier: Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val t = LocalLab.current
    Box(
        modifier.fillMaxSize().padding(t.gap).then(t.surface(t.widgetShape, t.card.copy(alpha = if (t.glass) .67f else .9f)))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** What a widget shows while it lacks a permission: why it is empty, and the way to change that. */
@Composable
private fun NeedsPermission(modifier: Modifier, icon: ImageVector, text: String, p: Perm) {
    val t = LocalLab.current
    val links = LocalLinks.current
    Tile(modifier, onClick = { links.ask(p) }) {
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp), tint = t.textDim)
            LabText(text, Modifier.padding(start = 14.dp), size = 14, color = t.text, lines = 3)
        }
    }
}

@Composable
internal fun rememberMinute(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val t = LocalDateTime.now()
            now = t
            delay(60_000L - (t.second * 1000L + t.nano / 1_000_000L))
        }
    }
    return now
}

/** The time is the biggest thing on the home screen. */
@Composable
fun BigClock(modifier: Modifier = Modifier, timeSize: TextUnit = 96.sp) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val now = rememberMinute()
    val events by Lab.agenda.events.collectAsState()
    val locale = LocalConfiguration.current.locales[0]
    val hour24 = when (t.timeFormat) {
        TimeFormat.AUTO -> DateFormat.is24HourFormat(context)
        TimeFormat.H12 -> false
        TimeFormat.H24 -> true
    }
    val time = now.format(DateTimeFormatter.ofPattern(if (hour24) "HH:mm" else "h:mm", locale))
    val date = now.format(DateTimeFormatter.ofPattern(if (t.dateStyle == DateStyle.SHORT) "EEE, d MMM" else "EEEE, d MMMM", locale))
    val showDate = t.dateStyle != DateStyle.NONE
    val shadow = Shadow(color = Color.Black.copy(alpha = 0.24f), offset = Offset(0f, 2f), blurRadius = 10f)
    val small = TextStyle(
        fontSize = if (t.focus) 12.sp else 15.sp, fontWeight = FontWeight.Medium, color = t.dateText, shadow = shadow,
        fontFamily = t.font, letterSpacing = if (t.focus) 2.sp else 0.sp,
    )
    val dateLink = Modifier.clickable(interactionSource = null, indication = null) { WidgetOpeners.calendar(context, links) }
    val timeLink = Modifier.clickable(interactionSource = null, indication = null) { WidgetOpeners.clock(context, links) }
    val face = TextStyle(fontSize = timeSize, lineHeight = timeSize * 1.08f, fontWeight = t.clockWeight, color = t.dateText,
        letterSpacing = (-timeSize.value / if (t.glass) 18f else 32f).sp, shadow = shadow, fontFamily = t.font, fontFeatureSettings = "tnum")
    val dateFirst = t.glass && t.clockFace != ClockFace.DIAL
    Column(modifier, horizontalAlignment = if (t.alignClock) Alignment.CenterHorizontally else Alignment.Start) {
        if (showDate && dateFirst) Text(date, dateLink, style = small, maxLines = 1)
        when {
            t.clockFace == ClockFace.DIAL -> {
                AnalogDial(now, timeLink.size((timeSize.value * 1.42f).dp).semantics { contentDescription = time })
                Spacer(Modifier.height(4.dp))
            }
            t.clockFace == ClockFace.SERIF -> Text(time, timeLink, maxLines = 1, style = face.copy(fontFamily = FontFamily.Serif))
            t.clockFace == ClockFace.STACKED -> {
                val digits = listOf(time.substringBefore(':').padStart(2, '0'), time.substringAfter(':'))
                Column(timeLink, horizontalAlignment = Alignment.CenterHorizontally) {
                    digits.forEachIndexed { index, part ->
                        Text(part, maxLines = 1, style = face.copy(fontSize = timeSize * .79f, lineHeight = timeSize * .74f,
                            color = if (index == 0) t.dateText else lerp(t.dateText, t.accent, .52f)))
                    }
                }
            }
            t.clockFace == ClockFace.SPLIT -> {
                // Connected clock halves: the hour holds still when the minute rolls over.
                Row(timeLink, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val half = timeSize.value * 1.55f
                    listOf(time.substringBefore(':').padStart(2, '0'), time.substringAfter(':')).forEachIndexed { index, digits ->
                        val first = index == 0
                        val corner = (timeSize.value * .42f).dp
                        val shape = if (first) RoundedCornerShape(corner, 10.dp, 10.dp, corner) else RoundedCornerShape(10.dp, corner, corner, 10.dp)
                        Box(Modifier.size(half.dp, (timeSize.value * 1.07f).dp).clip(shape)
                            .background(if (first) t.accent else t.card), contentAlignment = Alignment.Center) {
                            AnimatedContent(digits, transitionSpec = {
                                (slideInVertically(Motion.spatial()) { it / 2 } + fadeIn(Motion.effects())) togetherWith
                                    (slideOutVertically { -it / 2 } + fadeOut(Motion.effects()))
                            }, label = "clockRoll") { number ->
                                Text(number, maxLines = 1, style = face.copy(color = if (first) t.onAccent else t.accent,
                                    shadow = null, fontSize = timeSize * .88f, lineHeight = timeSize))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
            t.focus -> {
                // A thin, widely spaced face: the clock reads like a display, not a poster.
                Text(
                    time, timeLink, maxLines = 1,
                    style = face.copy(letterSpacing = (timeSize.value * .063f).sp, fontFeatureSettings = "tnum"),
                )
            }
            t.glass -> {
                val highlights = Brush.verticalGradient(listOf(t.dateText, t.dateText.copy(alpha = .86f), lerp(t.dateText, t.accent, .34f)))
                Text(time, timeLink, style = face.copy(brush = highlights), maxLines = 1)
            }
            else -> Text(time, timeLink, style = face, maxLines = 1)
        }
        if (showDate && !dateFirst) Text(date, dateLink, style = small, maxLines = 1)
        events.firstOrNull { !it.allDay }?.let { e ->
            Text(
                "${e.title} \u00b7 ${timeOf(context, e)}",
                Modifier.clickable(interactionSource = null, indication = null) { links.open(openEvent(e)) }, style = small.copy(color = t.dateText.copy(alpha = 0.90f)), maxLines = 1,
            )
        }
    }
}

@Composable
private fun AnalogDial(now: LocalDateTime, modifier: Modifier) {
    val t = LocalLab.current
    Canvas(modifier.then(t.surface(CircleShape, t.card.copy(alpha = if (t.glass) .7f else .94f)))) {
        val r = size.minDimension / 2f
        fun point(turn: Float, length: Float): Offset {
            val angle = turn * (Math.PI * 2).toFloat()
            return center + Offset(sin(angle), -cos(angle)) * r * length
        }
        repeat(60) { mark ->
            val major = mark % 5 == 0
            val turn = mark / 60f
            drawLine(if (major) t.text else t.textDim.copy(.5f), point(turn, if (major) .78f else .865f),
                point(turn, .9f), if (major) .043f * r else .017f * r, StrokeCap.Round)
        }
        val hour = (now.hour % 12 + now.minute / 60f) / 12f
        val minute = now.minute / 60f
        drawLine(t.text, point(hour, -.08f), point(hour, .48f), .092f * r, StrokeCap.Round)
        drawLine(t.text, point(minute, -.12f), point(minute, .69f), .061f * r, StrokeCap.Round)
        drawCircle(t.accent, r * .085f)
        drawCircle(t.card, r * .03f)
    }
}

internal fun calendarAt(ms: Long) = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(ms.toString()).build())

/** Uses only local information, including when the calendar has not been granted. */
@Composable
private fun DailyBrief(modifier: Modifier) {
    val t = LocalLab.current
    val links = LocalLinks.current
    val context = LocalContext.current
    val events by Lab.agenda.events.collectAsState()
    val now = rememberMinute()
    val charge = rememberCharge()
    val event = events.firstOrNull { !it.allDay && it.end > System.currentTimeMillis() }
    val heading = if (event != null) timeOf(context, event) else when (now.hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val detail = event?.title ?: if (charge.charging) "Charging \u00b7 ${charge.percent}%" else "Battery ${charge.percent}%"
    Tile(modifier, onClick = { if (event != null) links.open(openEvent(event)) else WidgetOpeners.calendar(context, links) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            val compact = maxWidth < 185.dp
            val showMark = maxHeight > 96.dp
            @Composable fun Mark() {
                Box(Modifier.size(34.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
                    Icon(if (event != null) UiIcons.Calendar else UiIcons.Star, null, Modifier.size(19.dp), tint = t.onAccent)
                }
            }
            @Composable fun Copy() {
                Column {
                    LabText(heading, size = 14, color = t.textDim, lines = 1)
                    LabText(detail, size = 16, weight = FontWeight.SemiBold, lines = if (compact) 2 else 1)
                }
            }
            if (compact) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { if (showMark) Mark(); Copy() }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Mark()
                    Box(Modifier.weight(1f)) { Copy() }
                    Icon(UiIcons.Forward, null, Modifier.size(21.dp), tint = t.textDim)
                }
            }
        }
    }
}

private fun openEvent(e: AgendaEvent) = Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(CalendarContract.Events.CONTENT_URI, e.id.toString()))
    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)

private fun timeOf(context: Context, e: AgendaEvent): String {
    if (e.allDay) return "All day"
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

@Composable
private fun AgendaWidget(modifier: Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val events by Lab.agenda.events.collectAsState()
    val now = rememberMinute()
    if (!Lab.agenda.allowed()) {
        NeedsPermission(modifier, UiIcons.Calendar, "Tap to show your calendar here", Perm.CALENDAR)
        return
    }
    LaunchedEffect(now) { Lab.agenda.refresh() }
    Tile(modifier, onClick = { WidgetOpeners.calendar(context, links) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            val room = ((maxHeight - 26.dp) / 38.dp).toInt().coerceAtLeast(1)
            Column {
                LabText(now.format(DateTimeFormatter.ofPattern("EEE d MMM", LocalConfiguration.current.locales[0])), size = 13, color = t.textDim, weight = FontWeight.Medium)
                if (events.isEmpty()) LabText("Nothing planned", Modifier.padding(top = 8.dp), size = 15)
                events.take(room).forEach { e ->
                    Row(Modifier.padding(top = 6.dp).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).fillMaxHeight().clip(CircleShape).background(if (e.color != 0) Color(e.color) else t.accent))
                        LabText(e.title, Modifier.weight(1f).padding(horizontal = 10.dp), lines = 1)
                        LabText(timeOf(context, e), size = 13, color = t.textDim, lines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicWidget(modifier: Modifier) {
    val t = LocalLab.current
    val connected by IslandHub.listenerConnected.collectAsState()
    val context = LocalContext.current
    val links = LocalLinks.current
    val (a, preferredPkg) = rememberLinkedMusic()
    if (a == null) {
        if (!connected) {
            NeedsPermission(modifier, UiIcons.Play, "Tap to control music from here", Perm.NOTIFICATIONS)
        } else {
            val label = preferredPkg?.let { if (it == app.themelab.launcher.logic.WidgetLinks.SONORA_PKG) "Sonora" else appLabel(context, it) }
            Tile(modifier, onClick = { WidgetOpeners.music(context, links, preferredPkg) }) {
                LabText(if (label != null) "Tap to open $label" else "Nothing is playing", color = t.textDim)
            }
        }
        return
    }
    val art = remember(a.id, a.artVersion, a.pkg) { IslandPayloads.art(a.id) ?: IslandPayloads.art("media:${a.pkg}") }
    Tile(modifier, onClick = { if (!IslandHub.open(a)) WidgetOpeners.music(context, links, preferredPkg) }) {
        Row(Modifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().width(56.dp).clip(RoundedCornerShape(16.dp)).background(t.cardHigh), contentAlignment = Alignment.Center) {
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(UiIcons.Play, null, tint = t.textDim)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                LabText(a.title, size = 15, weight = FontWeight.Medium, lines = 1)
                LabText(a.subtitle, size = 13, color = t.textDim, lines = 1)
            }
            a.actions.forEach { act ->
                val icon = when (act.id) {
                    "prev" -> UiIcons.Previous
                    "next" -> UiIcons.Next
                    else -> if (a.media?.playing == true) UiIcons.Pause else UiIcons.Play
                }
                val emphasized = t.expressive && act.id == "toggle"
                val source = remember { MutableInteractionSource() }
                val down by source.collectIsPressedAsState()
                val w by animateDpAsState(if (emphasized) (if (down) 58.dp else 50.dp) else 40.dp, Motion.spatialFast(), label = "transport")
                val shape = pressShape(source, if (emphasized && a.media?.playing == true) 14.dp else 24.dp, 8.dp)
                Box(
                    Modifier.size(w, 40.dp).clip(shape).background(if (emphasized) t.accent else Color.Transparent)
                        .clickable(source, indication = androidx.compose.material3.ripple(), onClickLabel = act.label) { IslandHub.performAction(a.id, act.id) },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, act.label, Modifier.size(26.dp), tint = if (emphasized) t.onAccent else t.text) }
            }
        }
    }
}

internal data class Charge(val percent: Int, val charging: Boolean)

@Composable
internal fun rememberCharge(): Charge {
    val context = LocalContext.current
    var charge by remember { mutableStateOf(Charge(0, false)) }
    DisposableEffect(context) {
        fun read(i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            charge = Charge(level * 100 / scale, i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = read(i)
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)?.let { read(it) }
        onDispose { context.unregisterReceiver(receiver) }
    }
    return charge
}

@Composable
private fun BatteryWidget(modifier: Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val charge = rememberCharge()
    val color = if (charge.charging) t.good else if (charge.percent <= 15) t.danger else t.accent
    val sweep by animateFloatAsState(charge.percent * 3.6f, Motion.effects(), label = "charge")
    Tile(modifier, onClick = { WidgetOpeners.battery(context, links) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(min(maxWidth, maxHeight))) {
                val w = size.minDimension * 0.1f
                val box = Size(size.width - w, size.height - w)
                drawArc(t.text.copy(alpha = 0.14f), 0f, 360f, false, Offset(w / 2f, w / 2f), box, style = Stroke(w))
                if (t.expressive && charge.charging) wavyArc(color, sweep, radius = box.minDimension / 2f, height = w * 0.18f, width = w * 0.8f)
                else drawArc(color, -90f, sweep, false, Offset(w / 2f, w / 2f), box, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LabText("${charge.percent}%", size = 22, weight = FontWeight.Medium)
                if (charge.charging) LabText("Charging", size = 11, color = t.good)
            }
        }
    }
}

/** Material 3 Expressive's wavy progress ring: the filled part ripples while the track stays round. */
private fun DrawScope.wavyArc(color: Color, sweep: Float, radius: Float, height: Float, width: Float) {
    if (sweep <= 0f) return
    val path = Path()
    val steps = (sweep / 2f).toInt().coerceAtLeast(1)
    for (i in 0..steps) {
        val degrees = sweep * i / steps
        val angle = Math.toRadians(degrees - 90.0)
        // Ten ripples around a full ring.
        val r = radius + height * sin(Math.toRadians(degrees * 10.0)).toFloat()
        val x = center.x + r * cos(angle).toFloat()
        val y = center.y + r * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun SessionWidget(modifier: Modifier) {
    val t = LocalLab.current
    val timer = Lab.focusTimer
    val session by timer.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(session) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(session, lifecycle) {
        if (session.running) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (session.remaining(now) > 0) {
                now = SystemClock.elapsedRealtime()
                val remaining = session.remaining(now)
                if (remaining > 0) delay((remaining - 1L) % 1000L + 1L)
            }
            timer.sync()
        }
    }
    val remaining = session.remaining(now)
    Tile(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            val compact = maxWidth < 220.dp
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!compact) {
                    Canvas(Modifier.size(34.dp)) {
                        val w = 4.dp.toPx()
                        drawCircle(t.cardHigh, center.x - w / 2, style = Stroke(w))
                        drawArc(t.accent, -90f, remaining * 360f / session.length, false, Offset(w / 2f, w / 2f),
                            Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Spacer(Modifier.width(3.dp))
                }
                Column(Modifier.weight(1f).clip(t.chipShape).clickable(enabled = !session.active,
                    onClickLabel = "Change duration", onClick = timer::nextLength).padding(horizontal = 4.dp)) {
                    if (!compact) LabText(if (!session.active) "Tap to set length" else if (session.running) "Focus" else "Paused",
                        size = 12, color = t.textDim, lines = 1)
                    LabText(if (!session.active) "${session.minutes} min" else IslandFormat.clock(remaining + 999),
                        size = if (compact) 15 else 19, lines = 1, weight = FontWeight.SemiBold)
                }
                Box(Modifier.size(if (compact) 34.dp else 42.dp).clip(CircleShape).background(t.accent).clickable(onClick = timer::toggle),
                    contentAlignment = Alignment.Center) {
                    Icon(if (session.running) UiIcons.Pause else UiIcons.Play,
                        if (session.running) "Pause focus" else if (session.active) "Resume focus" else "Start focus", tint = t.onAccent)
                }
                if (session.active) RoundButton(UiIcons.Close, "End focus", timer::reset)
            }
        }
    }
}

private data class QuickAction(val icon: ImageVector, val label: String, val run: () -> Unit)

@Composable
private fun ControlsWidget(modifier: Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val torch by Torch.on.collectAsState()
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val actions = remember(context) {
        listOf(
            QuickAction(UiIcons.Torch, "Flashlight") { if (!Torch.toggle()) say("The flashlight isn't available right now") },
            QuickAction(UiIcons.Bell, "Shade") { if (!SystemActions.openNotifications(context)) say("Android did not open notifications") },
            QuickAction(UiIcons.Lock, "Lock") { if (!SystemActions.lockScreen()) say("Enable accessibility to lock the screen") },
            QuickAction(UiIcons.Tune, "Settings") { if (!SystemActions.openQuickSettings(context)) say("Android did not open quick settings") },
        )
    }
    Tile(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            val labels = maxWidth >= 226.dp && maxHeight >= 67.dp
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { (icon, label, run) ->
                    val lit = icon == UiIcons.Torch && torch
                    val source = remember { MutableInteractionSource() }
                    val pressed by source.collectIsPressedAsState()
                    val corner by animateDpAsState(if (pressed) 8.dp else if (lit || t.focus) 14.dp else 24.dp, Motion.spatialFast(), label = "quick")
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClickLabel = label, onClick = run),
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(if (lit) t.accent else t.cardHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, label, Modifier.size(21.dp), tint = if (lit) t.onAccent else t.text)
                        }
                        if (labels) LabText(label, size = 10, color = t.textDim, lines = 1, align = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchWidget(modifier: Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    Box(modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).then(t.surface(CircleShape, t.card.copy(alpha = if (t.glass) .64f else .9f))).clickable { WidgetOpeners.search(context, links) { links.search() } }.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start,
        ) {
            Icon(UiIcons.Search, null, Modifier.size(22.dp), tint = t.textDim)
            Spacer(Modifier.width(14.dp))
            LabText("Search", size = 17, color = t.textDim)
        }
    }
}
