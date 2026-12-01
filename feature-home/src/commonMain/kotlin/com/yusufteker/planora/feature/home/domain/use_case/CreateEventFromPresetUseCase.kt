package com.yusufteker.planora.feature.home.domain.use_case

import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.core.utils.NotificationSyncBridge
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.domain.model.QuickAddResult
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.domain.repository.PlanRepository
import com.yusufteker.planora.feature.home.domain.repository.QuickEventPresetRepository
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.TaskVisibility
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

/**
 * Creates a calendar event from a [QuickEventPreset] for the chosen [LocalDate],
 * [TimeSlotRange], and optional Plan Room / participants.
 *
 * Enforces the Free daily Quick-Add quota (1 per day for non-Premium accounts)
 * before persisting offline-first via [PlanRepository].
 */
class CreateEventFromPresetUseCase(
    private val planRepository: PlanRepository,
    private val presetRepository: QuickEventPresetRepository,
    private val sessionPreferences: SessionPreferences
) {
    /**
     * Executes the quick event creation flow.
     *
     * @param preset Selected preset (saved or auto-suggested).
     * @param date Target calendar date in [timeZone].
     * @param timeSlot Selected clock range (`startHour:startMinute - endHour:endMinute`).
     * @param roomId Optional Plan Room ID to share the event with (`null` = personal).
     * @param participants Optional participant map (`userId -> displayName`).
     * @param bypassQuotaCheck Set true only when quota has already been verified externally.
     * @param timeZone Timezone used to convert local clock times into epoch milliseconds.
     * @return [QuickAddResult] indicating success, quota limit exceeded, or error.
     */
    suspend operator fun invoke(
        preset: QuickEventPreset,
        date: LocalDate,
        timeSlot: TimeSlotRange,
        roomId: String? = preset.defaultRoomId,
        participants: Map<Int, String> = preset.defaultParticipants,
        bypassQuotaCheck: Boolean = false,
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): QuickAddResult {
        if (!bypassQuotaCheck && !sessionPreferences.canUseQuickAdd()) {
            return QuickAddResult.QuotaExceeded
        }

        val startLdt = LocalDateTime(
            year = date.year,
            monthNumber = date.monthNumber,
            dayOfMonth = date.dayOfMonth,
            hour = timeSlot.startHour,
            minute = timeSlot.startMinute
        )
        val endDate = if (
            timeSlot.endHour < timeSlot.startHour ||
            (timeSlot.endHour == timeSlot.startHour && timeSlot.endMinute <= timeSlot.startMinute)
        ) {
            date.plus(1, DateTimeUnit.DAY)
        } else {
            date
        }
        val endLdt = LocalDateTime(
            year = endDate.year,
            monthNumber = endDate.monthNumber,
            dayOfMonth = endDate.dayOfMonth,
            hour = timeSlot.endHour,
            minute = timeSlot.endMinute
        )

        val startMs = startLdt.toInstant(timeZone).toEpochMilliseconds()
        val endMs = endLdt.toInstant(timeZone).toEpochMilliseconds()

        val request = CreateTaskRequest(
            title = preset.title.trim(),
            description = null,
            startTime = startMs,
            endTime = endMs,
            type = TaskType.EVENT,
            status = TaskStatus.PENDING,
            visibility = if (roomId != null) TaskVisibility.ROOM_SHARED else TaskVisibility.PRIVATE,
            sharedRoomIds = roomId?.let { listOf(it) } ?: emptyList(),
            color = preset.color,
            participants = participants
        )

        val createResult = planRepository.createTask(request, triggerSync = true)
        return createResult.fold(
            onSuccess = { createdDto ->
                sessionPreferences.recordQuickAddUsage()
                if (!preset.isSuggested && preset.id.isNotBlank() && !preset.id.startsWith("suggested_")) {
                    presetRepository.incrementUsage(preset.id, getCurrentTimeMs())
                }
                NotificationSyncBridge.triggerWidgetUpdate()
                QuickAddResult.Success(createdDto)
            },
            onFailure = { error ->
                QuickAddResult.Error(error.message ?: "Etkinlik eklenemedi")
            }
        )
    }
}
