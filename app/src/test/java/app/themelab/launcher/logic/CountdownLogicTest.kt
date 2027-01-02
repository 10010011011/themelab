package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownLogicTest {
    @Test fun startPauseResumeAndFinishSurviveReload() {
        val idle = CountdownLogic.setDuration(CountdownState(label = "Tea"), 3 * 60_000L)
        val running = CountdownLogic.startOrPause(idle, 1_000L)
        val reloaded = CountdownLogic.decode(CountdownLogic.encode(running))!!
        assertEquals("Tea", reloaded.label)
        assertEquals(120_000L, reloaded.remaining(61_000L))
        assertFalse(reloaded.finished(61_000L))
        val paused = CountdownLogic.startOrPause(reloaded, 61_000L)
        assertEquals(120_000L, paused.remaining(500_000L))
        val resumed = CountdownLogic.startOrPause(paused, 500_000L)
        assertTrue(resumed.finished(620_000L))
        assertEquals(0L, resumed.remaining(650_000L))
        assertEquals("03:00", CountdownLogic.format(CountdownLogic.reset(resumed).remaining(650_000L)))
    }
}
