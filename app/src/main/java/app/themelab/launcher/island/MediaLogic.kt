package app.themelab.launcher.island

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One media session, as plain values (PlaybackState and MediaMetadata copied out). */
data class SessionInfo(
    val pkg: String,
    val title: String,
    val artist: String,
    /** PlaybackState.STATE_*: 2 paused, 3 playing, 6 buffering and so on. */
    val state: Int,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    /** SystemClock.elapsedRealtime() when positionMs was true. */
    val updatedAt: Long,
    /** PlaybackState.getActions() bit mask. */
    val actions: Long,
    /** SystemClock.elapsedRealtime() when the session last played. */
    val lastActive: Long,
    val appLabel: String = "",
    /** SystemClock.elapsedRealtime() when the state last changed; 0 when unknown. */
    val stateSince: Long = 0L,
)

object MediaLogic {
    /** A paused player stays on the island this long, then leaves it. */
    const val PAUSED_GRACE_MS = 45_000L
    const val ID = "media"

    /** Buffering, skipping and the like pass in seconds; one that lasts this long belongs to a player that died in the middle of it. */
    const val TRANSIENT_STATE_MS = 30_000L

    private const val STATE_PAUSED = 2
    private const val STATE_PLAYING = 3
    private const val ACTION_PREVIOUS = 16L
    private const val ACTION_NEXT = 32L
    private const val ACTION_SEEK_TO = 256L

    /** Playing, fast-forwarding, rewinding, buffering to play, or skipping. */
    fun isPlaying(state: Int): Boolean = state == 3 || state == 4 || state == 5 || state == 6 || state in 9..11

    /** Really playing: the playing state, or a passing state (buffering, skipping) that began recently. */
    fun isLive(s: SessionInfo, nowElapsed: Long): Boolean =
        isPlaying(s.state) && (s.state == STATE_PLAYING || s.stateSince <= 0L || nowElapsed - s.stateSince <= TRANSIENT_STATE_MS)

    /** When the choice must be made again although nothing has happened: a pause grace or a passing state running out. Null for a player that plays. */
    fun wakeInMs(s: SessionInfo, nowElapsed: Long, graceMs: Long = PAUSED_GRACE_MS): Long? = when {
        s.state == STATE_PLAYING -> null
        isPlaying(s.state) -> if (s.stateSince <= 0L) null else (TRANSIENT_STATE_MS - (nowElapsed - s.stateSince)).coerceAtLeast(0L)
        else -> (graceMs - (nowElapsed - s.lastActive)).coerceAtLeast(0L)
    }

    /** The session the island shows: the one that played last; a paused one only for a short while. */
    fun choose(sessions: List<SessionInfo>, nowElapsed: Long, graceMs: Long = PAUSED_GRACE_MS): SessionInfo? {
        sessions.filter { isLive(it, nowElapsed) }.maxByOrNull { it.lastActive }?.let { return it }
        return sessions
            .filter { it.state == STATE_PAUSED && nowElapsed - it.lastActive <= graceMs }
            .maxByOrNull { it.lastActive }
    }

    /** Previous and next only when the player supports them; play or pause always. */
    fun controls(actions: Long, playing: Boolean): List<IslandAction> {
        val list = ArrayList<IslandAction>()
        if (actions and ACTION_PREVIOUS != 0L) list += IslandAction("prev", Glyph.PREV, "Previous")
        list += IslandAction("toggle", if (playing) Glyph.PAUSE else Glyph.PLAY, if (playing) "Pause" else "Play")
        if (actions and ACTION_NEXT != 0L) list += IslandAction("next", Glyph.NEXT, "Next")
        return list
    }

    fun activity(s: SessionInfo, artVersion: Int, accent: Int): IslandActivity {
        val playing = isPlaying(s.state)
        return IslandActivity(
            id = ID, kind = IslandKind.MEDIA, glyph = Glyph.NOTE,
            title = s.title.ifBlank { s.appLabel.ifBlank { "Now playing" } },
            subtitle = s.artist.ifBlank { s.appLabel },
            media = MediaSpec(playing, s.positionMs, s.durationMs, s.speed, s.updatedAt, seekable = s.actions and ACTION_SEEK_TO != 0L),
            actions = controls(s.actions, playing), pkg = s.pkg, accent = accent, artVersion = artVersion,
        )
    }

    /** A vivid colour taken from artwork pixels (ARGB), lifted to full brightness; white for grey or empty art. */
    fun accentFromPixels(px: IntArray): Int {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var total = 0.0
        for (c in px) {
            val cr = (c shr 16) and 255
            val cg = (c shr 8) and 255
            val cb = c and 255
            val hi = max(cr, max(cg, cb))
            val lo = min(cr, min(cg, cb))
            val sat = if (hi == 0) 0.0 else (hi - lo).toDouble() / hi
            val w = sat * sat * (hi / 255.0) + 0.001
            r += cr * w
            g += cg * w
            b += cb * w
            total += w
        }
        if (px.isEmpty() || total <= 0.0) return IslandColors.WHITE
        val ar = r / total
        val ag = g / total
        val ab = b / total
        val hi = max(ar, max(ag, ab))
        val lo = min(ar, min(ag, ab))
        if (hi < 1.0 || (hi - lo) / hi < 0.18) return IslandColors.WHITE
        val k = 255.0 / hi
        return 0xFF000000.toInt() or ((ar * k).roundToInt() shl 16) or ((ag * k).roundToInt() shl 8) or (ab * k).roundToInt()
    }
}
