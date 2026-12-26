package com.glowroutine.app

import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.DailyTask
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.TaskKind
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class DailyTaskPolicyTest {

    @Test
    fun `target bedtime subtracts 8 hours and wraps cleanly across midnight`() {
        assertEquals(LocalTime.of(0, 0), DailyTaskPolicy.computeTargetBedtime(8, 0))
        assertEquals(LocalTime.of(23, 30), DailyTaskPolicy.computeTargetBedtime(7, 30))
        assertEquals(LocalTime.of(22, 0), DailyTaskPolicy.computeTargetBedtime(6, 0))
        assertEquals(LocalTime.of(4, 30), DailyTaskPolicy.computeTargetBedtime(12, 30))

        assertEquals(LocalTime.of(23, 30), DailyTaskPolicy.computeWindDownTime(8, 0, leadMinutes = 30))
        assertEquals(LocalTime.of(23, 45), DailyTaskPolicy.computeWindDownTime(8, 15, leadMinutes = 30))
    }

    @Test
    fun `pinned 8 hour sleep and gym always appear first every day`() {
        val fromEmpty = DailyTaskPolicy.tasksForDisplay(emptyList())
        assertEquals(2, fromEmpty.size)
        assertEquals(TaskKind.SLEEP_8HR, fromEmpty[0].kind)
        assertTrue(fromEmpty[0].isPriority)
        assertTrue(fromEmpty[0].isPinned)
        assertEquals(TaskKind.GYM, fromEmpty[1].kind)
        assertTrue(fromEmpty[1].isPinned)

        val custom = DailyTask(id = "t1", title = "Study DSA", isCompleted = false)
        val combined = DailyTaskPolicy.tasksForDisplay(
            listOf(
                custom,
                DailyTaskPolicy.pinnedGymTask(completed = true),
                DailyTaskPolicy.pinnedSleepTask(completed = true),
            )
        )
        assertEquals(3, combined.size)
        assertEquals(TaskKind.SLEEP_8HR, combined[0].kind)
        assertTrue(combined[0].isCompleted)
        assertEquals(TaskKind.GYM, combined[1].kind)
        assertTrue(combined[1].isCompleted)
        assertEquals("Study DSA", combined[2].title)
        assertFalse(combined[2].isCompleted)
        assertFalse(DailyTaskPolicy.areAllTasksCompleted(combined))
    }

    @Test
    fun `morning and evening summaries reflect planned custom tasks`() {
        assertEquals("Priority: 8hr Sleep • Gym", DailyTaskPolicy.buildMorningTaskSummary(emptyList()))
        assertEquals(
            "Priority: 8hr Sleep • Gym + 2 planned tasks",
            DailyTaskPolicy.buildMorningTaskSummary(
                listOf(
                    DailyTask("t1", "Finish assignment"),
                    DailyTask("t2", "Drink 3L water"),
                )
            ),
        )
        assertTrue(
            DailyTaskPolicy.buildMorningTaskOverlayDetail(
                listOf(DailyTask("t1", "Finish assignment"))
            ).contains("Finish assignment")
        )
        assertTrue(DailyTaskPolicy.buildEveningPlanSummary(emptyList()).contains("plan tomorrow"))
        assertTrue(
            DailyTaskPolicy.buildEveningPlanSummary(listOf(DailyTask("t1", "Read"))).contains("1 planned task")
        )
    }

    @Test
    fun `daily record plannedTasks JSON is backwards compatible with legacy backups`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacyJson = """{"date":"2026-12-20","completedStepIds":["am_spf"],"selectedChoices":{},"photoPaths":[],"syncedToDrive":true,"updatedAtEpochMs":10}"""
        val decodedLegacy = json.decodeFromString<DailyRecord>(legacyJson)
        assertTrue(decodedLegacy.plannedTasks.isEmpty())

        val tomorrow = DailyRecord(
            date = "2026-12-27",
            plannedTasks = listOf(
                DailyTaskPolicy.pinnedSleepTask(false),
                DailyTaskPolicy.pinnedGymTask(false),
                DailyTask("t1", "Pack bag"),
            ),
        )
        val roundTripped = json.decodeFromString<DailyRecord>(json.encodeToString(tomorrow))
        assertEquals(3, roundTripped.plannedTasks.size)
        assertEquals("Pack bag", roundTripped.plannedTasks[2].title)
    }
}
