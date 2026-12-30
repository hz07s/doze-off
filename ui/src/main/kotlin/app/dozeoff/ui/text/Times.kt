package app.dozeoff.ui.text

import app.dozeoff.core.Goal
import app.dozeoff.core.MINUTE
import app.dozeoff.core.Session
import app.dozeoff.ui.R
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** "23:45", or "11:45 p. m.". Without a zero in front, as in Daynotch. */
fun clock(hour: Int, minute: Int, h24: Boolean): Phrase {
    val minutes = minute.toString().padStart(2, '0')
    if (h24) return Phrase.Raw("$hour:$minutes")
    return phrase(if (hour < 12) R.string.clock_am else R.string.clock_pm, "${hour12(hour)}:$minutes")
}

fun hour12(hour: Int): Int = if (hour % 12 == 0) 12 else hour % 12

/** "a las 23:45", "a la 1:00". */
fun atClock(hour: Int, minute: Int, h24: Boolean): Phrase =
    phrase(if ((if (h24) hour else hour12(hour)) == 1) R.string.at_one else R.string.at_many, clock(hour, minute, h24))

fun clock(time: Long, zone: ZoneId, h24: Boolean): Phrase = Instant.ofEpochMilli(time).atZone(zone).let { clock(it.hour, it.minute, h24) }
fun atClock(time: Long, zone: ZoneId, h24: Boolean): Phrase = Instant.ofEpochMilli(time).atZone(zone).let { atClock(it.hour, it.minute, h24) }

/** "a las 7:00", "mañana a las 7:00". The day is only said when it is not today. */
fun onDay(time: Long, now: Long, zone: ZoneId, h24: Boolean): Phrase {
    fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val hour = atClock(time, zone, h24)
    return when (ChronoUnit.DAYS.between(day(now), day(time))) {
        1L -> phrase(R.string.tomorrow, hour)
        2L -> phrase(R.string.day_after_tomorrow, hour)
        else -> hour
    }
}

/** "45 min", "1 h", "1 h 20 min". */
fun duration(minutes: Int): Phrase {
    val (h, m) = minutes / 60 to minutes % 60
    return when {
        h == 0 -> phrase(R.string.duration_minutes, m)
        m == 0 -> phrase(R.string.duration_hours, h)
        else -> phrase(R.string.duration_both, h, m)
    }
}

/** The same for the screen reader: "1 hora y 20 minutos". */
fun spokenDuration(minutes: Int): Phrase {
    val (h, m) = minutes / 60 to minutes % 60
    val hours = Phrase.Many(R.plurals.spoken_hours, h)
    val rest = Phrase.Many(R.plurals.spoken_minutes, m)
    return when {
        h == 0 -> rest
        m == 0 -> hours
        else -> Phrase.Listed(listOf(hours, rest))
    }
}

/** Whole minutes left, never less than the real ones: with 30 seconds left it says 1. */
fun minutesLeft(now: Long, end: Long): Int = ((end - now).coerceAtLeast(0) + MINUTE - 1).div(MINUTE).toInt()

/** "1:20:05" or "44:59". It only shows zero when the time has come. */
fun countdown(now: Long, end: Long): String {
    val seconds = ((end - now).coerceAtLeast(0) + 999) / 1000
    val (h, m, s) = Triple(seconds / 3600, seconds / 60 % 60, seconds % 60)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}

/** Where a moment falls between the start and the end, from 0 to 1. */
fun placeOf(time: Long, running: Session.Running): Float =
    ((time - running.startedAt).toFloat() / (running.endAt - running.startedAt).coerceAtLeast(1)).coerceIn(0f, 1f)

/** The same end, said as an hour. */
fun Goal.asHour(now: Long, zone: ZoneId): Goal.At = when (this) {
    is Goal.At -> this
    is Goal.After -> Instant.ofEpochMilli(endFrom(now, zone)).atZone(zone).let { Goal.At(it.hour, it.minute) }
}

/** The same end, said as a time from now. */
fun Goal.asDuration(now: Long, zone: ZoneId): Goal.After = when (this) {
    is Goal.After -> this
    is Goal.At -> Goal.After(minutesLeft(now, endFrom(now, zone)).coerceIn(1, Goal.MAX_MINUTES))
}

/** The next value of a "less, value, more" control: fine at first, coarser later. */
object Ladder {
    private val STEPS = listOf(0, 1, 2, 3, 4, 5, 10, 15, 20, 25, 30, 40, 45, 50, 60, 75, 90, 120, 150, 180, 240, 300, 360, 480, 600, 720, 960, 1440)
    fun up(value: Int, max: Int): Int = (STEPS.firstOrNull { it > value } ?: max).coerceAtMost(max)
    fun down(value: Int, min: Int): Int = (STEPS.lastOrNull { it < value } ?: min).coerceAtLeast(min)
}

/** Milliseconds until the text of a countdown changes. */
fun untilNextSecond(now: Long): Long = 1000 - now.mod(1000L)
