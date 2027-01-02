package app.themelab.launcher.island

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Follows every active media session, so music and video from any app show on the island with artwork,
 * progress and controls. Needs notification access: Android only lists other apps' sessions for a
 * notification listener. All of it runs on the main thread, except decoding artwork from a URI.
 */
class MediaSource(private val context: Context, private val listener: ComponentName) :
    MediaSessionManager.OnActiveSessionsChangedListener, IslandHandler {

    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val tracked = LinkedHashMap<MediaSession.Token, Tracked>()
    private var chosen: MediaController? = null
    private var artKey = ""
    private var artVersion = 0
    private var accent = IslandColors.WHITE
    private val pkgArtKey = HashMap<String, String>()
    private val pkgArtVersion = HashMap<String, Int>()
    private val pkgAccent = HashMap<String, Int>()
    private var started = false
    private val reevaluate = Runnable { publish() }

    // Handler timers do not run while the phone sleeps, so a pause that ran out in the meantime is noticed when the screen comes on.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            publish()
        }
    }

    private inner class Tracked(val controller: MediaController) : MediaController.Callback() {
        var lastActive = 0L
        var stateSince = 0L
        private var lastState = -1
        private var wasPlaying = false

        fun begin() {
            controller.registerCallback(this, main)
            note(controller.playbackState)
        }

        fun end() {
            runCatching { controller.unregisterCallback(this) }
        }

        /** Remembers when this session last played, also at the moment it pauses, so the pause grace starts then. */
        fun note(state: PlaybackState?) {
            val code = state?.state ?: PlaybackState.STATE_NONE
            if (code != lastState) {
                lastState = code
                stateSince = SystemClock.elapsedRealtime()
            }
            val playing = MediaLogic.isPlaying(code)
            if (playing || wasPlaying) lastActive = SystemClock.elapsedRealtime()
            wasPlaying = playing
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            note(state)
            publish()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publish()
        }

        override fun onSessionDestroyed() {
            drop(controller.sessionToken, refreshNow = true)
        }
    }

    fun start() {
        if (started) return
        started = true
        IslandHub.addHandler(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            manager.addOnActiveSessionsChangedListener(this, listener, main)
            refresh(manager.getActiveSessions(listener))
        } catch (e: SecurityException) {
            IslandHub.log("music: no notification access yet")
        }
    }

    fun stop() {
        if (!started) return
        started = false
        IslandHub.removeHandler(this)
        runCatching { manager.removeOnActiveSessionsChangedListener(this) }
        runCatching { context.unregisterReceiver(screenReceiver) }
        tracked.values.forEach { it.end() }
        tracked.clear()
        main.removeCallbacks(reevaluate)
        chosen = null
        pkgArtKey.keys.forEach { IslandPayloads.setArt("media:$it", null) }
        pkgArtKey.clear()
        pkgArtVersion.clear()
        pkgAccent.clear()
        IslandHub.remove(MediaLogic.ID)
        IslandPayloads.setArt(MediaLogic.ID, null)
        IslandHub.setMediaSessions(emptyList())
        io.shutdown()
    }

    override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
        refresh(controllers.orEmpty())
    }

    private fun refresh(controllers: List<MediaController>) {
        val live = controllers.map { it.sessionToken }.toSet()
        tracked.keys.filter { it !in live }.forEach { drop(it, refreshNow = false) }
        for (c in controllers) {
            if (c.sessionToken !in tracked) tracked[c.sessionToken] = Tracked(c).also { it.begin() }
        }
        val livePkgs = controllers.map { it.packageName }.toSet()
        pkgArtKey.keys.filter { it !in livePkgs }.toList().forEach { stale ->
            pkgArtKey.remove(stale)
            pkgArtVersion.remove(stale)
            pkgAccent.remove(stale)
            IslandPayloads.setArt("media:$stale", null)
        }
        publish()
    }

    private fun drop(token: MediaSession.Token, refreshNow: Boolean) {
        val removed = tracked.remove(token)
        removed?.end()
        val pkg = removed?.controller?.packageName
        if (pkg != null && tracked.values.none { it.controller.packageName == pkg }) {
            pkgArtKey.remove(pkg)
            pkgArtVersion.remove(pkg)
            pkgAccent.remove(pkg)
            IslandPayloads.setArt("media:$pkg", null)
        }
        if (refreshNow) publish()
    }

    private fun label(pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun info(t: Tracked, now: Long): SessionInfo {
        val c = t.controller
        val md = c.metadata
        val st = c.playbackState
        val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val updated = st?.lastPositionUpdateTime?.takeIf { it > 0L } ?: now
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        return SessionInfo(
            pkg = c.packageName,
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = artist.orEmpty(),
            state = st?.state ?: PlaybackState.STATE_NONE,
            positionMs = (st?.position ?: 0L).coerceAtLeast(0L),
            durationMs = duration.coerceAtLeast(0L),
            speed = st?.playbackSpeed ?: 1f,
            updatedAt = updated,
            actions = st?.actions ?: 0L,
            lastActive = t.lastActive,
            appLabel = label(c.packageName),
            stateSince = t.stateSince,
        )
    }

    private fun publish() {
        main.removeCallbacks(reevaluate)
        val now = SystemClock.elapsedRealtime()
        val infos = tracked.values.map { it to info(it, now) }
        // Publish all active sessions (preferring playing, then most recently active per package) for linked widgets.
        val perPkg = infos
            .groupBy { it.second.pkg }
            .values
            .map { group ->
                val pair = group.firstOrNull { MediaLogic.isLive(it.second, now) }
                    ?: group.maxByOrNull { it.second.lastActive }
                    ?: group.first()
                val pkg = pair.second.pkg
                loadPkgArt(pair.first.controller, pair.second)
                MediaLogic.activity(pair.second, pkgArtVersion[pkg] ?: 0, pkgAccent[pkg] ?: IslandColors.WHITE).copy(id = "media:$pkg")
            }
        IslandHub.setMediaSessions(perPkg)

        val pick = MediaLogic.choose(infos.map { it.second }, now)
        if (pick == null) {
            chosen = null
            artKey = ""
            IslandPayloads.setArt(MediaLogic.ID, null)
            IslandHub.remove(MediaLogic.ID)
            return
        }
        val owner = infos.first { it.second === pick }.first
        chosen = owner.controller
        // A paused player, or one stuck in a passing state, leaves the island after a short while.
        MediaLogic.wakeInMs(pick, now)?.let { main.postDelayed(reevaluate, it + 500L) }
        loadArt(owner.controller, pick)
        IslandHub.post(MediaLogic.activity(pick, artVersion, accent))
    }

    private fun loadPkgArt(c: MediaController, s: SessionInfo) {
        val md = c.metadata ?: return
        val key = s.pkg + "|" + s.title + "|" + s.artist + "|" + md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI).orEmpty()
        if (key == pkgArtKey[s.pkg]) return
        pkgArtKey[s.pkg] = key
        val direct = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (direct != null) {
            applyPkgArt(s.pkg, direct)
            return
        }
        val uri = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        ).firstNotNullOfOrNull { md.getString(it) }
        if (uri == null) {
            applyPkgArt(s.pkg, null)
            return
        }
        runCatching {
            io.execute {
                val bmp = decode(uri)
                main.post { if (pkgArtKey[s.pkg] == key) applyPkgArt(s.pkg, bmp) }
            }
        }
    }

    private fun applyPkgArt(pkg: String, bmp: Bitmap?) {
        val small = bmp?.let { shrink(it) }
        IslandPayloads.setArt("media:$pkg", small)
        pkgAccent[pkg] = small?.let { accentOf(it) } ?: IslandColors.WHITE
        pkgArtVersion[pkg] = (pkgArtVersion[pkg] ?: 0) + 1
        publish()
    }

    private fun loadArt(c: MediaController, s: SessionInfo) {
        val md = c.metadata ?: return
        val key = s.pkg + "|" + s.title + "|" + s.artist + "|" + md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI).orEmpty()
        if (key == artKey) return
        artKey = key
        val direct = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (direct != null) {
            applyArt(direct)
            return
        }
        val uri = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        ).firstNotNullOfOrNull { md.getString(it) }
        if (uri == null) {
            applyArt(null)
            return
        }
        runCatching {
            io.execute {
                val bmp = decode(uri)
                main.post { if (artKey == key) applyArt(bmp) }
            }
        }
    }

    private fun applyArt(bmp: Bitmap?) {
        val small = bmp?.let { shrink(it) }
        IslandPayloads.setArt(MediaLogic.ID, small)
        accent = small?.let { accentOf(it) } ?: IslandColors.WHITE
        artVersion++
        publish()
    }

    private fun soft(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    private fun shrink(b: Bitmap): Bitmap? = runCatching {
        val s = soft(b)
        val k = 160f / max(s.width, s.height)
        if (k >= 1f) {
            s
        } else {
            Bitmap.createScaledBitmap(s, (s.width * k).toInt().coerceAtLeast(1), (s.height * k).toInt().coerceAtLeast(1), true)
        }
    }.getOrNull()

    private fun accentOf(b: Bitmap): Int = runCatching {
        val tiny = Bitmap.createScaledBitmap(soft(b), 16, 16, true)
        val px = IntArray(256)
        tiny.getPixels(px, 0, 16, 0, 0, 16, 16)
        MediaLogic.accentFromPixels(px)
    }.getOrDefault(IslandColors.WHITE)

    private fun decode(uri: String): Bitmap? = runCatching {
        val u = Uri.parse(uri)
        if (u.scheme != "content" && u.scheme != "file" && u.scheme != "android.resource") return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 640) sample *= 2
        val real = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, real) }
    }.getOrNull()

    private fun controllerFor(activityId: String): MediaController? {
        if (activityId == MediaLogic.ID) return chosen
        if (!activityId.startsWith("media:")) return null
        val pkg = activityId.removePrefix("media:")
        val matches = tracked.values.filter { it.controller.packageName == pkg }
        return matches.firstOrNull { MediaLogic.isPlaying(it.controller.playbackState?.state ?: PlaybackState.STATE_NONE) }?.controller
            ?: matches.maxByOrNull { it.lastActive }?.controller
    }

    override fun onAction(activityId: String, actionId: String): Boolean {
        val c = controllerFor(activityId) ?: return activityId == MediaLogic.ID || activityId.startsWith("media:")
        val t = c.transportControls
        when {
            actionId == "toggle" ->
                if (MediaLogic.isPlaying(c.playbackState?.state ?: PlaybackState.STATE_NONE)) t.pause() else t.play()
            actionId == "next" -> t.skipToNext()
            actionId == "prev" -> t.skipToPrevious()
            actionId.startsWith("seek:") -> actionId.removePrefix("seek:").toLongOrNull()?.let { t.seekTo(it) }
            else -> return false
        }
        return true
    }

    override fun onOpen(activity: IslandActivity): Boolean {
        val c = controllerFor(activity.id) ?: return false
        val pi = c.sessionActivity ?: return false
        return try {
            pi.send()
            true
        } catch (e: Exception) {
            false
        }
    }
}
