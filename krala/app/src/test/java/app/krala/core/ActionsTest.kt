package app.krala.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ActionsTest {
    @Test
    fun reminders() {
        val text = "got it, i'll bug you. <remind at=\"2026-11-30 17:00\">call mom</remind>"
        val r = Actions.reminders(text)
        assertEquals(listOf(Actions.Reminder(LocalDateTime.of(2026, 11, 30, 17, 0), "call mom")), r)
        assertEquals("got it, i'll bug you.", Actions.strip(text))
        assertEquals(LocalDateTime.of(2026, 1, 2, 9, 5), Actions.reminders("<remind at='2026-01-02T9:05'>x</remind>").single().at)
    }

    @Test
    fun draws() {
        assertEquals(listOf("a red star over a dark city"), Actions.draws("here <draw>a red star over a dark city</draw>"))
        assertEquals("here", Actions.strip("here <draw>a red star"))
    }

    @Test
    fun streamingPartials() {
        assertEquals("ok", Actions.strip("ok <remind at=\"2026-11-30 17:00\">call m"))
        assertEquals("ok", Actions.strip("ok <rem"))
        assertEquals("ok", Actions.strip("ok <dr"))
        assertEquals("a < b", Actions.strip("a < b"))
    }

    @Test
    fun nowLine() {
        assertTrue(Actions.nowLine(LocalDateTime.of(2026, 11, 29, 18, 41)).startsWith("now: 2026-11-29 18:41, sunday"))
    }
}
