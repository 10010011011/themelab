package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PanelsTest {
    @Test fun everyPageIsSeenBeforeAnyRepeatsAndNeverTwiceRunning() {
        val deck = PanelDeck(Random(3))
        var last = deck.current
        repeat(20) {
            val round = List(7) { deck.next(7) }
            assertEquals((0..6).toSet(), round.toSet())
            for (page in round) {
                assertNotEquals(last, page)
                last = page
            }
        }
    }

    @Test fun oneOrNoPageStaysPut() {
        val deck = PanelDeck(Random(1))
        assertEquals(0, deck.next(1))
        assertEquals(0, deck.next(0))
    }

    @Test fun onlyPicturesAreTakenFromAZip() {
        assertTrue(isPanelName("set/01_page.AVIF"))
        assertTrue(isPanelName("page.webp"))
        assertFalse(isPanelName("notes.txt"))
        assertFalse(isPanelName("__MACOSX/set/01_page.jpg"))
        assertFalse(isPanelName("set/.hidden.png"))
    }

    @Test fun unknownChoicesTakeTheDefaults() {
        assertEquals(PanelTrigger.RETURN, PanelTrigger.of(""))
        assertEquals(PanelFlip.PAGE, PanelFlip.of("spin"))
    }
}
