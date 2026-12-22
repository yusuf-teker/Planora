package com.yusufteker.planora.feature.home.presentation.plan_room_detail

import kotlinx.datetime.LocalDate

sealed interface PlanRoomDetailEvent : com.yusufteker.planora.core.base.UiEvent {
    data class LoadRoom(val roomId: String) : PlanRoomDetailEvent
    object OnBackClick : PlanRoomDetailEvent
    object OnInviteUserClick : PlanRoomDetailEvent
    object OnDismissInviteDialog : PlanRoomDetailEvent
    object OnCreateTaskClick : PlanRoomDetailEvent
    object OnCreateEventClick : PlanRoomDetailEvent
    data class OnSearchQueryChange(val query: String) : PlanRoomDetailEvent
    data class OnUserSelectToInvite(val userId: Int) : PlanRoomDetailEvent
    data class OnTaskClick(val task: com.yusufteker.planora.shared.api.TaskDto) : PlanRoomDetailEvent
    
    // Rename, Delete & Leave Room Events
    object OnEditRoomClick : PlanRoomDetailEvent
    object OnDismissEditRoomBottomSheet : PlanRoomDetailEvent
    object OnDismissRenameDialog : PlanRoomDetailEvent
    data class OnRenameRoomNameChange(val name: String) : PlanRoomDetailEvent
    object OnRenameRoomSubmit : PlanRoomDetailEvent
    
    object OnDeleteRoomClick : PlanRoomDetailEvent
    object OnConfirmDeleteRoom : PlanRoomDetailEvent
    object OnDismissDeleteDialog : PlanRoomDetailEvent
    
    object OnLeaveRoomClick : PlanRoomDetailEvent
    object OnConfirmLeaveRoom : PlanRoomDetailEvent
    object OnDismissLeaveDialog : PlanRoomDetailEvent
    
    // Tab & Filter & Calendar Events
    data class OnTabSelected(val tab: RoomDetailTab) : PlanRoomDetailEvent
    data class OnFilterSelected(val filter: RoomTaskFilter) : PlanRoomDetailEvent
    data class OnMemberFilterSelected(val userId: Int?) : PlanRoomDetailEvent
    data class OnTaskSearchQueryChange(val query: String) : PlanRoomDetailEvent
    data class OnCalendarDateSelected(val date: LocalDate) : PlanRoomDetailEvent
    object OnCalendarPreviousMonth : PlanRoomDetailEvent
    object OnCalendarNextMonth : PlanRoomDetailEvent
    object OnCopyInviteLinkClick : PlanRoomDetailEvent

    // Room Image & Member Removal Events
    data class OnRoomImageSelected(val imageBytes: ByteArray) : PlanRoomDetailEvent
    data class OnRemoveMemberClick(val user: com.yusufteker.planora.shared.api.UserProfileResponse) : PlanRoomDetailEvent
    object OnConfirmRemoveMember : PlanRoomDetailEvent
    object OnDismissRemoveMemberDialog : PlanRoomDetailEvent

    // Room To-Do Events
    data class OnToggleTaskStatus(val task: com.yusufteker.planora.shared.api.TaskDto) : PlanRoomDetailEvent
    data class OnQuickCreateTask(val title: String) : PlanRoomDetailEvent

    // Room Finance Events (Premium)
    object OnNavigateToPremiumClick : PlanRoomDetailEvent
    data class OnCreateFinanceItem(
        val category: String,
        val title: String,
        val quantity: Double,
        val unit: String,
        val estimatedValue: Double,
        val currency: String,
        val note: String?,
        val colorHex: String? = null
    ) : PlanRoomDetailEvent
    data class OnUpdateFinanceItem(
        val itemId: String,
        val category: String,
        val title: String,
        val quantity: Double,
        val unit: String,
        val estimatedValue: Double,
        val currency: String,
        val note: String?,
        val colorHex: String? = null
    ) : PlanRoomDetailEvent
    data class OnAddToFinanceItem(
        val item: com.yusufteker.planora.shared.api.RoomFinanceItemDto,
        val addedQuantity: Double,
        val newEstimatedValue: Double,
        val note: String?
    ) : PlanRoomDetailEvent
    data class OnDeleteFinanceItem(val itemId: String) : PlanRoomDetailEvent

    // Room Finance Goal Events (Premium)
    data class OnCreateFinanceGoal(
        val name: String,
        val targetAmount: Double?,
        val currency: String,
        val imageBytes: ByteArray? = null
    ) : PlanRoomDetailEvent
    data class OnUpdateFinanceGoal(
        val goalId: String,
        val name: String,
        val targetAmount: Double?,
        val currency: String,
        val imageBytes: ByteArray? = null,
        val removeImage: Boolean = false
    ) : PlanRoomDetailEvent
    data class OnDeleteFinanceGoal(val goalId: String) : PlanRoomDetailEvent
    object OnEstimateFinanceValuesClick : PlanRoomDetailEvent
}

