package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.*
import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Thousands of nights with a person who changes their mind, a phone that fails and a brand that kills the app, checking
 * what can never happen. A failure prints its seed: run it again alone with the environment variable NIGHT_SEED.
 * NIGHT_COUNT changes how many nights are tried.
 */
class RandomNightsTest {
    @Test fun `whatever happens, the promises are kept`() {
        val only = System.getenv("NIGHT_SEED")?.toLong()
        val nights = System.getenv("NIGHT_COUNT")?.toLong() ?: NIGHTS
        val seen = mutableMapOf<String, Int>()
        for (seed in only?.let { it..it } ?: (1L..nights)) {
            val night = RandomNight(Random(seed))
            try {
                night.live()
            } catch (error: Throwable) {
                throw AssertionError("NIGHT_SEED=$seed: ${error.message}\n${night.diary.joinToString("\n")}", error)
            }
            night.seen.forEach { seen.merge(it, 1, Int::plus) }
        }
        println("Nights with each situation: ${seen.toSortedMap()}")
        // A test that never gets to the difficult part would always pass.
        if (only == null) SITUATIONS.forEach { assertTrue("$it almost never happens: ${seen[it]}", (seen[it] ?: 0) >= nights / 100) }
    }

    private companion object {
        const val NIGHTS = 5_000L
        val SITUATIONS = listOf(
            "Running", "Executing", "Finished", "Missed", "interrupted", "pending", "asking", "fading", "extended while asking",
            "failed restore", "restored while running", "order lost", "cut short", "cannot ask",
        )
    }
}

private class RandomNight(private val random: Random) {
    private val night = Night(zone = java.time.ZoneId.of(if (random.nextBoolean()) "America/Lima" else "Europe/Madrid"), start = "2027-03-27T21:00")
    private val phone = night.phone
    val diary = mutableListOf<String>()
    val seen = mutableSetOf<String>()

    /** What the person wants in each setting: the only truth to go back to. */
    private val wanted: MutableMap<DeviceSetting, Int>

    // About the timer that is running.
    private var askedAt: Long? = null
    private var forced = false
    private var began = 0
    private var executions = 0
    private var deaths = 0

    init {
        phone.lowest[VOLUME_ALARM] = 1
        night.knowsLowest = true
        phone[WIFI] = random.nextInt(2)
        phone[DND] = listOf(1, 2).random(random)
        wanted = phone.values.toMutableMap()
        night.watch = ::check
    }

    fun live() {
        repeat(random.nextInt(5, 40)) { step() }
        settleDown()
    }

    private fun note(what: String) {
        diary += "${java.time.Instant.ofEpochMilli(night.now)} $what"
    }

    private fun record(event: Event, session: Session) {
        seen += session::class.simpleName!!
        if (session is Session.Finished && session.interrupted) seen += "interrupted"
        if (event is Event.Restored && session is Session.Finished && session.canRestore) seen += "failed restore"
        if (event is Event.Restored && session is Session.Running) seen += "restored while running"
        if (session is Session.Missed && session.cause == MissedCause.CANNOT_ASK) seen += "cannot ask"
        if (deaths > 0) seen += "order lost"
        if (session !is Session.Running) return
        if (session.pending != null) seen += "pending"
        if (session.asking) seen += "asking"
        if (session.mediaVolume != null) seen += "fading"
        if (event is Event.Extend && askedAt != null) seen += "extended while asking"
    }

    private fun check(event: Event, next: Next) {
        note("$event -> ${next.session::class.simpleName} ${next.effects.map { it::class.simpleName }}")
        record(event, next.session)
        when (event) {
            is Event.Start -> if (next.session is Session.Running) {
                askedAt = null
                forced = false
                began = 0
                executions = 0
                deaths = 0
            }
            is Event.Extend, is Event.MoveEnd -> {
                askedAt = null
                forced = false
                if (next.effects.any { it is Effect.Abort }) {
                    seen += "cut short"
                    began = 0
                    executions = 0
                }
            }
            Event.FinishNow -> forced = true
            is Event.Began -> if (next.session is Session.Executing) began += 1
            else -> Unit
        }
        for (effect in next.effects) when (effect) {
            is Effect.Ask -> askedAt = night.now
            is Effect.Execute -> {
                executions += 1
                assertTrue("acts more than an hour late", night.now - effect.running.endAt < HOUR)
                if (effect.running.profile.warning.leadMinutes > 0 && !forced) {
                    val since = askedAt
                    assertTrue("acts without asking", since != null)
                    assertTrue("the question was from long ago", night.now - effect.running.endAt < MINUTE)
                    assertTrue("asked only ${night.now - since!!} ms before", night.now - since >= 30 * SECOND)
                }
            }
            else -> Unit
        }
        assertTrue("began twice", began <= 1)
        assertTrue("orders to act twice", executions <= 1 + deaths)
        assertEquals(next.session, json.decodeFromString<Session>(json.encodeToString(next.session)))
    }

    private fun step() {
        when (random.nextInt(26)) {
            in 0..3 -> night.start(profile(), goal())
            in 4..5 -> night.send(Event.Extend(random.nextInt(-2, 40)))
            6 -> night.send(Event.MoveEnd(goal()))
            7 -> night.send(Event.Cancel)
            8 -> night.send(Event.FinishNow)
            9 -> night.send(Event.RestoreNow)
            10 -> dismiss()
            11 -> night.send(Event.Tick)
            in 12..13 -> changeSomething()
            14 -> breakSomething()
            15 -> killSoon()
            in 19..20 -> {
                night.answersWhileActing = random.nextInt(14) to
                    if (random.nextBoolean()) Event.Extend(random.nextInt(1, 40)) else Event.MoveEnd(goal())
                note("will answer while acting: ${night.answersWhileActing}")
            }
            21 -> night.send(Event.CannotAsk)
            22 -> (night.session as? Session.Finished)?.changes?.keys?.randomOrNull(random)?.let {
                note("breaks $it")
                phone.refuses[it] = Outcome.FAILED
                night.send(Event.RestoreNow)
            }
            23 -> if (night.session is Session.Running) {
                phone.diesAfter = random.nextInt(6)
                note("will die after ${phone.diesAfter} orders")
                night.send(Event.FinishNow)
            }
            in 17..18 -> (night.session as? Session.Running)?.warnAt?.let {
                night.until(it)
                if (random.nextBoolean()) night.send(Event.Extend(random.nextInt(1, 40)))
            }
            16 -> {
                // Turned off, or asleep.
                night.now += random.nextLong(10 * HOUR)
                night.send(Event.Tick)
            }
            else -> night.until(night.now + random.nextLong(if (random.nextBoolean()) 3 * HOUR else 5 * MINUTE))
        }
    }

    private fun dismiss() {
        val before = night.session
        night.send(Event.Dismiss)
        // The person says that it is fine as it is.
        if (before is Session.Finished && before.canRestore && night.session == Session.Idle) {
            before.changes.keys.forEach { wanted[it] = phone[it]!! }
        }
    }

    /** Always to a value that the app never sets: if they match, nobody can tell who did it. */
    private fun changeSomething() {
        val setting = DeviceSetting.entries.random(random)
        if (setting == VOLUME_MEDIA && (night.session as? Session.Running)?.mediaVolume != null) return
        val value = when (setting) {
            WIFI, BLUETOOTH, SYNC, AUTO_BRIGHTNESS -> 1
            DND -> listOf(1, 2, 3, 4).random(random)
            VOLUME_MEDIA -> listOf(2, 4, 5, 9, 15).random(random)
            VOLUME_RING, VOLUME_NOTIFICATION, VOLUME_SYSTEM, VOLUME_ALARM -> listOf(2, 4, 5, 6, 7).random(random)
            BRIGHTNESS -> listOf(40, 120, 200).random(random)
            SCREEN_TIMEOUT -> listOf(30_000, 60_000).random(random)
        }
        if (value in ofTheApp(setting)) return
        note("the person sets $setting to $value")
        phone[setting] = value
        wanted[setting] = value
    }

    /** Where the app may have left it, as with a fade cut short. */
    private fun ofTheApp(setting: DeviceSetting): Set<Int> {
        val changes = when (val session = night.session) {
            is Session.Executing -> session.changes
            is Session.Finished -> session.changes
            is Session.Running -> session.pending?.changes
            is Session.Missed -> session.pending?.changes
            Session.Idle -> null
        }
        return changes?.get(setting)?.let { it.found + it.left }.orEmpty()
    }

    private fun breakSomething() {
        phone.refuses.clear()
        phone.throwsOnWrite.clear()
        phone.media = Outcome.entries.random(random)
        repeat(random.nextInt(3)) { phone.refuses[DeviceSetting.entries.random(random)] = listOf(Outcome.FAILED, Outcome.NO_ACCESS).random(random) }
        if (random.nextBoolean()) phone.throwsOnWrite += DeviceSetting.entries.random(random)
        note("breaks: ${phone.refuses}, ${phone.throwsOnWrite}, media ${phone.media}")
    }

    private fun killSoon() {
        if (random.nextBoolean()) {
            phone.diesAfter = random.nextInt(12)
            note("will die after ${phone.diesAfter} orders")
            return
        }
        var left = random.nextInt(1, 3)
        note("will lose $left orders")
        night.dies = { effect ->
            val dies = left > 0 && (effect is Effect.StartFade || effect is Effect.Execute || effect is Effect.Restore || effect is Effect.Abort)
            if (dies) {
                left -= 1
                deaths += 1
            }
            dies
        }
    }

    private fun goal(): Goal =
        if (random.nextBoolean()) Goal.After(random.nextInt(1, 90)) else Goal.At(random.nextInt(24), random.nextInt(60))

    private fun profile(): Profile {
        fun maybe() = random.nextInt(3) == 0
        return Profile(
            "p", "Random",
            warning = Warning(leadMinutes = listOf(0, 1, 5, 10, 30).random(random)),
            fadeMinutes = listOf(0, 0, 1, 10, 45).random(random),
            actions = Actions(
                stopMedia = random.nextBoolean(), closing = AppClosing(CloseMode.entries.random(random)),
                wifiOff = maybe(), bluetoothOff = maybe(), syncOff = maybe(), dnd = if (maybe()) Dnd.entries.random(random) else Dnd.LEAVE,
                volumes = Volume.entries.filter { maybe() }.associateWith { listOf(0, 40).random(random) },
                brightness = if (maybe()) 5 else null, screenTimeoutSeconds = if (maybe()) 15 else null,
                goHome = maybe(), lockScreen = maybe(),
            ),
            restore = when (random.nextInt(3)) {
                0 -> Restore.ByHand
                1 -> Restore.After(random.nextInt(1, 600))
                else -> Restore.At(random.nextInt(24), random.nextInt(60))
            },
        )
    }

    /** The phone works again and time goes by: every timer ends, and the person gets the phone back. */
    private fun settleDown() {
        note("everything works again")
        phone.refuses.clear()
        phone.throwsOnWrite.clear()
        phone.diesAfter = null
        night.dies = { false }
        night.answersWhileActing = null
        night.until(night.now + 60 * HOUR)
        assertTrue("never ends: ${night.session}", night.session !is Session.Running && night.session !is Session.Executing)
        night.send(Event.RestoreNow)
        assertNull("still wants to wake up: ${night.session}", Engine.wakeAt(night.session))
        assertEquals("the phone did not come back to how the person had it", wanted.toMap(), phone.values.toMap())
    }

    private companion object {
        val json = Json { encodeDefaults = true }
    }
}
