package com.yusufteker.planora.feature.home.domain.use_case

import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.feature.home.data.repository.FakePlanRepository
import com.yusufteker.planora.feature.home.domain.model.QuickAddResult
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.domain.repository.QuickEventPresetRepository
import com.yusufteker.planora.feature.home.util.FakeSessionPreferences
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.TaskVisibility
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private class FakeQuickEventPresetRepository : QuickEventPresetRepository {
    private val presets = MutableStateFlow<List<QuickEventPreset>>(emptyList())
    val incrementedIds = mutableListOf<String>()

    fun seed(items: List<QuickEventPreset>) {
        presets.value = items
    }

    override fun observePresets(): Flow<List<QuickEventPreset>> = presets
    override suspend fun getPresetsSnapshot(): List<QuickEventPreset> = presets.value
    override suspend fun getPresetById(id: String): QuickEventPreset? = presets.value.find { it.id == id }

    override suspend fun savePreset(preset: QuickEventPreset): QuickEventPreset {
        val saved = preset.copy(id = preset.id.ifBlank { "id_${presets.value.size + 1}" }, isSuggested = false)
        presets.value = presets.value.filterNot { it.id == saved.id } + saved
        return saved
    }

    override suspend fun deletePreset(id: String) {
        presets.value = presets.value.filterNot { it.id == id }
    }

    override suspend fun incrementUsage(id: String, nowMs: Long) {
        incrementedIds.add(id)
        presets.value = presets.value.map {
            if (it.id == id) it.copy(usageCount = it.usageCount + 1, lastUsedAt = nowMs) else it
        }
    }
}

/**
 * Unit tests for [CreateEventFromPresetUseCase] covering Free daily quota (1/day),
 * Premium unlimited usage, room/participant assignment, and overnight time ranges.
 */
class CreateEventFromPresetUseCaseTest {

    private lateinit var planRepository: FakePlanRepository
    private lateinit var presetRepository: FakeQuickEventPresetRepository
    private lateinit var sessionPreferences: FakeSessionPreferences
    private lateinit var useCase: CreateEventFromPresetUseCase
    private val tz = TimeZone.UTC

    @BeforeTest
    fun setUp() {
        planRepository = FakePlanRepository()
        presetRepository = FakeQuickEventPresetRepository()
        sessionPreferences = FakeSessionPreferences()
        useCase = CreateEventFromPresetUseCase(
            planRepository = planRepository,
            presetRepository = presetRepository,
            sessionPreferences = sessionPreferences
        )
    }

    @Test
    fun `free user succeeds once per day and gets QuotaExceeded on second attempt`() = runTest {
        val preset = QuickEventPreset(
            id = "preset_tennis",
            title = "Tenis",
            color = "#10B981",
            timeSlots = listOf(TimeSlotRange(19, 0, 20, 0))
        )
        presetRepository.seed(listOf(preset))
        val targetDate = LocalDate(2026, 12, 1)

        val firstResult = useCase(
            preset = preset,
            date = targetDate,
            timeSlot = TimeSlotRange(19, 0, 20, 0),
            roomId = "room_1",
            participants = mapOf(101 to "Yusuf"),
            timeZone = tz
        )

        assertIs<QuickAddResult.Success>(firstResult)
        assertEquals("Tenis", firstResult.task.title)
        assertEquals(TaskType.EVENT, firstResult.task.type)
        assertEquals(TaskVisibility.ROOM_SHARED, firstResult.task.visibility)
        assertEquals(listOf("room_1"), firstResult.task.sharedRoomIds)
        assertEquals(LocalDateTime(2026, 12, 1, 19, 0).toInstant(tz).toEpochMilliseconds(), firstResult.task.startTime)
        assertEquals(LocalDateTime(2026, 12, 1, 20, 0).toInstant(tz).toEpochMilliseconds(), firstResult.task.endTime)
        assertEquals(listOf("preset_tennis"), presetRepository.incrementedIds)

        val secondResult = useCase(
            preset = preset,
            date = targetDate,
            timeSlot = TimeSlotRange(20, 0, 21, 0),
            timeZone = tz
        )

        assertIs<QuickAddResult.QuotaExceeded>(secondResult)
        assertEquals(1, sessionPreferences.getQuickAddUsedToday())
    }

    @Test
    fun `premium user can create unlimited quick events on same day`() = runTest {
        sessionPreferences.setPremium(true)
        val preset = QuickEventPreset(id = "preset_fitness", title = "Fitness")
        val targetDate = LocalDate(2026, 12, 1)

        val r1 = useCase(preset, targetDate, TimeSlotRange(8, 0, 9, 0), timeZone = tz)
        val r2 = useCase(preset, targetDate, TimeSlotRange(19, 0, 20, 0), timeZone = tz)
        val r3 = useCase(preset, targetDate, TimeSlotRange(23, 0, 1, 0), timeZone = tz)

        assertIs<QuickAddResult.Success>(r1)
        assertIs<QuickAddResult.Success>(r2)
        assertIs<QuickAddResult.Success>(r3)

        // Overnight range advances end date to Dec 2
        val expectedEnd = LocalDateTime(2026, 12, 2, 1, 0).toInstant(tz).toEpochMilliseconds()
        assertEquals(expectedEnd, r3.task.endTime)
        assertTrue(sessionPreferences.canUseQuickAdd())
    }
}
