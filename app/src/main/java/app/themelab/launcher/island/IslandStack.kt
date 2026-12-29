package app.themelab.launcher.island

data class CompactSlots(val left: IslandActivity?, val right: IslandActivity?, val overflow: Int)

/** Pure selection logic: which activities the island shows and where. */
object IslandStack {

    /** Whether the settings let this activity onto the island. */
    fun allowed(a: IslandActivity, s: IslandSettings): Boolean {
        if (a.pkg != null && a.pkg in s.blocked) return false
        if (a.id.startsWith(SystemEvents.AGENDA_PREFIX)) return s.showCalendar
        return when (a.kind) {
            IslandKind.TIMER, IslandKind.ALARM -> s.showTimers
            IslandKind.MESSAGE -> s.showMessages
            IslandKind.CALL -> s.showCalls
            IslandKind.MEDIA -> s.showMedia
            IslandKind.NAVIGATION, IslandKind.LIVE -> s.showLive
            IslandKind.NOTIFICATION -> if (a.id == NotifIndicator.ID) s.showIndicator else s.showOther
            IslandKind.ACTIVE -> s.showActive
            IslandKind.SYSTEM -> when {
                a.id == SystemEvents.RINGER_ID -> s.showRinger
                a.id == DeviceLogic.UNLOCK_ID -> s.showUnlock
                a.id == DeviceLogic.HOTSPOT_ID -> s.showConnections
                a.id == SystemEvents.CAMERA_ID || a.id == SystemEvents.MIC_ID -> s.showCamera
                a.id == SystemEvents.TORCH_ID -> s.showTorch
                a.id.startsWith(SystemEvents.MODE_PREFIX) -> s.showModes
                a.id.startsWith(SystemEvents.CONN_PREFIX) -> s.showConnections
                else -> true
            }
            IslandKind.DEVICE -> s.keepDevices
            IslandKind.CHARGING -> a.id != SystemEvents.CHARGING_ID || s.keepCharging
        }
    }

    /** Persistent activities, highest priority first, newest first within a priority. */
    fun ordered(all: List<IslandActivity>): List<IslandActivity> {
        val persistent = all.filter { it.transientMs == 0L }
        // A call uses the microphone, so a second "recording" activity beside it would only repeat it.
        val inCall = persistent.any { it.kind == IslandKind.CALL }
        return persistent.filterNot { inCall && it.id == SystemEvents.MIC_ID }
            .sortedWith(compareByDescending<IslandActivity> { it.kind.priority }.thenByDescending { it.postedAt })
    }

    /** The newest short-lived alert, if any. Alerts pre-empt the normal presentation. */
    fun alert(all: List<IslandActivity>): IslandActivity? =
        all.filter { it.transientMs > 0L }.maxByOrNull { it.postedAt }

    /** One activity uses both sides of the camera; two sit side by side; more show a count. */
    fun compact(ordered: List<IslandActivity>): CompactSlots = when (ordered.size) {
        0 -> CompactSlots(null, null, 0)
        1 -> CompactSlots(ordered[0], ordered[0], 0)
        else -> CompactSlots(ordered[0], ordered[1], ordered.size - 2)
    }

    /** A short-lived alert that is being expanded stays for a while as a normal activity, so its card can stay open. */
    fun promoted(a: IslandActivity, lifetimeMs: Long): IslandActivity =
        if (a.transientMs > 0L) a.copy(transientMs = 0L, lifetimeMs = lifetimeMs, autoExpand = false) else a

    /** The place of the activity that was in focus, after the list changed. */
    fun keepFocus(before: List<IslandActivity>, after: List<IslandActivity>, focus: Int): Int {
        val id = before.getOrNull(focus)?.id
        val index = after.indexOfFirst { it.id == id }
        return if (index >= 0) index else clampFocus(focus, after.size)
    }

    fun clampFocus(focus: Int, count: Int): Int = if (count <= 0) 0 else focus.coerceIn(0, count - 1)

    fun cycle(focus: Int, delta: Int, count: Int): Int =
        if (count <= 0) 0 else ((focus + delta) % count + count) % count
}
