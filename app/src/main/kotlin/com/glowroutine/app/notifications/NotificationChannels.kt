package com.glowroutine.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object NotificationChannels {
    const val CHANNEL_REMINDERS = "glow_reminders_channel"
    const val CHANNEL_ALARM = "glow_alarm_channel"
    const val CHANNEL_ALARM_SERVICE = "glow_alarm_service_channel_v2"

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminderAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Skincare Reminders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Scheduled skincare notifications and 15-minute follow-ups."
            enableVibration(true)
        }

        // Dedicated channel per notification tune so changing tunes takes effect immediately
        // (Android notification channel sounds are immutable once created).
        val tuneChannels = SoundCatalogue.notificationTunes.map { tune ->
            NotificationChannel(
                SoundCatalogue.notificationChannelId(tune.id),
                "Reminders · ${tune.title}",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Skincare reminder tune: ${tune.subtitle}"
                enableVibration(true)
                setSound(SoundCatalogue.rawUri(context, tune.rawResId), reminderAttrs)
            }
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "Skincare Alarms",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Full-screen skincare alarms that ring until turned off."
            enableVibration(true)
            setSound(alarmSound, alarmAttrs)
        }

        // Silent channel for the foreground AlarmService notification so it does not double-play
        // over AlarmService's looping USAGE_ALARM MediaPlayer & Vibrator.
        val alarmServiceChannel = NotificationChannel(
            CHANNEL_ALARM_SERVICE,
            "Active Skincare Alarm",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Displays active ringing alarm controls over apps and the lock screen."
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(reminderChannel)
        tuneChannels.forEach(manager::createNotificationChannel)
        manager.createNotificationChannel(alarmChannel)
        manager.createNotificationChannel(alarmServiceChannel)
    }
}
