package app.themelab.launcher.ui

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.DeviceFacts
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.logic.TimeFormat
import app.themelab.launcher.logic.WeatherData
import app.themelab.launcher.system.Perm
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The Window theme's widgets: a sky timeline, the day and its weather, the phone's facts and a command bar.

private val TEAL = Color(0xFF88C0D0)
private val YELLOW = Color(0xFFEBCB8B)
private val ORANGE = Color(0xFFD08770)
private val SWATCHES = listOf(Color(0xFFBF616A), Color(0xFFA3BE8C), YELLOW, Color(0xFF81A1C1), Color(0xFFB48EAD), TEAL)
private const val TERMUX = "com.termux"
private const val BREEZY_PAGE = "https://github.com/breezy-weather/breezy-weather"

enum class CommandMode(val id: String, val label: String, val hint: String) {
    APPS("apps", "apps", "open an app …"),
    WEB("web", "web", "search the web …"),
    ASK("ask", "ask", "ask anything …"),
    TERMUX("termux", "termux", "command to copy …"),
    ;

    companion object {
        fun of(id: String): CommandMode = entries.firstOrNull { it.id == id } ?: APPS
    }
}

data class CommandRequest(val mode: CommandMode, val text: String)

/** Counts up while the home screen is in front, so nothing moves or wakes the phone when it is not. */
@Composable
internal fun rememberBeat(everyMillis: Long): Int {
    var beat by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, everyMillis) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(everyMillis)
                beat++
            }
        }
    }
    return beat
}

/** Reads something off the main thread, again each time the home screen returns and then every [everyMillis]. */
@Composable
internal fun <T> rememberReading(initial: T, everyMillis: Long, key: Any?, read: () -> T): T {
    var value by remember { mutableStateOf(initial) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = withContext(Dispatchers.IO) { read() }
                delay(everyMillis)
            }
        }
    }
    return value
}

private val arrived = HashSet<String>()

/** Fades and rises once, the first time a widget appears. */
@Composable
internal fun rememberArrival(key: String, delayMillis: Int): Modifier {
    val shown = remember { Animatable(if (key in arrived) 1f else 0f) }
    LaunchedEffect(key) {
        shown.animateTo(1f, tween(420, delayMillis))
        arrived += key
    }
    return Modifier.graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 16.dp.toPx()
    }
}

/** Widget text follows the widget's size, not the phone's font size, so nothing gets cut off. */
@Composable
internal fun Mono(text: String, size: Float, color: Color, modifier: Modifier = Modifier, lines: Int = 1, align: TextAlign? = null) {
    val unit = with(LocalDensity.current) { size.dp.toSp() }
    Text(
        text, modifier, color = color, fontSize = unit, lineHeight = unit * 1.3f, maxLines = lines, softWrap = lines > 1,
        overflow = TextOverflow.Ellipsis, textAlign = align,
    )
}

@Composable
private fun Rule() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalLab.current.border))
}

@Composable
internal fun uses24(): Boolean = when (LocalLab.current.timeFormat) {
    TimeFormat.H24 -> true
    TimeFormat.H12 -> false
    TimeFormat.AUTO -> DateFormat.is24HourFormat(LocalContext.current)
}

private class Daylight(val now: LocalDateTime, val sun: SkyMath.Sun)

/** Today's sunrise and sunset where the phone is: Breezy's place, else the one typed in, else the time zone's. */
@Composable
private fun rememberDaylight(weather: WeatherSource.State): Daylight {
    val now = rememberMinute()
    val offset = ZoneId.systemDefault().rules.getOffset(now).totalSeconds / 60
    val place = (weather as? WeatherSource.State.Ready)?.place ?: SkyMath.place(LocalLab.current.skyPlace) ?: SkyMath.guess(offset)
    val sun = remember(now.toLocalDate(), place, offset) { SkyMath.sun(now.dayOfYear, place, offset) }
    return Daylight(now, sun)
}

@Composable
internal fun rememberWeather(): WeatherSource.State {
    val context = LocalContext.current
    val config = Lab.store.state.config
    val key = "${config.weatherSource}|${config.skyPlace}"
    var state by remember(key) { mutableStateOf<WeatherSource.State>(WeatherSource.State.Empty) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                state = withContext(Dispatchers.IO) {
                    WeatherSource.fetch(context, config.weatherSource, config.skyPlace)
                }
                delay(if (state is WeatherSource.State.Ready) 30 * 60_000L else 60_000L)
            }
        }
    }
    return state
}

/** Twelve hours of sky around now. A tap runs it through a whole day and back to now. */
@Composable
fun SkyWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val day = rememberDaylight(rememberWeather())
    val sun = day.sun
    val ahead = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val beat = rememberBeat(700)
    val use24 = uses24()
    val minute = day.now.hour * 60 + day.now.minute + ahead.value.toInt()
    val clockMinute = Math.floorMod(minute, 1440)
    val time = SkyMath.clock(clockMinute, use24) + if (use24) "" else if (clockMinute < 720) " AM" else " PM"

    Tile(modifier.then(rememberArrival("sky", 0)), onClick = {
        scope.launch {
            ahead.snapTo(0f)
            ahead.animateTo(1440f, tween(4200, easing = FastOutSlowInEasing))
            ahead.snapTo(0f)
        }
    }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth
            val s = (maxHeight / 58.dp).coerceIn(0.7f, 1.3f)
            Canvas(Modifier.fillMaxSize()) {
                val steps = 36
                val stops = Array(steps + 1) { i ->
                    i / steps.toFloat() to Color(SkyMath.color(SkyMath.daylight(minute - 360 + i * 720 / steps, sun)))
                }
                drawRect(Brush.horizontalGradient(*stops))
                fun x(at: Int) = size.width * (SkyMath.away(at, minute) + 360) / 720f
                for (i in 0 until 44) {
                    val at = i * 33
                    val px = x(at)
                    if (px < 0f || px > size.width || SkyMath.daylight(at, sun) > -0.9f) continue
                    val py = size.height * ((i * 37 + 11) % 83 + 8) / 100f
                    val glow = if ((beat + i) % 5 == 0) 0.25f else 0.8f
                    drawCircle(Color.White.copy(alpha = glow), (if (i % 3 == 0) 1.6f else 1f).dp.toPx(), Offset(px, py))
                }
                drawLine(Color(0xFF8A93A8), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
                SkyMath.mark(clockMinute, sun)?.let { mark ->
                    val px = size.width * (mark.minutesAway + 360) / 720f
                    drawLine(YELLOW, Offset(px, size.height * 0.76f), Offset(px, size.height), 2.dp.toPx())
                }
                // Sun or moon, after what the sky will be at that end of the strip.
                val orb = Offset(size.width * 0.9f, size.height * 0.48f)
                val r = size.height * 0.18f
                if (SkyMath.daylight(minute + 288, sun) > 0) {
                    drawCircle(Color(0x55FFE9A8), r * 1.6f, orb)
                    drawCircle(Color(0xFFFFE9A8), r, orb)
                } else {
                    val full = Path().apply { addOval(Rect(orb, r)) }
                    val bite = Path().apply { addOval(Rect(Offset(orb.x - r * 0.55f, orb.y - r * 0.4f), r)) }
                    drawPath(Path.combine(PathOperation.Difference, full, bite), Color(0xFFECEFF4))
                }
            }
            fun ink(at: Int) = if (SkyMath.daylight(at, sun) > 0.5f) Color(0xFF24344F) else Color(0xFFAEB7CA)
            Mono("-6h", 10f * s, ink(minute - 330), Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 2.dp))
            Mono("+6h", 10f * s, ink(minute + 330), Modifier.align(Alignment.TopEnd).padding(end = 5.dp, top = 2.dp))
            SkyMath.mark(clockMinute, sun)?.let { mark ->
                val at = width * ((mark.minutesAway + 360) / 720f)
                val left = if (at > 56.dp * s) at - 48.dp * s else at + 4.dp
                Mono(
                    (if (mark.rising) "↑" else "↓") + SkyMath.clock(mark.minute, use24), 10f * s, Color(0xFFFFE1B8),
                    Modifier.align(Alignment.BottomStart).offset(x = left, y = (-2).dp)
                        .background(Color(0x66101426), RoundedCornerShape(3.dp)).padding(horizontal = 2.dp),
                )
            }
            Box(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(Color(0xE00F132A))
                    .padding(horizontal = 13.dp * s, vertical = 2.dp * s),
            ) { Mono(time, 19f * s, t.text) }
        }
    }
}

private fun cloud(u: Float): Path {
    fun disc(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x * u, y * u), r * u)) }
    var shape = Path.combine(PathOperation.Union, disc(7.5f, 15f, 4f), disc(12.5f, 12f, 5.5f))
    shape = Path.combine(PathOperation.Union, shape, disc(17f, 15f, 4f))
    val base = Path().apply { addRect(Rect(7.5f * u, 15f * u, 17f * u, 19f * u)) }
    return Path.combine(PathOperation.Union, shape, base)
}

/** A line drawing for one of Breezy's weather codes. */
@Composable
private fun WeatherGlyph(code: String, night: Boolean, size: Dp, color: Color) {
    Canvas(Modifier.size(size).semantics { contentDescription = code.replace('_', ' ') }) {
        val u = this.size.width / 24f
        val line = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun stroke(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 1.8f * u, StrokeCap.Round)
        fun sky(cx: Float, cy: Float, r: Float) {
            val c = Offset(cx * u, cy * u)
            if (night) {
                val full = Path().apply { addOval(Rect(c, (r + 2f) * u)) }
                val bite = Path().apply { addOval(Rect(Offset(c.x + r * u, c.y - r * u), (r + 1f) * u)) }
                drawPath(Path.combine(PathOperation.Difference, full, bite), color, style = line)
            } else {
                drawCircle(color, r * u, c, style = line)
                for (i in 0 until 8) {
                    val a = i * PI.toFloat() / 4
                    stroke(cx + cos(a) * (r + 2), cy + sin(a) * (r + 2), cx + cos(a) * (r + 3.5f), cy + sin(a) * (r + 3.5f))
                }
            }
        }
        when {
            code == "clear" -> sky(12f, 12f, 5f)
            code == "fog" || code == "haze" || code == "wind" -> {
                stroke(3f, 8f, 18f, 8f)
                stroke(6f, 12f, 21f, 12f)
                stroke(4f, 16f, 17f, 16f)
            }
            else -> {
                if (code == "partly_cloudy") sky(17f, 7f, 3f)
                drawPath(cloud(u), color, style = line)
                when {
                    "thunder" in code -> {
                        stroke(13f, 18f, 10f, 21f)
                        stroke(10f, 21f, 14f, 21f)
                        stroke(14f, 21f, 11f, 24f)
                    }
                    code == "rain" || code == "sleet" || code == "hail" -> for (x in listOf(8f, 12f, 16f)) stroke(x, 21f, x - 1f, 23f)
                    code == "snow" -> for (x in listOf(8f, 12f, 16f)) drawCircle(color, 1.1f * u, Offset(x * u, 22f * u))
                }
            }
        }
    }
}

/** The date, the weather now, the next two days and today's sun. */
@Composable
fun DayCardWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val weather = rememberWeather()
    val day = rememberDaylight(weather)
    val use24 = uses24()
    val ready = weather as? WeatherSource.State.Ready
    val minute = day.now.hour * 60 + day.now.minute
    val night = SkyMath.daylight(minute, day.sun) < 0
    val typed = t.skyPlace
    val askPlace = {
        links.name(Naming("Latitude, longitude", typed, "26.85, 80.95") { text -> links.edit { it.copy(skyPlace = text.trim()) } })
    }

    Tile(modifier.then(rememberArrival("day", 70))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val s = minOf(maxWidth / 186.dp, maxHeight / 190.dp).coerceIn(0.55f, 1.4f)
            Column(Modifier.fillMaxSize().padding(horizontal = 9.dp * s, vertical = 8.dp * s), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth().clickable { WidgetOpeners.calendar(context, links) }, verticalAlignment = Alignment.Bottom) {
                    Mono(day.now.dayOfMonth.toString(), 24f * s, t.text)
                    Mono(named(day.now.toLocalDate(), month = false), 11.5f * s, t.accent, Modifier.padding(start = 6.dp * s, bottom = 3.dp * s))
                    Mono(named(day.now.toLocalDate(), month = true), 11.5f * s, t.textDim, Modifier.padding(start = 6.dp * s, bottom = 3.dp * s))
                }
                Rule()
                if (ready != null) {
                    Box(Modifier.clickable { WidgetOpeners.weather(context, links) }) {
                        WeatherNow(ready, night, s, onPlace = askPlace)
                    }
                } else {
                    val (line, act) = when (weather) {
                        WeatherSource.State.NotInstalled -> "set weather source in settings" to { WidgetOpeners.weather(context, links) }
                        WeatherSource.State.NotAllowed -> "tap to allow location" to { links.ask(Perm.LOCATION) }
                        else -> "tap to open weather" to { WidgetOpeners.weather(context, links) }
                    }
                    Column {
                        Mono(line, 11.5f * s, t.text, Modifier.fillMaxWidth().clickable(onClick = act), lines = 3)
                        val sunLine = if (SkyMath.place(typed) == null) "sun times rough · set place" else "sun for $typed"
                        Mono(sunLine, 10f * s, t.textDim, Modifier.padding(top = 6.dp * s).clickable(onClick = askPlace), lines = 2)
                    }
                }
                Rule()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ready?.report?.next?.forEach { Forecast(it, s, Modifier.weight(1f)) }
                    Column(Modifier.weight(1.25f), horizontalAlignment = Alignment.CenterHorizontally) {
                        day.sun.rise?.let { Mono("↑ " + SkyMath.clock(it, use24), 11f * s, YELLOW) }
                        day.sun.set?.let { Mono("↓ " + SkyMath.clock(it, use24), 11f * s, ORANGE, Modifier.padding(top = 5.dp * s)) }
                    }
                }
            }
        }
    }
}

private fun named(date: LocalDate, month: Boolean): String {
    val name = if (month) date.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    else date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    return name.lowercase(Locale.ENGLISH)
}

private fun degrees(value: Int?): String = if (value == null) "--" else "$value°"

@Composable
private fun WeatherNow(ready: WeatherSource.State.Ready, night: Boolean, s: Float, onPlace: () -> Unit) {
    val t = LocalLab.current
    val report = ready.report
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WeatherGlyph(report.code, night, 22.dp * s, t.accent)
            Mono(degrees(report.temp), 30f * s, TEAL, Modifier.padding(start = 7.dp * s))
            Column(Modifier.weight(1f).padding(start = 4.dp), horizontalAlignment = Alignment.End) {
                Mono(report.text.ifBlank { report.code.replace('_', ' ') }.lowercase(Locale.ENGLISH), 12f * s, t.text)
                Mono("↑" + degrees(report.today?.high) + " ↓" + degrees(report.today?.low), 10.5f * s, t.textDim)
            }
        }
        val feels = report.feels?.let { "feels $it° · " }.orEmpty()
        Mono(feels + ready.city.lowercase(Locale.ENGLISH), 10.5f * s, t.textDim, Modifier.clickable(onClick = onPlace))
    }
}

@Composable
private fun Forecast(day: WeatherData.Day, s: Float, modifier: Modifier) {
    val t = LocalLab.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Mono(named(day.date, month = false).take(3), 10.5f * s, t.textDim)
        WeatherGlyph(day.code, false, 19.dp * s, t.text)
        Mono(degrees(day.high) + " " + degrees(day.low), 10f * s, t.text)
    }
}

/** The theme's own mark: a cat's head that blinks now and then. */
@Composable
private fun CatMark(size: Dp, blinking: Boolean, color: Color, eyes: Color) {
    Canvas(Modifier.size(size).semantics { contentDescription = "Cat" }) {
        val u = this.size.width / 28f
        val head = Path().apply {
            moveTo(4 * u, 14 * u)
            lineTo(4 * u, 2 * u)
            lineTo(11 * u, 7 * u)
            lineTo(17 * u, 7 * u)
            lineTo(24 * u, 2 * u)
            lineTo(24 * u, 14 * u)
            cubicTo(24 * u, 21 * u, 19.5f * u, 26 * u, 14 * u, 26 * u)
            cubicTo(8.5f * u, 26 * u, 4 * u, 21 * u, 4 * u, 14 * u)
            close()
        }
        drawPath(head, color)
        for (x in listOf(10f, 18f)) {
            if (blinking) drawLine(eyes, Offset((x - 2) * u, 14 * u), Offset((x + 2) * u, 14 * u), 1.5f * u, StrokeCap.Round)
            else drawCircle(eyes, 2 * u, Offset(x * u, 14 * u))
        }
        drawLine(eyes, Offset(12 * u, 19 * u), Offset(14 * u, 20.5f * u), 1.2f * u, StrokeCap.Round)
        drawLine(eyes, Offset(14 * u, 20.5f * u), Offset(16 * u, 19 * u), 1.2f * u, StrokeCap.Round)
    }
}

/** What neofetch would say about this phone. */
@Composable
fun FetchWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val facts = rememberReading(emptyList<Pair<String, String>>(), 60_000, t.name) { DeviceFacts.read(context, t.name) }
    val user = t.fetchName.ifBlank { "user@window" }
    val beat = rememberBeat(400)

    Tile(modifier.then(rememberArrival("fetch", 140)), onClick = { links.open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val s = minOf(maxWidth / 186.dp, maxHeight / 195.dp).coerceIn(0.55f, 1.4f)
            Column(Modifier.fillMaxSize().padding(horizontal = 9.dp * s, vertical = 8.dp * s)) {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        links.name(Naming("Name on the card", user, "user@window") { name -> links.edit { it.copy(fetchName = name.trim()) } })
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CatMark(28.dp * s, beat % 11 == 10, t.accent, t.card.copy(alpha = 1f))
                    Column(Modifier.padding(start = 9.dp * s)) {
                        Mono(user, 12f * s, t.accent)
                        Row(Modifier.padding(top = 3.dp * s), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            SWATCHES.forEach { Box(Modifier.size(10.dp * s, 5.dp * s).background(it)) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp * s))
                facts.forEach { (key, value) ->
                    Row(Modifier.height(14.4.dp * s), verticalAlignment = Alignment.CenterVertically) {
                        Mono(key, 10f * s, t.accent, Modifier.width(60.dp * s))
                        Mono(value, 10f * s, t.text)
                    }
                }
            }
        }
    }
}

/** One line to open apps, search, ask or hand a command to Termux. */
@Composable
fun CommandBar(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    val modes = remember {
        CommandMode.entries.filter { it != CommandMode.TERMUX || context.packageManager.getLaunchIntentForPackage(TERMUX) != null }
    }
    val mode = CommandMode.of(t.commandMode).takeIf { it in modes } ?: CommandMode.APPS
    val beat = rememberBeat(550)
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { links.command(mode, it) }
    }

    Tile(modifier.then(rememberArrival("command", 210))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.fillMaxHeight().clickable {
                    val next = modes[(modes.indexOf(mode) + 1) % modes.size]
                    links.edit { it.copy(commandMode = next.id) }
                }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Mono(mode.label, 14f, t.accent)
                Canvas(Modifier.padding(start = 5.dp).size(9.dp, 6.dp)) {
                    drawLine(t.accent, Offset(0f, 0f), Offset(size.width / 2, size.height), 1.5.dp.toPx(), StrokeCap.Round)
                    drawLine(t.accent, Offset(size.width / 2, size.height), Offset(size.width, 0f), 1.5.dp.toPx(), StrokeCap.Round)
                }
            }
            Row(Modifier.weight(1f).fillMaxHeight().clickable { links.command(mode, "") }, verticalAlignment = Alignment.CenterVertically) {
                Mono(mode.hint, 13f, t.textDim, Modifier.padding(start = 6.dp).weight(1f, fill = false))
                Mono("▏", 13f, if (beat % 2 == 0) t.accent else Color.Transparent)
            }
            Box(
                Modifier.fillMaxHeight().width(40.dp).clickable {
                    val listen = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    runCatching { speech.launch(listen) }
                        .onFailure { Toast.makeText(context, "No voice input on this phone", Toast.LENGTH_SHORT).show() }
                }.semantics { contentDescription = "Voice input" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp, 20.dp)) {
                    listOf(0.4f, 0.7f, 1f, 0.6f, 0.35f).forEachIndexed { i, part ->
                        val bar = Size(2.dp.toPx(), size.height * part)
                        drawRect(t.text, Offset(i * 4.dp.toPx(), (size.height - bar.height) / 2), bar)
                    }
                }
            }
        }
    }
}

private fun runCommand(context: Context, mode: CommandMode, text: String, open: (Intent) -> Unit) {
    when (mode) {
        CommandMode.APPS -> Unit
        CommandMode.WEB -> open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text))
        CommandMode.ASK -> open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Ask"))
        CommandMode.TERMUX -> {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("command", text))
            context.packageManager.getLaunchIntentForPackage(TERMUX)?.let(open)
        }
    }
}

/** The command bar's input, over the home screen and above the keyboard. */
@Composable
fun CommandSheet(
    request: CommandRequest,
    apps: List<AppInfo>,
    label: (AppInfo) -> String,
    onApp: (AppInfo) -> Unit,
    onDone: () -> Unit,
) {
    val t = LocalLab.current
    val context = LocalContext.current
    val links = LocalLinks.current
    var text by remember(request) { mutableStateOf(request.text) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(request) { runCatching { focus.requestFocus() } }
    val found = if (request.mode == CommandMode.APPS && text.isNotBlank()) AppSearch.filter(apps, text, label).take(5) else emptyList()

    fun run() {
        if (request.mode == CommandMode.APPS) {
            val first = found.firstOrNull() ?: return
            onApp(first)
        } else {
            if (text.isBlank()) return
            runCommand(context, request.mode, text.trim(), links.open)
        }
        onDone()
    }

    Box(Modifier.fillMaxSize().background(t.scrim).clickable(interactionSource = null, indication = null, onClick = onDone)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding().padding(6.dp)
                .then(t.surface(t.menuShape, t.sheet)).clickable(interactionSource = null, indication = null) {}.padding(10.dp),
        ) {
            found.forEach { app ->
                LabText(
                    label(app),
                    Modifier.fillMaxWidth().clickable {
                        onApp(app)
                        onDone()
                    }.padding(horizontal = 8.dp, vertical = 11.dp),
                )
            }
            LabField(text, request.mode.hint, { text = it }, Modifier.focusRequester(focus), ime = ImeAction.Go, onSubmit = { run() })
        }
    }
}

/** Solid bars with a ruled edge behind the status and navigation bars. */
@Composable
fun BoxScope.WindowFrame() {
    val t = LocalLab.current
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val fill = t.card.copy(alpha = 1f)
    if (top > 0.dp) Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(top).background(fill))
        Box(Modifier.fillMaxWidth().height(2.dp).background(t.border))
    }
    if (bottom > 0.dp) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(t.border))
        Box(Modifier.fillMaxWidth().height(bottom).background(fill))
    }
}
