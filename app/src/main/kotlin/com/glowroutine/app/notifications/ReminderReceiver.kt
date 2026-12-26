package com.glowroutine.app.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.glowroutine.app.MainActivity
import com.glowroutine.app.R
import com.glowroutine.app.data.drive.DriveSyncWorker
import com.glowroutine.app.data.local.GlowDatabaseHelper
import com.glowroutine.app.data.local.PreferencesManager
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.ui.alarm.AlarmRingingActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        NotificationChannels.ensureCreated(context)

        if (intent.action == ACTION_BEDTIME_REMINDER) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    handleBedtimeReminder(context)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val slotName = intent.getStringExtra(EXTRA_SLOT) ?: return
        val slot = runCatching { RoutineSlot.valueOf(slotName) }.getOrNull() ?: return
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)

        if (intent.action == ACTION_PRIMARY_TRIGGER) {
            val modeName = intent.getStringExtra(EXTRA_MODE) ?: AlertMode.NOTIFICATION.name
            val mode = runCatching { AlertMode.valueOf(modeName) }.getOrDefault(AlertMode.NOTIFICATION)
            if (mode == AlertMode.ALARM) {
                // Start foreground AlarmService synchronously inside onReceive() so Android 12–16
                // preserves the AlarmManager background FGS start exemption.
                val started = runCatching {
                    AlarmService.start(
                        context = context,
                        slot = slot,
                        isTest = isTest,
                        alarmSoundId = intent.getStringExtra(EXTRA_ALARM_SOUND_ID),
                        customAlarmUri = intent.getStringExtra(EXTRA_CUSTOM_ALARM_URI),
                        customAlarmName = intent.getStringExtra(EXTRA_CUSTOM_ALARM_NAME),
                    )
                }.isSuccess
                if (!started) {
                    AlarmService.releaseHandoffWakeLock()
                    val fallbackCount = RoutineCatalogue.stepsForSlot(slot).size
                    postFallbackAlarmNotification(context, slot, fallbackCount)
                }
                if (isTest) return
            }
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleIntent(context, intent, slot, isTest)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleIntent(
        context: Context,
        intent: Intent,
        slot: RoutineSlot,
        isTest: Boolean,
    ) {
        val db = GlowDatabaseHelper(context)
        val prefs = PreferencesManager(context)
        val scheduler = ReminderScheduler(context)
        val today = LocalDate.now().toString()
        val record = db.getOrCreateRecord(today)
        val requiredIds = RoutineCatalogue.stepsForSlot(slot).map { it.id }
        val remaining = requiredIds.count { !record.completedStepIds.contains(it) }

        when (intent.action) {
            ACTION_PRIMARY_TRIGGER -> {
                val schedules = prefs.getSchedules()
                val schedule = schedules[slot]
                val notifChannelId = SoundCatalogue.notificationChannelId(
                    schedule?.notificationSoundId ?: com.glowroutine.app.data.model.RoutineSchedule.DEFAULT_NOTIFICATION_SOUND_ID
                )
                if (!isTest) {
                    if (schedule != null && schedule.enabled) {
                        val tomorrowMs = FollowUpReminderPolicy.computeNextDayTriggerMillis(
                            hour = schedule.hour,
                            minute = schedule.minute,
                            today = LocalDate.now(),
                        )
                        scheduler.schedulePrimary(schedule, tomorrowMs)
                    }

                    if (remaining == 0) return

                    scheduler.scheduleFollowUpsIfIncomplete(
                        slot = slot,
                        date = today,
                        completedStepIds = record.completedStepIds,
                    )
                }

                val modeName = intent.getStringExtra(EXTRA_MODE) ?: AlertMode.NOTIFICATION.name
                val mode = runCatching { AlertMode.valueOf(modeName) }.getOrDefault(AlertMode.NOTIFICATION)
                if (mode == AlertMode.NOTIFICATION) {
                    val countToShow = if (isTest && remaining == 0) requiredIds.size else remaining
                    val tomorrowTasks = if (slot == RoutineSlot.EVENING) {
                        db.getOrCreateRecord(LocalDate.now().plusDays(1).toString()).plannedTasks
                    } else {
                        emptyList()
                    }
                    val (title, body) = when (slot) {
                        RoutineSlot.MORNING -> {
                            val taskSummary = DailyTaskPolicy.buildMorningTaskSummary(record.plannedTasks)
                            "Morning skincare & daily tasks" to
                                "$countToShow skincare step(s) waiting • $taskSummary"
                        }

                        RoutineSlot.EVENING -> {
                            val planSummary = DailyTaskPolicy.buildEveningPlanSummary(tomorrowTasks)
                            "Evening skincare & plan tomorrow" to
                                "$countToShow skincare step(s) waiting. $planSummary"
                        }

                        RoutineSlot.MIDDAY -> {
                            "Midday skincare time" to
                                "Time for your skincare routine ($countToShow step waiting). Check it off to silence follow-ups."
                        }
                    }
                    postReminderNotification(
                        context = context,
                        notificationId = ReminderScheduler.primaryNotificationId(slot),
                        channelId = notifChannelId,
                        title = title,
                        body = body,
                        slot = slot,
                        completedStepIds = record.completedStepIds,
                        openPlanTomorrow = slot == RoutineSlot.EVENING,
                    )
                }
            }

            ACTION_FOLLOWUP_TRIGGER -> {
                val targetDate = intent.getStringExtra(EXTRA_DATE) ?: today
                if (targetDate != today) return
                val attempt = intent.getIntExtra(EXTRA_ATTEMPT, 1)
                if (!isTest && remaining == 0) {
                    scheduler.cancelFollowUps(slot, today)
                    return
                }
                val schedule = prefs.getSchedules()[slot]
                val notifChannelId = SoundCatalogue.notificationChannelId(
                    schedule?.notificationSoundId ?: RoutineSchedule.DEFAULT_NOTIFICATION_SOUND_ID
                )
                val countToShow = if (isTest && remaining == 0) requiredIds.size else remaining
                val (baseTitle, baseBody) = FollowUpReminderPolicy.buildFollowUpMessage(slot, attempt, countToShow)
                val enrichedBody = when (slot) {
                    RoutineSlot.MORNING -> "$baseBody ${DailyTaskPolicy.buildMorningTaskSummary(record.plannedTasks)}."
                    RoutineSlot.EVENING -> "$baseBody Remember to plan tomorrow & prioritize 8hr sleep."
                    RoutineSlot.MIDDAY -> baseBody
                }
                postReminderNotification(
                    context = context,
                    notificationId = ReminderScheduler.followUpNotificationId(slot, attempt),
                    channelId = notifChannelId,
                    title = baseTitle,
                    body = enrichedBody,
                    slot = slot,
                    completedStepIds = record.completedStepIds,
                    openPlanTomorrow = slot == RoutineSlot.EVENING,
                )
            }

            ACTION_MARK_STEP_DONE -> {
                val targetDate = intent.getStringExtra(EXTRA_DATE) ?: today
                val stepId = intent.getStringExtra(EXTRA_STEP_ID) ?: return
                val notificationId = intent.getIntExtra(
                    EXTRA_NOTIFICATION_ID,
                    ReminderScheduler.primaryNotificationId(slot),
                )
                val currentRecord = db.getOrCreateRecord(targetDate)
                val updatedRecord = if (stepId !in currentRecord.completedStepIds) {
                    db.toggleStep(targetDate, stepId)
                } else {
                    currentRecord
                }
                DriveSyncWorker.enqueueSync(context)

                val allSteps = RoutineCatalogue.stepsForSlot(slot)
                val remainingSteps = allSteps.filter { it.id !in updatedRecord.completedStepIds }
                val schedule = prefs.getSchedules()[slot]
                val notifChannelId = SoundCatalogue.notificationChannelId(
                    schedule?.notificationSoundId ?: RoutineSchedule.DEFAULT_NOTIFICATION_SOUND_ID
                )

                if (remainingSteps.isEmpty()) {
                    scheduler.cancelFollowUps(slot, targetDate)
                    val slotName = slot.title.lowercase().replaceFirstChar { it.uppercase() }
                    val doneBody = if (slot == RoutineSlot.EVENING) {
                        "Evening skincare done! Tap to plan tomorrow & protect 8hr sleep."
                    } else {
                        "All $slotName skincare steps checked off — follow-ups cancelled!"
                    }
                    postReminderNotification(
                        context = context,
                        notificationId = notificationId,
                        channelId = notifChannelId,
                        title = "$slotName skincare complete! ✨",
                        body = doneBody,
                        openPlanTomorrow = slot == RoutineSlot.EVENING,
                        silentUpdate = true,
                        autoTimeoutMs = 8_000L,
                    )
                } else {
                    val slotName = slot.title.lowercase().replaceFirstChar { it.uppercase() }
                    val leftWord = if (remainingSteps.size == 1) "1 step left" else "${remainingSteps.size} steps left"
                    val extra = if (slot == RoutineSlot.MORNING) {
                        " • ${DailyTaskPolicy.buildMorningTaskSummary(updatedRecord.plannedTasks)}"
                    } else if (slot == RoutineSlot.EVENING) {
                        " • Plan tomorrow & 8hr sleep"
                    } else {
                        ""
                    }
                    postReminderNotification(
                        context = context,
                        notificationId = notificationId,
                        channelId = notifChannelId,
                        title = "$slotName skincare ($leftWord)",
                        body = "Tap a button below to check off the next step$extra",
                        slot = slot,
                        completedStepIds = updatedRecord.completedStepIds,
                        openPlanTomorrow = slot == RoutineSlot.EVENING,
                        silentUpdate = true,
                    )
                }
            }
        }
    }

    private suspend fun handleBedtimeReminder(context: Context) {
        val prefs = PreferencesManager(context)
        val scheduler = ReminderScheduler(context)
        val enabled = prefs.getBedtimeReminderEnabled()
        val schedules = prefs.getSchedules()
        val morning = schedules[RoutineSlot.MORNING]
        if (!enabled || morning == null || !morning.enabled) {
            scheduler.cancelBedtimeReminder()
            return
        }

        val windDown = DailyTaskPolicy.computeWindDownTime(morning.hour, morning.minute)
        val tomorrowWindDownMs = FollowUpReminderPolicy.computeNextDayTriggerMillis(
            hour = windDown.hour,
            minute = windDown.minute,
            today = LocalDate.now(),
        )
        scheduler.scheduleBedtimeReminder(morning, enabled = true, triggerAtMillis = tomorrowWindDownMs)

        val targetBedtime = DailyTaskPolicy.computeTargetBedtime(morning.hour, morning.minute)
        val wakeTime = LocalTime.of(morning.hour, morning.minute)
        val eveningChannelId = SoundCatalogue.notificationChannelId(
            schedules[RoutineSlot.EVENING]?.notificationSoundId ?: RoutineSchedule.DEFAULT_NOTIFICATION_SOUND_ID
        )
        val db = GlowDatabaseHelper(context)
        val tomorrowTasks = db.getOrCreateRecord(LocalDate.now().plusDays(1).toString()).plannedTasks
        val planSummary = DailyTaskPolicy.buildEveningPlanSummary(tomorrowTasks)

        postReminderNotification(
            context = context,
            notificationId = ReminderScheduler.BEDTIME_NOTIFICATION_ID,
            channelId = eveningChannelId,
            title = "Wind down for 8hr sleep",
            body = "Target bedtime is ${DailyTaskPolicy.formatTime(targetBedtime)} for your ${DailyTaskPolicy.formatTime(wakeTime)} alarm. $planSummary",
            openPlanTomorrow = true,
        )
    }

    private fun postFallbackAlarmNotification(context: Context, slot: RoutineSlot, remaining: Int) {
        val alarmIntent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SLOT, slot.name)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            800 + slot.ordinal,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${AlarmService.slotDisplayName(slot)} Alarm")
            .setContentText("$remaining steps waiting — tap to turn off alarm & start routine.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .build()
        notification.flags = notification.flags or android.app.Notification.FLAG_INSISTENT

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ReminderScheduler.primaryNotificationId(slot), notification)
        runCatching { context.startActivity(alarmIntent) }
    }

    private fun postReminderNotification(
        context: Context,
        notificationId: Int,
        channelId: String,
        title: String,
        body: String,
        slot: RoutineSlot? = null,
        completedStepIds: Set<String> = emptySet(),
        openPlanTomorrow: Boolean = false,
        silentUpdate: Boolean = false,
        autoTimeoutMs: Long? = null,
    ) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openPlanTomorrow) {
                putExtra(MainActivity.EXTRA_OPEN_PLAN_TOMORROW, true)
            }
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(silentUpdate)
            .setSilent(silentUpdate)
            .setContentIntent(contentPi)

        if (autoTimeoutMs != null) {
            builder.setTimeoutAfter(autoTimeoutMs)
        }

        // Android shows up to 3 action buttons per notification. Show the first 3 remaining
        // steps so users can tick off every skincare step right from the notification shade.
        if (slot != null) {
            val today = LocalDate.now().toString()
            val remainingSteps = RoutineCatalogue.stepsForSlot(slot)
                .filter { it.id !in completedStepIds }
                .take(3)
            remainingSteps.forEachIndexed { idx, step ->
                val actionIntent = Intent(context, ReminderReceiver::class.java).apply {
                    action = ACTION_MARK_STEP_DONE
                    putExtra(EXTRA_SLOT, slot.name)
                    putExtra(EXTRA_STEP_ID, step.id)
                    putExtra(EXTRA_DATE, today)
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
                val requestCode = 4000 + slot.ordinal * 20 + step.stepNumber
                val actionPi = PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, shortStepActionLabel(step.id), actionPi)
            }
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notificationId, builder.build())
    }

    companion object {
        const val ACTION_PRIMARY_TRIGGER = "com.glowroutine.app.ACTION_PRIMARY_TRIGGER"
        const val ACTION_FOLLOWUP_TRIGGER = "com.glowroutine.app.ACTION_FOLLOWUP_TRIGGER"
        const val ACTION_BEDTIME_REMINDER = "com.glowroutine.app.ACTION_BEDTIME_REMINDER"
        const val ACTION_MARK_STEP_DONE = "com.glowroutine.app.ACTION_MARK_STEP_DONE"
        const val EXTRA_SLOT = "extra_slot"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_DATE = "extra_date"
        const val EXTRA_ATTEMPT = "extra_attempt"
        const val EXTRA_IS_TEST = "extra_is_test"
        const val EXTRA_STEP_ID = "extra_step_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_ALARM_SOUND_ID = "extra_alarm_sound_id"
        const val EXTRA_CUSTOM_ALARM_URI = "extra_custom_alarm_uri"
        const val EXTRA_CUSTOM_ALARM_NAME = "extra_custom_alarm_name"

        fun shortStepActionLabel(stepId: String): String = when (stepId) {
            RoutineCatalogue.STEP_AM_CLEANSE -> "✓ Rinse"
            RoutineCatalogue.STEP_AM_ESSENCE, RoutineCatalogue.STEP_PM_ESSENCE -> "✓ Essence"
            RoutineCatalogue.STEP_AM_CREAM, RoutineCatalogue.STEP_PM_CREAM -> "✓ CeraVe"
            RoutineCatalogue.STEP_AM_SPF, RoutineCatalogue.STEP_MIDDAY_SPF -> "✓ SPF"
            RoutineCatalogue.STEP_PM_CLEANSE -> "✓ Cleanse"
            else -> "✓ Done"
        }
    }
}
