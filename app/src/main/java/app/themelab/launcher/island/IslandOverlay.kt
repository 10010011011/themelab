package app.themelab.launcher.island

import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.theme.ThemeIsland
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class IslandCallbacks(
    val onOpen: (IslandActivity) -> Unit,
    val onMode: (IslandMode) -> Unit,
    val onCycle: (Int) -> Unit,
    val onAction: (String, String) -> Unit,
    val onDismiss: (String) -> Unit,
    val onHaptic: () -> Unit,
    val onReply: (String, String) -> Unit,
    /** The text field of a message was opened or left, so the island needs or no longer needs the keyboard. */
    val onTyping: (String, Boolean) -> Unit,
    /** Expands an arriving message alert directly into the reply text field with the keyboard open. */
    val onStartReply: (IslandActivity) -> Unit = {},
)

private val Muted = Color(0xFF8E8E93)

/** How the opened card is filled: room at its sides and the height the person added. */
private data class CardRoom(val side: Dp = IslandCard.SIDE.dp, val extra: Dp = 0.dp)

private val LocalCardRoom = compositionLocalOf { CardRoom() }
private val LocalIsland = compositionLocalOf { IslandSettings() }
private val BodyColor = Color(0xFFD1D1D6)
private val Soft = Color(0x26FFFFFF)

/** Wall clock and elapsed-realtime clock at the same moment, so clocks and playback progress move together. */
private data class Tick(val wallMs: Long, val elapsedMs: Long)

@Composable
private fun rememberTick(active: Boolean, everyMs: Long): State<Tick> =
    produceState(Tick(System.currentTimeMillis(), SystemClock.elapsedRealtime()), active, everyMs) {
        while (active) {
            value = Tick(System.currentTimeMillis(), SystemClock.elapsedRealtime())
            delay(everyMs - System.currentTimeMillis() % everyMs)
        }
    }

private fun IslandSettings.tint(): Color {
    val color = Color(islandAccent.takeUnless { it == 0 } ?: islandTheme.accent)
    return lerp(color, Color.White, .2f)
}

@Composable
private fun accentOf(a: IslandActivity): Color {
    val settings = LocalIsland.current
    if ((settings.islandAccent != 0 || settings.islandTheme != IslandTheme.DEFAULT || a.kind == IslandKind.MEDIA) &&
        a.kind in listOf(IslandKind.MEDIA, IslandKind.LIVE, IslandKind.MESSAGE, IslandKind.ACTIVE)) return settings.tint()
    if (a.accent != 0) return Color(a.accent)
    return Color(
        when (a.kind) {
            IslandKind.TIMER, IslandKind.ALARM -> IslandColors.ORANGE
            IslandKind.CALL, IslandKind.MESSAGE, IslandKind.CHARGING -> IslandColors.GREEN
            IslandKind.NAVIGATION, IslandKind.LIVE -> IslandColors.BLUE
            else -> IslandColors.WHITE
        },
    )
}

/** Keep the camera edges exact while calibrating. Never blur the controls or sample the screen behind the overlay. */
private fun Modifier.islandChrome(radius: Dp, fill: Color, accent: Color, glass: Boolean, aurora: Boolean): Modifier {
    val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
    val base = clip(shape)
    if (aurora) {
        val alpha = if (glass) .80f else 1f
        val wash = Brush.linearGradient(listOf(Color(0xFF182133).copy(alpha), lerp(fill, accent, .13f).copy(alpha), Color(0xFF301F4D).copy(alpha)))
        val rim = Brush.horizontalGradient(listOf(accent, Color(0x885DADFF), Color(0xFFE2A3FF)))
        return base.background(wash).border(1.dp, rim, shape)
    }
    if (!glass) return base.background(fill)
    val frost = Brush.verticalGradient(listOf(
        lerp(fill, accent, .27f).copy(alpha = .82f), lerp(fill, Color.White, .07f).copy(alpha = .88f),
        lerp(fill, accent, .12f).copy(alpha = .79f),
    ))
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = .72f), accent.copy(alpha = .25f), Color.White.copy(alpha = .43f)))
    return base.background(frost).border(1.dp, rim, shape)
}

/**
 * The island. The shape morphs with a spring; the content is laid out at its final size and fades in once
 * the shape is on its way, so text never re-wraps while the pill grows.
 */
@Composable
fun IslandOverlay(
    p: Presentation,
    settings: IslandSettings,
    layout: IslandLayout,
    calibrating: Boolean,
    look: ThemeIsland,
    cb: IslandCallbacks,
    autoReplyId: String? = null,
    onAutoReplyConsumed: () -> Unit = {},
) {
    if (p.kind == PresentationKind.NONE) return
    val scale = settings.scale / 100f
    val material = settings.islandTheme == IslandTheme.MATERIAL
    val focusStyle = settings.islandTheme == IslandTheme.FOCUS
    val oneUi = settings.islandTheme == IslandTheme.ONEUI
    val aurora = settings.islandTheme == IslandTheme.AURORA && !calibrating && p.kind != PresentationKind.DOT
    val morph = spring<Dp>(dampingRatio = if (material) .69f else .82f, stiffness = if (material) 485f else 380f)
    val width by animateDpAsState(p.widthDp.dp, morph, label = "islandW")
    val height by animateDpAsState(p.heightDp.dp, morph, label = "islandH")
    val radiusDp = when (p.kind) {
        PresentationKind.DOT -> p.heightDp / 2f
        PresentationKind.EXPANDED, PresentationKind.ALERT -> min((settings.cardRadius.takeIf { it > 0 } ?: look.radius).toFloat(), p.heightDp / 2f)
        else -> layout.pillHeightDp * when {
            calibrating -> .50f
            focusStyle -> .24f
            material -> .36f
            oneUi -> .42f
            else -> .50f
        }
    }
    val radius by animateDpAsState(radiusDp.dp, morph, label = "islandR")
    val latest by rememberUpdatedState(p)
    val fill = when {
        p.kind == PresentationKind.DOT -> Color.Transparent
        calibrating -> Color(0xFFD6D6D6)
        material -> lerp(Color.Black, settings.tint(), .15f)
        oneUi -> lerp(Color(0xFF15121D), settings.tint(), .09f)
        focusStyle -> Color(0xFF0C0C0D)
        else -> Color(look.fill)
    }
    val glass = settings.glassyIsland && !calibrating && p.kind != PresentationKind.DOT
    val accent = settings.tint()

    val appear = remember { Animatable(0f) }
    val contentKey = Triple(p.kind, p.focused?.id, p.alert?.id ?: if (p.split) p.compact.right?.id else null)
    LaunchedEffect(contentKey) {
        appear.snapTo(0f)
        appear.animateTo(1f, tween(200, delayMillis = 60))
    }

    val live = listOfNotNull(p.compact.left, p.compact.right, p.focused, p.alert)
        .any { it.clock?.running == true || it.media?.playing == true }
    val fast = p.kind == PresentationKind.EXPANDED && p.focused?.media != null
    val tick by rememberTick(live, if (fast) 250L else 1000L)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .size(width, height)
                .clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { off ->
                            val cur = latest
                            when (cur.kind) {
                                PresentationKind.DOT -> cb.onMode(IslandMode.COLLAPSED)
                                PresentationKind.COLLAPSED -> {
                                    cur.compactAt(off.x.toDp().value)?.let(cb.onOpen)
                                }
                                PresentationKind.EXPANDED -> cur.focused?.let { cb.onOpen(it) }
                                PresentationKind.ALERT -> cur.alert?.let {
                                    cb.onOpen(it)
                                    cb.onDismiss(it.id)
                                }
                                else -> Unit
                            }
                        },
                        onLongPress = { off ->
                            val cur = latest
                            if (cur.kind == PresentationKind.COLLAPSED || cur.kind == PresentationKind.DOT) {
                                cb.onHaptic()
                                if (cur.kind == PresentationKind.DOT) cb.onMode(IslandMode.EXPANDED)
                                else cur.compactAt(off.x.toDp().value)?.let(cb.onOpen)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    val threshold = 24.dp.toPx()
                    var dx = 0f
                    var dy = 0f
                    detectDragGestures(
                        onDragStart = {
                            dx = 0f
                            dy = 0f
                        },
                        onDragEnd = { swipe(latest, dx, dy, threshold, cb) },
                        onDragCancel = {
                            dx = 0f
                            dy = 0f
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dx += amount.x
                            dy += amount.y
                        },
                    )
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            if (p.split) {
                val bubble = Modifier.size(p.bubbleW.dp).islandChrome(p.bubbleW.dp / 2, fill, accent, glass, aurora)
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(IslandPresenter.BUBBLE_GAP.dp)) {
                    if (p.bubbleLeft) Box(bubble)
                    Box(Modifier.weight(1f).fillMaxHeight().islandChrome(radius, fill, accent, glass, aurora))
                    if (!p.bubbleLeft) Box(bubble)
                }
            } else Box(Modifier.fillMaxSize().islandChrome(radius, fill, accent, glass, aurora))
            Box(
                Modifier
                    .requiredSize(p.widthDp.dp, p.heightDp.dp)
                    .graphicsLayer { alpha = appear.value },
            ) {
                CompositionLocalProvider(LocalCardRoom provides CardRoom(settings.cardSide.dp, settings.cardExtraH.dp), LocalIsland provides settings) {
                    IslandContent(p, layout, scale, tick, settings.idleInfo && !calibrating, cb, autoReplyId, onAutoReplyConsumed)
                }
            }
        }
    }
}

private fun swipe(p: Presentation, dx: Float, dy: Float, t: Float, cb: IslandCallbacks) {
    val vertical = abs(dy) >= abs(dx)
    when (p.kind) {
        PresentationKind.EXPANDED -> {
            if (vertical) {
                if (dy < -t) cb.onMode(IslandMode.COLLAPSED)
            } else if (abs(dx) > t) {
                cb.onCycle(if (dx < 0) 1 else -1)
            }
        }
        PresentationKind.COLLAPSED -> {
            if (vertical) {
                if (dy < -t) cb.onMode(IslandMode.HIDDEN) else if (dy > t) cb.onMode(IslandMode.EXPANDED)
            } else if (abs(dx) > t) {
                val only = p.focused
                if (p.count == 1 && only != null && only.kind == IslandKind.MEDIA) {
                    // A lone player: sideways swipes skip tracks.
                    cb.onAction(only.id, if (dx < 0) "next" else "prev")
                } else {
                    cb.onMode(IslandMode.HIDDEN)
                }
            }
        }
        PresentationKind.ALERT -> {
            val a = p.alert
            if (a != null && (abs(dx) > t || dy < -t)) cb.onDismiss(a.id)
        }
        else -> Unit
    }
}

@Composable
private fun IslandContent(
    p: Presentation,
    layout: IslandLayout,
    scale: Float,
    tick: Tick,
    idleInfo: Boolean,
    cb: IslandCallbacks,
    autoReplyId: String? = null,
    onAutoReplyConsumed: () -> Unit = {},
) {
    when (p.kind) {
        PresentationKind.DOT -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFE6E6E6)))
        }
        PresentationKind.IDLE -> if (idleInfo) IdleInfo(layout, scale)
        PresentationKind.NONE -> Unit
        PresentationKind.COLLAPSED -> CompactRow(p, layout, scale, tick)
        PresentationKind.ALERT -> AlertContent(p, layout, scale, tick, cb)
        PresentationKind.EXPANDED -> ExpandedContent(p, layout, scale, tick, cb, autoReplyId, onAutoReplyConsumed)
    }
}

/** Date and battery level beside the camera while nothing else is on. */
@Composable
private fun IdleInfo(layout: IslandLayout, scale: Float) {
    val ctx = LocalContext.current
    val minute by rememberTick(true, 60_000L)
    val date = remember(minute.wallMs / 60_000L) { SimpleDateFormat("EEE d", Locale.getDefault()).format(Date(minute.wallMs)).take(IslandPresenter.IDLE_CHARS) }
    val level = remember(minute.wallMs / 60_000L) {
        ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
    }
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(start = IslandMetrics.TEXT_INSET_DP.dp), contentAlignment = Alignment.CenterStart) { ValueText(date, BodyColor, scale) }
        Spacer(Modifier.width(layout.gapDp.dp))
        Box(Modifier.weight(1f).padding(end = IslandMetrics.TEXT_INSET_DP.dp), contentAlignment = Alignment.CenterEnd) {
            // Phones that cannot tell the level answer with a number far below zero.
            if (level in 0..100) ValueText("$level%", if (level <= 15) Color(IslandColors.RED) else BodyColor, scale)
        }
    }
}

// ---------------------------------------------------------------- compact

@Composable
private fun CompactRow(p: Presentation, layout: IslandLayout, scale: Float, tick: Tick) {
    val a = p.compact.left ?: return
    val mainW = p.widthDp - p.bubbleSpace
    val shift = layout.centerShiftDp - p.centerShiftDp + if (p.bubbleLeft) -p.bubbleSpace / 2 else p.bubbleSpace / 2
    val style = IslandStyle.of(a)
    val iconSize = min(IslandMetrics.ICON_DP * scale, p.heightDp - 4).dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.width(mainW.dp).align(if (p.bubbleLeft) Alignment.CenterEnd else Alignment.CenterStart)) {
            TopRow(mainW, shift, layout.gapDp, p.heightDp, 0.dp,
                left = {
                    if (style.label.isNotEmpty()) Box(Modifier.padding(start = 10.dp)) { ValueText(style.label, Color.White, scale) }
                    else if (style.waveLeft) Box(Modifier.padding(start = 8.dp)) { Waveform(accentOf(a), true, scale) }
                    else Box(Modifier.padding(start = iconInset(p.heightDp, scale))) {
                        if (a.kind == IslandKind.MEDIA) CompactMedia(a, iconSize)
                        else ActivityIcon(if (style.glyph == null) a else a.copy(glyph = style.glyph), iconSize)
                    }
                },
                right = { Box(Modifier.padding(end = IslandMetrics.TEXT_INSET_DP.dp)) { TrailingValue(a, scale, tick) } },
            )
        }
        if (p.split) {
            Box(Modifier.size(p.bubbleW.dp).align(if (p.bubbleLeft) Alignment.CenterStart else Alignment.CenterEnd), contentAlignment = Alignment.Center) {
                val secondary = p.compact.right ?: return@Box
                if (secondary.kind == IslandKind.DEVICE && secondary.progress != null) {
                    ProgressRing(secondary.progress, accentOf(secondary), (p.bubbleW - 4).dp)
                    GlyphIcon(secondary.glyph, accentOf(secondary), Modifier.size(iconSize * .7f))
                } else if (secondary.kind == IslandKind.MEDIA) CompactMedia(secondary, iconSize)
                else ActivityIcon(secondary, iconSize)
            }
        }
    }
}

@Composable
private fun CompactMedia(a: IslandActivity, size: Dp) {
    if (LocalIsland.current.mediaArt) MediaArt(a, size)
    else GlyphIcon(Glyph.NOTE, accentOf(a), Modifier.size(size))
}

/** The icon is concentric with the rounded end of the pill. */
private fun iconInset(pillH: Float, scale: Float): Dp = max(4f, (pillH - IslandMetrics.ICON_DP * scale) / 2f).dp

/** What an activity shows on the camera's other side: its clock, its short text, a waveform or a ring. */
@Composable
private fun TrailingValue(a: IslandActivity, scale: Float, tick: Tick) {
    val color = accentOf(a)
    val clock = a.clock
    val progress = a.progress
    val style = IslandStyle.of(a)
    when {
        style.trail == Trail.WAVE -> Waveform(color, true, scale)
        style.trail == Trail.CAPSULE -> Box(Modifier.border(1.dp, color, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp)) {
            ValueText(style.value, color, scale * .88f)
        }
        style.trail == Trail.BATTERY -> Row(verticalAlignment = Alignment.CenterVertically) {
            ValueText(style.value, color, scale)
            Spacer(Modifier.width(4.dp))
            val pct = style.value.removeSuffix("%").toFloatOrNull() ?: 0f
            Box(Modifier.size(21.dp, 11.dp).border(1.dp, color, RoundedCornerShape(3.dp)).padding(2.dp)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((pct / 100).coerceIn(.02f, 1f)).background(color, RoundedCornerShape(1.dp)))
            }
        }
        a.kind == IslandKind.MEDIA -> Waveform(color, a.media?.playing == true, scale)
        clock != null -> ValueText(IslandFormat.clock(clock.valueMs(tick.wallMs)), color, scale)
        a.compactText.isNotEmpty() -> ValueText(a.compactText, color, scale)
        progress != null -> ProgressRing(progress, color, (IslandMetrics.RING_DP * scale).dp)
    }
}

@Composable
private fun ValueText(text: String, color: Color, scale: Float) {
    BasicText(
        text,
        style = TextStyle(
            color = color,
            fontSize = (13f * scale).sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun ActivityIcon(a: IslandActivity, size: Dp, preferApp: Boolean = false) {
    val ctx = LocalContext.current
    val art = remember(a.id, a.artVersion) { IslandPayloads.art(a.id) }
    val app = remember(a.pkg) { a.pkg?.let { IslandPayloads.appIcon(ctx, it) } }
    val pic = if (preferApp) app ?: art else art ?: app
    if (pic != null) {
        Image(pic, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        val c = accentOf(a)
        Box(
            Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            GlyphIcon(a.glyph, c, Modifier.size(size * 0.58f))
        }
    }
}

/** A person's picture for messages and calls, a rounded square for everything else. */
@Composable
private fun Avatar(a: IslandActivity, size: Dp) {
    val round = a.kind == IslandKind.MESSAGE || a.kind == IslandKind.CALL
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    val art = remember(a.id, a.artVersion) { IslandPayloads.art(a.id) }
    if (art != null) {
        Image(art, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    } else if (round) {
        val initial = a.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        Box(Modifier.size(size).clip(shape).background(accentOf(a)), contentAlignment = Alignment.Center) {
            BasicText(
                initial,
                style = TextStyle(color = Color.White, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.SemiBold),
            )
        }
    } else {
        ActivityIcon(a, size)
    }
}

/** The album art as a rounded square; the player's icon when the track has no art. */
@Composable
private fun MediaArt(a: IslandActivity, size: Dp) {
    val ctx = LocalContext.current
    val art = remember(a.id, a.artVersion) { IslandPayloads.art(a.id) }
    val app = remember(a.pkg) { a.pkg?.let { IslandPayloads.appIcon(ctx, it) } }
    val pic = art ?: app
    val shape = RoundedCornerShape(size * .22f)
    if (pic != null) {
        Image(pic, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    } else {
        val c = accentOf(a)
        Box(Modifier.size(size).clip(shape).background(c.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            GlyphIcon(a.glyph, c, Modifier.size(size * 0.5f))
        }
    }
}

@Composable
private fun Waveform(color: Color, active: Boolean, scale: Float) {
    val w = (IslandMetrics.WAVE_DP * scale).dp
    val h = (16f * scale).dp
    if (active) {
        val t by rememberInfiniteTransition(label = "wave").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "waveT",
        )
        Canvas(Modifier.size(w, h)) { drawBars(color) { i -> abs(sin((t + i * 0.23f) * 2f * PI.toFloat())) } }
    } else {
        Canvas(Modifier.size(w, h)) { drawBars(color) { 0.25f } }
    }
}

private fun DrawScope.drawBars(color: Color, level: (Int) -> Float) {
    val bars = 4
    val gap = size.width * 0.12f
    val bw = (size.width - gap * (bars - 1)) / bars
    for (i in 0 until bars) {
        val bh = size.height * (0.30f + 0.70f * level(i))
        drawRoundRect(
            color,
            topLeft = Offset(i * (bw + gap), (size.height - bh) / 2f),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(bw / 2f),
        )
    }
}

@Composable
private fun ProgressRing(progress: Float, color: Color, diameter: Dp) {
    Canvas(Modifier.size(diameter)) {
        val stroke = size.minDimension * 0.16f
        drawCircle(color.copy(alpha = 0.28f), radius = (size.minDimension - stroke) / 2f, style = Stroke(stroke))
        drawArc(
            color,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

// ---------------------------------------------------------------- cards

/** The row beside the camera. The hole sits [holeOffsetDp] from the middle of the card, [gapDp] wide. */
@Composable
private fun TopRow(
    widthDp: Float,
    holeOffsetDp: Float,
    gapDp: Float,
    heightDp: Float,
    inset: Dp,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val leftW = max(0f, widthDp / 2f + holeOffsetDp - gapDp / 2f)
    val rightW = max(0f, widthDp - leftW - gapDp)
    Row(Modifier.fillMaxWidth().height(heightDp.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(leftW.dp).fillMaxHeight().padding(start = inset), contentAlignment = Alignment.CenterStart) {
            left()
        }
        Spacer(Modifier.width(gapDp.dp))
        Box(Modifier.width(rightW.dp).fillMaxHeight().padding(end = inset), contentAlignment = Alignment.CenterEnd) {
            right()
        }
    }
}

@Composable
private fun Line(text: String, sizeSp: Float, weight: FontWeight, color: Color, heightDp: Float) {
    BasicText(
        text,
        Modifier.fillMaxWidth().height(heightDp.dp),
        style = TextStyle(color = color, fontSize = sizeSp.sp, fontWeight = weight),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BodyLines(text: String) {
    BasicText(
        text,
        Modifier.fillMaxWidth().height(IslandMetrics.BODY2_H_DP.dp),
        style = TextStyle(color = BodyColor, fontSize = 13.sp, lineHeight = 16.sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AlertContent(p: Presentation, layout: IslandLayout, scale: Float, tick: Tick, cb: IslandCallbacks) {
    val a = p.alert ?: return
    val rich = a.kind == IslandKind.MESSAGE || a.kind == IslandKind.NOTIFICATION
    val icon = (IslandMetrics.ICON_DP * scale).dp
    val style = IslandStyle.of(a)
    if (style.slim) {
        TopRow(p.widthDp, layout.centerShiftDp - p.centerShiftDp, layout.gapDp, layout.pillHeightDp, 10.dp,
            left = {
                if (style.label.isNotEmpty()) ValueText(style.label, Color.White, scale)
                else GlyphIcon(a.glyph, accentOf(a), Modifier.size(icon))
            },
            right = { TrailingValue(a, scale, tick) },
        )
    } else if (rich) {
        val inside = IslandPresenter.holeInsideCard(layout, p.widthDp)
        Column(Modifier.fillMaxSize()) {
            TopRow(
                p.widthDp, if (inside) layout.centerShiftDp else 0f, if (inside) layout.gapDp else 0f,
                layout.pillHeightDp, LocalCardRoom.current.side - 4.dp,
                left = { ActivityIcon(a, icon, preferApp = true) },
                right = {
                    BasicText(
                        a.subtitle,
                        style = TextStyle(color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Spacer(Modifier.height(LocalCardRoom.current.extra / 2))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = LocalCardRoom.current.side).height(IslandGeometry.richTextRowDp(a).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(a, IslandMetrics.RICH_ICON_DP.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Line(a.title, 16f, FontWeight.SemiBold, Color.White, IslandMetrics.TITLE_H_DP)
                    if (a.body.isNotBlank()) BodyLines(a.body)
                }
                if (a.reply) {
                    Spacer(Modifier.width(8.dp))
                    PressBox(
                        onClick = { cb.onStartReply(a) },
                        modifier = Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(Color(IslandColors.BLUE).copy(alpha = 0.9f)),
                    ) {
                        BasicText(
                            "Reply",
                            Modifier.padding(horizontal = 12.dp),
                            style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            TopRow(
                p.widthDp, 0f, layout.gapDp, layout.pillHeightDp, 16.dp,
                left = { ActivityIcon(a, icon) },
                right = { TrailingValue(a, scale, tick) },
            )
            Column(
                Modifier.fillMaxWidth().height(IslandPresenter.SYSTEM_ALERT_BODY_DP.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    a.title,
                    style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                if (a.subtitle.isNotBlank()) {
                    BasicText(a.subtitle, style = TextStyle(color = Muted, fontSize = 12.sp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ExpandedContent(
    p: Presentation,
    layout: IslandLayout,
    scale: Float,
    tick: Tick,
    cb: IslandCallbacks,
    autoReplyId: String? = null,
    onAutoReplyConsumed: () -> Unit = {},
) {
    val a = p.focused ?: return
    val inside = IslandPresenter.holeInsideCard(layout, p.widthDp)
    Column(Modifier.fillMaxSize()) {
        TopRow(
            p.widthDp, if (inside) layout.centerShiftDp else 0f, if (inside) layout.gapDp else 0f,
            layout.pillHeightDp, LocalCardRoom.current.side - 4.dp,
            left = { ActivityIcon(a, (IslandMetrics.ICON_DP * scale).dp) },
            right = { if (a.kind != IslandKind.TIMER && a.kind != IslandKind.ALARM) TrailingValue(a, scale, tick) },
        )
        // Added height is split above and below what the card shows.
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
            when (a.kind) {
                IslandKind.MEDIA -> MediaBody(a, tick, cb)
                IslandKind.TIMER, IslandKind.ALARM -> TimerBody(a, tick, cb)
                IslandKind.CALL -> CallBody(a, tick, cb)
                else -> RichBody(a, cb, autoReplyId == a.id, onAutoReplyConsumed)
            }
        }
        if (p.count > 1) DotsRow(p.count, p.focusIndex)
    }
}

@Composable
private fun DotsRow(count: Int, focus: Int) {
    val style = LocalIsland.current
    Row(
        Modifier.fillMaxWidth().height(IslandPresenter.DOTS_ROW_DP.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val selected = i == focus && style.islandTheme == IslandTheme.MATERIAL
            val w by animateDpAsState(if (selected) 14.dp else 5.dp, spring(.7f, 700f), label = "activity")
            Box(
                Modifier.padding(horizontal = 2.5.dp).size(w, 5.dp).clip(CircleShape)
                    .background(if (selected) style.tint() else if (i == focus) Color.White else Color(0x59FFFFFF)),
            )
        }
    }
}

@Composable
private fun MediaBody(a: IslandActivity, tick: Tick, cb: IslandCallbacks) {
    val m = a.media
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalCardRoom.current.side)) {
        Spacer(Modifier.height(IslandMetrics.BODY_TOP_DP.dp))
        Row(
            Modifier.fillMaxWidth().height(max(IslandMetrics.MEDIA_ART_DP, IslandMetrics.TITLE_H_DP + IslandMetrics.SUB_H_DP).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaArt(a, IslandMetrics.MEDIA_ART_DP.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Line(a.title, 16f, FontWeight.SemiBold, Color.White, IslandMetrics.TITLE_H_DP)
                Line(a.subtitle, 13f, FontWeight.Normal, Muted, IslandMetrics.SUB_H_DP)
            }
        }
        Spacer(Modifier.height(IslandMetrics.GAP_DP.dp))
        if (m != null && m.durationMs > 0L) SeekRow(a, m, tick, cb)
        if (a.actions.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().height(IslandMetrics.CONTROLS_H_DP.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                a.actions.forEach { act ->
                    val big = act.id == "toggle"
                    val style = LocalIsland.current
                    val tonal = big && (style.islandTheme == IslandTheme.MATERIAL || style.islandTheme == IslandTheme.ONEUI)
                    val shape = when {
                        tonal -> Modifier.size(56.dp, 40.dp).background(style.tint(), RoundedCornerShape(if (style.islandTheme == IslandTheme.ONEUI) 22.dp else 15.dp))
                        big && style.islandTheme == IslandTheme.FOCUS -> Modifier.size(42.dp).border(1.dp, style.tint(), RoundedCornerShape(10.dp))
                        else -> Modifier.size(44.dp)
                    }
                    PressBox({ cb.onAction(a.id, act.id) }, shape) {
                        GlyphIcon(act.glyph, if (tonal) Color.Black else Color.White, Modifier.size(if (big) 30.dp else 24.dp))
                    }
                }
                if (a.id == MediaLogic.ID) PressBox({ cb.onAction(a.id, "output") }, Modifier.size(40.dp)) {
                    GlyphIcon(Glyph.EARBUDS, BodyColor, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SeekRow(a: IslandActivity, m: MediaSpec, tick: Tick, cb: IslandCallbacks) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val fraction = drag ?: m.fractionAt(tick.elapsedMs) ?: 0f
    val position = (fraction * m.durationMs).toLong()
    val color = accentOf(a)
    val numbers = TextStyle(color = Muted, fontSize = 11.sp, fontFeatureSettings = "tnum")
    val phase = if (m.playing && drag == null) {
        val t by rememberInfiniteTransition(label = "seekWave").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "seekPhase",
        )
        t
    } else {
        null
    }
    Row(
        Modifier.fillMaxWidth().height(IslandMetrics.PROGRESS_H_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(IslandFormat.clock(position), Modifier.width(40.dp), style = numbers, maxLines = 1)
        Canvas(
            Modifier
                .weight(1f)
                .height(IslandMetrics.PROGRESS_H_DP.dp)
                .pointerInput(m.seekable, m.durationMs) {
                    if (!m.seekable) return@pointerInput
                    detectTapGestures { off ->
                        val f = (off.x / size.width).coerceIn(0f, 1f)
                        cb.onAction(a.id, "seek:" + (f * m.durationMs).toLong())
                    }
                }
                .pointerInput(m.seekable, m.durationMs) {
                    if (!m.seekable) return@pointerInput
                    detectDragGestures(
                        onDragStart = { off -> drag = (off.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            drag?.let { f -> cb.onAction(a.id, "seek:" + (f * m.durationMs).toLong()) }
                            drag = null
                        },
                        onDragCancel = { drag = null },
                        onDrag = { change, _ ->
                            change.consume()
                            drag = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                    )
                },
        ) {
            val h = 4.dp.toPx()
            val y = (size.height - h) / 2f
            drawRoundRect(
                Color(0x40FFFFFF), topLeft = Offset(0f, y), size = Size(size.width, h), cornerRadius = CornerRadius(h / 2f),
            )
            val end = max(h, size.width * fraction)
            if (phase == null) {
                drawRoundRect(color, topLeft = Offset(0f, y), size = Size(end, h), cornerRadius = CornerRadius(h / 2f))
            } else {
                val wave = Path()
                val length = 22.dp.toPx()
                val high = 2.6f.dp.toPx()
                val mid = size.height / 2f
                var x = h / 2f
                wave.moveTo(x, mid + high * sin((x / length - phase) * 2f * PI.toFloat()))
                while (x < end - h / 2f) {
                    x = min(x + 3f, end - h / 2f)
                    wave.lineTo(x, mid + high * sin((x / length - phase) * 2f * PI.toFloat()))
                }
                drawPath(wave, color, style = Stroke(h, cap = StrokeCap.Round))
                drawCircle(color, radius = h * 1.25f, center = Offset(end, mid))
            }
            if (drag != null) {
                drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(size.width * fraction, size.height / 2f))
            }
        }
        BasicText(
            "-" + IslandFormat.clock(m.durationMs - position),
            Modifier.width(44.dp),
            style = numbers.copy(textAlign = TextAlign.End),
            maxLines = 1,
        )
    }
}

@Composable
private fun TimerBody(a: IslandActivity, tick: Tick, cb: IslandCallbacks) {
    val clock = a.clock
    val color = accentOf(a)
    val big = if (clock != null) IslandFormat.clock(clock.valueMs(tick.wallMs)) else a.compactText.ifEmpty { a.title }
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalCardRoom.current.side)) {
        Spacer(Modifier.height(IslandMetrics.BODY_TOP_DP.dp))
        Row(
            Modifier.fillMaxWidth().height(IslandMetrics.TIME_ROW_H_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                a.actions.take(3).forEach { act -> ActionButton(act, 48.dp) { cb.onAction(a.id, act.id) } }
            }
            BasicText(
                a.title,
                Modifier.weight(1f).padding(horizontal = 10.dp),
                style = TextStyle(color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                big,
                style = TextStyle(color = color, fontSize = 38.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CallBody(a: IslandActivity, tick: Tick, cb: IslandCallbacks) {
    val clock = a.clock
    val status = if (clock != null) a.subtitle + " \u00b7 " + IslandFormat.clock(clock.valueMs(tick.wallMs)) else a.subtitle
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalCardRoom.current.side)) {
        Spacer(Modifier.height(IslandMetrics.BODY_TOP_DP.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(a, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Line(a.title, 17f, FontWeight.SemiBold, Color.White, IslandMetrics.TITLE_H_DP)
                Line(status, 13f, FontWeight.Normal, Muted, IslandMetrics.SUB_H_DP)
            }
        }
        if (a.actions.isNotEmpty()) {
            Spacer(Modifier.height(IslandMetrics.CALL_GAP_DP.dp))
            Row(
                Modifier.fillMaxWidth().height(IslandMetrics.ACTION_ROW_H_DP.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                a.actions.forEach { act -> TextPill(act, { cb.onAction(a.id, act.id) }, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RichBody(a: IslandActivity, cb: IslandCallbacks, autoReply: Boolean = false, onAutoReplyConsumed: () -> Unit = {}) {
    val rowH = IslandGeometry.richTextRowDp(a)
    val color = accentOf(a)
    val progress = a.progress
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalCardRoom.current.side)) {
        Spacer(Modifier.height(IslandMetrics.BODY_TOP_DP.dp))
        Row(Modifier.fillMaxWidth().height(rowH.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(a, IslandMetrics.RICH_ICON_DP.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Line(a.title, 16f, FontWeight.SemiBold, Color.White, IslandMetrics.TITLE_H_DP)
                if (a.subtitle.isNotBlank() && !IslandGeometry.subtitleOnTitleLine(a)) {
                    Line(a.subtitle, 13f, FontWeight.Normal, Muted, IslandMetrics.SUB_H_DP)
                }
                if (a.body.isNotBlank()) BodyLines(a.body)
            }
        }
        if (a.id == SystemEvents.TORCH_ID && progress != null) {
            BrightnessSlider(progress, color) { cb.onAction(a.id, "level:$it") }
        } else if (progress != null) {
            Box(Modifier.fillMaxWidth().height(IslandMetrics.BAR_H_DP.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    drawRoundRect(Color(0x40FFFFFF), size = Size(size.width, size.height), cornerRadius = CornerRadius(size.height / 2f))
                    drawRoundRect(
                        color,
                        size = Size(max(size.height, size.width * progress.coerceIn(0f, 1f)), size.height),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                }
            }
        }
        if (a.actions.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().height(IslandMetrics.ACTION_ROW_H_DP.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                a.actions.take(3).forEach { act -> ActionButton(act, 40.dp) { cb.onAction(a.id, act.id) } }
            }
        }
        if (a.reply) ReplyRows(a, cb, autoReply, onAutoReplyConsumed)
    }
}

@Composable
private fun BrightnessSlider(progress: Float, color: Color, onLevel: (Int) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val send by rememberUpdatedState(onLevel)
    fun change(fraction: Float) {
        val level = (fraction * 100).roundToInt().coerceIn(1, 100)
        if (drag != level / 100f) send(level)
        drag = level / 100f
    }
    val fraction = drag ?: progress
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics {
        contentDescription = "Flashlight brightness"
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, .01f..1f)
        setProgress { change(it); drag = null; true }
    }.pointerInput(Unit) {
        detectTapGestures { change(it.x / size.width); drag = null }
    }.pointerInput(Unit) {
        detectHorizontalDragGestures(onDragCancel = { drag = null }, onDragEnd = { drag = null }) { pos, _ ->
            pos.consume()
            change(pos.position.x / size.width)
        }
    }) {
        val h = 7.dp.toPx()
        val left = Offset(h / 2, center.y)
        val right = Offset(size.width - h / 2, center.y)
        drawLine(Soft, left, right, h, StrokeCap.Round)
        val thumb = Offset(left.x + fraction * (right.x - left.x), center.y)
        drawLine(color, left, thumb, h, StrokeCap.Round)
        drawCircle(Color.White, 7.dp.toPx(), thumb)
    }
}

private val QUICK_ANSWERS = listOf("\uD83D\uDC4D", "OK", "Thanks!", "On my way", "Call you later")

/** Answers that need no keyboard, and a field for the ones that do. */
@Composable
private fun ReplyRows(a: IslandActivity, cb: IslandCallbacks, autoStart: Boolean = false, onAutoStartConsumed: () -> Unit = {}) {
    var text by remember(a.id) { mutableStateOf("") }
    var typing by remember(a.id) { mutableStateOf(autoStart) }
    val focus = remember(a.id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val startTyping = {
        if (!typing) typing = true
        cb.onTyping(a.id, true)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    val stopTyping = {
        if (typing) {
            keyboard?.hide()
            typing = false
            cb.onTyping(a.id, false)
        }
    }
    val send = { answer: String ->
        if (answer.isNotBlank()) {
            val trimmed = answer.trim()
            text = ""
            if (typing) {
                keyboard?.hide()
                typing = false
                cb.onTyping(a.id, false)
            }
            cb.onReply(a.id, trimmed)
        }
    }
    DisposableEffect(a.id) { onDispose { if (typing) cb.onTyping(a.id, false) } }
    LaunchedEffect(a.id, autoStart) {
        if (autoStart) {
            typing = true
            cb.onTyping(a.id, true)
            onAutoStartConsumed()
        }
    }
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        // The window has to clear FLAG_NOT_FOCUSABLE before the field can take the keyboard.
        delay(80)
        runCatching { focus.requestFocus() }
        keyboard?.show()
        delay(160)
        if (typing) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }
    Column(Modifier.fillMaxWidth().height(IslandMetrics.REPLY_H_DP.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK_ANSWERS.forEach { answer -> TextPill(IslandAction(answer, Glyph.DOT, answer, text = true), { send(answer) }) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Soft)
                .pointerInput(a.id) { detectTapGestures { startTyping() } }
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (typing) {
                    BasicTextField(
                        text,
                        { text = it },
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .onFocusChanged { st -> if (st.isFocused && typing) keyboard?.show() }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                                    stopTyping()
                                    true
                                } else false
                            },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send(text) }),
                    )
                }
                if (text.isEmpty()) {
                    BasicText(
                        "Reply to ${a.title}",
                        Modifier.fillMaxWidth(),
                        style = TextStyle(color = Muted, fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (text.isNotBlank()) {
                PressBox({ send(text) }, Modifier.size(32.dp).clip(CircleShape).background(Color(IslandColors.BLUE))) {
                    GlyphIcon(Glyph.SEND, Color.White, Modifier.size(16.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- buttons

/** Scales down while pressed. The scale is the outer layer, so background and content shrink together. */
@Composable
private fun PressBox(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val click by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val expressive = LocalIsland.current.islandTheme == IslandTheme.MATERIAL
    val s by animateFloatAsState(if (pressed) 0.88f else 1f, if (expressive) spring(.62f, 880f) else tween(90), label = "press")
    Box(
        Modifier
            .graphicsLayer {
                scaleX = s
                scaleY = if (expressive) 1f + (1f - s) * .4f else s
            }
            .then(modifier)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { click() },
                )
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private fun fillFor(action: IslandAction): Color = when (action.style) {
    ActionStyle.POSITIVE -> Color(IslandColors.GREEN)
    ActionStyle.NEGATIVE -> Color(IslandColors.RED)
    ActionStyle.NORMAL -> Soft
}

/** A round glyph button, or a text pill for buttons that only have a label. */
@Composable
private fun ActionButton(action: IslandAction, size: Dp, onClick: () -> Unit) {
    if (action.text && action.glyph == Glyph.DOT) {
        TextPill(action, onClick)
    } else {
        PressBox(onClick, Modifier.size(size).clip(CircleShape).background(fillFor(action))) {
            GlyphIcon(action.glyph, Color.White, Modifier.size(size * 0.46f))
        }
    }
}

@Composable
private fun TextPill(action: IslandAction, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PressBox(onClick, modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(fillFor(action))) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (action.glyph != Glyph.DOT) GlyphIcon(action.glyph, Color.White, Modifier.size(18.dp))
            BasicText(
                action.label,
                style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
