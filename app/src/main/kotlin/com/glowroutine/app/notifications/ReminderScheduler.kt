package com.glowroutine.app.notifications

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.glowroutine.app.MainActivity
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import java.time.LocalDate

class ReminderScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleAll(
        schedules: Map<RoutineSlot, RoutineSchedule>,
        bedtimeReminderEnabled: Boolean? = null,
    ) {
        schedules.values.forEach { schedule ->
            if (schedule.enabled) {
                schedulePrimary(schedule)
            } else {
                cancelPrimary(schedule.slot)
                cancelFollowUps(schedule.slot, LocalDate.now().toString())
            }
        }
        if (bedtimeReminderEnabled != null) {
            val morning = schedules[RoutineSlot.MORNING]
            if (morning != null) {
                scheduleBedtimeReminder(morning, bedtimeReminderEnabled)
            } else {
                cancelBedtimeReminder()
            }
        }
    }

    fun scheduleBedtimeReminder(
        morningSchedule: RoutineSchedule,
        enabled: Boolean,
        triggerAtMillis: Long? = null,
    ) {
        cancelBedtimeReminder()
        if (!enabled || !morningSchedule.enabled) return

        val windDown = DailyTaskPolicy.computeWindDownTime(
            wakeHour = morningSchedule.hour,
            wakeMinute = morningSchedule.minute,
            leadMinutes = DailyTaskPolicy.BEDTIME_WIND_DOWN_MINUTES,
        )
        val triggerMs = triggerAtMillis ?: FollowUpReminderPolicy.computeNextTriggerMillis(
            hour = windDown.hour,
            minute = windDown.minute,
            nowMillis = System.currentTimeMillis(),
        )
        scheduleExactOrAlarm(triggerMs, bedtimePendingIntent(), useAlarmClock = false)
    }

    fun cancelBedtimeReminder() {
        val pi = bedtimePendingIntent()
        alarmManager.cancel(pi)
        pi.cancel()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(BEDTIME_NOTIFICATION_ID)
    }

    fun schedulePrimary(schedule: RoutineSchedule, triggerAtMillis: Long? = null) {
        // Always cancel existing primary intents for this slot first so switching between
        // NOTIFICATION and ALARM modes does not leave a stale duplicate alarm behind.
        cancelPrimary(schedule.slot)
        val triggerMs = triggerAtMillis ?: FollowUpReminderPolicy.computeNextTriggerMillis(
            hour = schedule.hour,
            minute = schedule.minute,
            nowMillis = System.currentTimeMillis(),
        )
        val pendingIntent = primaryPendingIntent(schedule)
        scheduleExactOrAlarm(triggerMs, pendingIntent, useAlarmClock = schedule.alertMode == AlertMode.ALARM)
    }

    fun cancelPrimary(slot: RoutineSlot) {
        AlertMode.entries.forEach { mode ->
            val pi = cancelablePrimaryPendingIntent(slot, mode)
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleFollowUpsIfIncomplete(
        slot: RoutineSlot,
        date: String,
        completedStepIds: Set<String>,
        baseTimeMillis: Long = System.currentTimeMillis(),
    ) {
        val requiredIds = RoutineCatalogue.stepsForSlot(slot).map { it.id }
        val completedCount = requiredIds.count { completedStepIds.contains(it) }
        val delays = FollowUpReminderPolicy.computeFollowUpDelaysMinutes(
            completedCount = completedCount,
            totalCount = requiredIds.size,
        )
        if (delays.isEmpty()) {
            cancelFollowUps(slot, date)
            return
        }

        delays.forEachIndexed { idx, minutes ->
            val attempt = idx + 1
            val triggerMs = baseTimeMillis + minutes * 60_000L
            val pi = followUpPendingIntent(slot, date, attempt)
            scheduleExactOrAlarm(triggerMs, pi, useAlarmClock = false)
        }
    }

    fun cancelFollowUps(slot: RoutineSlot, date: String) {
        for (attempt in 1..FollowUpReminderPolicy.MAX_FOLLOW_UPS) {
            val pi = followUpPendingIntent(slot, date, attempt)
            alarmManager.cancel(pi)
            pi.cancel()
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(primaryNotificationId(slot))
        for (attempt in 1..FollowUpReminderPolicy.MAX_FOLLOW_UPS) {
            nm.cancel(followUpNotificationId(slot, attempt))
        }
    }

    fun syncSlotCompletionState(
        slot: RoutineSlot,
        date: String,
        completedStepIds: Set<String>,
    ) {
        val requiredIds = RoutineCatalogue.stepsForSlot(slot).map { it.id }
        if (requiredIds.all { completedStepIds.contains(it) }) {
            cancelFollowUps(slot, date)
        }
    }

    private fun scheduleExactOrAlarm(
        triggerMs: Long,
        pendingIntent: PendingIntent,
        useAlarmClock: Boolean,
    ) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        if (useAlarmClock && canExact) {
            val showIntent = PendingIntent.getActivity(
                context,
                900,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerMs, showIntent),
                pendingIntent,
            )
        } else if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
        }
    }

    private fun primaryPendingIntent(schedule: RoutineSchedule): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_PRIMARY_TRIGGER
            putExtra(ReminderReceiver.EXTRA_SLOT, schedule.slot.name)
            putExtra(ReminderReceiver.EXTRA_MODE, schedule.alertMode.name)
            putExtra(ReminderReceiver.EXTRA_ALARM_SOUND_ID, schedule.alarmSoundId)
            if (schedule.customAlarmUri != null) {
                putExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_URI, schedule.customAlarmUri)
            }
            if (schedule.customAlarmName != null) {
                putExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_NAME, schedule.customAlarmName)
            }
        }
        val requestCode = 1000 + schedule.slot.ordinal * 10 + schedule.alertMode.ordinal
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelablePrimaryPendingIntent(slot: RoutineSlot, mode: AlertMode): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_PRIMARY_TRIGGER
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(ReminderReceiver.EXTRA_MODE, mode.name)
        }
        val requestCode = 1000 + slot.ordinal * 10 + mode.ordinal
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun followUpPendingIntent(slot: RoutineSlot, date: String, attempt: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FOLLOWUP_TRIGGER
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(ReminderReceiver.EXTRA_DATE, date)
            putExtra(ReminderReceiver.EXTRA_ATTEMPT, attempt)
        }
        val requestCode = 2000 + slot.ordinal * 100 + attempt + (date.hashCode() and 0x3F) * 10
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun bedtimePendingIntent(): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_BEDTIME_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            3100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val BEDTIME_NOTIFICATION_ID = 590
        fun primaryNotificationId(slot: RoutineSlot): Int = 500 + slot.ordinal
        fun followUpNotificationId(slot: RoutineSlot, attempt: Int): Int = 600 + slot.ordinal * 10 + attempt
    }
}
