package app.dozeoff.ui.text

import app.dozeoff.core.Goal
import app.dozeoff.core.MINUTE
import app.dozeoff.core.Session
import app.dozeoff.ui.Samples
import app.dozeoff.ui.said
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TimesTest {
    private val zone = ZoneId.of("America/Lima")
    private fun at(hour: Int, minute: Int, second: Int = 0) = LocalDateTime.of(2026, 12, 29, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    @Test fun `writes the hour with the chosen clock`() {
        assertEquals("23:45", clock(23, 45, true).said())
        assertEquals("7:05", clock(7, 5, true).said())
        assertEquals("11:45 p. m.", clock(23, 45, false).said())
        assertEquals("12:00 a. m.", clock(0, 0, false).said())
        assertEquals("12:30 p. m.", clock(12, 30, false).said())
    }

    @Test fun `one o'clock is singular`() {
        assertEquals("a la 1:10", atClock(1, 10, true).said())
        assertEquals("a las 13:10", atClock(13, 10, true).said())
        assertEquals("a la 1:10 p. m.", atClock(13, 10, false).said())
        assertEquals("a las 0:10", atClock(0, 10, true).said())
    }

    @Test fun `writes and says durations`() {
        assertEquals("45 min", duration(45).said())
        assertEquals("1 h", duration(60).said())
        assertEquals("1 h 20 min", duration(80).said())
        assertEquals("1 hora y 1 minuto", spokenDuration(61).said())
        assertEquals("2 horas", spokenDuration(120).said())
        assertEquals("0 minutos", spokenDuration(0).said())
        assertEquals("30 s", seconds(30).said())
        assertEquals("2 min", seconds(120).said())
    }

    @Test fun `the countdown only reaches zero at the end`() {
        assertEquals("1:20:05", countdown(0, 80 * MINUTE + 5_000))
        assertEquals("44:59", countdown(0, 45 * MINUTE - 1_000))
        assertEquals("0:01", countdown(0, 1))
        assertEquals("0:00", countdown(10, 5))
    }

    @Test fun `minutes left are rounded up`() {
        assertEquals(1, minutesLeft(0, 30_000))
        assertEquals(45, minutesLeft(0, 45 * MINUTE))
        assertEquals(0, minutesLeft(5, 0))
    }

    @Test fun `changing the way of choosing keeps the end`() {
        val now = at(23, 0, 20)
        assertEquals(Goal.At(23, 45), Goal.After(45).asHour(now, zone))
        assertEquals(Goal.After(45), Goal.At(23, 45).asDuration(now, zone))
        assertEquals(Goal.At(0, 30), Goal.After(90).asHour(now, zone))
        assertEquals(Goal.After(480), Goal.At(7, 0).asDuration(now, zone))
        // The minute of now means tomorrow, and it still fits.
        assertEquals(Goal.After(Goal.MAX_MINUTES), Goal.At(23, 0).asDuration(now, zone))
    }

    @Test fun `places a moment in the ruler`() {
        val running = Session.Running(Samples.sleep, startedAt = 0, endAt = 100, warnAt = 80)
        assertEquals(0f, placeOf(-10, running))
        assertEquals(.25f, placeOf(25, running))
        assertEquals(1f, placeOf(500, running))
        assertEquals(1f, placeOf(5, running.copy(endAt = 0)))
    }

    @Test fun `the ladder is fine at first and coarse later`() {
        assertEquals(1, Ladder.up(0, 60))
        assertEquals(10, Ladder.up(5, 60))
        assertEquals(10, Ladder.up(7, 60))
        assertEquals(5, Ladder.down(7, 0))
        assertEquals(60, Ladder.up(60, 60))
        assertEquals(1, Ladder.down(1, 1))
        // Going up and coming down goes through the same values.
        var value = 0
        val up = buildList { while (value < 60) { value = Ladder.up(value, 60); add(value) } }
        val down = buildList { while (value > 0) { add(value); value = Ladder.down(value, 0) } }
        assertEquals(up, down.reversed())
    }

    @Test fun `waits exactly until the next second`() {
        assertEquals(1000, untilNextSecond(5_000))
        assertEquals(1, untilNextSecond(5_999))
    }
}
