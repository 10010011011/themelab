package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HabitLogicTest {
    @Test fun streakAndPersistenceWork() {
        val today = LocalDate.of(2027, 1, 2)
        var h = Habit("1", "Read")
        h = HabitLogic.toggle(h, today.minusDays(2))
        h = HabitLogic.toggle(h, today.minusDays(1))
        assertEquals(2, HabitLogic.streak(h, today))
        h = HabitLogic.toggle(h, today)
        assertEquals(3, HabitLogic.streak(h, today))
        val decoded = HabitLogic.decode(HabitLogic.encode(listOf(h)))!!.single()
        assertEquals(h, decoded)
    }
}

class SandboxModelTest {
    @Test fun policyIsolatesLocalSchemesAndRespectsWebToggle() {
        assertFalse(SandboxPolicy.allowNavigation("file:///etc/passwd", allowWeb = true))
        assertFalse(SandboxPolicy.allowNavigation("content://com.android.contacts", allowWeb = true))
        assertFalse(SandboxPolicy.allowNavigation("intent://scan/#Intent;end", allowWeb = true))
        assertTrue(SandboxPolicy.allowNavigation("https://example.com", allowWeb = true))
        assertFalse(SandboxPolicy.allowNavigation("https://example.com", allowWeb = false))
        assertTrue(SandboxPolicy.allowResource("data:image/png;base64,abc", allowWeb = false))
        assertFalse(SandboxPolicy.allowResource("https://cdn.example.com/a.js", allowWeb = false))
        val doc = SandboxPolicy.wrapDocument("<p>hi</p>", allowWeb = false)
        assertTrue(doc.contains("connect-src 'none'"))
        val saved = mapOf("w:sandbox" to SandboxData("w:sandbox", "Fire", "<h1>ok</h1>", allowWeb = false, paused = true))
        assertEquals(saved, SandboxCodec.decode(SandboxCodec.encode(saved)))
        assertFalse(SandboxData("w:new").allowWeb)
        val huge = "a".repeat(SandboxPolicy.MAX_HTML_BYTES + 10_000)
        assertEquals(SandboxPolicy.MAX_HTML_BYTES, SandboxCodec.clampHtml(huge).encodeToByteArray().size)
    }
}
