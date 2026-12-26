package com.glowroutine.app

import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.data.model.StreakCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StreakCalculatorTest {

    private val morningIds = RoutineCatalogue.stepsForSlot(RoutineSlot.MORNING).map { it.id }.toSet()
    private val middayIds = RoutineCatalogue.stepsForSlot(RoutineSlot.MIDDAY).map { it.id }.toSet()
    private val eveningIds = RoutineCatalogue.stepsForSlot(RoutineSlot.EVENING).map { it.id }.toSet()

    @Test
    fun `streak counts consecutive completed block days and stays alive before today is done`() {
        val today = LocalDate.of(2026, 12, 18)
        val records = mapOf(
            today.minusDays(3).toString() to DailyRecord(today.minusDays(3).toString(), completedStepIds = morningIds),
            today.minusDays(2).toString() to DailyRecord(today.minusDays(2).toString(), completedStepIds = eveningIds),
            today.minusDays(1).toString() to DailyRecord(today.minusDays(1).toString(), completedStepIds = morningIds + middayIds + eveningIds),
        )
        val stats = StreakCalculator.calculate(records, today = today)
        assertEquals(3, stats.currentStreak)
        assertEquals(3, stats.bestStreak)
        assertEquals(3, stats.totalCompletedDays)
        assertEquals(1, stats.perfectDays)
        assertEquals(7, stats.nextMilestone)
    }

    @Test
    fun `partial block does not count as streak day until full block is completed`() {
        val today = LocalDate.of(2026, 12, 18)
        val partial = morningIds.take(2).toSet()
        val record = DailyRecord(today.toString(), completedStepIds = partial)
        assertFalse(StreakCalculator.isStreakDay(record))
        val full = DailyRecord(today.toString(), completedStepIds = morningIds)
        assertTrue(StreakCalculator.isStreakDay(full))
        assertEquals(setOf(RoutineSlot.MORNING), StreakCalculator.completedSlots(full))
    }

    @Test
    fun `best streak preserves historical max even after a gap`() {
        val today = LocalDate.of(2026, 12, 18)
        val records = mapOf(
            today.minusDays(10).toString() to DailyRecord(today.minusDays(10).toString(), completedStepIds = morningIds),
            today.minusDays(9).toString() to DailyRecord(today.minusDays(9).toString(), completedStepIds = morningIds),
            today.minusDays(8).toString() to DailyRecord(today.minusDays(8).toString(), completedStepIds = morningIds),
            today.minusDays(7).toString() to DailyRecord(today.minusDays(7).toString(), completedStepIds = morningIds),
            today.toString() to DailyRecord(today.toString(), completedStepIds = eveningIds),
        )
        val stats = StreakCalculator.calculate(records, today = today)
        assertEquals(1, stats.currentStreak)
        assertEquals(4, stats.bestStreak)
        assertEquals(5, stats.totalCompletedDays)
        assertEquals(3, stats.nextMilestone)
    }
}
