package app.themelab.launcher.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.themelab.launcher.Lab
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandFormat
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandPayloads
import app.themelab.launcher.logic.CountdownLogic
import app.themelab.launcher.logic.DayClock
import app.themelab.launcher.logic.HabitLogic
import app.themelab.launcher.logic.TimedLogic
import app.themelab.launcher.logic.WidgetLinks
import app.themelab.launcher.system.Perm
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

// ---------- Dedicated Sonora / Linked Music Player Widget ----------

@Composable
fun SonoraWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val context = LocalContext.current
    val links = LocalLinks.current
    val connected by IslandHub.listenerConnected.collectAsState()
    val (activity, preferredPkg) = rememberLinkedMusic()
    val targetLabel = remember(preferredPkg) {
        preferredPkg?.let { if (it == WidgetLinks.SONORA_PKG) "Sonora" else appLabel(context, it) } ?: "Music"
    }
    val playing = activity?.media?.playing == true
    val art = remember(activity?.id, activity?.artVersion, activity?.pkg) {
        activity?.let { IslandPayloads.art(it.id) ?: IslandPayloads.art("media:${it.pkg}") }
    }
    val accent = if (activity != null && activity.accent != 0 && !t.manga) Color(activity.accent) else t.accent
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var elapsedNow by remember(activity) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playing, activity, lifecycle) {
        if (playing) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                elapsedNow = SystemClock.elapsedRealtime()
                delay(1_000L)
            }
        }
    }
    val media = activity?.media
    val pos = media?.positionAt(elapsedNow) ?: 0L
    val dur = media?.durationMs ?: 0L
    var scrub by remember(activity?.id) { mutableStateOf<Float?>(null) }

    fun openPlayer() {
        if (activity != null && IslandHub.open(activity)) return
        WidgetOpeners.music(context, links, preferredPkg)
    }

    ThemedCard(modifier, onClick = { openPlayer() }) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)).background(if (t.manga) Color(0xFFEAEAEA) else t.cardHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(UiIcons.Play, null, Modifier.size(26.dp), tint = accent)
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            targetLabel.uppercase(Locale.ENGLISH),
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                        )
                        if (playing) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                        }
                    }
                    Text(
                        activity?.title ?: if (!connected) "Tap to link controls" else "Ready to play",
                        color = ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        activity?.subtitle ?: if (!connected) "Open $targetLabel or allow notification access" else "Tap to open $targetLabel",
                        color = dim,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (dur > 0L) {
                val frac = scrub ?: (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                Column {
                    Slider(
                        value = frac,
                        onValueChange = { if (media?.seekable == true) scrub = it },
                        onValueChangeFinished = {
                            val target = scrub
                            scrub = null
                            if (target != null && activity != null) {
                                IslandHub.performAction(activity.id, "seek:${(target * dur).toLong()}")
                            }
                        },
                        enabled = media?.seekable == true,
                        modifier = Modifier.fillMaxWidth().height(20.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = dim.copy(alpha = 0.28f),
                        ),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(IslandFormat.clock(if (scrub != null) (scrub!! * dur).toLong() else pos), color = dim, fontSize = 10.sp)
                        Text(IslandFormat.clock(dur), color = dim, fontSize = 10.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable {
                        if (activity != null) IslandHub.performAction(activity.id, "prev") else openPlayer()
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(UiIcons.Previous, "Previous", Modifier.size(22.dp), tint = ink) }
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(accent).clickable {
                        when {
                            activity != null -> IslandHub.performAction(activity.id, "toggle")
                            !connected -> links.ask(Perm.NOTIFICATIONS)
                            else -> openPlayer()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) UiIcons.Pause else UiIcons.Play,
                        if (playing) "Pause" else "Play",
                        Modifier.size(24.dp),
                        tint = if (t.manga) Color.White else t.onAccent,
                    )
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable {
                        if (activity != null) IslandHub.performAction(activity.id, "next") else openPlayer()
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(UiIcons.Next, "Next", Modifier.size(22.dp), tint = ink) }
            }
        }
    }
}

// ---------- Standalone Weather Widget ----------

@Composable
fun WeatherCardWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val context = LocalContext.current
    val links = LocalLinks.current
    val weather = rememberWeather()
    val ready = weather as? WeatherSource.State.Ready
    val report = ready?.report
    ThemedCard(modifier, onClick = {
        when (weather) {
            WeatherSource.State.NotAllowed -> links.ask(Perm.LOCATION)
            else -> WidgetOpeners.weather(context, links)
        }
    }) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        ready?.city?.ifBlank { "Weather" } ?: "Weather",
                        color = dim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        report?.temp?.let { "$it°" } ?: "--°",
                        color = ink,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when (weather) {
                            is WeatherSource.State.Ready -> report?.text?.ifBlank { report.code.replace('_', ' ') }.orEmpty()
                            WeatherSource.State.NotAllowed -> "Tap to allow location"
                            WeatherSource.State.NotInstalled -> "Set weather source in Settings"
                            WeatherSource.State.Empty -> "Loading weather..."
                        },
                        color = ink,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (report != null) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        report.today?.let { Text("H ${it.high ?: "--"}°  L ${it.low ?: "--"}°", color = ink, fontSize = 12.sp) }
                        report.feels?.let { Text("Feels $it°", color = dim, fontSize = 11.sp) }
                        if (report.wind.isNotBlank()) Text(report.wind, color = dim, fontSize = 11.sp)
                        report.humidity?.let { Text("Humidity $it%", color = dim, fontSize = 11.sp) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val locale = LocalConfiguration.current.locales[0]
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    report?.next?.forEach { d ->
                        val dayName = d.date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, locale)
                        Text("$dayName ${d.high ?: "--"}°/${d.low ?: "--"}°", color = dim, fontSize = 11.sp)
                    }
                }
                if (!report?.source.isNullOrBlank()) {
                    val label = report!!.source + if (ready?.stale == true) " · cached" else ""
                    Text(label, color = if (t.manga) Color(0xFF666666) else t.accent, fontSize = 10.sp)
                }
            }
        }
    }
}

// ---------- Tasks & Timed Tasks Widget (2 tabs, play/pause only, 05:00 day boundary, 7-365d history) ----------

@Composable
fun TasksWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ThemedCard(modifier) {
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(19.dp))
                    .background(if (t.manga) Color(0xFFEDEDED) else t.sheet.copy(alpha = 0.6f)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                listOf("Tasks", "Timed").forEachIndexed { idx, label ->
                    val on = tab == idx
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                            .background(if (on) (if (t.manga) Color(0xFF0B0B0B) else t.accent) else Color.Transparent)
                            .clickable { tab = idx },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (on) (if (t.manga) Color.White else t.onAccent) else dim,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (tab == 0) PlainTasksTab(ink, dim) else TimedTasksTab(ink, dim)
            }
        }
    }
}

@Composable
private fun CompactInput(value: String, hint: String, ink: Color, dim: Color, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val t = LocalLab.current
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp))
            .background(if (t.manga) Color(0xFFF3F3F3) else t.cardHigh).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = ink, fontSize = 13.sp, fontFamily = t.font),
            cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        Box(
            Modifier.padding(start = 6.dp).size(26.dp).clip(CircleShape)
                .background(if (t.manga) Color(0xFF0B0B0B) else t.accent).clickable { onSubmit() },
            contentAlignment = Alignment.Center,
        ) { Icon(UiIcons.Add, "Add", Modifier.size(16.dp), tint = if (t.manga) Color.White else t.onAccent) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlainTasksTab(ink: Color, dim: Color) {
    val t = LocalLab.current
    val items by Lab.tasks.plain.collectAsState()
    var draft by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactInput(draft, "Add a task", ink, dim, { draft = it }) {
            Lab.tasks.addPlain(draft)
            draft = ""
        }
        if (items.isEmpty()) Text("No tasks yet.", color = dim, fontSize = 12.sp)
        items.forEach { item ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = { Lab.tasks.togglePlain(item.id) },
                        onLongClick = { Lab.tasks.removePlain(item.id) },
                    ).padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape)
                        .background(if (item.done) (if (t.manga) Color(0xFF0B0B0B) else t.accent) else Color.Transparent)
                        .border(1.5.dp, if (item.done) (if (t.manga) Color(0xFF0B0B0B) else t.accent) else dim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.done) Icon(UiIcons.Check, null, Modifier.size(13.dp), tint = if (t.manga) Color.White else t.onAccent)
                }
                Text(
                    item.text,
                    color = if (item.done) dim else ink,
                    fontSize = 13.sp,
                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (items.any { it.done }) {
            Text(
                "Clear completed · Long-press removes any task",
                color = dim,
                fontSize = 11.sp,
                modifier = Modifier.clickable { Lab.tasks.clearDonePlain() }.padding(vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimedTasksTab(ink: Color, dim: Color) {
    val t = LocalLab.current
    val st by Lab.tasks.timed.collectAsState()
    val hasRunning = st.tasks.any { it.runningSince != null }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Battery-efficient: only ticks once a second while RESUMED and at least one task is running.
    var nowMs by remember(hasRunning) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasRunning, lifecycle) {
        if (hasRunning) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }
    val zone = remember { ZoneId.systemDefault() }
    val today = DayClock.dayKey(nowMs, st.resetMin, zone)
    var draft by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val accent = if (t.manga) Color(0xFF0B0B0B) else t.accent
    val onAccent = if (t.manga) Color.White else t.onAccent

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompactInput(draft, "New timed task (e.g. Guitar practice)", ink, dim, { draft = it }) {
            Lab.tasks.addTimed(draft)
            draft = ""
        }
        if (st.tasks.isEmpty()) Text("No timed tasks yet. Play/pause only — no reset.", color = dim, fontSize = 12.sp)
        st.tasks.forEach { task ->
            val running = task.runningSince != null
            val msToday = TimedLogic.msForDay(task, today, nowMs, st.resetMin, zone)
            val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val vals = days.map { TimedLogic.msForDay(task, it, nowMs, st.resetMin, zone) }
            val peak = maxOf(vals.maxOrNull() ?: 1L, 1L)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (t.manga) Color(0xFFF5F5F5) else t.cardHigh.copy(alpha = 0.5f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            task.name,
                            color = ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { Lab.tasks.removeTimed(task.id) }),
                        )
                        Text(
                            TimedLogic.formatDuration(msToday),
                            color = if (running) accent else ink,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    // Strictly play and pause only — no reset control.
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(accent).clickable { Lab.tasks.toggleTimed(task.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (running) UiIcons.Pause else UiIcons.Play, if (running) "Pause" else "Play", Modifier.size(20.dp), tint = onAccent)
                    }
                }
                Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    days.forEachIndexed { idx, d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box(
                                Modifier.width(18.dp).height((3f + 20f * vals[idx] / peak).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (idx == 6) accent else dim.copy(alpha = 0.35f)),
                            )
                            Text(d.dayOfWeek.getDisplayName(JavaTextStyle.NARROW, LocalConfiguration.current.locales[0]), color = dim, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
        val boundaryLabel = LocalTime.of(st.resetMin / 60, st.resetMin % 60)
            .format(DateTimeFormatter.ofPattern("HH:mm", LocalConfiguration.current.locales[0]))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Day starts $boundaryLabel",
                color = dim,
                fontSize = 11.sp,
                modifier = Modifier.clickable { Lab.tasks.setResetMin(st.resetMin + 60) }.padding(vertical = 4.dp),
            )
            Text(
                "History ${st.keepDays}d",
                color = dim,
                fontSize = 11.sp,
                modifier = Modifier.clickable {
                    val next = when (st.keepDays) {
                        7 -> 30
                        30 -> 90
                        90 -> 180
                        180 -> 365
                        else -> 7
                    }
                    Lab.tasks.setKeepDays(next)
                }.padding(vertical = 4.dp),
            )
        }
        Text(
            if (confirmClear) "Tap again to clear all history" else "Clear history · Long-press name to delete",
            color = if (confirmClear) t.danger else dim,
            fontSize = 10.sp,
            modifier = Modifier.clickable {
                if (confirmClear) {
                    Lab.tasks.clearHistory()
                    confirmClear = false
                } else {
                    confirmClear = true
                }
            }.padding(vertical = 2.dp),
        )
    }
}

// ---------- Own Timer (Standalone Custom Countdown) ----------

@Composable
fun OwnTimerWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val accent = if (t.manga) Color(0xFF0B0B0B) else t.accent
    val onAccent = if (t.manga) Color.White else t.onAccent
    val context = LocalContext.current
    val links = LocalLinks.current
    val state by Lab.countdown.state.collectAsState()
    val ringing by app.themelab.launcher.data.TimerAlert.ringing.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var nowMs by remember(state) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.running, lifecycle) {
        if (state.running) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                nowMs = System.currentTimeMillis()
                if (state.finished(nowMs)) {
                    Lab.countdown.syncIsland()
                    break
                }
                delay(500L)
            }
        }
    }
    val remaining = state.remaining(nowMs)
    val progress = if (state.durationMs > 0L) (remaining.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val exactOk = remember(state.running) { app.themelab.launcher.data.TimerAlert.canScheduleExact(context) }

    ThemedCard(modifier) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 4.dp.toPx()
                        drawCircle(dim.copy(alpha = 0.25f), size.minDimension / 2 - w / 2, style = Stroke(w))
                        drawArc(accent, -90f, progress * 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Icon(UiIcons.Hourglass, null, Modifier.size(18.dp), tint = if (ringing) t.danger else accent)
                }
                Column(Modifier.weight(1f).clickable {
                    links.name(Naming("Timer label", state.label, "Tea, workout...") { Lab.countdown.setLabel(it) })
                }) {
                    Text(
                        if (ringing) "Time is up!" else state.label.ifBlank { if (state.running) "Countdown" else if (state.active) "Paused" else "Own timer" },
                        color = if (ringing) t.danger else dim,
                        fontSize = 11.sp,
                        fontWeight = if (ringing) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                    )
                    Text(CountdownLogic.format(remaining), color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                if (ringing) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(t.danger)
                            .clickable { Lab.countdown.stopRinging() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Stop", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                } else {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(accent).clickable { Lab.countdown.toggle() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (state.running) UiIcons.Pause else UiIcons.Play, "Start or pause timer", Modifier.size(20.dp), tint = onAccent) }
                    if (state.active) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(dim.copy(alpha = 0.2f)).clickable { Lab.countdown.reset() },
                            contentAlignment = Alignment.Center,
                        ) { Icon(UiIcons.Close, "Reset timer", Modifier.size(18.dp), tint = ink) }
                    }
                }
            }
            if (!state.active && !ringing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(1, 5, 10, 15, 30, 60).forEach { m ->
                        val on = state.durationMs == m * 60_000L
                        Box(
                            Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (on) accent else dim.copy(alpha = 0.16f))
                                .clickable { Lab.countdown.setMinutes(m) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (m == 60) "1h" else "${m}m", color = if (on) onAccent else ink, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Box(
                        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(dim.copy(alpha = 0.16f))
                            .clickable { Lab.countdown.adjustMinutes(1) },
                        contentAlignment = Alignment.Center,
                    ) { Text("+1", color = ink, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                }
            } else if (state.running && !exactOk && !ringing) {
                Text(
                    "Inexact alarm · tap to allow exact wake-up",
                    color = dim,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { links.ask(Perm.EXACT_ALARM) },
                )
            }
        }
    }
}

// ---------- Habit Streaks Widget (extra theme-app widget) ----------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HabitsWidget(modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val accent = if (t.manga) Color(0xFF0B0B0B) else t.accent
    val onAccent = if (t.manga) Color.White else t.onAccent
    val habits by Lab.habits.items.collectAsState()
    val timed by Lab.tasks.timed.collectAsState()
    val today = DayClock.dayKey(System.currentTimeMillis(), timed.resetMin, ZoneId.systemDefault())
    var draft by remember { mutableStateOf("") }
    ThemedCard(modifier) {
        Column(Modifier.fillMaxSize().padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("HABITS", color = dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("${habits.count { HabitLogic.isDone(it, today) }}/${habits.size}", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            CompactInput(draft, "Add habit (e.g. Read)", ink, dim, { draft = it }) {
                Lab.habits.add(draft)
                draft = ""
            }
            val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
            habits.forEach { h ->
                val done = HabitLogic.isDone(h, today)
                val streak = HabitLogic.streak(h, today)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .combinedClickable(onClick = { Lab.habits.toggleToday(h.id) }, onLongClick = { Lab.habits.remove(h.id) })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background(if (done) accent else Color.Transparent)
                            .border(1.5.dp, if (done) accent else dim, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(UiIcons.Check, null, Modifier.size(13.dp), tint = onAccent) }
                    Text(h.name, color = ink, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        week.forEach { d ->
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (HabitLogic.isDone(h, d)) accent else dim.copy(alpha = 0.25f)))
                        }
                    }
                    Text("${streak}d", color = dim, fontSize = 10.sp)
                }
            }
        }
    }
}

// ---------- Quick Note Widget (extra theme-app widget) ----------

@Composable
fun QuickNoteWidget(itemId: String, modifier: Modifier = Modifier) {
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val links = LocalLinks.current
    val context = LocalContext.current
    val version by Lab.notes.version.collectAsState()
    val text = remember(itemId, version) { Lab.notes.get(itemId.ifBlank { "default" }) }
    ThemedCard(modifier, onClick = {
        links.name(Naming("Quick note", text, "Write a note...") {
            Lab.notes.set(itemId.ifBlank { "default" }, it)
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
        })
    }) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("NOTE", color = dim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                text.ifBlank { "Tap to jot something down…" },
                color = if (text.isBlank()) dim else ink,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
