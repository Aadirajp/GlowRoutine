package com.glowroutine.app

import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.notifications.FollowUpReminderPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class FollowUpReminderPolicyTest {

    @Test
    fun `follow ups schedule exactly 4 times at 15 min intervals when incomplete`() {
        val delays = FollowUpReminderPolicy.computeFollowUpDelaysMinutes(completedCount = 1, totalCount = 4)
        assertEquals(listOf(15L, 30L, 45L, 60L), delays)
    }

    @Test
    fun `follow ups are empty when all routine steps are checked`() {
        val delays = FollowUpReminderPolicy.computeFollowUpDelaysMinutes(completedCount = 4, totalCount = 4)
        assertTrue(delays.isEmpty())
    }

    @Test
    fun `all 4 follow up messages are distinct for each routine slot`() {
        RoutineSlot.entries.forEach { slot ->
            val messages = (1..FollowUpReminderPolicy.MAX_FOLLOW_UPS).map { attempt ->
                FollowUpReminderPolicy.buildFollowUpMessage(slot, attempt, remainingCount = 2)
            }
            assertEquals(4, messages.map { it.first }.toSet().size)
            assertEquals(4, messages.map { it.second }.toSet().size)
        }
    }

    @Test
    fun `computeNextTriggerMillis schedules same day if time is ahead and next day if passed`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val morning7am = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(7, 0), zone)
            .toInstant()
            .toEpochMilli()

        val target8am = FollowUpReminderPolicy.computeNextTriggerMillis(8, 0, morning7am, zone)
        val expectedToday8am = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(8, 0), zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedToday8am, target8am)

        val target6am = FollowUpReminderPolicy.computeNextTriggerMillis(6, 0, morning7am, zone)
        val expectedTomorrow6am = ZonedDateTime.of(LocalDate.of(2026, 12, 18), LocalTime.of(6, 0), zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedTomorrow6am, target6am)
    }

    @Test
    fun `catalogue includes finalized skincare products`() {
        val morning = RoutineCatalogue.stepsForSlot(RoutineSlot.MORNING)
        val midday = RoutineCatalogue.stepsForSlot(RoutineSlot.MIDDAY)
        val evening = RoutineCatalogue.stepsForSlot(RoutineSlot.EVENING)

        assertEquals(4, morning.size)
        assertEquals(1, midday.size)
        assertEquals(3, evening.size)
        assertTrue(morning.none { it.brandName.contains("Derma Co") || it.brandName.contains("Underated") })
        assertTrue(morning.all { step -> step.choices.none { it.brandName.contains("Underated") } })
        assertTrue(midday.all { step -> step.choices.none { it.brandName.contains("Underated") } })
        assertTrue(evening.any { it.brandName == "Bioderma" })
        assertTrue(evening.any { it.brandName == "COSRX" })
        assertTrue(evening.any { it.brandName == "CeraVe" })
        assertTrue(RoutineCatalogue.shelfProducts.none { it.brand == "Underated" || it.brand == "The Derma Co" })
    }
}
