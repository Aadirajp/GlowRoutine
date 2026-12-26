package com.glowroutine.app.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.glowroutine.app.MainActivity
import com.glowroutine.app.R
import com.glowroutine.app.data.local.GlowDatabaseHelper
import com.glowroutine.app.data.local.PreferencesManager
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.RoutineSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == ACTION_QUICKBOOT_POWERON ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    NotificationChannels.ensureCreated(context)
                    val prefs = PreferencesManager(context)
                    val schedules = prefs.getSchedules()
                    val bedtimeEnabled = prefs.getBedtimeReminderEnabled()
                    ReminderScheduler(context).scheduleAll(schedules, bedtimeReminderEnabled = bedtimeEnabled)

                    // If the phone was powered off during a scheduled skincare time and turned
                    // back on within 2 hours, alert the user with a missed-alarm notification.
                    if (action == Intent.ACTION_BOOT_COMPLETED || action == ACTION_QUICKBOOT_POWERON) {
                        notifyRecentlyMissedAlarms(context, schedules)
                    }
                } finally {
                    pending.finish()
                }
            }
        }
    }

    private fun notifyRecentlyMissedAlarms(
        context: Context,
        schedules: Map<com.glowroutine.app.data.model.RoutineSlot, RoutineSchedule>,
    ) {
        val db = GlowDatabaseHelper(context)
        val record = db.getOrCreateRecord(LocalDate.now().toString())
        val now = LocalTime.now()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        schedules.values.filter { it.enabled && it.alertMode == AlertMode.ALARM }.forEach { schedule ->
            val scheduledTime = LocalTime.of(schedule.hour, schedule.minute)
            val minutesSince = Duration.between(scheduledTime, now).toMinutes()
            if (minutesSince in 1..120) {
                val requiredIds = RoutineCatalogue.stepsForSlot(schedule.slot).map { it.id }
                val remaining = requiredIds.count { !record.completedStepIds.contains(it) }
                if (remaining > 0) {
                    val timeLabel = scheduledTime.format(DateTimeFormatter.ofPattern("h:mm a"))
                    val openIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        750 + schedule.slot.ordinal,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val notification = NotificationCompat.Builder(
                        context,
                        SoundCatalogue.notificationChannelId(schedule.notificationSoundId),
                    )
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("Missed ${AlarmService.slotDisplayName(schedule.slot)} ($timeLabel)")
                        .setContentText("Your phone was off — $remaining step(s) are still waiting today.")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setAutoCancel(true)
                        .setContentIntent(pi)
                        .build()
                    nm.notify(750 + schedule.slot.ordinal, notification)
                }
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
