package app.themelab.launcher.island

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState

private const val TAG = "ThemeLabIsland"

/** Pure rules for hiding Android's duplicate heads-up pop-up while Dynamic Island shows notifications. */
object HeadsUpLogic {
    const val SETTING = "heads_up_notifications_enabled"

    fun wantSuppressed(
        islandEnabled: Boolean,
        suppressHeadsUp: Boolean,
        listenerConnected: Boolean,
        fullscreen: Boolean,
    ): Boolean = islandEnabled && suppressHeadsUp && listenerConnected && !fullscreen

    /**
     * Returns `(valueToWriteOrNull, nextWeDisabled)`.
     * Never overrides heads-up if the user already had it turned off before ThemeLab touched it.
     */
    fun nextState(currentGlobal: Int, weDisabled: Boolean, wantSuppress: Boolean): Pair<Int?, Boolean> =
        if (wantSuppress) {
            when {
                currentGlobal != 0 -> 0 to true
                weDisabled -> null to true
                else -> null to false
            }
        } else {
            if (weDisabled) 1 to false else null to false
        }
}

/**
 * Toggles Android's global `heads_up_notifications_enabled` setting while the island is active, keeping
 * notifications in the shade and status bar with sound/vibration intact. Works permanently once
 * `WRITE_SECURE_SETTINGS` is granted (via Shizuku or adb), or on the fly while Shizuku is ready.
 */
object HeadsUpGuard {
    private const val PREFS = "island_heads_up"
    private const val KEY_OWNED = "we_disabled"

    @Volatile
    private var lastDesired: Boolean? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun canWriteDirectly(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun canControl(context: Context): Boolean =
        canWriteDirectly(context) || ShizukuBridge.state.value == ShizukuState.READY

    fun sync(
        context: Context,
        islandEnabled: Boolean,
        suppressHeadsUp: Boolean,
        listenerConnected: Boolean,
        fullscreen: Boolean,
    ) {
        val want = HeadsUpLogic.wantSuppressed(islandEnabled, suppressHeadsUp, listenerConnected, fullscreen)
        if (!canControl(context)) {
            lastDesired = null
            return
        }
        val app = context.applicationContext
        val p = prefs(app)
        val owned = p.getBoolean(KEY_OWNED, false)
        // Skip duplicate work when the requested state already matches what we last applied.
        if (lastDesired == want && ((want && owned) || (!want && !owned))) return
        val current = runCatching { Settings.Global.getInt(app.contentResolver, HeadsUpLogic.SETTING, 1) }.getOrDefault(1)
        val (write, nextOwned) = HeadsUpLogic.nextState(current, owned, want)
        if (write == null) {
            if (nextOwned != owned) p.edit().putBoolean(KEY_OWNED, nextOwned).apply()
            lastDesired = want
            return
        }
        if (canWriteDirectly(app)) {
            val ok = runCatching { Settings.Global.putInt(app.contentResolver, HeadsUpLogic.SETTING, write) }
                .onFailure { Log.w(TAG, "heads_up update failed", it) }
                .getOrDefault(false)
            if (ok) {
                p.edit().putBoolean(KEY_OWNED, nextOwned).apply()
                lastDesired = want
                IslandHub.log(if (write == 0) "system pop-ups hidden while island is on" else "system pop-ups restored")
            }
        } else if (ShizukuBridge.state.value == ShizukuState.READY) {
            // Set optimistically before async subprocess completes so rapid recomputes don't spam Shizuku.
            lastDesired = want
            ShizukuBridge.async(ShizukuCommands.setHeadsUp(write != 0)) { res ->
                if (res.code == 0) {
                    p.edit().putBoolean(KEY_OWNED, nextOwned).apply()
                    IslandHub.log(if (write == 0) "system pop-ups hidden while island is on" else "system pop-ups restored")
                } else {
                    lastDesired = null
                    Log.w(TAG, "Shizuku heads_up update failed: ${res.out}")
                }
            }
        }
    }

    /** Restores Android's floating pop-up notifications if ThemeLab turned them off. */
    fun restore(context: Context) {
        val app = context.applicationContext
        val p = prefs(app)
        if (!p.getBoolean(KEY_OWNED, false)) {
            lastDesired = false
            return
        }
        if (canWriteDirectly(app)) {
            val ok = runCatching { Settings.Global.putInt(app.contentResolver, HeadsUpLogic.SETTING, 1) }.getOrDefault(false)
            if (ok) {
                p.edit().putBoolean(KEY_OWNED, false).apply()
                lastDesired = false
                IslandHub.log("system pop-ups restored")
            }
        } else if (ShizukuBridge.state.value == ShizukuState.READY) {
            lastDesired = false
            ShizukuBridge.async(ShizukuCommands.setHeadsUp(true)) { res ->
                if (res.code == 0) {
                    p.edit().putBoolean(KEY_OWNED, false).apply()
                    IslandHub.log("system pop-ups restored")
                }
            }
        }
    }
}
