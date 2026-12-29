package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FocusSessionTest {
    @Test fun pauseAndResumePreserveTimeAndLockTheLength() {
        val running = FocusSession(5).toggle(10_000)
        assertEquals(310_000L, running.deadline)
        val paused = running.toggle(48_000)
        assertFalse(paused.running)
        assertEquals(262_000L, paused.remaining(1_000_000))
        assertEquals(paused, paused.next())
        assertEquals(262_000L, paused.toggle(2_000_000).remaining(2_000_000))
        assertEquals(0L, running.remaining(320_000))
        assertEquals(15, paused.reset().next().minutes)
        assertEquals(5, FocusSession(45).next().minutes)
    }

    @Test fun restartUsesTheBootCounterAndRejectsBadData() {
        assertEquals(19_000L, FocusSession.restore(25, 20_000, 0, true, 1000).remaining(1000))
        assertFalse(FocusSession.restore(25, 20_000, 0, false, 1000).active)
        assertFalse(FocusSession.restore(25, 20_000, 0, true, 20_000).active)
        assertEquals(2600L, FocusSession.restore(25, 0, 2600, false, 0).frozen)
        assertEquals(FocusSession(), FocusSession.restore(-2, Long.MAX_VALUE, -1, true, 0))
    }
}