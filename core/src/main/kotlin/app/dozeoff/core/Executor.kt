package app.dozeoff.core

import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

enum class Step { STOP_MEDIA, SETTING, CLOSE_APPS, GO_HOME, LOCK_SCREEN }

@Serializable
data class StepResult(
    val step: Step,
    val outcome: Outcome,
    /** Only with `SETTING`. */
    val setting: DeviceSetting? = null,
    /** Only with `CLOSE_APPS`. */
    val apps: List<AppResult> = emptyList(),
    /** How the settings it moved really were afterwards: a phone can accept a value and stay at another. */
    val left: Changed = emptyMap(),
) {
    val failed: Boolean get() = outcome != Outcome.DONE && outcome != Outcome.ALREADY
}

typealias Changed = Map<DeviceSetting, Int>

/** `left`: how the app left it. If it is different later, somebody changed it and it is not touched. */
@Serializable
data class Change(
    val before: Int,
    val left: Int,
    /** Other values that are also the app's and not the person's: dying halfway, it may still be at one of them. */
    val found: Set<Int> = emptySet(),
    /** Volumes: where the sound was coming out. Headphones and loudspeaker each keep their own. */
    val output: String? = null,
)

/** Without knowing one of the two, it is taken for the same. */
fun sameOutput(one: String?, other: String?): Boolean = one == null || other == null || one == other

typealias Changes = Map<DeviceSetting, Change>

/**
 * An older pending change wins: what matters is how the phone was before the app touched it. Unless somebody changed it
 * between the two, because then it is that what counts. A volume at 0 proves nothing: "Do not disturb" makes it read so.
 */
fun Changes.over(newer: Changes): Changes = newer + mapValues { (setting, old) ->
    val new = newer[setting]
    when {
        new == null -> old
        // Two different volumes: the last one is where the person is listening.
        !sameOutput(old.output, new.output) -> new
        new.before == old.left || new.before in old.found || (new.before == 0 && setting in VOLUMES) -> Change(old.before, new.left, new.found + new.before, old.output)
        else -> new
    }
}

/** Once it is known how each setting was really left. What did not move has nothing to put back. */
internal fun Changes.settled(report: List<StepResult>): Changes {
    val left = report.fold(emptyMap<DeviceSetting, Int>()) { all, step -> all + step.left }
    return mapValues { (setting, change) -> left[setting]?.let { Change(change.before, it, output = change.output) } ?: change }
        .filterValues { it.before != it.left || it.found.any { found -> found != it.before } }
}

private val VOLUMES = setOf(
    DeviceSetting.VOLUME_MEDIA, DeviceSetting.VOLUME_RING, DeviceSetting.VOLUME_NOTIFICATION, DeviceSetting.VOLUME_SYSTEM, DeviceSetting.VOLUME_ALARM,
)

/** Turns a profile into orders for the phone, in the order that works. */
class Executor(private val device: Device) {
    /** The settings this profile changes, with the value each one must have. */
    fun targets(actions: Actions): Map<DeviceSetting, Int> = buildMap {
        for ((volume, percent) in actions.volumes) {
            val setting = volume.setting
            put(setting, portion(percent, device.max(setting)))
        }
        actions.brightness?.let {
            // First the automatic one off, or it would change the value back.
            put(DeviceSetting.AUTO_BRIGHTNESS, 0)
            put(DeviceSetting.BRIGHTNESS, portion(it, device.max(DeviceSetting.BRIGHTNESS)).coerceAtLeast(1))
        }
        actions.screenTimeoutSeconds?.let { put(DeviceSetting.SCREEN_TIMEOUT, it * 1000) }
        if (actions.syncOff) put(DeviceSetting.SYNC, 0)
        if (actions.dnd != Dnd.LEAVE) put(DeviceSetting.DND, device.dndValue(actions.dnd))
        if (actions.bluetoothOff) put(DeviceSetting.BLUETOOTH, 0)
        if (actions.wifiOff) put(DeviceSetting.WIFI, 0)
    }

    /**
     * How the phone is now, for whatever this profile is going to change. It is saved before touching anything.
     * Without the filter that is going to be respected. `mediaVolume`: the media volume before fading, if it was faded,
     * and `mediaOutput`, where it was sounding.
     */
    suspend fun snapshot(profile: Profile, mediaVolume: Int?, mediaOutput: String? = null): Changes {
        if (mediaVolume != null && movedFrom(mediaOutput)) {
            // The headphones came off halfway: theirs is the faded volume, at any step, and it waits for them.
            val faded = Change(mediaVolume, 0, (0 until mediaVolume).toSet(), mediaOutput)
            return mapOf(DeviceSetting.VOLUME_MEDIA to faded) + snapshot(profile, null)
        }
        val targets = targets(profile.actions)
        val changes = targets.mapNotNull { (setting, target) ->
            val before = (if (setting == DeviceSetting.VOLUME_MEDIA) mediaVolume else null) ?: runCatchingSuspend { device.read(setting) }
            before?.takeUnless { setting == DeviceSetting.DND && silentEnough(it, target) }?.let { setting to Change(it, target, output = outputOf(setting)) }
        }.toMap()
        // Faded: it stays down if the music does not stop, or if the app dies before putting it back.
        if (mediaVolume == null) return changes
        val now = runCatchingSuspend { device.read(DeviceSetting.VOLUME_MEDIA) }
        return changes + (DeviceSetting.VOLUME_MEDIA to Change(mediaVolume, targets[DeviceSetting.VOLUME_MEDIA] ?: 0, setOfNotNull(now) - mediaVolume, outputOf(DeviceSetting.VOLUME_MEDIA)))
    }

    private suspend fun outputOf(setting: DeviceSetting): String? = runCatchingSuspend { device.output(setting) }
    private suspend fun movedFrom(mediaOutput: String?) = !sameOutput(mediaOutput, outputOf(DeviceSetting.VOLUME_MEDIA))

    suspend fun run(profile: Profile, startedAt: Long, mediaVolume: Int?, mediaOutput: String? = null): List<StepResult> =
        steps(profile, startedAt, mediaVolume.takeUnless { movedFrom(mediaOutput) })

    private suspend fun steps(profile: Profile, startedAt: Long, mediaVolume: Int?): List<StepResult> = buildList {
        val actions = profile.actions
        var targets = targets(actions)
        val faded = mediaVolume != null && DeviceSetting.VOLUME_MEDIA !in targets
        var playing = true
        // The sound goes first: without headphones, Bluetooth off would send it to the loudspeaker.
        if (actions.stopMedia) {
            val stopped = StepResult(Step.STOP_MEDIA, guarded { device.stopMedia() })
            playing = stopped.failed
            if (faded && !playing) {
                // Nothing is playing: the volume lowered by the fade can go back.
                val back = move(mapOf(DeviceSetting.VOLUME_MEDIA to mediaVolume)).single()
                if (back.failed) addAll(listOf(stopped, back)) else add(stopped.copy(left = back.left))
            } else {
                add(stopped)
            }
        }
        // It keeps playing: at least the fade is completed, also when finishing halfway through it.
        if (faded && playing) targets = mapOf(DeviceSetting.VOLUME_MEDIA to 0) + targets
        // What disturbs or moves the screen, before the radios, which can take seconds.
        addAll(move(targets - LAST - DeviceSetting.SCREEN_TIMEOUT))
        addAll(move(targets.filterKeys { it in LAST }))
        if (actions.closing.mode != CloseMode.NONE) {
            var apps = emptyList<AppResult>()
            val outcome = guarded {
                // First, so that they are told about even if closing the rest breaks.
                apps = runCatchingSuspend { device.protectedApps(actions.closing) }.orEmpty().map { AppResult(it, Outcome.PROTECTED) }
                apps = device.closeApps(device.appsToClose(actions.closing, startedAt)) + apps
                // "There was nothing to close" is only true if it could be known.
                if (apps.isEmpty()) device.closingBarrier() ?: Outcome.ALREADY else summary(apps)
            }
            add(StepResult(Step.CLOSE_APPS, outcome, apps = apps))
        }
        // With the sound stopped nothing keeps the screen on, and with it off no app can be closed.
        addAll(move(targets.filterKeys { it == DeviceSetting.SCREEN_TIMEOUT }))
        if (actions.goHome) add(StepResult(Step.GO_HOME, guarded { device.goHome() }))
        // Always last: with the phone locked no other app can be closed.
        if (actions.lockScreen) add(StepResult(Step.LOCK_SCREEN, guarded { device.lockScreen() }))
    }

    /** Puts back what is still as the app left it. */
    suspend fun restore(changes: Changes): List<StepResult> = restoreOrder(changes).mapNotNull { (setting, change) ->
        if (!sameOutput(change.output, outputOf(setting))) return@mapNotNull StepResult(Step.SETTING, Outcome.OTHER_OUTPUT, setting = setting)
        val now = runCatchingSuspend { device.read(setting) }
        when (now) {
            change.before -> StepResult(Step.SETTING, Outcome.ALREADY, setting = setting)
            null, change.left, in change.found -> StepResult(Step.SETTING, guarded { device.write(setting, change.before) }, setting = setting)
            else -> null
        }
    }

    /** The brightness before turning the automatic one on again, and the filter first: with it, some volumes cannot be moved. */
    private fun restoreOrder(changes: Changes) = changes.entries.sortedBy { (setting, _) ->
        when (setting) {
            DeviceSetting.DND -> 0
            DeviceSetting.AUTO_BRIGHTNESS -> 2
            else -> 1
        }
    }

    /**
     * Moves all of them and only then looks at how they were left, because some drag others along: on many phones the
     * ringtone and the notifications share the volume.
     */
    private suspend fun move(targets: Changed): List<StepResult> = targets
        .map { (setting, value) ->
            val before = if (device.supports(setting)) runCatchingSuspend { device.read(setting) } else null
            val outcome = if (!device.supports(setting)) Outcome.UNSUPPORTED else when (before) {
                // Without knowing how it was, it could never be put back.
                null -> Outcome.FAILED
                value -> Outcome.ALREADY
                else -> if (setting == DeviceSetting.DND && silentEnough(before, value)) Outcome.ALREADY else guarded { device.write(setting, value) }
            }
            Triple(setting, before, outcome)
        }
        .map { (setting, before, outcome) ->
            val left = runCatchingSuspend { device.read(setting) } ?: targets.getValue(setting)
            // A filter that was respected is not the app's: if it had left another one before, that is the one it remembers.
            val respected = setting == DeviceSetting.DND && outcome == Outcome.ALREADY
            StepResult(Step.SETTING, outcome, setting = setting, left = if (before == null || respected) emptyMap() else mapOf(setting to left))
        }

    /**
     * Whether this filter already silences as much as the wanted one. Then it is left alone: lowering it would wake the
     * person up, and putting back one that was automatic (Bedtime) would leave it on by hand for ever.
     * The numbers of Android do not go by strictness; one that is not known counts as softer.
     */
    private fun silentEnough(filter: Int, wanted: Int): Boolean {
        val byStrictness = listOf(Dnd.PRIORITY, Dnd.ALARMS_ONLY, Dnd.SILENCE).map(device::dndValue)
        return filter == wanted || byStrictness.indexOf(filter).let { it >= 0 && it >= byStrictness.indexOf(wanted) }
    }

    /** One step that fails never stops the rest. */
    private suspend fun guarded(block: suspend () -> Outcome): Outcome = runCatchingSuspend(block) ?: Outcome.FAILED

    private suspend fun <T> runCatchingSuspend(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        private val WORST = listOf(
            Outcome.NO_ACCESS, Outcome.LOCKED, Outcome.FAILED, Outcome.OTHER_OUTPUT, Outcome.UNSUPPORTED, Outcome.PROTECTED, Outcome.DONE,
        )

        /** "Do not disturb" makes the volumes read as 0: they are looked at before it. */
        private val LAST = setOf(DeviceSetting.DND, DeviceSetting.BLUETOOTH, DeviceSetting.WIFI)

        val Volume.setting: DeviceSetting
            get() = when (this) {
                Volume.MEDIA -> DeviceSetting.VOLUME_MEDIA
                Volume.RING -> DeviceSetting.VOLUME_RING
                Volume.NOTIFICATION -> DeviceSetting.VOLUME_NOTIFICATION
                Volume.SYSTEM -> DeviceSetting.VOLUME_SYSTEM
                Volume.ALARM -> DeviceSetting.VOLUME_ALARM
            }

        /** Only 0 % is 0: a low volume must not end up as silence. */
        fun portion(percent: Int, max: Int): Int =
            (percent.coerceIn(0, 100) * max / 100.0).roundToInt().coerceAtLeast(if (percent > 0) minOf(1, max) else 0)

        /** The worst one, so that a failure is never hidden behind the ones that went well. */
        fun summary(apps: List<AppResult>): Outcome = when {
            apps.isEmpty() -> Outcome.ALREADY
            else -> WORST.firstOrNull { o -> apps.any { it.outcome == o } } ?: Outcome.ALREADY
        }
    }
}
