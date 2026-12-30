package app.dozeoff.system

import app.dozeoff.core.AppResult
import app.dozeoff.core.Outcome
import kotlinx.coroutines.delay

/** What is on screen while closing. */
internal sealed interface Front {
    /** `label`: the name of the app whose details were asked for is written on it. */
    data class Details(val nodes: List<UiNode>, val label: Boolean) : Front

    /** Another app: the details have not arrived yet, or the person has left. */
    data object Elsewhere : Front

    /** In between two screens, or it cannot be read. */
    data object Unknown : Front
}

/** The hands: it opens the details of an app, reads the screen and presses. */
internal interface Hands {
    fun open(packageName: String): Boolean
    fun look(packageName: String): Front

    /** An index of the last `look`. */
    fun press(index: Int): Boolean
    fun isStopped(packageName: String): Boolean

    /** The button may be further down, with the phone lying on its side. */
    fun scroll()

    /** Out of the details, so that they are not taken for the ones of the next app. */
    fun leave()
}

/** Closes the apps one by one, as a person would. `giveUp`: with an outcome, everything left ends with it. */
internal class AppCloser(
    private val hands: Hands, private val forceStop: ForceStop, private val now: () -> Long,
    private val giveUp: () -> Outcome?, private val onPersonLeft: () -> Unit = {},
) {
    private var personLeft = false

    /** Apps in a row whose details never appeared: this phone does not let them be opened from here. */
    private var unopened = 0

    suspend fun close(packages: List<String>): List<AppResult> {
        val limit = now() + TOTAL_LIMIT
        return packages.map { packageName ->
            AppResult(
                packageName,
                when {
                    personLeft || unopened >= 2 || now() >= limit -> Outcome.FAILED
                    hands.isStopped(packageName) -> Outcome.ALREADY
                    else -> giveUp() ?: closeOne(packageName, limit).also { if (!personLeft) hands.leave() }
                },
            )
        }
    }

    private suspend fun closeOne(packageName: String, totalLimit: Long): Outcome {
        // A slow phone takes many seconds to open the settings for the first time. That time is not the one for pressing.
        var limit = minOf(totalLimit, now() + if (unopened == 0) OPEN_LIMIT else APP_LIMIT)
        if (!hands.open(packageName)) return Outcome.FAILED
        var seen = false
        var seenAt = 0L
        var awayFor = 0
        var pressedIn: Int? = null
        var pressedAt = 0L
        var scrolledAt = 0L
        while (now() < limit) {
            delay(POLL)
            giveUp()?.let { return it }
            if (hands.isStopped(packageName)) return Outcome.DONE
            when (val front = hands.look(packageName)) {
                is Front.Details -> {
                    awayFor = 0
                    val window = pressedIn
                    if (window == null) {
                        // The details of another app: the previous one, or whatever the person had in the settings.
                        if (!front.label) continue
                        if (!seen) {
                            seen = true
                            seenAt = now()
                            scrolledAt = seenAt
                            limit = minOf(totalLimit, seenAt + APP_LIMIT)
                        }
                        unopened = 0
                        val choice = forceStop.button(front.nodes)
                        if (choice is Choice.Press && hands.press(choice.index)) {
                            pressedIn = front.nodes[choice.index].window
                            pressedAt = now()
                        }
                        // In grey for longer than it takes to load: it is open, and this phone does not let it be stopped.
                        if (choice == Choice.Disabled && now() - seenAt > DISABLED_WAIT) return Outcome.FAILED
                        if (choice == Choice.NotFound && now() - scrolledAt > SCROLL_WAIT) {
                            scrolledAt = now()
                            hands.scroll()
                        }
                    } else {
                        val choice = forceStop.confirmation(front.nodes, window)
                        if (choice is Choice.Press) {
                            hands.press(choice.index)
                            return if (stopsWithin(packageName, STOP_WAIT)) Outcome.DONE else Outcome.FAILED
                        }
                        // The first press was lost: some screens do not listen until they finish appearing.
                        if (now() - pressedAt > PRESS_WAIT) pressedIn = null
                    }
                }
                Front.Elsewhere -> {
                    awayFor += 1
                    // It was there and is not any more: the person is awake and doing something else.
                    if (seen && awayFor >= AWAY) {
                        personLeft = true
                        onPersonLeft()
                        return Outcome.FAILED
                    }
                }
                Front.Unknown -> Unit
            }
        }
        if (!seen) unopened += 1
        return Outcome.FAILED
    }

    private suspend fun stopsWithin(packageName: String, wait: Long): Boolean {
        val limit = now() + wait
        while (now() < limit) {
            if (hands.isStopped(packageName)) return true
            delay(POLL)
        }
        return hands.isStopped(packageName)
    }

    companion object {
        /** Together with the rest of the steps, below `Engine.STUCK`. */
        const val TOTAL_LIMIT = 90_000L

        /** Until the details appear, and from then on. */
        const val OPEN_LIMIT = 15_000L
        const val APP_LIMIT = 8_000L
        private const val POLL = 120L
        private const val DISABLED_WAIT = 2_500L
        private const val SCROLL_WAIT = 1_500L
        private const val PRESS_WAIT = 2_500L
        private const val STOP_WAIT = 5_000L
        private const val AWAY = 6
    }
}
