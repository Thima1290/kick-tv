package app.kicktv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class FormatTest {

    @Test
    fun `relogio do player`() {
        assertEquals("1:05", formatClock(65_000))
        assertEquals("1:02:05", formatClock(3_725_000))
        assertEquals("0:00", formatClock(-5))
    }

    @Test
    fun `duracao e data dos videos`() {
        assertEquals("7h35", formatDuration(27_350))
        assertEquals("45 min", formatDuration(2_700))
        assertEquals("12/12 19:03", formatDate("2026-12-12T22:03:20Z", TimeZone.getTimeZone("America/Sao_Paulo")))
        assertNull(formatDate("ontem"))
        assertNull(formatDate(null))
    }
}
