package app.dozeoff.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.dozeoff.core.ClockChoice
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.MINUTE
import app.dozeoff.core.Session
import app.dozeoff.core.Settings
import app.dozeoff.core.WarningAlert
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All the notifications. `settings`: to write the hours as the person chose. */
internal class Notices(private val context: Context, private val screens: Screens, private val own: OwnScreen, private val settings: () -> Settings?) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Volatile
    private var asked: NotificationCompat.Builder? = null

    /** Once created, only the person can change how a channel sounds: that is why there is one per kind of alert. */
    private enum class Channel(val id: String, val label: Int, val about: Int, val importance: Int) {
        PROGRESS("progress", R.string.dozeoff_channel_progress, R.string.dozeoff_channel_progress_about, NotificationManager.IMPORTANCE_LOW),
        ASK_SILENT("ask_silent", R.string.dozeoff_channel_ask_silent, R.string.dozeoff_channel_ask_about, NotificationManager.IMPORTANCE_HIGH),
        ASK_VIBRATE("ask_vibrate", R.string.dozeoff_channel_ask_vibrate, R.string.dozeoff_channel_ask_about, NotificationManager.IMPORTANCE_HIGH),
        ASK_SOUND("ask_sound", R.string.dozeoff_channel_ask_sound, R.string.dozeoff_channel_ask_about, NotificationManager.IMPORTANCE_HIGH),
        PROBLEMS("problems", R.string.dozeoff_channel_problems, R.string.dozeoff_channel_problems_about, NotificationManager.IMPORTANCE_LOW),
    }

    /**
     * Not when the app is created: with this targetSdk, Android 13 or later asks for the permission of notifications by
     * itself when the first channel appears, only once, and it has to be when the person knows why.
     */
    fun createChannels() = try {
        manager.createNotificationChannels(channels())
    } catch (error: RuntimeException) {
        // The service calls this too, and it must not fall with it: without channels, `ask` answers that nobody sees the question.
        DozeoffSystem.report("The channels cannot be created", error)
    }

    private fun channels(): List<NotificationChannel> =
        Channel.entries.map { channel ->
            NotificationChannel(channel.id, context.getString(channel.label), channel.importance).apply {
                description = context.getString(channel.about)
                setSound(null, null)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                if (channel == Channel.ASK_SOUND) {
                    val sound = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName)
                        // By name: the number changes between versions and the channel keeps it for ever.
                        .appendPath("raw").appendPath(context.resources.getResourceEntryName(R.raw.dozeoff_question)).build()
                    setSound(
                        sound,
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                }
                // Only counts with the access to "Do not disturb", and until the person decides otherwise.
                setBypassDnd(channel.importance == NotificationManager.IMPORTANCE_HIGH)
                enableVibration(channel == Channel.ASK_VIBRATE)
                // Two short ones: enough for a hand that is holding the phone, not to wake anybody up.
                if (channel == Channel.ASK_VIBRATE) vibrationPattern = longArrayOf(0, 180, 160, 180)
            }
        }

    fun channelsCreated(): Boolean = manager.notificationChannels.isNotEmpty()

    /** Whether the question will be seen: the app and its channels are allowed. */
    fun allowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        Channel.entries.none { it != Channel.PROBLEMS && turnedDown(it) }

    /** Less than what it needs to be seen. The person can do it at any moment from the settings. */
    private fun turnedDown(channel: Channel) = manager.getNotificationChannel(channel.id)?.importance.let { it != null && it < channel.importance }

    /** Says how far it reaches: with "Do not disturb" or a channel turned down, a notification is not enough. */
    fun ask(running: Session.Running): Reach {
        createChannels()
        val warning = running.profile.warning
        val channel = warning.alert.channel
        val open = PendingIntent.getActivity(context, 1, question(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = context.getString(R.string.dozeoff_ask_text, running.profile.name, hour(running.endAt))
            // "7:50 p. m." already brings its own.
            .replace("..", ".")
        val builder = base(channel)
            .setContentTitle(context.getString(R.string.dozeoff_ask_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // "Alarm or timer": it is a timer, and with "Do not disturb" on it is what goes through.
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .countingDownTo(running.endAt)
            .setContentIntent(open)
            .setTimeoutAfter((running.endAt - System.currentTimeMillis()).coerceAtLeast(0) + MINUTE)
        // It stays on top until it is touched. The app already shows the question by itself, and it would cover it.
        if (!own.inFront) builder.setFullScreenIntent(open, true)
        for (minutes in warning.extendOptions.take(2)) builder.addAction(0, extension(minutes), extend(minutes))
        builder.addAction(0, context.getString(R.string.dozeoff_cancel), cancel())
        asked = builder
        val posted = post(ASK_ID, builder.build())
        val now = manager.getNotificationChannel(channel.id)
        return reachOfQuestion(
            posted && NotificationManagerCompat.from(context).areNotificationsEnabled(),
            now?.importance ?: NotificationManager.IMPORTANCE_NONE, manager.currentInterruptionFilter, now?.canBypassDnd() == true, alarmsPass(),
        )
    }

    /** With the question already on the whole screen, the notification goes back to its place: on top, it would cover it. */
    @Synchronized
    fun stepAside() {
        val builder = asked ?: return
        post(ASK_ID, builder.setFullScreenIntent(null, false).build())
    }

    fun question(): Intent = Intent(context, screens.warning).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /**
     * Whether the priority mode of the person lets alarms through. Without the access it cannot be known, and as it comes it
     * does. Before Android 9 they always go through.
     */
    private fun alarmsPass(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !manager.isNotificationPolicyAccessGranted ||
        manager.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0

    fun couldNotAsk(profileName: String) {
        stopAsking()
        problem(ASK_PROBLEM_ID, context.getString(R.string.dozeoff_not_asked_title), context.getString(R.string.dozeoff_not_asked_text, profileName))
    }

    /** The question as it will be, without a timer behind: on some phones it is the only way to know whether it is seen. */
    fun sample(alert: WarningAlert) {
        createChannels()
        // Again from the start, or it would not alert the second time.
        manager.cancel(SAMPLE_ID)
        val text = context.getString(R.string.dozeoff_sample_text)
        post(
            SAMPLE_ID,
            base(alert.channel).setOngoing(false).setAutoCancel(true)
                .setContentTitle(context.getString(R.string.dozeoff_ask_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(openMain())
                .setTimeoutAfter(MINUTE)
                .addAction(0, context.getString(R.string.dozeoff_sample_seen), order(0, Intent(context, OrderReceiver::class.java).setAction(OrderReceiver.SAMPLE_SEEN)))
                .build(),
        )
    }

    fun removeSample() = manager.cancel(SAMPLE_ID)

    private val WarningAlert.channel: Channel
        get() = when (this) {
            WarningAlert.SILENT -> Channel.ASK_SILENT
            WarningAlert.VIBRATE -> Channel.ASK_VIBRATE
            WarningAlert.SOUND -> Channel.ASK_SOUND
        }

    /** Answered while the screen was opening: nothing has to put it back. */
    @Synchronized
    fun stopAsking() {
        asked = null
        manager.cancel(ASK_ID)
    }

    fun showProgress(progress: Progress) {
        post(PROGRESS_ID, progress(progress))
    }

    /** null: the service had to show something before knowing what. */
    fun progress(progress: Progress?): Notification {
        createChannels()
        val builder = base(Channel.PROGRESS)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            // Without the 10 seconds of courtesy of Android 12.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openMain())
        when (progress) {
            is Progress.Counting -> {
                val running = progress.running
                builder.setContentTitle(context.getString(R.string.dozeoff_counting_title, running.profile.name, hour(running.endAt)))
                    .setContentText(context.getString(R.string.dozeoff_counting_text))
                    .countingDownTo(running.endAt)
                val minutes = running.profile.warning.extendOptions.firstOrNull() ?: 15
                builder.addAction(0, extension(minutes), extend(minutes))
                builder.addAction(0, context.getString(R.string.dozeoff_cancel), cancel())
            }
            is Progress.Finishing -> builder
                .setContentTitle(context.getString(R.string.dozeoff_finishing_title, progress.profileName))
                .setContentText(context.getString(R.string.dozeoff_finishing_text))
                .addAction(0, context.getString(R.string.dozeoff_stop), cancel())
            Progress.Restoring -> builder.setContentTitle(context.getString(R.string.dozeoff_restoring_title))
            null -> builder.setContentTitle(context.getString(R.string.dozeoff_preparing_title))
        }
        return builder.build()
    }

    fun restoreFailed(settings: List<DeviceSetting>) {
        val names = settings.map { context.getString(it.label) }.distinct().joinToString(", ")
        problem(RESTORE_PROBLEM_ID, context.getString(R.string.dozeoff_restore_failed_title), context.getString(R.string.dozeoff_restore_failed_text, names))
    }

    private fun problem(id: Int, title: String, text: String) {
        createChannels()
        post(
            id,
            base(Channel.PROBLEMS).setOngoing(false).setAutoCancel(true)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openMain())
                .build(),
        )
    }

    private fun base(channel: Channel) = NotificationCompat.Builder(context, channel.id)
        .setSmallIcon(R.drawable.dozeoff_ic_notice)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setLocalOnly(true)

    private fun NotificationCompat.Builder.countingDownTo(at: Long) =
        setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)

    private fun post(id: Int, notification: Notification): Boolean = try {
        manager.notify(id, notification)
        true
    } catch (error: RuntimeException) {
        DozeoffSystem.report("Notification refused", error)
        false
    }

    private fun openMain(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, screens.main).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun extend(minutes: Int) = order(minutes, Intent(context, OrderReceiver::class.java).setAction(OrderReceiver.EXTEND).putExtra(OrderReceiver.MINUTES, minutes))
    private fun cancel() = order(0, Intent(context, OrderReceiver::class.java).setAction(OrderReceiver.CANCEL))

    private fun order(code: Int, intent: Intent): PendingIntent = PendingIntent.getBroadcast(
        context, code, intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun extension(minutes: Int): String =
        if (minutes % 60 == 0) context.getString(R.string.dozeoff_extend_hours, minutes / 60) else context.getString(R.string.dozeoff_extend_minutes, minutes)

    private fun hour(at: Long): String {
        val full = when (settings()?.clock ?: ClockChoice.AUTO) {
            ClockChoice.AUTO -> DateFormat.is24HourFormat(context)
            ClockChoice.H24 -> true
            ClockChoice.H12 -> false
        }
        return SimpleDateFormat(if (full) "HH:mm" else "h:mm a", SPANISH).format(Date(at))
    }

    companion object {
        /** As the rest of the text, whatever the language of the phone. */
        private val SPANISH = Locale("es", "PE")
        const val PROGRESS_ID = 1
        private const val ASK_ID = 2
        private const val RESTORE_PROBLEM_ID = 3
        private const val SAMPLE_ID = 4
        private const val ASK_PROBLEM_ID = 5

        private val DeviceSetting.label: Int
            get() = when (this) {
                DeviceSetting.WIFI -> R.string.dozeoff_setting_wifi
                DeviceSetting.BLUETOOTH -> R.string.dozeoff_setting_bluetooth
                DeviceSetting.SYNC -> R.string.dozeoff_setting_sync
                DeviceSetting.DND -> R.string.dozeoff_setting_dnd
                DeviceSetting.VOLUME_MEDIA -> R.string.dozeoff_setting_volume_media
                DeviceSetting.VOLUME_RING -> R.string.dozeoff_setting_volume_ring
                DeviceSetting.VOLUME_NOTIFICATION -> R.string.dozeoff_setting_volume_notification
                DeviceSetting.VOLUME_SYSTEM -> R.string.dozeoff_setting_volume_system
                DeviceSetting.VOLUME_ALARM -> R.string.dozeoff_setting_volume_alarm
                DeviceSetting.AUTO_BRIGHTNESS, DeviceSetting.BRIGHTNESS -> R.string.dozeoff_setting_brightness
                DeviceSetting.SCREEN_TIMEOUT -> R.string.dozeoff_setting_screen_timeout
            }
    }
}
