package app.dozeoff.system

import app.dozeoff.core.Changes
import app.dozeoff.core.CloseMode
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Effect
import app.dozeoff.core.Engine
import app.dozeoff.core.Event
import app.dozeoff.core.Executor
import app.dozeoff.core.Goal
import app.dozeoff.core.MINUTE
import app.dozeoff.core.Outcome
import app.dozeoff.core.Profile
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.StepResult
import app.dozeoff.core.sameOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Takes the events to `Engine` one at a time, saves and does what it orders. Everything that changes the state runs in
 * the only queue; what takes long (turning things off, putting them back) runs apart and answers through that queue.
 */
internal class Controller(
    private val store: SavedStore,
    private val phone: Phone,
    private val host: Host,
    private val scope: CoroutineScope,
) {
    private class Execution(val phone: StoppablePhone) {
        /** The phone has already been looked at and things are being turned off. */
        var began = false
        var job: Job? = null
    }

    private val state = MutableStateFlow<Saved?>(null)
    val saved: StateFlow<Saved?> = state.asStateFlow()

    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    // From here on, only touched inside the queue.
    private var execution: Execution? = null

    /** The last of what is being put back, one after another. An execution waits for it. */
    private var puttingBack: Job? = null

    /** The one of a previous night, among the above. */
    private var restoring: Job? = null

    /** This process has already put the question on screen. */
    private var asked = false
    private var fading: Job? = null
    private var ticker: Job? = null

    /** The volume left by the last step of the fade. */
    private var faded: Int? = null

    /** Somebody moved the volume during the fade: it is theirs until the next one. */
    private var volumeTaken = false
    private var callDelays = 0

    fun open() {
        scope.launch {
            var loaded = store.load { host.problem("The saved file could not be read", it) }
            val session = loaded.session
            if (session is Session.Executing) {
                // This process is new, so whatever was being done died with the previous one.
                val finished = Engine.next(session, Event.Executed(emptyList()), host.now(), host.zone()).session
                loaded = loaded.copy(session = if (finished is Session.Finished) finished.copy(interrupted = true) else finished)
                write(loaded)
            }
            state.value = loaded
            guarded { handle(Event.Tick) }
            // After a reboot the question is not on screen any more.
            guarded { (current().session as? Session.Running)?.let { if (it.asking && !asked) ask(it) } }
            for (turn in queue) turn()
        }
    }

    /** Without waiting for it to finish. The order of the calls is kept. */
    fun send(event: Event): Deferred<Unit> = turn { handle(event) }

    /** Returns once the file has been read and everything around agrees with it. */
    suspend fun ready() = turn { }.join()

    fun edit(change: (Saved) -> Saved) {
        turn { commit(change(current())) }
    }

    fun start(profile: Profile, goal: Goal) {
        turn {
            val saved = current()
            if (saved.session is Session.Executing) return@turn
            if (saved.profiles.any { it.id == profile.id }) commit(saved.copy(settings = saved.settings.copy(lastProfileId = profile.id)))
            handle(Event.Start(profile, goal))
        }
    }

    private fun <T> turn(block: suspend () -> T): Deferred<T> {
        val result = CompletableDeferred<T>()
        queue.trySend {
            try {
                result.complete(block())
            } catch (cancelled: CancellationException) {
                result.cancel(cancelled)
                throw cancelled
            } catch (error: Exception) {
                host.problem("An order failed", error)
                result.completeExceptionally(error)
            }
        }
        return result
    }

    private suspend fun guarded(block: suspend () -> Unit) = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        host.problem("An order failed", error)
    }

    private fun current(): Saved = checkNotNull(state.value)

    private fun commit(saved: Saved) {
        if (saved == state.value) return
        write(saved)
        state.value = saved
    }

    private fun write(saved: Saved) = try {
        store.save(saved)
    } catch (error: Exception) {
        // With the storage full, tonight still has to work.
        host.problem("The state could not be saved", error)
    }

    private suspend fun handle(asked: Event) {
        val now = host.now()
        val before = current().session
        val event = if (asked == Event.Tick && callInTheWay(before, now)) Event.Extend(CALL_DELAY) else asked
        if (asked is Event.Start || asked is Event.Extend || asked is Event.MoveEnd) callDelays = 0

        execution?.let {
            when (event) {
                // The answer came while the phone was only being looked at: it is still in time.
                is Event.Start, is Event.Extend, is Event.MoveEnd, Event.Cancel -> if (!it.began) abandon(it) else if (event == Event.Cancel) it.phone.stop()
                Event.Tick -> if (before is Session.Executing && now - before.since >= Engine.STUCK) it.phone.stop()
                else -> Unit
            }
        }

        val next = Engine.next(before, event, now, host.zone())
        commit(current().copy(session = next.session))
        // One that fails does not leave the rest undone, nor the phone without an alarm.
        for (effect in next.effects) guarded { perform(effect, byHand = event != Event.Tick) }
        settle()
    }

    /**
     * In the middle of a call, or with the phone or an alarm clock ringing, the person is not asleep or is about to stop being so.
     * It is left for later, asking again, but not for the whole night: some people fall asleep on the phone.
     */
    private fun callInTheWay(session: Session, now: Long): Boolean {
        val due = session is Session.Running && session.warnAt == null && execution == null && now - session.endAt in 0 until Engine.TOO_LATE
        if (!due || callDelays >= MAX_CALL_DELAYS || !phone.callOrAlarm()) return false
        callDelays += 1
        return true
    }

    private suspend fun perform(effect: Effect, byHand: Boolean) {
        when (effect) {
            is Effect.Ask -> ask(effect.running)
            Effect.StopAsking -> host.stopAsking()
            is Effect.StartFade -> startFade()
            is Effect.UndoFade -> undoFade(effect.mediaVolume, effect.output)
            is Effect.Execute -> execute(effect.running)
            is Effect.Restore -> restore(effect.changes, byHand)
            is Effect.Abort -> abort(effect.changes)
        }
    }

    /** Without anybody having seen the question, silence does not mean that they are asleep. */
    private suspend fun ask(running: Session.Running) {
        asked = true
        var seen = false
        guarded { seen = host.ask(running) }
        if (seen) return
        handle(Event.CannotAsk)
        host.couldNotAsk(running.profile.name)
    }

    private suspend fun startFade() {
        val pending = puttingBack
        if (pending != null) {
            // The volume is still on its way back from the previous fade: that one is not the original.
            scope.launch {
                pending.join()
                turn { startFade() }
            }
            return
        }
        if ((current().session as? Session.Running)?.mediaVolume != null) return
        val volume = phone.read(DeviceSetting.VOLUME_MEDIA) ?: return
        faded = null
        volumeTaken = false
        handle(Event.FadeStarted(volume, phone.output(DeviceSetting.VOLUME_MEDIA)))
    }

    /** Leaves everything around in agreement with the session: service, alarm, fade and processor. */
    private fun settle() {
        val session = current().session
        val now = host.now()
        val busy = execution != null || puttingBack != null

        host.showProgress(
            when {
                execution != null && session is Session.Running -> Progress.Finishing(session.profile.name)
                session is Session.Executing -> Progress.Finishing(session.running.profile.name)
                session is Session.Running -> Progress.Counting(session)
                puttingBack != null -> Progress.Restoring
                else -> null
            },
        )

        // While busy, the time may have passed already; the alarm is only a net in case the process dies.
        val wakeAt = Engine.wakeAt(session)?.coerceAtLeast(now + if (busy) MINUTE else SOON)
        host.programAlarm(wakeAt)
        ticker?.cancel()
        ticker = wakeAt?.let {
            scope.launch {
                delay(it - now)
                send(Event.Tick)
            }
        }

        val fades = session is Session.Running && session.mediaVolume != null && execution == null
        if (!fades) {
            fading?.cancel()
            fading = null
        } else if (fading?.isActive != true && !volumeTaken) {
            fading = scope.launch {
                while (true) {
                    turn { fadeStep() }.join()
                    delay(FADE_EVERY)
                }
            }
        }

        host.keepAwake(
            when {
                busy -> now + Engine.STUCK
                fades -> session.endAt + MINUTE
                else -> null
            },
        )
    }

    private suspend fun fadeStep() {
        val running = current().session as? Session.Running ?: return
        if (execution != null || volumeTaken) return
        // The headphones came off: this is another volume, with another level. If they come back, the fade goes on.
        if (!sameOutput(running.mediaOutput, phone.output(DeviceSetting.VOLUME_MEDIA))) return
        // To the volume the profile leaves: going lower would mean going up again at the end.
        val end = Executor(phone).targets(running.profile.actions)[DeviceSetting.VOLUME_MEDIA] ?: 0
        val target = Engine.fadedVolume(running, host.now(), end) ?: return
        val now = phone.read(DeviceSetting.VOLUME_MEDIA) ?: return
        if (faded.let { it != null && it != now }) {
            volumeTaken = true
            fading?.cancel()
            return
        }
        if (target < now) phone.write(DeviceSetting.VOLUME_MEDIA, target)
        faded = phone.read(DeviceSetting.VOLUME_MEDIA)
    }

    /** Apart and with the service in sight: this may be the first thing that a new process does. */
    private fun undoFade(original: Int, output: String?) {
        val left = faded
        val taken = volumeTaken
        faded = null
        volumeTaken = false
        if (taken) return
        putBack {
            if (!sameOutput(output, phone.output(DeviceSetting.VOLUME_MEDIA))) {
                host.restoreFailed(listOf(DeviceSetting.VOLUME_MEDIA))
                return@putBack null
            }
            if (left != null && phone.read(DeviceSetting.VOLUME_MEDIA) != left) return@putBack null
            repeat(UNDO_TRIES) {
                if (phone.write(DeviceSetting.VOLUME_MEDIA, original) in PUT) return@putBack null
                delay(FADE_EVERY)
            }
            host.restoreFailed(listOf(DeviceSetting.VOLUME_MEDIA))
            null
        }
    }

    /** The timer has already gone on: whatever that execution answers does not count any more. */
    private fun abort(changes: Changes) {
        val stopped = execution
        stopped?.phone?.stop()
        execution = null
        faded = null
        volumeTaken = false
        putBack {
            // Its last step may be halfway, like a Bluetooth that is turning off.
            stopped?.job?.join()
            Event.Aborted(Executor(phone).restore(changes).also(::tell))
        }
    }

    /**
     * With an execution in progress, the pending changes become part of its own. Without an answer, `Engine` gives the
     * order again in a while, and that is also how what a call does not let put back waits for it to end.
     */
    private suspend fun restore(changes: Changes, byHand: Boolean) {
        if (execution != null || restoring?.isActive == true) return
        if (!byHand && phone.callOrAlarm() && changes.any { (setting, change) -> spoilsCall(setting, change.before, phone.read(setting)) }) return
        restoring = putBack { Event.Restored(Executor(phone).restore(changes).also(::tell)) }
    }

    private fun tell(report: List<StepResult>) {
        val failed = report.filter { it.failed }.mapNotNull { it.setting }
        if (failed.isNotEmpty()) host.restoreFailed(failed)
    }

    /** Runs after whatever was already being put back. `work` returns the event with the answer, if it has one. */
    private fun putBack(work: suspend () -> Event?): Job {
        val previous = puttingBack
        lateinit var mine: Job
        mine = scope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            host.awaitForeground()
            val answer = try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                host.problem("Putting things back failed", error)
                null
            }
            // Awaited: an execution waits for this job, and it needs the changes already marked as put back.
            turn {
                if (puttingBack === mine) puttingBack = null
                if (answer != null) handle(answer) else settle()
            }.join()
        }
        puttingBack = mine
        mine.start()
        return mine
    }

    private fun abandon(execution: Execution) {
        execution.job?.cancel()
        this.execution = null
    }

    private fun execute(running: Session.Running) {
        if (execution != null) return
        val mine = Execution(StoppablePhone(phone))
        execution = mine
        val previous = puttingBack
        val mediaVolume = running.mediaVolume.takeUnless { volumeTaken }
        mine.job = scope.launch {
            try {
                previous?.join()
                host.awaitForeground()
                val report = finish(mine, running, mediaVolume)
                turn {
                    // The person answered halfway: it was already let go.
                    if (execution !== mine) return@turn
                    release(mine)
                    if (report == null) settle() else handle(Event.Executed(report))
                }.await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                host.problem("The execution was lost", error)
                turn {
                    release(mine)
                    settle()
                }
            }
        }
    }

    private fun release(mine: Execution) {
        if (execution !== mine) return
        execution = null
        faded = null
        volumeTaken = false
    }

    /** null: it was no longer needed when it was about to begin. */
    private suspend fun finish(mine: Execution, running: Session.Running, mediaVolume: Int?): List<StepResult>? {
        val executor = Executor(mine.phone)
        // If it cannot be looked at, nothing is touched, and `Engine` tries again in a while.
        val changes = executor.snapshot(running.profile, mediaVolume, running.mediaOutput).reachable(phone)
        mine.phone.saved = changes.keys
        val began = turn {
            if (execution !== mine) return@turn false
            mine.began = true
            handle(Event.Began(changes))
            current().session is Session.Executing
        }.await()
        if (!began) return null
        val closes = running.profile.actions.closing.mode != CloseMode.NONE
        return try {
            if (closes) phone.keepScreenOn(true)
            run(executor, running, mediaVolume)
        } finally {
            if (closes) phone.keepScreenOn(false)
        }
    }

    private suspend fun run(executor: Executor, running: Session.Running, mediaVolume: Int?): List<StepResult> = try {
        executor.run(running.profile, running.startedAt, mediaVolume, running.mediaOutput)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        host.problem("The execution failed", error)
        emptyList()
    }

    companion object {
        /** Minutes left for a call that is in the way when the time comes. */
        const val CALL_DELAY = 10
        const val MAX_CALL_DELAYS = 6
        private const val FADE_EVERY = 1_000L
        private const val UNDO_TRIES = 3

        /** Never at once: if something did not change, it would go round and round. */
        private const val SOON = 1_000L
        private val PUT = setOf(Outcome.DONE, Outcome.ALREADY)
    }
}
