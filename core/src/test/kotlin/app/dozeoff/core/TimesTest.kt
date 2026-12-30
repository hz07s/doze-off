package app.dozeoff.core

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Hours of the clock: midnight, time zones and the days with 23 or 25 hours. */
class TimesTest {
    private val madrid = ZoneId.of("Europe/Madrid")

    private fun at(hour: Int, minute: Int, from: String, zone: ZoneId = LIMA) = Goal.At(hour, minute).endFrom(time(from, zone), zone)

    @Test fun `a while counts from now`() =
        assertEquals(time("2027-01-11T00:15"), Goal.After(45).endFrom(time("2027-01-10T23:30"), LIMA))

    @Test fun `a while has a minimum and a maximum`() {
        val now = time("2027-01-10T22:00")
        assertEquals(now + MINUTE, Goal.After(0).endFrom(now, LIMA))
        assertEquals(now + 24 * HOUR, Goal.After(Int.MAX_VALUE).endFrom(now, LIMA))
    }

    @Test fun `an hour still to come is today`() =
        assertEquals(time("2027-01-10T23:00"), at(23, 0, "2027-01-10T22:00"))

    @Test fun `an hour that passed is tomorrow`() =
        assertEquals(time("2027-01-11T01:30"), at(1, 30, "2027-01-10T22:00"))

    @Test fun `this very minute is tomorrow`() =
        assertEquals(time("2027-01-11T22:00"), at(22, 0, "2027-01-10T22:00"))

    @Test fun midnight() = assertEquals(time("2027-01-11T00:00"), at(0, 0, "2027-01-10T23:59:59"))

    @Test fun `new year`() = assertEquals(time("2027-01-01T00:10"), at(0, 10, "2026-12-31T23:50"))

    @Test fun `the hour is the one of the zone of the phone`() {
        val now = time("2027-01-10T22:00")
        assertEquals(HOUR, Goal.At(23, 0).endFrom(now, LIMA) - now)
        // 04:00 in Madrid.
        assertEquals(19 * HOUR, Goal.At(23, 0).endFrom(now, madrid) - now)
    }

    @Test fun `the night with 23 hours is shorter`() {
        // On 28 March 2027 the clock goes from 2:00 to 3:00.
        val now = time("2027-03-27T23:00", madrid)
        assertEquals(7 * HOUR, Goal.At(7, 0).endFrom(now, madrid) - now)
    }

    @Test fun `an hour that does not exist that night is still that night`() {
        val now = time("2027-03-28T01:00", madrid)
        assertEquals(90 * MINUTE, Goal.At(2, 30).endFrom(now, madrid) - now)
    }

    @Test fun `the night with 25 hours is longer`() {
        // On 31 October 2027 the clock goes from 3:00 back to 2:00.
        val now = time("2027-10-30T23:00", madrid)
        assertEquals(9 * HOUR, Goal.At(7, 0).endFrom(now, madrid) - now)
    }

    @Test fun `in the repeated hour, an hour still to come is not tomorrow`() {
        // 2:10 for the second time.
        val now = time("2027-10-31T02:10", madrid) + HOUR
        assertEquals(20 * MINUTE, Goal.At(2, 30).endFrom(now, madrid) - now)
    }

    @Test fun `when to put things back`() {
        val now = time("2027-01-10T23:00")
        assertNull(Restore.ByHand.timeFrom(now, LIMA))
        assertEquals(now + 30 * MINUTE, Restore.After(30).timeFrom(now, LIMA))
        assertEquals(now + MINUTE, Restore.After(0).timeFrom(now, LIMA))
        assertEquals(time("2027-01-11T07:00"), Restore.At(7, 0).timeFrom(now, LIMA))
    }

    @Test fun `travelling does not move a timer that is running`() {
        val night = Night()
        night.start(profile(), Goal.At(23, 0))
        val moved = Engine.next(night.session, Event.Tick, night.now + 30 * MINUTE, madrid).session as Session.Running
        assertEquals(time("2027-01-10T23:00"), moved.endAt)
    }
}
