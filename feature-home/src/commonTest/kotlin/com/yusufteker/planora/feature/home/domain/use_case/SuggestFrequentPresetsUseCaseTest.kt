package com.yusufteker.planora.feature.home.domain.use_case

import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.TaskVisibility
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [SuggestFrequentPresetsUseCase] verifying 90-day cutoff,
 * frequency ranking, clock-range extraction, deduplication, and icon inference.
 */
class SuggestFrequentPresetsUseCaseTest {

    private val tz = TimeZone.UTC
    private val useCase = SuggestFrequentPresetsUseCase(database = null)

    private fun ms(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return LocalDateTime(year, month, day, hour, minute).toInstant(tz).toEpochMilliseconds()
    }

    private fun eventTask(
        id: String,
        title: String,
        startMs: Long,
        endMs: Long?,
        type: TaskType = TaskType.EVENT,
        isAllDay: Boolean = false
    ): TaskDto {
        return TaskDto(
            id = id,
            creatorId = 1,
            title = title,
            description = null,
            startTime = startMs,
            endTime = endMs,
            type = type,
            status = TaskStatus.PENDING,
            visibility = TaskVisibility.PRIVATE,
            sharedRoomIds = emptyList(),
            isAllDay = isAllDay
        )
    }

    @Test
    fun `empty history returns empty suggestions`() {
        val nowMs = ms(2026, 12, 1, 10, 0)
        val result = useCase.fromTasks(tasks = emptyList(), nowMs = nowMs, timeZone = tz)
        assertTrue(result.isEmpty())
    }

    @Test
    fun `excludes events older than 90 days and ranks frequent events with top time slots`() {
        val nowMs = ms(2026, 12, 1, 10, 0)
        val tasks = listOf(
            // Old event (> 90 days ago: May 2026) should be ignored
            eventTask("old1", "Eski Etkinlik", ms(2026, 5, 1, 10), ms(2026, 5, 1, 11)),
            eventTask("old2", "Eski Etkinlik", ms(2026, 5, 5, 10), ms(2026, 5, 5, 11)),
            // Tenis appears 3 times inside 90 days (2x at 19-20, 1x at 12-13)
            eventTask("t1", "Tenis", ms(2026, 11, 1, 19), ms(2026, 11, 1, 20)),
            eventTask("t2", "tenis", ms(2026, 11, 10, 19), ms(2026, 11, 10, 20)),
            eventTask("t3", "Tenis", ms(2026, 11, 20, 12), ms(2026, 11, 20, 13)),
            // Pilates appears 2 times
            eventTask("p1", "Pilates", ms(2026, 11, 5, 20), ms(2026, 11, 5, 21)),
            eventTask("p2", "Pilates", ms(2026, 11, 18, 20), ms(2026, 11, 18, 21)),
            // Non-EVENT TASK should be ignored
            eventTask("task1", "Tenis", ms(2026, 11, 22, 9), ms(2026, 11, 22, 10), type = TaskType.TASK)
        )

        val result = useCase.fromTasks(tasks = tasks, nowMs = nowMs, timeZone = tz)

        assertEquals(2, result.size)
        assertEquals("Tenis", result[0].title)
        assertEquals("sports_tennis", result[0].iconKey)
        assertEquals(3, result[0].usageCount)
        assertEquals(TimeSlotRange(19, 0, 20, 0), result[0].timeSlots[0])
        assertEquals(TimeSlotRange(12, 0, 13, 0), result[0].timeSlots[1])
        assertTrue(result[0].isSuggested)

        assertEquals("Pilates", result[1].title)
        assertEquals("self_improvement", result[1].iconKey)
        assertEquals(listOf(TimeSlotRange(20, 0, 21, 0)), result[1].timeSlots)
    }

    @Test
    fun `deduplicates against already saved presets case insensitively`() {
        val nowMs = ms(2026, 12, 1, 10, 0)
        val tasks = listOf(
            eventTask("1", "Tenis", ms(2026, 11, 1, 19), ms(2026, 11, 1, 20)),
            eventTask("2", "Tenis", ms(2026, 11, 5, 19), ms(2026, 11, 5, 20)),
            eventTask("3", "Fitness", ms(2026, 11, 2, 18), ms(2026, 11, 2, 19)),
            eventTask("4", "Fitness", ms(2026, 11, 9, 18), ms(2026, 11, 9, 19))
        )
        val saved = listOf(QuickEventPreset(id = "saved_1", title = "tenis"))

        val result = useCase.fromTasks(tasks = tasks, existingPresets = saved, nowMs = nowMs, timeZone = tz)

        assertEquals(1, result.size)
        assertEquals("Fitness", result[0].title)
        assertEquals("fitness_center", result[0].iconKey)
    }
}
