package com.glowroutine.app.data.model

import java.time.LocalTime
import java.time.format.DateTimeFormatter

object DailyTaskPolicy {

    const val PINNED_SLEEP_ID = "pinned_sleep_8hr"
    const val PINNED_GYM_ID = "pinned_gym"
    const val SLEEP_TARGET_HOURS = 8L
    const val BEDTIME_WIND_DOWN_MINUTES = 30L

    private val displayTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

    fun pinnedSleepTask(completed: Boolean = false): DailyTask = DailyTask(
        id = PINNED_SLEEP_ID,
        title = "8 Hours Sleep",
        isCompleted = completed,
        isPinned = true,
        isPriority = true,
        kind = TaskKind.SLEEP_8HR,
    )

    fun pinnedGymTask(completed: Boolean = false): DailyTask = DailyTask(
        id = PINNED_GYM_ID,
        title = "Gym",
        isCompleted = completed,
        isPinned = true,
        isPriority = false,
        kind = TaskKind.GYM,
    )

    /**
     * Always guarantees "8 Hours Sleep" (priority) is first and "Gym" is second every day,
     * preserving completion state if already stored, followed by any custom planned tasks.
     */
    fun tasksForDisplay(storedTasks: List<DailyTask>): List<DailyTask> {
        val sleepCompleted = storedTasks.firstOrNull {
            it.id == PINNED_SLEEP_ID || it.kind == TaskKind.SLEEP_8HR
        }?.isCompleted ?: false
        val gymCompleted = storedTasks.firstOrNull {
            it.id == PINNED_GYM_ID || it.kind == TaskKind.GYM
        }?.isCompleted ?: false
        val custom = storedTasks.filter {
            it.id != PINNED_SLEEP_ID &&
                it.id != PINNED_GYM_ID &&
                it.kind == TaskKind.CUSTOM
        }
        return listOf(
            pinnedSleepTask(completed = sleepCompleted),
            pinnedGymTask(completed = gymCompleted),
        ) + custom
    }

    fun customTasksOnly(storedTasks: List<DailyTask>): List<DailyTask> =
        storedTasks.filter {
            it.id != PINNED_SLEEP_ID &&
                it.id != PINNED_GYM_ID &&
                it.kind == TaskKind.CUSTOM
        }

    fun areAllTasksCompleted(storedTasks: List<DailyTask>): Boolean {
        val all = tasksForDisplay(storedTasks)
        return all.isNotEmpty() && all.all { it.isCompleted }
    }

    /** Subtracts 8 hours from the morning wake-up time, wrapping cleanly across midnight. */
    fun computeTargetBedtime(wakeHour: Int, wakeMinute: Int): LocalTime =
        LocalTime.of(wakeHour.coerceIn(0, 23), wakeMinute.coerceIn(0, 59))
            .minusHours(SLEEP_TARGET_HOURS)

    /** Computes the optional wind-down notification time before target bedtime. */
    fun computeWindDownTime(
        wakeHour: Int,
        wakeMinute: Int,
        leadMinutes: Long = BEDTIME_WIND_DOWN_MINUTES,
    ): LocalTime = computeTargetBedtime(wakeHour, wakeMinute).minusMinutes(leadMinutes)

    fun formatTime(time: LocalTime): String = time.format(displayTimeFormatter)

    /** Short one-line summary for morning notifications. */
    fun buildMorningTaskSummary(storedTasks: List<DailyTask>): String {
        val custom = customTasksOnly(storedTasks)
        return when (custom.size) {
            0 -> "Priority: 8hr Sleep • Gym"
            1 -> "Priority: 8hr Sleep • Gym + 1 planned task"
            else -> "Priority: 8hr Sleep • Gym + ${custom.size} planned tasks"
        }
    }

    /** Slightly richer summary for the morning alarm overlay & lock-screen activity. */
    fun buildMorningTaskOverlayDetail(storedTasks: List<DailyTask>): String {
        val custom = customTasksOnly(storedTasks)
        if (custom.isEmpty()) {
            return "Priority: 8hr Sleep • Gym"
        }
        val preview = custom.take(3).joinToString(", ") { it.title }
        val suffix = if (custom.size > 3) " +${custom.size - 3} more" else ""
        val countLabel = if (custom.size == 1) "1 planned task" else "${custom.size} planned tasks"
        return "Priority: 8hr Sleep • Gym\n$countLabel: $preview$suffix"
    }

    /** Summary shown on evening alarms & notifications reminding to plan tomorrow. */
    fun buildEveningPlanSummary(tomorrowTasks: List<DailyTask>): String {
        val extraCount = customTasksOnly(tomorrowTasks).size
        return if (extraCount == 0) {
            "Also plan tomorrow's tasks & prioritize 8hr sleep."
        } else {
            val word = if (extraCount == 1) "task" else "tasks"
            "Tomorrow has $extraCount planned $word + Gym & 8hr sleep."
        }
    }
}
