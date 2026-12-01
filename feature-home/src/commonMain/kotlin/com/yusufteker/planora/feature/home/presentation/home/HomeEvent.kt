package com.yusufteker.planora.feature.home.presentation.home

import com.yusufteker.planora.core.base.UiEvent
import com.yusufteker.planora.core.utils.TimelineViewOption

/**
 * UI events for the Home screen.
 */
sealed interface HomeEvent : UiEvent {
    data object ProfileClicked : HomeEvent
    data object SettingsClicked : HomeEvent
    data object RefreshRequested : HomeEvent
    data class SmartInputChanged(val text: String) : HomeEvent
    data object SubmitSmartInput : HomeEvent
    data object CreateTaskClicked : HomeEvent
    data object CreateEventClicked : HomeEvent
    data class TimelineItemClicked(val task: com.yusufteker.planora.shared.api.TaskDto) : HomeEvent
    data class ViewOptionChanged(val option: TimelineViewOption) : HomeEvent
    data class TypeFilterChanged(val filter: com.yusufteker.planora.core.utils.TimelineTypeFilter) : HomeEvent
    data class QuickCreateTask(val title: String) : HomeEvent
    data class FilterOptionChanged(val filterOptions: TimelineFilterOptions) : HomeEvent
    data class ToggleFilterSheet(val isVisible: Boolean) : HomeEvent
    data class ToggleTaskCompletion(val task: com.yusufteker.planora.shared.api.TaskDto) : HomeEvent
    data class QuickDuplicateTask(val task: com.yusufteker.planora.shared.api.TaskDto, val targetDateMs: Long) : HomeEvent
    data class OnDeleteTask(val taskId: String) : HomeEvent
    data class CalendarDateSelected(val date: kotlinx.datetime.LocalDate) : HomeEvent
    data class CalendarMonthChanged(val monthStart: kotlinx.datetime.LocalDate) : HomeEvent
    data class ToggleSharedUser(val userId: Int) : HomeEvent
    data object ToggleMyUser : HomeEvent
    data object DismissSharedTaskDetail : HomeEvent
    data class ChangeTaskPriority(val task: com.yusufteker.planora.shared.api.TaskDto, val newPriority: com.yusufteker.planora.shared.api.TaskPriority) : HomeEvent
    data class ToggleTaskPin(val taskId: String, val isPinned: Boolean) : HomeEvent
    data class MoveTaskOrder(val task: com.yusufteker.planora.shared.api.TaskDto, val isUp: Boolean) : HomeEvent
    data object LoadMoreFutureTasks : HomeEvent

    // Quick Event Add Cards
    data class QuickPresetClicked(val preset: com.yusufteker.planora.feature.home.domain.model.QuickEventPreset) : HomeEvent
    data object DismissQuickAddSheet : HomeEvent
    data class SelectQuickAddRoom(val roomId: String?) : HomeEvent
    data class ConfirmQuickAdd(
        val preset: com.yusufteker.planora.feature.home.domain.model.QuickEventPreset,
        val date: kotlinx.datetime.LocalDate,
        val timeSlot: com.yusufteker.planora.core.utils.TimeSlotRange,
        val roomId: String?,
        val participants: Map<Int, String>,
        val saveNewSlotToPreset: Boolean = false
    ) : HomeEvent
    data object OpenManageQuickPresets : HomeEvent
    data object DismissManageQuickPresets : HomeEvent
    data class StartEditQuickPreset(val preset: com.yusufteker.planora.feature.home.domain.model.QuickEventPreset?) : HomeEvent
    data class SaveQuickPreset(val preset: com.yusufteker.planora.feature.home.domain.model.QuickEventPreset) : HomeEvent
    data class DeleteQuickPreset(val presetId: String) : HomeEvent
    data class PinSuggestedPreset(val preset: com.yusufteker.planora.feature.home.domain.model.QuickEventPreset) : HomeEvent
    data object DismissQuickAddPremiumDialog : HomeEvent
    data object UpgradeToPremiumFromQuickAdd : HomeEvent
}

