package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSearchTest {

    private val labels = listOf("Camera", "Calculator", "Chrome", "Google Maps", "Maps Go", "Notes", "Clock")

    private fun filter(q: String) = AppSearch.filter(labels, q) { it }

    @Test
    fun sortedIgnoresCase() {
        assertEquals(
            listOf("apple", "Banana", "cherry"),
            AppSearch.sorted(listOf("cherry", "Banana", "apple")) { it },
        )
    }

    @Test
    fun blankQueryReturnsSameList() {
        assertEquals(labels, filter("   "))
    }

    @Test
    fun prefixMatchesKeepInputOrder() {
        assertEquals(listOf("Camera", "Calculator"), filter("ca"))
    }

    @Test
    fun queryIsTrimmedAndCaseInsensitive() {
        assertEquals(listOf("Camera", "Calculator"), filter("  CA "))
    }

    @Test
    fun labelPrefixBeatsWordPrefix() {
        // "Google Maps" starts with go; "Maps Go" only has a word starting with go.
        assertEquals(listOf("Google Maps", "Maps Go"), filter("go"))
    }

    @Test
    fun prefixBeatsEarlierWordMatch() {
        // Input order has Google Maps first, but "Maps Go" starts with maps.
        assertEquals(listOf("Maps Go", "Google Maps"), filter("maps"))
    }

    @Test
    fun containsIsLastResort() {
        assertEquals(listOf("Chrome"), filter("ro"))
    }

    @Test
    fun noMatchGivesEmptyList() {
        assertEquals(emptyList<String>(), filter("zzz"))
    }
}
