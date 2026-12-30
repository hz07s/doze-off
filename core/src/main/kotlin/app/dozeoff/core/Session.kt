package app.dozeoff.core

import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the timer is doing. It is saved on each change: the process can die at any moment. */
@Serializable
sealed interface Session {
    @Serializable
    @SerialName("idle")
    data object Idle : Session

    @Serializable
    @SerialName("running")
    data class Running(
        /** A copy: editing the profile does not change what is running. */
        val profile: Profile,
        val startedAt: Long,
        val endAt: Long,
        /** null: no warning, or already given. */
        val warnAt: Long?,
        /** The question is on screen, waiting for an answer. */
        val asking: Boolean = false,
        /** Minutes added by the person. */
        val extended: Int = 0,
        /** The media volume before fading. null: not fading. */
        val mediaVolume: Int? = null,
        /** Where it was sounding when the fade began. null: it is not known. */
        val mediaOutput: String? = null,
        /** Changes of the previous session that still have to be put back. */
        val pending: Finished? = null,
        /** The fade does not begin before this: from the last time the end was moved, or from when it really began. */
        val fadeFrom: Long? = null,
        /** `StartFade` was already ordered. Without an answer (a volume that cannot be read) it is not worth waking up for. */
        val fadeAsked: Boolean = false,
        /** `Execute` was already ordered, and `Began` has not arrived yet. Extending or cancelling is still possible. */
        val finishingAt: Long? = null,
        /** The person asked to finish now: it is not necessary to ask again. */
        val forced: Boolean = false,
        /** The end before being put off to ask late. null: it was not put off. */
        val dueAt: Long? = null,
        /** What an execution cut short had changed, in case its `Abort` could not be completed. */
        val aborted: Changes = emptyMap(),
    ) : Session {
        val fadeAt: Long? get() = if (profile.fadeMinutes > 0) maxOf(fadeFrom ?: startedAt, endAt - profile.fadeMinutes * MINUTE) else null
    }

    @Serializable
    @SerialName("executing")
    data class Executing(
        val running: Running,
        val since: Long,
        val changes: Changes,
        /** Only the ones of this session, without the pending ones of the previous. */
        val own: Changes = changes,
    ) : Session

    @Serializable
    @SerialName("finished")
    data class Finished(
        val profile: Profile,
        val startedAt: Long,
        val finishedAt: Long,
        val report: List<StepResult>,
        val changes: Changes,
        /** null: only by hand, or already done. */
        val restoreAt: Long?,
        val restoredAt: Long? = null,
        /** The process died halfway: the report is not complete. */
        val interrupted: Boolean = false,
        /** `Restore` was already ordered, and `Restored` has not arrived yet. */
        val restoringAt: Long? = null,
        /** What happened when putting things back. What failed stays in `changes` and can be tried again by hand. */
        val restoreReport: List<StepResult> = emptyList(),
        /** Not a night: the person answered while acting and then cancelled, and this is what had not been undone yet. */
        val cutShort: Boolean = false,
    ) : Session {
        val canRestore: Boolean get() = restoredAt == null && changes.isNotEmpty()
    }

    /** The time passed and nothing was touched: `cause` says why. */
    @Serializable
    @SerialName("missed")
    data class Missed(
        val profile: Profile,
        val endAt: Long,
        val pending: Finished? = null,
        val cause: MissedCause = MissedCause.PHONE_OFF,
    ) : Session
}

enum class MissedCause {
    /** The phone was off or the brand stopped the app, and the time passed long ago. */
    PHONE_OFF,

    /** The question could not be shown, and without asking nothing is done. */
    CANNOT_ASK,
}

sealed interface Event {
    data class Start(val profile: Profile, val goal: Goal = profile.goal) : Event
    data class Extend(val minutes: Int) : Event

    /** Changes the end of the one that is running. */
    data class MoveEnd(val goal: Goal) : Event
    data object Cancel : Event
    data object FinishNow : Event

    /** An alarm went off, the phone was turned on, or the app was opened. */
    data object Tick : Event

    /** The question of `Ask` could not be shown: nobody has seen it. */
    data object CannotAsk : Event
    data class FadeStarted(val mediaVolume: Int, val output: String? = null) : Event

    /** The phone was looked at and nothing has been touched yet. */
    data class Began(val changes: Changes) : Event

    /** What happened with `Abort`. What failed is not forgotten. */
    data class Aborted(val report: List<StepResult>) : Event
    data class Executed(val report: List<StepResult>) : Event
    data object RestoreNow : Event
    data class Restored(val report: List<StepResult>) : Event

    /** The report or the notice was read. */
    data object Dismiss : Event
}

/** What the system has to do after a change. */
sealed interface Effect {
    data class Ask(val running: Session.Running) : Effect
    data object StopAsking : Effect

    /** Read the media volume, answer with `FadeStarted` and follow `fadedVolume`. */
    data class StartFade(val running: Session.Running) : Effect
    data class UndoFade(val mediaVolume: Int, val output: String? = null) : Effect

    /** Take the snapshot, answer with `Began`, run the profile and answer with `Executed`. */
    data class Execute(val running: Session.Running) : Effect

    /**
     * The person answered while things were being turned off. Stop the execution and put these back; the timer goes on.
     * Answer with `Aborted`. The `Executed` of that execution does not count any more.
     */
    data class Abort(val changes: Changes) : Effect

    /** Put them back and answer with `Restored`. */
    data class Restore(val changes: Changes) : Effect
}

/** `effects`: one after another, in this order. What is put back goes before anything else is touched. */
data class Next(val session: Session, val effects: List<Effect> = emptyList())

/** The rules of the timer. The clock always comes from outside. */
object Engine {
    /** If the warning could not be given on time, this is the wait before going ahead. */
    const val GRACE = 2 * MINUTE

    /** However short the timer is, the least time to answer. */
    const val MIN_ANSWER = 30_000L

    /** An order without an answer after this was lost with the process: it is given again. */
    const val RETRY = 30_000L

    /** From this much after the end, an answer to the question given before is not to be trusted: it is asked again. */
    const val STALE = MINUTE

    /** Later than this, the night is over: turning things off would only be a nuisance. */
    const val TOO_LATE = HOUR

    /** An execution that takes longer than this is dead. */
    const val STUCK = 3 * MINUTE

    fun next(session: Session, event: Event, now: Long, zone: ZoneId): Next = when (event) {
        is Event.Start -> start(session, event, now, zone)
        is Event.Extend -> event.minutes.coerceAtLeast(1).let { added -> answer(session, now, added) { it.endAt.coerceAtLeast(now) + added * MINUTE } }
        is Event.MoveEnd -> answer(session, now, 0) { event.goal.endFrom(now, zone) }
        Event.Cancel -> whenRunning(session) { Next(leftBy(it, now) ?: Session.Idle, stopping(it)) }
        Event.FinishNow -> whenRunning(session) { if (waiting(it.finishingAt, now)) Next(it) else finish(it.copy(forced = true, dueAt = null), now) }
        Event.Tick -> tick(session, now, zone)
        Event.CannotAsk -> whenRunning(session) { if (it.asking) missed(it, MissedCause.CANNOT_ASK, now) else Next(it) }
        is Event.FadeStarted -> whenRunning(session) { Next(fadeStarted(it, event, now)) }
        // Without `finishingAt`, the person answered while the phone was being looked at: it is not the time any more.
        is Event.Began -> whenRunning(session) {
            Next(if (it.finishingAt == null) it else began(it, event.changes, now))
        }
        is Event.Aborted -> Next(aborted(session, event.report))
        is Event.Executed -> Next(executed(session, event.report, now, zone))
        Event.RestoreNow -> when (session) {
            is Session.Finished -> if (session.canRestore && !waiting(session.restoringAt, now)) restore(session, now) else Next(session)
            is Session.Missed -> session.pending?.takeIf { it.canRestore && !waiting(it.restoringAt, now) }
                ?.let { Next(session.copy(pending = it.copy(restoringAt = now)), listOf(Effect.Restore(it.changes))) } ?: Next(session)
            else -> Next(session)
        }
        is Event.Restored -> when (session) {
            is Session.Finished -> Next(restored(session, event.report, now))
            is Session.Running -> Next(session.copy(pending = stillPending(session.pending, event.report, now)))
            is Session.Missed -> Next(session.copy(pending = stillPending(session.pending, event.report, now)))
            // Its changes are already part of the ones being done.
            else -> Next(session)
        }
        Event.Dismiss -> when (session) {
            // With something to put back later, it cannot be forgotten.
            is Session.Finished -> Next(if (session.restoreAt == null) Session.Idle else session)
            is Session.Missed -> Next(session.pending ?: Session.Idle)
            else -> Next(session)
        }
    }

    /** When the phone has to wake up the app. null: never. */
    fun wakeAt(session: Session): Long? = when (session) {
        Session.Idle -> null
        is Session.Running -> listOfNotNull(
            session.warnAt,
            session.finishingAt?.plus(RETRY) ?: session.endAt,
            session.fadeAt.takeIf { session.mediaVolume == null && !session.fadeAsked && session.finishingAt == null },
            session.pending?.takeIf { session.mediaVolume == null }?.let(::restoreWake),
        ).min()
        is Session.Executing -> session.since + STUCK
        is Session.Finished -> restoreWake(session)
        is Session.Missed -> session.pending?.let(::restoreWake)
    }

    private fun restoreWake(finished: Session.Finished): Long? =
        finished.restoreAt?.let { at -> maxOf(at, finished.restoringAt?.plus(RETRY) ?: at) }

    /** The media volume at this moment of the fade: from the original one to `to`, the one of the profile if it has it. It never goes up. */
    fun fadedVolume(running: Session.Running, now: Long, to: Int = 0): Int? {
        val original = running.mediaVolume ?: return null
        val from = running.fadeAt ?: return null
        val left = (running.endAt - now).toDouble() / (running.endAt - from).coerceAtLeast(1)
        val end = to.coerceIn(0, original)
        return end + ((original - end) * left.coerceIn(0.0, 1.0)).roundToInt()
    }

    private fun start(session: Session, event: Event.Start, now: Long, zone: ZoneId): Next {
        val pending = when (session) {
            is Session.Finished -> session.takeIf { it.canRestore }
            is Session.Missed -> session.pending
            is Session.Running -> leftBy(session, now)
            // Halfway through turning things off: not now.
            is Session.Executing -> return Next(session)
            Session.Idle -> null
        }
        val endAt = event.goal.endFrom(now, zone)
        val stop = if (session is Session.Running) stopping(session) else emptyList()
        return Next(Session.Running(event.profile, now, endAt, warnAt(event.profile, endAt, now), pending = pending), stop)
    }

    /** On a timer shorter than the notice, halfway: there is always time to answer. */
    private fun warnAt(profile: Profile, endAt: Long, now: Long): Long? {
        val lead = profile.warning.leadMinutes
        return if (lead <= 0) null else maxOf(endAt - lead * MINUTE, now + (endAt - now) / 2)
    }

    /** The person is awake: more time, also if things were already being turned off. */
    private fun answer(session: Session, now: Long, added: Int, endAt: (Session.Running) -> Long): Next = when (session) {
        is Session.Running -> move(session, endAt(session), now, added)
        is Session.Executing -> {
            // The volume of the fade goes back with the rest.
            val running = session.running.copy(mediaVolume = null, asking = false)
            val undo = running.aborted.over(session.own)
            move(running.copy(aborted = undo), endAt(running), now, added).let { it.copy(effects = it.effects + Effect.Abort(undo)) }
        }
        else -> Next(session)
    }

    private fun began(running: Session.Running, seen: Changes, now: Long): Session.Executing {
        // If what the previous attempt did could not be undone, how it was before is still what counts.
        val own = running.aborted.over(seen)
        return Session.Executing(running, now, running.pending?.changes.orEmpty().over(own), own)
    }

    private fun missed(running: Session.Running, cause: MissedCause, now: Long): Next =
        Next(Session.Missed(running.profile, running.dueAt ?: running.endAt, leftBy(running, now), cause), stopping(running))

    /** What still has to be put back if this timer goes away: the pending ones, and an `Abort` that was not completed. */
    private fun leftBy(running: Session.Running, now: Long): Session.Finished? = when {
        running.aborted.isEmpty() -> running.pending
        // With more to put back, the answer to the order in progress is not enough.
        running.pending != null -> running.pending.copy(changes = running.pending.changes.over(running.aborted), restoringAt = null)
        else -> Session.Finished(
            running.profile, running.startedAt, now, emptyList(), running.aborted, restoreAt = now, interrupted = true, cutShort = true,
        )
    }

    private fun aborted(session: Session, report: List<StepResult>): Session = when {
        session is Session.Running -> session.copy(aborted = failed(session.aborted, report))
        session is Session.Finished && session.cutShort && session.restoringAt == null ->
            failed(session.changes, report).let { if (it.isEmpty()) Session.Idle else session.copy(changes = it, restoreReport = report) }
        else -> session
    }

    private fun failed(changes: Changes, report: List<StepResult>): Changes =
        changes.filterKeys { setting -> report.any { it.setting == setting && it.failed } }

    private fun move(running: Session.Running, endAt: Long, now: Long, added: Int): Next = Next(
        running.copy(
            endAt = endAt, warnAt = warnAt(running.profile, endAt, now), asking = false,
            extended = running.extended + added, mediaVolume = null, fadeFrom = now, fadeAsked = false, finishingAt = null,
            forced = false, dueAt = null,
        ),
        stopping(running),
    )

    private fun stopping(running: Session.Running): List<Effect> = buildList {
        if (running.asking) add(Effect.StopAsking)
        running.mediaVolume?.let { add(Effect.UndoFade(it, running.mediaOutput)) }
    }

    private fun finish(running: Session.Running, now: Long): Next {
        // With the end here, a process that dies now goes on from this point when it comes back.
        val finishing = running.copy(warnAt = null, asking = false, endAt = minOf(running.endAt, now), finishingAt = now)
        return Next(finishing, listOfNotNull(Effect.StopAsking.takeIf { running.asking }, Effect.Execute(finishing)))
    }

    private fun tick(session: Session, now: Long, zone: ZoneId): Next = when (session) {
        is Session.Running -> {
            // While fading, the volume that would be put back is moving: it waits, or joins the changes of this session.
            val due = session.pending?.takeIf { session.mediaVolume == null && isDue(it, now) }
            if (due == null) tickRunning(session, now)
            else tickRunning(session.copy(pending = due.copy(restoringAt = now)), now).let { it.copy(effects = listOf(Effect.Restore(due.changes)) + it.effects) }
        }
        is Session.Executing -> if (now - session.since >= STUCK) Next(finished(session, emptyList(), now, zone, interrupted = true)) else Next(session)
        is Session.Finished -> if (isDue(session, now)) restore(session, now) else Next(session)
        is Session.Missed -> session.pending?.takeIf { isDue(it, now) }
            ?.let { Next(session.copy(pending = it.copy(restoringAt = now)), listOf(Effect.Restore(it.changes))) } ?: Next(session)
        Session.Idle -> Next(session)
    }

    private fun tickRunning(running: Session.Running, now: Long): Next {
        val late = now - running.endAt
        // Counted from the end the person knows, so that asking again and again also has an end.
        if (late >= STALE && now - (running.dueAt ?: running.endAt) >= TOO_LATE) return missed(running, MissedCause.PHONE_OFF, now)
        if (running.finishingAt != null && waiting(running.finishingAt, now)) return Next(running)
        if (running.warnAt != null && now >= running.warnAt) return ask(running, minOf(GRACE, running.endAt - running.warnAt).coerceAtLeast(MIN_ANSWER), now)
        // It was asked long ago: the phone was off or asleep, and whoever has just turned it on is awake.
        if (late >= STALE && !running.forced && running.profile.warning.leadMinutes > 0) return ask(running, GRACE, now)
        return if (late >= 0) finish(running, now) else fade(running, now)
    }

    /** Never without asking first, even if the phone woke up late. `answer`: the least time to do it. */
    private fun ask(running: Session.Running, answer: Long, now: Long): Next {
        val endAt = maxOf(running.endAt, now + answer)
        val dueAt = running.dueAt ?: running.endAt.takeIf { it != endAt }
        val asked = running.copy(warnAt = null, asking = true, endAt = endAt, dueAt = dueAt, finishingAt = null)
        return fade(asked, now).let { it.copy(effects = listOf(Effect.Ask(asked)) + it.effects) }
    }

    private fun fade(running: Session.Running, now: Long): Next {
        val at = running.fadeAt
        if (at == null || running.mediaVolume != null || now < at) return Next(running)
        // From now: a fade that begins late must not begin with a jump.
        val fading = running.copy(fadeFrom = now, fadeAsked = true)
        return Next(fading, listOf(Effect.StartFade(fading)))
    }

    private fun fadeStarted(running: Session.Running, event: Event.FadeStarted, now: Long): Session.Running {
        val at = running.fadeAt
        // An answer from before extending, or nothing to lower.
        val useless = running.mediaVolume != null || running.finishingAt != null || at == null || now < at || event.mediaVolume <= 0
        return if (useless) running else running.copy(mediaVolume = event.mediaVolume, mediaOutput = event.output)
    }

    private fun waiting(since: Long?, now: Long): Boolean = since != null && now - since in 0 until RETRY

    private fun isDue(finished: Session.Finished, now: Long): Boolean =
        finished.canRestore && finished.restoreAt != null && now >= finished.restoreAt && !waiting(finished.restoringAt, now)

    private fun restore(finished: Session.Finished, now: Long): Next =
        Next(finished.copy(restoringAt = now), listOf(Effect.Restore(finished.changes)))

    private fun restored(finished: Session.Finished, report: List<StepResult>, now: Long): Session.Finished {
        // An answer to an order that was not for this one.
        if (finished.restoringAt == null) return finished
        val failed = failed(finished.changes, report)
        val answered = finished.copy(restoreAt = null, restoringAt = null, restoreReport = report)
        return if (failed.isEmpty()) answered.copy(restoredAt = now) else answered.copy(changes = failed)
    }

    private fun stillPending(pending: Session.Finished?, report: List<StepResult>, now: Long): Session.Finished? =
        pending?.let { restored(it, report, now) }?.takeIf { it.canRestore }

    private fun executed(session: Session, report: List<StepResult>, now: Long, zone: ZoneId): Session = when {
        session is Session.Executing -> finished(session, report, now, zone, interrupted = false)
        // It was given up for dead and it was only slow.
        session is Session.Finished && session.interrupted && !session.cutShort && session.report.isEmpty() && session.restoringAt == null && session.canRestore -> {
            val changes = session.changes.settled(report)
            session.copy(report = report, interrupted = false, changes = changes, restoreAt = session.restoreAt.takeIf { changes.isNotEmpty() })
        }
        else -> session
    }

    private fun finished(session: Session.Executing, report: List<StepResult>, now: Long, zone: ZoneId, interrupted: Boolean): Session.Finished {
        val profile = session.running.profile
        val changes = session.changes.settled(report)
        // If the hour of the pending ones has already passed, putting them back now would undo what was just done.
        val pendingAt = session.running.pending?.restoreAt?.takeIf { it > now }
        val restoreAt = if (changes.isEmpty()) null else profile.restore.timeFrom(now, zone) ?: pendingAt
        return Session.Finished(profile, session.running.startedAt, now, report, changes, restoreAt, interrupted = interrupted)
    }

    private inline fun whenRunning(session: Session, block: (Session.Running) -> Next): Next =
        if (session is Session.Running) block(session) else Next(session)
}
