package com.glowroutine.app.notifications

import com.glowroutine.app.data.model.RoutineSlot
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object FollowUpReminderPolicy {

    const val MAX_FOLLOW_UPS = 4
    const val INTERVAL_MINUTES = 15L

    fun computeFollowUpDelaysMinutes(completedCount: Int, totalCount: Int): List<Long> {
        if (totalCount <= 0 || completedCount >= totalCount) return emptyList()
        return (1..MAX_FOLLOW_UPS).map { it * INTERVAL_MINUTES }
    }

    fun buildFollowUpMessage(
        slot: RoutineSlot,
        attempt: Int,
        remainingCount: Int,
    ): Pair<String, String> {
        val label = when (slot) {
            RoutineSlot.MORNING -> "Morning"
            RoutineSlot.MIDDAY -> "Midday SPF"
            RoutineSlot.EVENING -> "Evening"
        }
        val keyProduct = when (slot) {
            RoutineSlot.MORNING -> "COSRX & Sunscreen"
            RoutineSlot.MIDDAY -> "Sunscreen reapplication"
            RoutineSlot.EVENING -> "Bioderma, COSRX & CeraVe"
        }
        val stepsWord = if (remainingCount == 1) "1 step left" else "$remainingCount steps left"

        return when (attempt.coerceIn(1, MAX_FOLLOW_UPS)) {
            1 -> "$label skincare reminder (1/4)" to
                "15 mins passed — your $label skincare is left ($stepsWord). Tap to check it off."
            2 -> "Still waiting: $label skincare (2/4)" to
                "30 mins gone — don't skip $keyProduct today! $stepsWord."
            3 -> "Don't break your glow streak (3/4)" to
                "45 mins behind on $label routine ($stepsWord). Check your boxes to stop reminders."
            else -> "Final reminder: $label skincare (4/4)" to
                "Your $label skincare is still left ($stepsWord). Last check-in for this session!"
        }
    }

    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val targetToday = ZonedDateTime.of(nowZoned.toLocalDate(), LocalTime.of(hour, minute), zoneId)
        val next = if (targetToday.toInstant().toEpochMilli() <= nowMillis + 1_000L) {
            targetToday.plusDays(1)
        } else {
            targetToday
        }
        return next.toInstant().toEpochMilli()
    }

    fun computeNextDayTriggerMillis(
        hour: Int,
        minute: Int,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long = ZonedDateTime.of(today.plusDays(1), LocalTime.of(hour, minute), zoneId)
        .toInstant()
        .toEpochMilli()
}
