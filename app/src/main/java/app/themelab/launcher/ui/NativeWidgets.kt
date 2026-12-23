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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import app.themelab.launcher.system.Perm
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
    )

    fun label(ref: String): String = all.firstOrNull { it.ref == ref }?.label ?: ref
}

@Composable
fun NativeWidget(ref: String, modifier: Modifier = Modifier) {
    when (ref) {
        "clock" -> BoxWithConstraints(modifier.fillMaxSize()) {
            val size = min(maxHeight * 0.5f, maxWidth * 0.3f).value.coerceIn(30f, 120f)
            BigClock(Modifier.padding(start = 16.dp, top = 4.dp), timeSize = size.sp)
        }
        "agenda" -> AgendaWidget(modifier)
        "music" -> MusicWidget(modifier)
        "battery" -> BatteryWidget(modifier)
        "search" -> SearchWidget(modifier)
    }
}

@Composable
private fun Tile(modifier: Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val t = LocalLab.current
    Box(
        modifier.fillMaxSize().padding(6.dp).clip(t.widgetShape).background(t.card.copy(alpha = 0.88f))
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
private fun rememberMinute(): LocalDateTime {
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
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
    val shadow = Shadow(color = Color.Black.copy(alpha = 0.35f), offset = Offset(0f, 3f), blurRadius = 12f)
    val small = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = t.homeText.copy(alpha = 0.9f), shadow = shadow, fontFamily = t.font)
    Column(modifier) {
        Text(
            time,
            Modifier.clickable(interactionSource = null, indication = null) { links.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
            style = TextStyle(
                fontSize = timeSize, lineHeight = timeSize * 1.08f, fontWeight = t.clockWeight, color = t.homeText,
                letterSpacing = (-timeSize.value / 32f).sp, shadow = shadow, fontFamily = t.font,
            ),
        )
        Text(date, Modifier.clickable(interactionSource = null, indication = null) { links.open(calendarAt(System.currentTimeMillis())) }, style = small, maxLines = 1)
        events.firstOrNull { !it.allDay }?.let { e ->
            Text(
                "${e.title} \u00b7 ${timeOf(context, e)}",
                Modifier.clickable(interactionSource = null, indication = null) { links.open(openEvent(e)) }, style = small.copy(color = t.homeText.copy(alpha = 0.75f)), maxLines = 1,
            )
        }
    }
}

private fun calendarAt(ms: Long) = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(ms.toString()).build())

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
    Tile(modifier, onClick = { links.open(calendarAt(System.currentTimeMillis())) }) {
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
    val ui by IslandHub.ui.collectAsState()
    val a = ui.activities.firstOrNull { it.id == MediaLogic.ID }
    if (a == null) {
        if (!connected) {
            NeedsPermission(modifier, UiIcons.Play, "Tap to control music from here", Perm.NOTIFICATIONS)
        } else {
            Tile(modifier) { LabText("Nothing is playing", color = t.textDim) }
        }
        return
    }
    val art = remember(a.artVersion, a.pkg) { IslandPayloads.art(a.id) }
    Tile(modifier, onClick = { IslandHub.open(a) }) {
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
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = act.label) { IslandHub.performAction(a.id, act.id) },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, act.label, Modifier.size(26.dp), tint = t.text) }
            }
        }
    }
}

private data class Charge(val percent: Int, val charging: Boolean)

@Composable
private fun rememberCharge(): Charge {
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
    val links = LocalLinks.current
    val charge = rememberCharge()
    val color = if (charge.charging) t.good else if (charge.percent <= 15) t.danger else t.accent
    Tile(modifier, onClick = { links.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(min(maxWidth, maxHeight))) {
                val w = size.minDimension * 0.1f
                val box = Size(size.width - w, size.height - w)
                drawArc(t.text.copy(alpha = 0.14f), 0f, 360f, false, Offset(w / 2f, w / 2f), box, style = Stroke(w))
                wavyArc(color, 3.6f * charge.percent, radius = box.minDimension / 2f, height = w * 0.22f, width = w * 0.8f)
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
private fun SearchWidget(modifier: Modifier) {
    val t = LocalLab.current
    val links = LocalLinks.current
    Box(modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(t.card.copy(alpha = 0.88f)).clickable { links.search() }.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start,
        ) {
            Icon(UiIcons.Search, null, Modifier.size(22.dp), tint = t.textDim)
            Spacer(Modifier.width(14.dp))
            LabText("Search", size = 17, color = t.textDim)
        }
    }
}
