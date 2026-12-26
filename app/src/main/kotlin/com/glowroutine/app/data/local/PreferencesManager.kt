package com.glowroutine.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.glowDataStore: DataStore<Preferences> by preferencesDataStore(name = "glow_prefs")

class PreferencesManager(private val context: Context) {

    val onboardingCompletedFlow: Flow<Boolean> = context.glowDataStore.data.map {
        it[KEY_ONBOARDING_DONE] ?: false
    }

    val unmirrorFrontCameraFlow: Flow<Boolean> = context.glowDataStore.data.map {
        it[KEY_UNMIRROR_FRONT] ?: true
    }

    val rewardSoundsEnabledFlow: Flow<Boolean> = context.glowDataStore.data.map {
        it[KEY_REWARD_SOUNDS_ENABLED] ?: true
    }

    val bedtimeReminderEnabledFlow: Flow<Boolean> = context.glowDataStore.data.map {
        it[KEY_BEDTIME_REMINDER_ENABLED] ?: false
    }

    suspend fun getBedtimeReminderEnabled(): Boolean = bedtimeReminderEnabledFlow.first()

    val driveAccountEmailFlow: Flow<String?> = context.glowDataStore.data.map {
        it[KEY_DRIVE_EMAIL]
    }

    val lastDriveSyncMsFlow: Flow<Long> = context.glowDataStore.data.map {
        it[KEY_LAST_SYNC_MS] ?: 0L
    }

    val updateRepoFlow: Flow<String> = context.glowDataStore.data.map {
        it[KEY_UPDATE_REPO] ?: DEFAULT_UPDATE_REPO
    }

    suspend fun getUpdateRepo(): String = updateRepoFlow.first()

    val schedulesFlow: Flow<Map<RoutineSlot, RoutineSchedule>> = context.glowDataStore.data.map { prefs ->
        mapOf(
            RoutineSlot.MORNING to readSchedule(prefs, RoutineSlot.MORNING, defaultEnabled = true, defaultMode = AlertMode.ALARM),
            RoutineSlot.MIDDAY to readSchedule(prefs, RoutineSlot.MIDDAY, defaultEnabled = true, defaultMode = AlertMode.NOTIFICATION),
            RoutineSlot.EVENING to readSchedule(prefs, RoutineSlot.EVENING, defaultEnabled = true, defaultMode = AlertMode.ALARM),
        )
    }

    suspend fun getSchedules(): Map<RoutineSlot, RoutineSchedule> = schedulesFlow.first()

    suspend fun saveSchedule(schedule: RoutineSchedule) {
        context.glowDataStore.edit { prefs ->
            writeSchedule(prefs, schedule)
        }
    }

    suspend fun completeOnboarding(schedules: List<RoutineSchedule>) {
        context.glowDataStore.edit { prefs ->
            schedules.forEach { schedule ->
                writeSchedule(prefs, schedule)
            }
            prefs[KEY_ONBOARDING_DONE] = true
        }
    }

    private fun writeSchedule(prefs: androidx.datastore.preferences.core.MutablePreferences, schedule: RoutineSchedule) {
        prefs[hourKey(schedule.slot)] = schedule.hour
        prefs[minuteKey(schedule.slot)] = schedule.minute
        prefs[enabledKey(schedule.slot)] = schedule.enabled
        prefs[modeKey(schedule.slot)] = schedule.alertMode.name
        prefs[alarmSoundIdKey(schedule.slot)] = schedule.alarmSoundId
        if (schedule.customAlarmUri != null) {
            prefs[customAlarmUriKey(schedule.slot)] = schedule.customAlarmUri
        } else {
            prefs.remove(customAlarmUriKey(schedule.slot))
        }
        if (schedule.customAlarmName != null) {
            prefs[customAlarmNameKey(schedule.slot)] = schedule.customAlarmName
        } else {
            prefs.remove(customAlarmNameKey(schedule.slot))
        }
        prefs[notifSoundIdKey(schedule.slot)] = schedule.notificationSoundId
    }

    suspend fun setUnmirrorFrontCamera(enabled: Boolean) {
        context.glowDataStore.edit { it[KEY_UNMIRROR_FRONT] = enabled }
    }

    suspend fun setRewardSoundsEnabled(enabled: Boolean) {
        context.glowDataStore.edit { it[KEY_REWARD_SOUNDS_ENABLED] = enabled }
    }

    suspend fun setBedtimeReminderEnabled(enabled: Boolean) {
        context.glowDataStore.edit { it[KEY_BEDTIME_REMINDER_ENABLED] = enabled }
    }

    suspend fun setDriveAccountEmail(email: String?) {
        context.glowDataStore.edit {
            if (email == null) it.remove(KEY_DRIVE_EMAIL) else it[KEY_DRIVE_EMAIL] = email
        }
    }

    suspend fun setLastDriveSyncMs(timestampMs: Long) {
        context.glowDataStore.edit { it[KEY_LAST_SYNC_MS] = timestampMs }
    }

    suspend fun setUpdateRepo(repo: String) {
        context.glowDataStore.edit { it[KEY_UPDATE_REPO] = repo.trim() }
    }

    private fun readSchedule(
        prefs: Preferences,
        slot: RoutineSlot,
        defaultEnabled: Boolean,
        defaultMode: AlertMode,
    ): RoutineSchedule {
        val hour = prefs[hourKey(slot)] ?: slot.defaultHour
        val minute = prefs[minuteKey(slot)] ?: slot.defaultMinute
        val enabled = prefs[enabledKey(slot)] ?: defaultEnabled
        val mode = prefs[modeKey(slot)]?.let { runCatching { AlertMode.valueOf(it) }.getOrNull() } ?: defaultMode
        val alarmSoundId = prefs[alarmSoundIdKey(slot)] ?: RoutineSchedule.DEFAULT_ALARM_SOUND_ID
        val customAlarmUri = prefs[customAlarmUriKey(slot)]
        val customAlarmName = prefs[customAlarmNameKey(slot)]
        val notificationSoundId = prefs[notifSoundIdKey(slot)] ?: RoutineSchedule.DEFAULT_NOTIFICATION_SOUND_ID
        return RoutineSchedule(
            slot = slot,
            hour = hour,
            minute = minute,
            enabled = enabled,
            alertMode = mode,
            alarmSoundId = alarmSoundId,
            customAlarmUri = customAlarmUri,
            customAlarmName = customAlarmName,
            notificationSoundId = notificationSoundId,
        )
    }

    private fun hourKey(slot: RoutineSlot) = intPreferencesKey("${slot.name}_hour")
    private fun minuteKey(slot: RoutineSlot) = intPreferencesKey("${slot.name}_minute")
    private fun enabledKey(slot: RoutineSlot) = booleanPreferencesKey("${slot.name}_enabled")
    private fun modeKey(slot: RoutineSlot) = stringPreferencesKey("${slot.name}_mode")
    private fun alarmSoundIdKey(slot: RoutineSlot) = stringPreferencesKey("${slot.name}_alarm_sound_id")
    private fun customAlarmUriKey(slot: RoutineSlot) = stringPreferencesKey("${slot.name}_custom_alarm_uri")
    private fun customAlarmNameKey(slot: RoutineSlot) = stringPreferencesKey("${slot.name}_custom_alarm_name")
    private fun notifSoundIdKey(slot: RoutineSlot) = stringPreferencesKey("${slot.name}_notif_sound_id")

    companion object {
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_UNMIRROR_FRONT = booleanPreferencesKey("unmirror_front_camera")
        private val KEY_REWARD_SOUNDS_ENABLED = booleanPreferencesKey("reward_sounds_enabled")
        private val KEY_BEDTIME_REMINDER_ENABLED = booleanPreferencesKey("bedtime_reminder_enabled")
        private val KEY_DRIVE_EMAIL = stringPreferencesKey("drive_account_email")
        private val KEY_LAST_SYNC_MS = longPreferencesKey("last_drive_sync_ms")
        private val KEY_UPDATE_REPO = stringPreferencesKey("update_github_repo")
        const val DEFAULT_UPDATE_REPO = "Aadirajp/GlowRoutine"
    }
}
