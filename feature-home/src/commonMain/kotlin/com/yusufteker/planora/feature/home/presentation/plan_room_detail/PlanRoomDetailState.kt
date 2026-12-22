package com.yusufteker.planora.feature.home.presentation.plan_room_detail

import com.yusufteker.planora.shared.api.UserProfileResponse

enum class RoomDetailTab {
    FEED,
    CALENDAR,
    TODOS,
    PHOTOS,
    FINANCE
}

enum class RoomTaskFilter {
    ALL,
    TASKS,
    EVENTS,
    NOTES
}

data class PlanRoomDetailState(
    val roomId: String = "",
    val roomName: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    
    val isInviteDialogOpen: Boolean = false,
    val followingUsers: List<UserProfileResponse> = emptyList(),
    val isFollowingLoading: Boolean = false,
    val searchQuery: String = "",
    val inviteError: String? = null,
    val invitingUserIds: Set<Int> = emptySet(),
    
    // Rename & Dialog & BottomSheet States
    val isEditRoomBottomSheetOpen: Boolean = false,
    val isRenameDialogOpen: Boolean = false,
    val renameRoomName: String = "",
    val isRoomCreator: Boolean = false,
    val isDeleteConfirmationOpen: Boolean = false,
    val isLeaveConfirmationOpen: Boolean = false,
    
    // View Tab & Filtering
    val selectedTab: RoomDetailTab = RoomDetailTab.CALENDAR,
    val selectedFilter: RoomTaskFilter = RoomTaskFilter.ALL,
    val taskSearchQuery: String = "",
    
    // Calendar State
    val calendarCurrentMonth: kotlinx.datetime.LocalDate? = null,
    val calendarSelectedDate: kotlinx.datetime.LocalDate? = null,
    
    // Room Members State
    val memberProfiles: Map<Int, UserProfileResponse> = emptyMap(),
    val isMembersLoading: Boolean = true,
    val selectedMemberUserIdsFilter: Set<Int> = emptySet(),
    val roomColor: String? = null,
    
    // Room Details & Image
    val roomImageUrl: String? = null,
    val isUploadingImage: Boolean = false,
    
    // Member Removal
    val memberToRemove: UserProfileResponse? = null,
    val isRemoveMemberDialogOpen: Boolean = false,
    
    // Room Tasks State
    val roomTasks: List<com.yusufteker.planora.shared.api.TaskDto> = emptyList(),
    val myUserId: String = "",
    val creatorId: Int = 0,
    val roomMembers: List<com.yusufteker.planora.shared.api.PlanRoomMemberDto> = emptyList(),

    // Room Finance State (Premium)
    val isPremium: Boolean = false,
    val financeGoals: List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> = emptyList(),
    val financeItems: List<com.yusufteker.planora.shared.api.RoomFinanceItemDto> = emptyList(),
    val isFinanceLoading: Boolean = false,
    val isEstimatingFinance: Boolean = false,
    val uploadingFinanceGoalNames: Set<String> = emptySet()
) : com.yusufteker.planora.core.base.UiState

