package com.yusufteker.planora.feature.home.presentation.home

import com.yusufteker.planora.core.base.UiState
import com.yusufteker.planora.core.utils.TimelineViewOption
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset

import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.UserProfileResponse

/**
 * UI state for the Home (Dashboard) screen.
 */
data class HomeState(
    val isLoading: Boolean = false,
    val smartInputText: String = "",
    val allFetchedTasks: List<TaskDto> = emptyList(),
    val upcomingTasks: List<TaskDto> = emptyList(),
    val error: String? = null,
    val viewOption: TimelineViewOption = TimelineViewOption.DATE,
    val typeFilter: com.yusufteker.planora.core.utils.TimelineTypeFilter = com.yusufteker.planora.core.utils.TimelineTypeFilter.ALL,
    val filterOptions: TimelineFilterOptions = TimelineFilterOptions(),
    val isFilterSheetVisible: Boolean = false,
    val selectedCalendarDate: kotlinx.datetime.LocalDate? = null,
    val visibleCalendarMonth: kotlinx.datetime.LocalDate? = null,
    val isPreferencesLoading: Boolean = false,
    val hasLoadedTasks: Boolean = false,
    val accessibleUsers: List<AccessibleUser> = emptyList(),
    val selectedSharedUserIds: Set<Int> = emptySet(),
    val isMyTasksSelected: Boolean = true,
    val sharedTasksByUser: Map<Int, List<TaskDto>> = emptyMap(),
    val selectedSharedTask: TaskDto? = null,
    val currentUserAvatarId: String? = null,
    val currentUserProfileImageUrl: String? = null,
    val yearsAhead: Int = 3,
    val isLoadingMoreFutureTasks: Boolean = false,
    val holidays: Map<kotlinx.datetime.LocalDate, String> = emptyMap(),
    val planRooms: Map<String, com.yusufteker.planora.shared.api.PlanRoomDto> = emptyMap(),
    val quickPresets: List<QuickEventPreset> = emptyList(),
    val suggestedQuickPresets: List<QuickEventPreset> = emptyList(),
    val isPremium: Boolean = false,
    val quickAddUsedToday: Int = 0,
    val activeQuickAddPreset: QuickEventPreset? = null,
    val activeQuickAddRoomMembers: List<UserProfileResponse> = emptyList(),
    val isQuickAddRoomMembersLoading: Boolean = false,
    val isManageQuickPresetsVisible: Boolean = false,
    val editingQuickPreset: QuickEventPreset? = null,
    val showQuickAddPremiumDialog: Boolean = false,
    // Unified Home Goals (Personal + Shared Room Finance)
    val financeGoals: List<RoomFinanceGoalDto> = emptyList(),
    val financeItems: List<RoomFinanceItemDto> = emptyList(),
    val isFinanceLoading: Boolean = false,
    val isFinanceEstimating: Boolean = false,
    val uploadingFinanceGoalKeys: Set<String> = emptySet(),
    val isGoalActionSheetVisible: Boolean = false
) : UiState

data class AccessibleUser(
    val userId: Int,
    val name: String,
    val username: String,
    val avatarId: String,
    val color: String,
    val profileImageUrl: String? = null
)

data class TimelineFilterOptions(
    val showOnlyNextRecurring: Boolean = true,
    val showCompleted: Boolean = true,
    val showRoomTasks: Boolean = true
)

