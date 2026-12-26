package com.glowroutine.app.data.model

import com.glowroutine.app.data.local.RoutineCatalogue
import java.time.LocalDate

data class StreakStats(
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalCompletedDays: Int = 0,
    val perfectDays: Int = 0,
    val todayCompletedBlocks: Set<RoutineSlot> = emptySet(),
    val nextMilestone: Int = 3,
    val milestoneLabel: String = "3-Day Glow Spark",
)

object StreakCalculator {

    val milestones: List<Pair<Int, String>> = listOf(
        3 to "3-Day Glow Spark",
        7 to "7-Day Radiance Week",
        14 to "14-Day Barrier Pro",
        30 to "30-Day Glass Skin",
        60 to "60-Day Glow Icon",
        100 to "100-Day Skincare Legend",
    )

    fun completedSlots(record: DailyRecord?): Set<RoutineSlot> {
        if (record == null || record.completedStepIds.isEmpty()) return emptySet()
        return RoutineSlot.entries.filter { slot ->
            val required = RoutineCatalogue.stepsForSlot(slot).map { it.id }
            required.isNotEmpty() && required.all { record.completedStepIds.contains(it) }
        }.toSet()
    }

    /** A day counts toward the streak once at least one full routine block is completed. */
    fun isStreakDay(record: DailyRecord?): Boolean = completedSlots(record).isNotEmpty()

    /** A perfect day means all enabled routine blocks were completed. */
    fun isPerfectDay(record: DailyRecord?, enabledSlots: Set<RoutineSlot>): Boolean {
        if (enabledSlots.isEmpty()) return false
        return enabledSlots.all { it in completedSlots(record) }
    }

    fun calculate(
        recordsByDate: Map<String, DailyRecord>,
        enabledSlots: Set<RoutineSlot> = RoutineSlot.entries.toSet(),
        today: LocalDate = LocalDate.now(),
    ): StreakStats {
        val activeDates: Set<LocalDate> = recordsByDate.values
            .filter { isStreakDay(it) }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .filter { !it.isAfter(today) }
            .toSet()

        val perfectCount = recordsByDate.values.count { record ->
            val parsed = runCatching { LocalDate.parse(record.date) }.getOrNull()
            parsed != null && !parsed.isAfter(today) && isPerfectDay(record, enabledSlots)
        }

        // Keep streak alive if today isn't finished yet as long as yesterday was completed.
        val anchor = when {
            activeDates.contains(today) -> today
            activeDates.contains(today.minusDays(1)) -> today.minusDays(1)
            else -> null
        }

        var currentStreak = 0
        if (anchor != null) {
            var cursor: LocalDate = anchor
            while (activeDates.contains(cursor)) {
                currentStreak++
                cursor = cursor.minusDays(1)
            }
        }

        // Compute best historical streak.
        val sortedDates = activeDates.sorted()
        var bestStreak = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in sortedDates) {
            run = if (prev?.plusDays(1) == date) run + 1 else 1
            if (run > bestStreak) bestStreak = run
            prev = date
        }

        val (nextTarget, nextLabel) = milestones.firstOrNull { it.first > currentStreak }
            ?: (currentStreak + 30 to "Keep Glowing!")

        return StreakStats(
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            totalCompletedDays = activeDates.size,
            perfectDays = perfectCount,
            todayCompletedBlocks = completedSlots(recordsByDate[today.toString()]),
            nextMilestone = nextTarget,
            milestoneLabel = nextLabel,
        )
    }
}
