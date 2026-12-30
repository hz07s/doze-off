package app.dozeoff.system

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import androidx.core.net.toUri
import app.dozeoff.core.AppClosing
import app.dozeoff.core.AppResult
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Dnd
import app.dozeoff.core.Engine
import app.dozeoff.core.Outcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

@Suppress("DEPRECATION") // Turning Wi-Fi and Bluetooth off only exists for a targetSdk like this one (D2).
internal class AndroidPhone(private val context: Context, private val opened: OpenedApps) : Phone {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val wifi: WifiManager? = context.getSystemService(WifiManager::class.java)
    private val bluetooth: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val resolver: ContentResolver = context.contentResolver

    private val configuredBrightness: Int by lazy(::askBrightness)

    /** What the brand says. There is no public way of asking for it. */
    @SuppressLint("DiscouragedApi")
    private fun askBrightness(): Int {
        val id = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        return if (id == 0) 255 else Resources.getSystem().getInteger(id)
    }

    /** The highest one seen: once the app dims the screen, the current one does not tell the scale any more. */
    @Volatile
    private var highestBrightness = 0

    private fun brightnessMax(): Int {
        highestBrightness = maxOf(highestBrightness, Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 0))
        return brightnessTop(configuredBrightness, highestBrightness, Build.VERSION.SDK_INT)
    }

    override fun supports(setting: DeviceSetting): Boolean = when (setting) {
        DeviceSetting.WIFI -> wifi != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
        DeviceSetting.BLUETOOTH -> bluetooth != null
        in VOLUMES -> !audio.isVolumeFixed
        else -> true
    }

    /** Only the media one: the ringtone also sounds on the loudspeaker with headphones on, and that is the volume it uses. */
    override fun output(setting: DeviceSetting): String? = if (setting != DeviceSetting.VOLUME_MEDIA) null else try {
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).map { it.type }
        } else {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        }
        outputOf(types, EXTERNAL_OUTPUTS)
    } catch (error: RuntimeException) {
        DozeoffSystem.report("The audio output cannot be known", error)
        null
    }

    /**
     * The mode alone is not enough: with the ringer on vibrate it does not change, nor with an alarm clock. A call that
     * only vibrates is still not noticed.
     */
    override fun callOrAlarm(): Boolean =
        audio.mode in CALL_MODES || audio.activePlaybackConfigurations.any { it.audioAttributes.usage in RINGING }

    private val screen = power.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "dozeoff:closing").apply { setReferenceCounted(false) }

    override fun keepScreenOn(on: Boolean) {
        if (!on) return if (screen.isHeld) screen.release() else Unit
        if (power.isInteractive) screen.acquire(SCREEN_LIMIT)
    }

    override suspend fun read(setting: DeviceSetting): Int? = try {
        now(setting)
    } catch (error: Exception) {
        DozeoffSystem.report("$setting cannot be read", error)
        null
    }

    private fun now(setting: DeviceSetting): Int? = when (setting) {
        DeviceSetting.WIFI -> wifi?.let { bit(it.isWifiEnabled) }
        DeviceSetting.BLUETOOTH -> bluetooth?.let { bit(it.isEnabled) }
        DeviceSetting.SYNC -> bit(ContentResolver.getMasterSyncAutomatically())
        DeviceSetting.DND -> notifications.currentInterruptionFilter.takeIf { it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
        DeviceSetting.AUTO_BRIGHTNESS -> Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        DeviceSetting.BRIGHTNESS -> Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        DeviceSetting.SCREEN_TIMEOUT -> Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT)
        else -> audio.getStreamVolume(stream(setting))
    }

    override suspend fun write(setting: DeviceSetting, value: Int): Outcome {
        if (callOrAlarm() && spoilsCall(setting, value, read(setting))) return Outcome.FAILED
        val target = reachable(setting, value)
        if (read(setting) == target) return Outcome.ALREADY
        if (setting == DeviceSetting.DND && !notifications.isNotificationPolicyAccessGranted) return Outcome.NO_ACCESS
        if (setting in SYSTEM_SETTINGS && !Settings.System.canWrite(context)) return Outcome.NO_ACCESS
        return try {
            val accepted = order(setting, target)
            when {
                !accepted -> Outcome.FAILED
                !settled(setting, target) -> Outcome.FAILED
                else -> {
                    // Leaving "Do not disturb" gives the ringer its mode back a moment later, over any volume written meanwhile.
                    if (setting == DeviceSetting.DND) delay(DND_SETTLES)
                    Outcome.DONE
                }
            }
        } catch (error: SecurityException) {
            DozeoffSystem.report("$setting is not allowed", error)
            Outcome.NO_ACCESS
        } catch (error: RuntimeException) {
            DozeoffSystem.report("$setting failed", error)
            Outcome.FAILED
        }
    }

    /** False: the system refused right away. */
    @SuppressLint("MissingPermission")
    private fun order(setting: DeviceSetting, value: Int): Boolean {
        when (setting) {
            DeviceSetting.WIFI -> return wifi?.setWifiEnabled(value == 1) ?: false
            DeviceSetting.BLUETOOTH -> return bluetooth?.let { if (value == 1) it.enable() else it.disable() } ?: false
            DeviceSetting.SYNC -> ContentResolver.setMasterSyncAutomatically(value == 1)
            DeviceSetting.DND -> notifications.setInterruptionFilter(value)
            DeviceSetting.AUTO_BRIGHTNESS -> return Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, value)
            DeviceSetting.BRIGHTNESS -> return Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, value)
            DeviceSetting.SCREEN_TIMEOUT -> return Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, value)
            else -> audio.setStreamVolume(stream(setting), value, 0)
        }
        return true
    }

    /** Nothing is taken for done without looking: Android ignores several of these orders without an error. */
    private suspend fun settled(setting: DeviceSetting, value: Int): Boolean {
        val limit = when (setting) {
            DeviceSetting.WIFI, DeviceSetting.BLUETOOTH -> RADIO_WAIT
            else -> SETTING_WAIT
        }
        return withTimeoutOrNull(limit) {
            while (read(setting) != value) delay(POLL)
            true
        } ?: false
    }

    override fun reachable(setting: DeviceSetting, value: Int): Int =
        if (setting in VOLUMES) value.coerceIn(min(setting), max(setting)) else value

    /** Before Android 9 all of these could go down to 0. */
    private fun min(setting: DeviceSetting) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(stream(setting)) else 0

    override fun max(setting: DeviceSetting): Int = when (setting) {
        DeviceSetting.BRIGHTNESS -> brightnessMax()
        in VOLUMES -> audio.getStreamMaxVolume(stream(setting))
        else -> 1
    }

    override fun dndValue(dnd: Dnd): Int = when (dnd) {
        Dnd.LEAVE -> NotificationManager.INTERRUPTION_FILTER_ALL
        Dnd.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        Dnd.ALARMS_ONLY -> NotificationManager.INTERRUPTION_FILTER_ALARMS
        Dnd.SILENCE -> NotificationManager.INTERRUPTION_FILTER_NONE
    }

    override suspend fun stopMedia(): Outcome {
        if (callOrAlarm()) return Outcome.FAILED
        if (!audio.isMusicActive) return Outcome.ALREADY
        // Permanent: with a transient one the players start again as soon as it is given back.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            .setOnAudioFocusChangeListener { }
            .build()
        return try {
            audio.requestAudioFocus(focus)
            if (quiet()) return Outcome.DONE
            // Some players ignore the focus, and others only obey the button of the headphones.
            repeat(2) {
                press(KeyEvent.KEYCODE_MEDIA_PAUSE)
                if (quiet()) return Outcome.DONE
            }
            press(KeyEvent.KEYCODE_MEDIA_STOP)
            if (quiet()) Outcome.DONE else Outcome.FAILED
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
    }

    private fun press(key: Int) {
        val at = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, key, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_UP, key, 0))
    }

    /** Two silences in a row: a player can stop for an instant between two songs. */
    private suspend fun quiet(): Boolean = withTimeoutOrNull(MEDIA_WAIT) {
        var silences = 0
        while (silences < 2) {
            delay(POLL * 2)
            silences = if (audio.isMusicActive) 0 else silences + 1
        }
        true
    } ?: false

    override suspend fun appsToClose(closing: AppClosing, since: Long): List<String> {
        val kept = protectedPackages()
        val launchable = launchableApps(context).map { it.packageName }.toSet()
        val home = homePackages()
        val used = opened.usedSince(since)
        val visible = DozeoffAccessibility.current?.packagesOnScreen().orEmpty().filter { it != context.packageName }
        val onScreen = visible.filter { it in launchable || it in home }.ifEmpty {
            // The question of this app is on top: what matters is what was behind it.
            listOfNotNull(opened.last { it != context.packageName && (it in launchable || it in home) })
        }
        return packagesToClose(closing, onScreen, used, launchable, kept, messagingApps())
    }

    override suspend fun protectedApps(closing: AppClosing): List<String> =
        protectedAmongChosen(closing, launchableApps(context).map { it.packageName }.toSet(), protectedPackages())

    /** The list, and whatever says that it sends messages. */
    fun messagingApps(): (String) -> Boolean {
        val handlers = lookUp { handlers(Intent(Intent.ACTION_SENDTO, "smsto:".toUri())) } + lookUp { handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)) }
        return { it in handlers || isMessaging(it) }
    }

    /** What one brand does not have, or does not let be asked, does not leave the rest unprotected. */
    private fun lookUp(ask: () -> Collection<String?>): Set<String> = try {
        ask().filterNotNull().toSet()
    } catch (error: RuntimeException) {
        DozeoffSystem.report("Something of the phone cannot be asked", error)
        emptySet()
    }

    private fun homePackages(): Set<String> = lookUp { handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }

    @SuppressLint("QueryPermissionsNeeded") // With targetSdk 28 every app is in sight.
    private fun handlers(intent: Intent): Set<String> =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet()

    /** Never closed, in any mode. */
    fun protectedPackages(): Set<String> = buildSet {
        add(context.packageName)
        addAll(NEVER_CLOSED)
        addAll(homePackages())
        addAll(lookUp { listOf(Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')) })
        addAll(lookUp { listOf(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) })
        addAll(lookUp { handlers(Intent(Settings.ACTION_SETTINGS)) })
        addAll(lookUp { handlers(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) })
        // Stopping an alarm clock erases its alarms: tomorrow nobody would wake up.
        addAll(lookUp { handlers(Intent(AlarmClock.ACTION_SHOW_ALARMS)) + handlers(Intent(AlarmClock.ACTION_SET_ALARM)) })
        addAll(lookUp { listOf(context.getSystemService(AlarmManager::class.java).nextAlarmClock?.showIntent?.creatorPackage) })
        // When one is stopped, Android takes its accessibility away for good: a password manager, hearing aids, a reader.
        addAll(
            lookUp {
                context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .map { it.resolveInfo?.serviceInfo?.packageName }
            },
        )
        // A stopped app receives nothing until it is opened again, and this one has the codes and the emergencies.
        addAll(lookUp { listOf(Telephony.Sms.getDefaultSmsPackage(context)) })
    }

    /** Without the service it is not known which ones were used, and the report must not say that there were none. */
    override suspend fun closingBarrier(): Outcome? = if (connectedAccessibility(context) == null) Outcome.NO_ACCESS else null

    override suspend fun closeApps(packages: List<String>, stopped: () -> Boolean, personLeft: () -> Unit): List<AppResult> {
        if (packages.isEmpty()) return emptyList()
        fun all(outcome: Outcome) = packages.map { AppResult(it, outcome) }
        // The app of the call may be any of them.
        if (callOrAlarm()) return all(Outcome.FAILED)
        if (locked()) return all(Outcome.LOCKED)
        val service = connectedAccessibility(context) ?: return all(Outcome.NO_ACCESS)
        return service.closeApps(packages, giveUp = {
            when {
                locked() -> Outcome.LOCKED
                stopped() || callOrAlarm() -> Outcome.FAILED
                else -> null
            }
        }, personLeft = personLeft, isStopped = ::isStopped)
    }

    /** With the screen off nothing can be pressed either, and turning it on could wake the person up. */
    private fun locked() = keyguard.isKeyguardLocked || !power.isInteractive

    private fun isStopped(packageName: String): Boolean = try {
        context.packageManager.getApplicationInfo(packageName, 0).flags and ApplicationInfo.FLAG_STOPPED != 0
    } catch (_: PackageManager.NameNotFoundException) {
        // It was uninstalled: closed for good.
        true
    }

    override suspend fun goHome(): Outcome {
        if (locked()) return Outcome.LOCKED
        val service = connectedAccessibility(context) ?: return Outcome.NO_ACCESS
        return if (service.goHome()) Outcome.DONE else Outcome.FAILED
    }

    override suspend fun lockScreen(): Outcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return Outcome.UNSUPPORTED
        if (!power.isInteractive) return Outcome.ALREADY
        val service = connectedAccessibility(context) ?: return Outcome.NO_ACCESS
        if (!service.lock()) return Outcome.FAILED
        val off = withTimeoutOrNull(LOCK_WAIT) {
            while (power.isInteractive && !keyguard.isKeyguardLocked) delay(POLL)
            true
        }
        return if (off == true) Outcome.DONE else Outcome.FAILED
    }

    private companion object {
        const val POLL = 100L
        const val SETTING_WAIT = 1_000L
        const val RADIO_WAIT = 12_000L
        const val DND_SETTLES = 400L
        const val MEDIA_WAIT = 1_800L
        const val LOCK_WAIT = 3_000L
        const val SCREEN_LIMIT = Engine.STUCK

        val VOLUMES = setOf(
            DeviceSetting.VOLUME_MEDIA, DeviceSetting.VOLUME_RING, DeviceSetting.VOLUME_NOTIFICATION,
            DeviceSetting.VOLUME_SYSTEM, DeviceSetting.VOLUME_ALARM,
        )
        val SYSTEM_SETTINGS = setOf(DeviceSetting.AUTO_BRIGHTNESS, DeviceSetting.BRIGHTNESS, DeviceSetting.SCREEN_TIMEOUT)

        /** Those of `AudioDeviceInfo` with a volume of their own: wired, Bluetooth (classic and LE), USB, HDMI, dock and hearing aids. */
        val EXTERNAL_OUTPUTS = setOf(3, 4, 5, 6, 8, 9, 10, 11, 12, 13, 22, 23, 26, 27, 29, 30, 31, 33, 34, 35)

        val RINGING = setOf(AudioAttributes.USAGE_ALARM, AudioAttributes.USAGE_NOTIFICATION_RINGTONE)

        /** Ringing, on the phone, on an internet call, and the three of the assistants that answer (API 30 and 33). */
        val CALL_MODES = setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, 4, 5, 6)

        val NEVER_CLOSED = setOf(
            "android", "com.android.systemui", "com.android.settings", "com.miui.securitycenter",
            "com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.samsung.android.incallui",
        )

        fun bit(on: Boolean) = if (on) 1 else 0

        fun stream(setting: DeviceSetting): Int = when (setting) {
            DeviceSetting.VOLUME_MEDIA -> AudioManager.STREAM_MUSIC
            DeviceSetting.VOLUME_RING -> AudioManager.STREAM_RING
            DeviceSetting.VOLUME_NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            DeviceSetting.VOLUME_SYSTEM -> AudioManager.STREAM_SYSTEM
            DeviceSetting.VOLUME_ALARM -> AudioManager.STREAM_ALARM
            else -> error("$setting is not a volume")
        }
    }
}
