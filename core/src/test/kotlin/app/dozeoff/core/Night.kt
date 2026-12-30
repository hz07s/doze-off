package app.dozeoff.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue

val LIMA: ZoneId = ZoneId.of("America/Lima")

/** An instant from the clock on the wall: "2027-01-10T22:00". */
fun time(text: String, zone: ZoneId = LIMA): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

const val SECOND = 1_000L

/** A profile that does as little as possible: each test adds what it checks. */
fun profile(
    minutes: Int = 60,
    lead: Int = 10,
    fade: Int = 0,
    actions: Actions = Actions(stopMedia = false, goHome = false, wifiOff = true),
    restore: Restore = Restore.ByHand,
) = Profile("p", "Test", goal = Goal.After(minutes), warning = Warning(lead), fadeMinutes = fade, actions = actions, restore = restore)

/**
 * The engine, the executor and a false phone together, doing what `system` has to do: one effect at a time, in order.
 * The tests use it to check what happens to the person's phone, not what each function returns.
 */
class Night(start: String = "2027-01-10T22:00", val zone: ZoneId = LIMA, val phone: FakePhone = FakePhone()) {
    var now = time(start, zone)
    var session: Session = Session.Idle
        private set
    val executor = Executor(phone)

    /** Everything the engine asked for, with its time. */
    val asked = mutableListOf<Pair<Long, Effect>>()

    /** Effects lost because the process died just before doing them. */
    var dies: (Effect) -> Boolean = { false }

    /** `system` asks Android how low each volume goes and corrects what is expected before beginning. */
    var knowsLowest = false

    /** After how many orders of the next execution the person answers, and what. */
    var answersWhileActing: Pair<Int, Event>? = null

    /** Every event with what came out of it, before its effects are done. */
    var watch: (Event, Next) -> Unit = { _, _ -> }

    val running get() = session as Session.Running
    val finished get() = session as Session.Finished
    inline fun <reified T : Effect> times() = asked.filter { it.second is T }.map { it.first }

    fun send(event: Event): Night = apply { runBlocking { handle(event) } }

    fun start(profile: Profile, goal: Goal = profile.goal) = send(Event.Start(profile, goal))

    private suspend fun handle(event: Event) {
        val next = Engine.next(session, event, now, zone)
        session = next.session
        next.effects.forEach { asked += now to it }
        watch(event, next)
        for (effect in next.effects) {
            if (dies(effect)) return
            perform(effect)
        }
    }

    private suspend fun perform(effect: Effect) {
        when (effect) {
            is Effect.Ask, Effect.StopAsking -> Unit
            is Effect.StartFade -> phone[DeviceSetting.VOLUME_MEDIA]?.let { handle(Event.FadeStarted(it, phone.output)) }
            is Effect.Abort -> try {
                handle(Event.Aborted(executor.restore(effect.changes)))
            } catch (_: Killed) {
            }
            is Effect.UndoFade -> if (sameOutput(effect.output, phone.output)) phone[DeviceSetting.VOLUME_MEDIA] = effect.mediaVolume
            is Effect.Restore -> try {
                handle(Event.Restored(executor.restore(effect.changes)))
            } catch (_: Killed) {
            }
            is Effect.Execute -> {
                val (profile, startedAt) = effect.running
                handle(Event.Began(executor.snapshot(profile, effect.running.mediaVolume).let { if (knowsLowest) reachable(it) else it }))
                if (session !is Session.Executing) return
                val answer = answersWhileActing
                answersWhileActing = null
                try {
                    if (answer != null) {
                        // The person answers after this number of orders: the rest are not given.
                        phone.diesAfter = answer.first
                        try {
                            executor.run(profile, startedAt, effect.running.mediaVolume)
                        } catch (_: Killed) {
                        }
                        phone.diesAfter = null
                        handle(answer.second)
                        handle(Event.Executed(emptyList()))
                        return
                    }
                    handle(Event.Executed(executor.run(profile, startedAt, effect.running.mediaVolume)))
                } catch (_: Killed) {
                }
            }
        }
    }

    private fun reachable(changes: Changes) = changes.mapValues { (setting, change) -> change.copy(left = maxOf(change.left, phone.lowest[setting] ?: 0)) }

    /** What the fade does between two events. */
    private fun followFade() {
        (session as? Session.Running)?.let {
            Engine.fadedVolume(it, now, executor.targets(it.profile.actions)[DeviceSetting.VOLUME_MEDIA] ?: 0)
        }?.let { phone[DeviceSetting.VOLUME_MEDIA] = it }
    }

    /** The phone keeps every alarm on time until this moment. */
    fun until(moment: Long): Night = apply {
        var still = 0
        while (true) {
            val wake = Engine.wakeAt(session) ?: break
            if (wake > moment) break
            still = if (wake <= now) still + 1 else 0
            assertTrue("wakes up again and again at $now without moving on: $session", still < 5)
            now = maxOf(now, wake)
            followFade()
            send(Event.Tick)
        }
        now = maxOf(now, moment)
        followFade()
    }

    fun until(text: String) = until(time(text, zone))

    /** The phone is off, or the brand keeps the app asleep: nothing runs, and then it wakes up. */
    fun asleepUntil(text: String) = apply {
        now = time(text, zone)
        send(Event.Tick)
    }
}
