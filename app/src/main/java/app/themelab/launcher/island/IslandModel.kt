package app.themelab.launcher.island

import java.util.Locale

enum class Glyph { BOLT, NOTE, TIMER, PHONE, BELL, PLAY, PAUSE, NEXT, PREV, STOP, DOT, MESSAGE, NAV, CLOSE, CHECK, PLUS, HANGUP,
    WIFI, BLUETOOTH, HEADPHONES, MIC, TORCH, MOON, PLANE, BATTERY, CALENDAR, SEND,
    BELL_OFF, VOLUME, EARBUDS, HOTSPOT, LOCK }

/** Higher priority wins the island. Calls beat everything. */
enum class IslandKind(val priority: Int) {
    CALL(70), ALARM(65), TIMER(60), NAVIGATION(55), LIVE(50), MEDIA(40), MESSAGE(35), NOTIFICATION(30), ACTIVE(25), SYSTEM(20), DEVICE(18), CHARGING(10)
}

enum class ActionStyle { NORMAL, POSITIVE, NEGATIVE }

data class IslandAction(
    val id: String,
    val glyph: Glyph,
    val label: String,
    val style: ActionStyle = ActionStyle.NORMAL,
    /** Draw the label as a text button instead of a round glyph button. */
    val text: Boolean = false,
)

/**
 * A clock the island draws by itself from the wall clock, so a running timer needs no update every second.
 * [baseMs] is the end of a count-down and the start of a count-up (System.currentTimeMillis()).
 */
data class ClockSpec(
    val baseMs: Long,
    val countDown: Boolean,
    val running: Boolean = true,
    /** Shown while the clock is stopped. */
    val frozenMs: Long = 0L,
) {
    fun valueMs(nowMs: Long): Long = when {
        !running -> frozenMs.coerceAtLeast(0L)
        countDown -> (baseMs - nowMs).coerceAtLeast(0L)
        else -> (nowMs - baseMs).coerceAtLeast(0L)
    }
}

/** Playback progress that the island advances by itself. [updatedAt] is SystemClock.elapsedRealtime(). */
data class MediaSpec(
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    val updatedAt: Long,
    /** The player accepts a jump to a position (PlaybackState.ACTION_SEEK_TO). */
    val seekable: Boolean = false,
) {
    fun positionAt(nowElapsed: Long): Long {
        val moved = if (playing) ((nowElapsed - updatedAt) * speed).toLong() else 0L
        val p = (positionMs + moved).coerceAtLeast(0L)
        return if (durationMs > 0L) p.coerceAtMost(durationMs) else p
    }

    fun fractionAt(nowElapsed: Long): Float? =
        if (durationMs > 0L) positionAt(nowElapsed).toFloat() / durationMs else null
}

data class IslandActivity(
    val id: String,
    val kind: IslandKind,
    val glyph: Glyph,
    val title: String,
    val subtitle: String = "",
    /** Longer text such as a message; the card shows up to two lines of it. */
    val body: String = "",
    /** Short text shown beside the camera in the compact state, for example 82%. */
    val compactText: String = "",
    val progress: Float? = null,
    val actions: List<IslandAction> = emptyList(),
    /** More than 0 makes this a short-lived alert (charging, a message) that dismisses itself. */
    val transientMs: Long = 0L,
    val postedAt: Long = 0L,
    val pkg: String? = null,
    val clock: ClockSpec? = null,
    val media: MediaSpec? = null,
    /** ARGB accent colour; 0 means the default for the kind. */
    val accent: Int = 0,
    /** Changes when the picture for this activity changes, so the overlay loads it again. */
    val artVersion: Int = 0,
    /** Opens the card when the activity first appears, for example an incoming call. */
    val autoExpand: Boolean = false,
    /** A persistent activity that removes itself after this long, used by previews. */
    val lifetimeMs: Long = 0L,
    /** The message can be answered from its open card. */
    val reply: Boolean = false,
)

enum class IslandMode { COLLAPSED, EXPANDED, HIDDEN }

enum class IslandTheme(val label: String, val radius: Int, val accent: Int) {
    DEFAULT("Default", 38, 0xFFA888FF.toInt()), MATERIAL("Material 3 Expressive", 28, 0xFFFFA6BD.toInt()),
    GLASS("Liquid Glass", 44, 0xFFB798FF.toInt()), ONEUI("One UI", 30, 0xFFFFB396.toInt()),
    FOCUS("Focus", 16, 0xFFFF6B61.toInt()), AURORA("Aurora", 36, 0xFF5DFFCE.toInt()),
}

/** Which side of the main pill a second activity's detached circle sits on. */
enum class Side { AUTO, LEFT, RIGHT }

data class IslandUiState(
    val activities: List<IslandActivity> = emptyList(),
    val mode: IslandMode = IslandMode.COLLAPSED,
    val focus: Int = 0,
)

enum class AnchorMode { AUTO, CENTER, LEFT, RIGHT }

/** The limits of the opened card's size, and ready-made sizes. */
object IslandCard {
    const val MIN_W = 260
    const val MAX_W = 600
    const val MAX_EXTRA_H = 160
    const val MIN_RADIUS = 8
    const val MAX_RADIUS = 60
    const val SIDE = 20
    const val MIN_SIDE = 8
    const val MAX_SIDE = 36

    /** Name and what it does to the settings. [screenDp] is the width of the screen. */
    fun presets(screenDp: Int): List<Pair<String, (IslandSettings) -> IslandSettings>> = listOf(
        "Standard" to { s -> s.copy(cardW = 0, cardExtraH = 0, cardRadius = 0, cardSide = SIDE) },
        "Roomy" to { s -> s.copy(cardW = 0, cardExtraH = 32, cardRadius = 0, cardSide = 24) },
        "Wide" to { s -> s.copy(cardW = (screenDp - 12).coerceIn(MIN_W, MAX_W), cardExtraH = 16, cardRadius = 40, cardSide = 24) },
        "Edge to edge" to { s -> s.copy(cardW = (screenDp - 8).coerceIn(MIN_W, MAX_W), cardExtraH = 40, cardRadius = 44, cardSide = 28) },
    )
}

data class IslandSettings(
    val enabled: Boolean = false,
    val idlePill: Boolean = false,
    val demo: Boolean = false,
    val haptics: Boolean = true,
    val anchor: AnchorMode = AnchorMode.AUTO,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    /** Extra clearance on each side of the camera hole, in dp. */
    val gap: Int = 4,
    val scale: Int = 100,
    /** Width of the pill at rest in dp, set in the editor. 0 means automatic. */
    val pillW: Int = 0,
    /** Height of the pill in dp, set in the editor. 0 means automatic. */
    val pillH: Int = 0,
    /** Use the camera rectangle exactly as Android reports it, without the correction for padded rectangles. */
    val rawCutout: Boolean = false,
    val showTimers: Boolean = true,
    val showMessages: Boolean = true,
    val showCalls: Boolean = true,
    val showMedia: Boolean = true,
    val showLive: Boolean = true,
    /** Ongoing downloads and uploads. Off by default: they run for long and would hold the island. */
    val showProgress: Boolean = false,
    /** A small marker on the island while ordinary notifications wait, instead of their text. */
    val showIndicator: Boolean = true,
    /** Every other notification, as a short peek with its text. Off by default. */
    val showOther: Boolean = false,
    /** Messages pop up as a short peek. Off: they only count in the marker. Priority apps always pop up. */
    val popMessages: Boolean = false,
    /** A quiet chip for an app that works in the background (an ongoing notification). It never pops up. */
    val showActive: Boolean = true,
    /** A short pop-up when Wi-Fi, Bluetooth audio or headphones connect. */
    val showConnections: Boolean = true,
    val keepDevices: Boolean = true,
    val keepCharging: Boolean = true,
    val showUnlock: Boolean = true,
    val showRinger: Boolean = true,
    val recentsTapHome: Boolean = true,
    /** Running activities and alerts use a long pill with their halves at its ends. */
    val wideLive: Boolean = true,
    val islandTheme: IslandTheme = IslandTheme.DEFAULT,
    /** Zero uses the activity's own colour. Status and warning colours are never overridden. */
    val islandAccent: Int = 0,
    val glassyIsland: Boolean = false,
    /** A quiet indicator while a camera or the microphone is in use. */
    val showCamera: Boolean = true,
    /** The flashlight while it is on, with a button to turn it off. */
    val showTorch: Boolean = true,
    /** Do Not Disturb, battery saver and aeroplane mode for as long as they are on. */
    val showModes: Boolean = true,
    /** How long a short pop-up (a connection, a ringer change, low battery) stays. */
    val alertMs: Int = 3500,
    /** Which side of the main pill a second activity's detached circle sits on. */
    val bubbleSide: Side = Side.AUTO,
    /** Album art in the compact pill for music and video. */
    val mediaArt: Boolean = true,
    /** A count-down to the next calendar event. */
    val showCalendar: Boolean = true,
    /** Answer messages from the open card. */
    val reply: Boolean = true,
    /** Hide Android's duplicate floating heads-up notification pop-up while the island is active. */
    val suppressHeadsUp: Boolean = true,
    /** Stay away while an app hides the status bar (games, videos). */
    val hideFullscreen: Boolean = true,
    /** Date and battery level on the pill at rest. */
    val idleInfo: Boolean = false,
    /** Width of the opened card in dp. 0 means automatic. */
    val cardW: Int = 0,
    /** Room added to the height of the opened card, in dp. */
    val cardExtraH: Int = 0,
    /** Corner radius of the opened card in dp. 0 means the theme decides. */
    val cardRadius: Int = 0,
    /** Space between the sides of the opened card and what is in it, in dp. */
    val cardSide: Int = IslandCard.SIDE,
    /** Apps that never show on the island. */
    val blocked: Set<String> = emptySet(),
    /** Priority apps: they pop up whatever their importance, and their ongoing notifications become live activities. */
    val liveApps: Set<String> = emptySet(),
    /** Silent apps never pop up; they only count in the marker and show as quiet chips. */
    val silentApps: Set<String> = emptySet(),
)

object IslandFormat {
    /** 4:05, or 1:02:03 from one hour on. Digits are always ASCII. */
    fun clock(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000L
        val h = total / 3600L
        val m = total % 3600L / 60L
        val s = total % 60L
        return if (h > 0L) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    /** Characters to reserve for a clock, so the pill keeps its width while the clock ticks. */
    fun clockChars(ms: Long): Int = if (ms >= 3_600_000L) 7 else 5

    private val CLOCK_TEXT = Regex("(?<!\\d)(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?!\\d)")

    /** Reads 3:12 or 1:02:03 out of a text, in milliseconds; null when the text holds no clock. */
    fun parseClock(text: String): Long? {
        val m = CLOCK_TEXT.find(text) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLong()
        val sec = m.groupValues[3].toLong()
        if (sec >= 60L || (h > 0L && min >= 60L)) return null
        return ((h * 60L + min) * 60L + sec) * 1000L
    }
}
