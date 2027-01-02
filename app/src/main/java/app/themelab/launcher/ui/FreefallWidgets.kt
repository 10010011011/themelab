package app.themelab.launcher.ui

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.themelab.launcher.Lab
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.system.Perm
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// The Freefall theme's first page: a tall stacked clock and four glass cards.

private const val BREEZY_HOME = "https://github.com/breezy-weather/breezy-weather"

@Composable
private fun Words(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = LocalLab.current.text,
    weight: FontWeight = FontWeight.Normal,
    shadow: Boolean = false,
) {
    val unit = with(LocalDensity.current) { size.dp.toSp() }
    Text(
        text, modifier, color = color, fontSize = unit, lineHeight = unit * 1.15f, fontWeight = weight, maxLines = 1,
        softWrap = false, overflow = TextOverflow.Ellipsis,
        style = if (shadow) LocalTextStyle.current.copy(shadow = Shadow(Color(0xB3000000), Offset(0f, 3f), 16f)) else LocalTextStyle.current,
    )
}

@Composable
fun StackClockWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val now = rememberMinute()
    val use24 = uses24()
    val hour = if (use24) "%02d".format(now.hour) else ((now.hour + 11) % 12 + 1).toString()
    val date = now.format(DateTimeFormatter.ofPattern("EEE d MMMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
    BoxWithConstraints(
        modifier.fillMaxSize().padding(t.gap).clickable { WidgetOpeners.clock(context, links) },
        contentAlignment = Alignment.TopEnd,
    ) {
        val size = minOf(maxWidth.value * 0.6f, maxHeight.value * 0.4f)
        Column(horizontalAlignment = Alignment.End) {
            Words(hour, size, weight = FontWeight.Bold, shadow = true)
            Words("%02d".format(now.minute), size, color = t.accent, weight = FontWeight.Bold, shadow = true)
            Words(date, (size * 0.13f).coerceAtLeast(12f), Modifier.padding(top = 6.dp), shadow = true)
        }
    }
}

@Composable
fun AirWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val weather = rememberWeather()
    val report = (weather as? WeatherSource.State.Ready)?.report
    val onClick: () -> Unit = {
        when (weather) {
            WeatherSource.State.NotAllowed -> links.ask(Perm.LOCATION)
            else -> WidgetOpeners.weather(context, links)
        }
    }
    Tile(modifier, onClick) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
            val s = (maxHeight.value / 108f).coerceIn(0.6f, 1.4f)
            Column {
                Words("OUTSIDE", 11f * s, color = t.textDim)
                Words(report?.temp?.let { "$it°" } ?: "--°", 46f * s, weight = FontWeight.Light)
                val line = when (weather) {
                    is WeatherSource.State.Ready -> weather.report.text.ifBlank { weather.report.code.replace('_', ' ') }
                    WeatherSource.State.NotInstalled -> "Needs Breezy Weather"
                    WeatherSource.State.NotAllowed -> "Tap to allow location"
                    WeatherSource.State.Empty -> "Open weather"
                }
                Words(line, 12f * s)
                report?.today?.let { Words("↑${it.high ?: "--"}°  ↓${it.low ?: "--"}°", 11f * s, color = t.textDim) }
            }
        }
    }
}

@Composable
fun TetherWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val charge = rememberCharge()
    Tile(modifier, { WidgetOpeners.battery(context, links) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            val s = (maxHeight.value / 66f).coerceIn(0.6f, 1.3f)
            Column {
                Words((if (charge.charging) "CHARGING " else "BATTERY ") + "${charge.percent}%", 11f * s, color = t.textDim)
                Box(Modifier.padding(top = (12 * s).dp).fillMaxWidth().height(3.dp).background(Color(0x2EFFFFFF))) {
                    Box(Modifier.fillMaxWidth(charge.percent.coerceIn(0, 100) / 100f).height(3.dp).background(t.accent))
                }
            }
        }
    }
}

@Composable
fun NextUpWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val now = rememberMinute()
    val use24 = uses24()
    val events by Lab.agenda.events.collectAsState()
    LaunchedEffect(now) { Lab.agenda.refresh() }
    val allowed = Lab.agenda.allowed()
    val time = System.currentTimeMillis()
    val next = events.filter { !it.allDay && it.begin > time }.minByOrNull { it.begin }
    Tile(modifier, { if (allowed) WidgetOpeners.calendar(context, links, next?.begin ?: time) else links.ask(Perm.CALENDAR) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            val s = (maxHeight.value / 66f).coerceIn(0.6f, 1.3f)
            Column {
                val minutes = next?.let { (it.begin - time + 59_999) / 60_000 }
                Words(
                    when {
                        minutes == null -> "NEXT"
                        minutes < 120 -> "NEXT · IN $minutes MIN"
                        else -> "NEXT · IN ${minutes / 60} H"
                    },
                    11f * s, color = t.textDim,
                )
                val line = next?.let {
                    val at = Instant.ofEpochMilli(it.begin).atZone(ZoneId.systemDefault())
                    SkyMath.clock(at.hour * 60 + at.minute, use24) + "  " + it.title
                }
                Words(line ?: if (allowed) "Nothing scheduled" else "Tap to allow calendar", 17f * s, Modifier.padding(top = (4 * s).dp), weight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun PlayerWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val connected by IslandHub.listenerConnected.collectAsState()
    val (music, preferredPkg) = rememberLinkedMusic()
    val playing = music?.media?.playing == true
    val targetName = preferredPkg?.let { if (it == app.themelab.launcher.logic.WidgetLinks.SONORA_PKG) "Sonora" else appLabel(context, it) }
    fun toggle() {
        when {
            music != null -> IslandHub.performAction(music.id, "toggle")
            !connected -> links.ask(Perm.NOTIFICATIONS)
            else -> WidgetOpeners.music(context, links, preferredPkg)
        }
    }
    Tile(modifier, { if (music != null) { if (!IslandHub.open(music)) WidgetOpeners.music(context, links, preferredPkg) } else toggle() }) {
        Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Words(music?.title ?: if (connected) "Nothing playing" else (targetName ?: "Music controls"), 15f, weight = FontWeight.Medium)
                Words(music?.subtitle ?: if (connected) "Play opens ${targetName ?: "your music app"}" else "Tap to allow", 11f, color = t.textDim)
            }
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(t.accent).clickable { toggle() }
                    .semantics { contentDescription = if (playing) "Pause" else "Play" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    val u = size.width / 16f
                    if (playing) {
                        drawRect(t.onAccent, Offset(3 * u, 2 * u), Size(3.5f * u, 12 * u))
                        drawRect(t.onAccent, Offset(9.5f * u, 2 * u), Size(3.5f * u, 12 * u))
                    } else {
                        drawPath(Path().apply { moveTo(4 * u, 2 * u); lineTo(15 * u, 8 * u); lineTo(4 * u, 14 * u); close() }, t.onAccent)
                    }
                }
            }
        }
    }
}
