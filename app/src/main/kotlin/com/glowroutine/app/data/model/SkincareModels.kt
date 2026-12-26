package com.glowroutine.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class RoutineSlot(val title: String, val defaultHour: Int, val defaultMinute: Int) {
    MORNING("MORNING", 8, 0),
    MIDDAY("MIDDAY", 13, 30),
    EVENING("EVENING", 22, 0),
}

@Serializable
enum class AlertMode {
    NOTIFICATION,
    ALARM,
}

@Serializable
enum class ProductArtType {
    WATER_RINSE,
    BIODERMA_CLEANSER,
    COSRX_ESSENCE,
    ILLIYOON_CREAM,
    MINIMALIST_SPF,
}

@Serializable
data class RoutineSchedule(
    val slot: RoutineSlot,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean,
    val alertMode: AlertMode,
    val alarmSoundId: String = DEFAULT_ALARM_SOUND_ID,
    val customAlarmUri: String? = null,
    val customAlarmName: String? = null,
    val notificationSoundId: String = DEFAULT_NOTIFICATION_SOUND_ID,
) {
    companion object {
        const val DEFAULT_ALARM_SOUND_ID = "alarm_morning_breeze"
        const val CUSTOM_ALARM_SOUND_ID = "custom"
        const val SYSTEM_ALARM_SOUND_ID = "system_default"
        const val DEFAULT_NOTIFICATION_SOUND_ID = "notif_skincare_time"
    }
}

@Serializable
data class ChoiceOption(
    val id: String,
    val productName: String,
    val brandName: String,
    val artType: ProductArtType,
)

@Serializable
data class RoutineStepDef(
    val id: String,
    val slot: RoutineSlot,
    val stepNumber: Int,
    val stepTitle: String,
    val productName: String,
    val brandName: String,
    val artType: ProductArtType,
    val helperTip: String,
    val choices: List<ChoiceOption> = emptyList(),
    val defaultChoiceId: String? = null,
)

@Serializable
enum class TaskKind {
    SLEEP_8HR,
    GYM,
    CUSTOM,
}

@Serializable
data class DailyTask(
    val id: String,
    val title: String,
    val isCompleted: Boolean = false,
    val isPinned: Boolean = false,
    val isPriority: Boolean = false,
    val kind: TaskKind = TaskKind.CUSTOM,
)

@Serializable
data class DailyRecord(
    val date: String,
    val completedStepIds: Set<String> = emptySet(),
    val selectedChoices: Map<String, String> = emptyMap(),
    val photoPaths: List<String> = emptyList(),
    val syncedToDrive: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    val plannedTasks: List<DailyTask> = emptyList(),
)

@Serializable
data class PhotoQueueItem(
    val localPath: String,
    val date: String,
    val driveFileId: String? = null,
    val uploaded: Boolean = false,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class DriveSyncHistoryPayload(
    val exportedAtEpochMs: Long,
    val records: List<DailyRecord>,
)

data class ShelfProduct(
    val name: String,
    val brand: String,
    val packSize: String,
    val estimatedDays: Int,
    val monthlyCostInr: String,
    val role: String,
    val artType: ProductArtType,
)

data class DriveSyncUiState(
    val accountEmail: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val pendingUploads: Int = 0,
    val statusMessage: String = "Not connected — photos & logs saved locally",
)
