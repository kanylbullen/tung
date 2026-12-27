package io.github.kanylbullen.tung.timer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.kanylbullen.tung.data.R
import io.github.kanylbullen.tung.data.TungHost
import java.util.concurrent.atomic.AtomicLong

/**
 * What happens when a rest is over: with the app in the background and
 * notifications allowed, a "Rest over" notification whose channel vibrates (the
 * system's own path, which it does not drop for a background app); otherwise
 * (on screen, or no notification) the app vibrates itself, as an alarm.
 * Tapping the notification opens the active workout ([TungHost.openWorkoutIntent]).
 *
 * Both the alarm ([RestTimerReceiver]) and the countdown on screen can get
 * here for the same rest; whichever comes first alerts and the other is a no-op.
 */
object RestAlerts {

    /** The channel vibrates itself (#215); the first one, "rest_timer", did not, so it is replaced, not changed. */
    const val CHANNEL_ID = "rest_timer_alert"
    private const val OLD_CHANNEL_ID = "rest_timer"
    const val NOTIFICATION_ID = 1

    /** Duration pattern: three short pulses, strong enough to feel through a pocket. */
    private val PATTERN = longArrayOf(0, 350, 150, 350, 150, 350)

    private val lastAlerted = AtomicLong(Long.MIN_VALUE)

    fun restOver(context: Context, workoutId: String, endsAtMillis: Long) {
        if (lastAlerted.getAndSet(endsAtMillis) == endsAtMillis) return
        val host = context.applicationContext as? TungHost
        // The channel's own vibration is the buzz when the notification is posted: a second one from here would double it.
        val notified = host != null && !host.isInForeground && notify(context, host, workoutId)
        if (!notified) vibrate(context)
    }

    fun cancelNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun vibrate(context: Context) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        if (vibrator?.hasVibrator() != true) return
        val effect = VibrationEffect.createWaveform(PATTERN, -1)
        // An alarm's usage (#280): from Android 13 the system drops a vibration
        // from an app in the background unless its usage is an alarm, a ringtone
        // or a call, so without it the buzz only came while the app was on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, ALARM_AUDIO)
        }
    }

    private val ALARM_AUDIO: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun notify(context: Context, host: TungHost, workoutId: String): Boolean {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        if (!allowed || !manager.areNotificationsEnabled()) return false
        ensureChannel(context)
        // The user can switch the channel, or just its vibration, off in the system's settings: then the
        // notification is no buzz (or no alert at all), so the app vibrates itself as before.
        val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL_ID)
        if (channel != null && (channel.importance == NotificationManager.IMPORTANCE_NONE || !channel.shouldVibrate())) return false
        val open = PendingIntent.getActivity(
            context,
            0,
            host.openWorkoutIntent(workoutId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(host.notificationIcon)
            .setContentTitle(context.getString(R.string.rest_over))
            .setContentText(context.getString(R.string.rest_over_text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            // Permission withdrawn between the check and the call: the caller vibrates instead.
            false
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.rest_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.rest_channel_description)
            enableVibration(true)
            vibrationPattern = PATTERN
        }
        manager.createNotificationChannel(channel)
    }
}
