package app.themelab.launcher.logic

import app.themelab.launcher.data.Backup
import app.themelab.launcher.data.ScreenEvent
import app.themelab.launcher.system.ShizukuCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AppBooksTest {
    private val india = ZoneId.of("Asia/Kolkata")
    private fun ms(text: String, zone: ZoneId) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun aPauseForTodayEndsAtMidnightWhereTheUserIs() {
        assertEquals(ms("2026-12-23T00:00:00", india), PauseBook.endOfToday(ms("2026-12-22T09:30:00", india), india))
        assertEquals(ms("2026-12-23T00:00:00", india), PauseBook.endOfToday(ms("2026-12-22T00:00:00", india), india))
        // The day the clocks go forward is an hour shorter.
        val berlin = ZoneId.of("Europe/Berlin")
        val start = ms("2026-03-29T00:00:00", berlin)
        assertEquals(23 * 3_600_000L, PauseBook.endOfToday(start, berlin) - start)
    }

    @Test
    fun aPauseHoldsUntilItsEndAndIsForgottenAfter() {
        val book = PauseBook().pause(listOf("com.a", "com.b"), 1_000L)
        assertTrue(book.isPaused("com.a", 999L))
        assertFalse(book.isPaused("com.a", 1_000L))
        assertFalse(book.isPaused("com.c", 0L))
        assertEquals(1_000L, book.nextEnd(0L))
        assertNull(book.nextEnd(1_000L))
        assertEquals(setOf("com.b"), book.resume(listOf("com.a")).until.keys)
        assertEquals(PauseBook(), book.prune(1_000L))
    }

    @Test
    fun whatAndroidStillHoldsIsKnownUntilItIsReleased() {
        val book = PauseBook(mapOf("com.a" to 1_000L), setOf("com.a", "com.b"))
        assertEquals("b was resumed while Shizuku was off", setOf("com.b"), book.toRelease(500L))
        assertEquals(setOf("com.a", "com.b"), book.toRelease(1_000L))
        assertEquals("pruning must not forget it", setOf("com.a", "com.b"), book.prune(2_000L).suspended)
        assertEquals(book, PauseBook.decode(book.encode()))
        assertEquals(PauseBook(), PauseBook.decode("garbage"))
    }

    @Test
    fun oftenUsedAppsComeFirstAndFade() {
        val day = 24 * 3_600_000L
        var book = LaunchBook()
        repeat(4) { book = book.launched("old", 0L) }
        repeat(2) { book = book.launched("new", 20 * day) }
        assertEquals(listOf("old"), book.top(1, 0L) { true })
        assertEquals("four launches three weeks ago count less than two now", listOf("new", "old"), book.top(5, 21 * day) { true })
        assertEquals(listOf("old"), book.top(5, 21 * day) { it != "new" })
        assertEquals(book.entries.keys, LaunchBook.decode(book.encode()).entries.keys)
        assertEquals(LaunchBook(), LaunchBook.decode(""))
    }

    @Test
    fun theMenuShowsFixedShortcutsFirstAndKeepsRoomForLiveOnes() {
        val reddit = listOf("search", "popular", "inbox", "post").mapIndexed { i, id -> ShortcutRank(id, true, i) }
        assertEquals(listOf("search", "popular", "inbox", "post"), ShortcutRules.pick(reddit))
        val chat = List(4) { ShortcutRank("fixed$it", true, it) } + List(5) { ShortcutRank("chat$it", false, it) }
        assertEquals(listOf("fixed0", "fixed1", "fixed2", "chat0", "chat1"), ShortcutRules.pick(chat))
        assertEquals(5, ShortcutRules.pick(List(9) { ShortcutRank("c$it", false, 9 - it) }).size)
        assertEquals("c8", ShortcutRules.pick(List(9) { ShortcutRank("c$it", false, 9 - it) }).first())
        assertEquals(emptyList<String>(), ShortcutRules.pick(emptyList()))
    }

    @Test
    fun screenTimeCountsTheAppAndNotItsScreens() {
        fun on(at: Long, screen: String) = ScreenEvent(at, screen, true)
        fun off(at: Long, screen: String) = ScreenEvent(at, screen, false)
        // The list opens the post before it is paused itself: one visit from 10 to 40.
        assertEquals(30L, ScreenEvent.total(listOf(on(10, "list"), on(20, "post"), off(21, "list"), off(40, "post"), off(41, "post")), 100))
        assertEquals("still open", 35L, ScreenEvent.total(listOf(on(10, "a"), off(15, "a"), on(70, "a")), 100))
        assertEquals("closed after midnight without having been opened today", 0L, ScreenEvent.total(listOf(off(5, "a")), 100))
    }

    @Test
    fun onlyPackageNamesGetIntoACommand() {
        assertEquals(listOf("pm", "suspend", "--user", "0", "com.reddit.frontpage"), ShizukuCommands.suspend("com.reddit.frontpage"))
        assertEquals(listOf("pm", "unsuspend", "--user", "0", "a.b"), ShizukuCommands.unsuspend("a.b"))
        for (bad in listOf("", "reddit", "--all", "com.a; reboot", "com.a b", "com..a", "com.a/.B", "\$(id).x")) assertNull(bad, ShizukuCommands.suspend(bad))
    }

    @Test
    fun aBackupComesBackWithEmptyFramesForForeignWidgets() {
        val home = HomeState(items = listOf(HomeItem("w:5", ItemKind.APPWIDGET, "p/.W", 0, 0, 0, 2, 2, widgetId = 5), HomeItem("app:a", ItemKind.APP, "a", 0, 2, 0)))
        val back = Backup.unpack(Backup.pack(HomeCodec.encode(home), "themelab-island v1\nenabled=1\n"))!!
        assertEquals(home, back.home)
        assertTrue(back.island!!.startsWith("themelab-island v1"))
        assertEquals(listOf(0, 0), Backup.withLiveWidgets(home) { _, _ -> false }.items.map { it.widgetId })
        assertEquals(listOf(5, 0), Backup.withLiveWidgets(home) { id, p -> id == 5 && p == "p/.W" }.items.map { it.widgetId })
        assertNull(Backup.unpack("hello"))
    }

    @Test
    fun searchForgivesAccentsAndKnowsInitials() {
        val apps = listOf("Pok\u00e9mon GO", "Google Maps", "Gmail", "\u00c9cran")
        assertEquals(listOf("Pok\u00e9mon GO"), AppSearch.filter(apps, "pokemon") { it })
        assertEquals(listOf("Gmail", "Google Maps"), AppSearch.filter(apps, "gm") { it })
        assertEquals(listOf('E' to 0, 'G' to 1, 'P' to 3), AppSearch.letters(listOf("\u00c9cran", "Gmail", "Google Maps", "Pok\u00e9mon GO")) { it })
        assertEquals('#', AppSearch.letter("2048"))
    }
}
