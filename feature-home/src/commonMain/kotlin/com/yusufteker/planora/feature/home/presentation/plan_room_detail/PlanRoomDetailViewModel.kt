package com.yusufteker.planora.feature.home.presentation.plan_room_detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yusufteker.planora.core.base.BaseViewModel
import com.yusufteker.planora.feature.home.domain.repository.PlanRepository
import com.yusufteker.planora.feature.home.domain.repository.ProfileRepository
import com.yusufteker.planora.feature.home.domain.use_case.getEarliestEventDateInMonth
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.UserProfileResponse
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.datetime.minus

import org.jetbrains.compose.resources.getString
import planora.core.generated.resources.Res
import planora.core.generated.resources.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.ItemDetails
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskPriority
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.TaskVisibility
import com.yusufteker.planora.shared.api.extractBaseTaskId
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.core.utils.getDefaultTaskDeadlineMs

class PlanRoomDetailViewModel(
    private val planRepository: PlanRepository,
    private val profileRepository: ProfileRepository,
    private val sessionPreferences: com.yusufteker.planora.core.preferences.SessionPreferences
) : BaseViewModel<PlanRoomDetailState, PlanRoomDetailEvent, PlanRoomDetailEffect>(
    initialState = PlanRoomDetailState()
) {

    private var allFollowingUsers = emptyList<UserProfileResponse>()

    override fun onEvent(event: PlanRoomDetailEvent) {
        when (event) {
            is PlanRoomDetailEvent.LoadRoom -> loadRoom(event.roomId)
            PlanRoomDetailEvent.OnBackClick -> setEffect(PlanRoomDetailEffect.NavigateBack)
            PlanRoomDetailEvent.OnInviteUserClick -> {
                setState { copy(isEditRoomBottomSheetOpen = true, renameRoomName = currentState.roomName) }
                openInviteDialog()
            }
            PlanRoomDetailEvent.OnDismissInviteDialog -> setState { copy(isInviteDialogOpen = false) }
            PlanRoomDetailEvent.OnCreateTaskClick -> {
                val targetDate = if (currentState.selectedTab == RoomDetailTab.CALENDAR) {
                    currentState.calendarSelectedDate
                } else {
                    null
                }
                val initialDateMs = targetDate?.let { date -> getDefaultTaskDeadlineMs(targetDate = date) }
                setEffect(PlanRoomDetailEffect.NavigateToCreateTask(currentState.roomId, initialDateMs))
            }
            PlanRoomDetailEvent.OnCreateEventClick -> {
                val targetDate = if (currentState.selectedTab == RoomDetailTab.CALENDAR) {
                    currentState.calendarSelectedDate
                } else {
                    null
                }
                val initialDateMs = targetDate?.let { date ->
                    val zone = TimeZone.currentSystemDefault()
                    val nowMs = getCurrentTimeMs()
                    val nowLdt = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(zone)
                    LocalDateTime(
                        year = date.year,
                        monthNumber = date.monthNumber,
                        dayOfMonth = date.dayOfMonth,
                        hour = nowLdt.hour,
                        minute = nowLdt.minute
                    ).toInstant(zone).toEpochMilliseconds()
                }
                setEffect(PlanRoomDetailEffect.NavigateToCreateEvent(currentState.roomId, initialDateMs))
            }
            is PlanRoomDetailEvent.OnSearchQueryChange -> updateSearchQuery(event.query)
            is PlanRoomDetailEvent.OnUserSelectToInvite -> inviteUser(event.userId)
            is PlanRoomDetailEvent.OnTaskClick -> handleTaskClick(event.task)
            
            // Edit Room & Rename Events
            PlanRoomDetailEvent.OnEditRoomClick -> {
                setState { copy(isEditRoomBottomSheetOpen = true, renameRoomName = currentState.roomName) }
                openInviteDialog()
            }
            PlanRoomDetailEvent.OnDismissEditRoomBottomSheet -> {
                setState { copy(isEditRoomBottomSheetOpen = false) }
            }
            PlanRoomDetailEvent.OnDismissRenameDialog -> {
                setState { copy(isRenameDialogOpen = false) }
            }
            is PlanRoomDetailEvent.OnRenameRoomNameChange -> {
                setState { copy(renameRoomName = event.name) }
            }
            PlanRoomDetailEvent.OnRenameRoomSubmit -> renameRoom()
            
            // Delete Dialog Events
            PlanRoomDetailEvent.OnDeleteRoomClick -> {
                setState { copy(isDeleteConfirmationOpen = true) }
            }
            PlanRoomDetailEvent.OnConfirmDeleteRoom -> {
                setState { copy(isDeleteConfirmationOpen = false) }
                deleteRoom()
            }
            PlanRoomDetailEvent.OnDismissDeleteDialog -> {
                setState { copy(isDeleteConfirmationOpen = false) }
            }
            
            // Leave Room Events
            PlanRoomDetailEvent.OnLeaveRoomClick -> {
                setState { copy(isLeaveConfirmationOpen = true) }
            }
            PlanRoomDetailEvent.OnConfirmLeaveRoom -> {
                setState { copy(isLeaveConfirmationOpen = false) }
                leaveRoom()
            }
            PlanRoomDetailEvent.OnDismissLeaveDialog -> {
                setState { copy(isLeaveConfirmationOpen = false) }
            }
            
            // Tabs, Filters and Calendar Events
            is PlanRoomDetailEvent.OnTabSelected -> {
                setState { copy(selectedTab = event.tab) }
                if (event.tab == RoomDetailTab.FINANCE && currentState.isPremium && currentState.roomId.isNotBlank()) {
                    viewModelScope.launch {
                        planRepository.fetchRoomFinanceGoals(currentState.roomId)
                        planRepository.fetchRoomFinanceItems(currentState.roomId)
                    }
                }
            }
            is PlanRoomDetailEvent.OnFilterSelected -> setState { copy(selectedFilter = event.filter) }
            is PlanRoomDetailEvent.OnMemberFilterSelected -> {
                val current = currentState.selectedMemberUserIdsFilter
                val next = if (event.userId == null) {
                    emptySet()
                } else if (current.contains(event.userId)) {
                    current - event.userId
                } else {
                    current + event.userId
                }
                setState { copy(selectedMemberUserIdsFilter = next) }
            }
            is PlanRoomDetailEvent.OnTaskSearchQueryChange -> setState { copy(taskSearchQuery = event.query) }
            is PlanRoomDetailEvent.OnCalendarDateSelected -> setState { copy(calendarSelectedDate = event.date) }
            PlanRoomDetailEvent.OnCalendarPreviousMonth -> {
                val current = currentState.calendarCurrentMonth ?: return
                val prev = current.minus(1, DateTimeUnit.MONTH)
                val nowMs = com.yusufteker.planora.core.utils.getCurrentTimeMs()
                val today = kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
                    .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
                val selected = if (prev.year == today.year && prev.monthNumber == today.monthNumber) today else prev
                setState { copy(calendarCurrentMonth = prev, calendarSelectedDate = selected) }
            }
            PlanRoomDetailEvent.OnCalendarNextMonth -> {
                val current = currentState.calendarCurrentMonth ?: return
                val next = current.plus(1, DateTimeUnit.MONTH)
                val nowMs = com.yusufteker.planora.core.utils.getCurrentTimeMs()
                val today = kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
                    .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
                val selected = if (next.year == today.year && next.monthNumber == today.monthNumber) today else next
                setState { copy(calendarCurrentMonth = next, calendarSelectedDate = selected) }
            }
            PlanRoomDetailEvent.OnCopyInviteLinkClick -> {
                viewModelScope.launch {
                    setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.invite_link_copied)))
                }
            }
            is PlanRoomDetailEvent.OnRoomImageSelected -> uploadRoomImage(event.imageBytes)
            is PlanRoomDetailEvent.OnRemoveMemberClick -> {
                setState { copy(memberToRemove = event.user, isRemoveMemberDialogOpen = true) }
            }
            PlanRoomDetailEvent.OnConfirmRemoveMember -> {
                val member = currentState.memberToRemove
                setState { copy(isRemoveMemberDialogOpen = false, memberToRemove = null) }
                if (member != null) {
                    removeMember(member.id)
                }
            }
            PlanRoomDetailEvent.OnDismissRemoveMemberDialog -> {
                setState { copy(isRemoveMemberDialogOpen = false, memberToRemove = null) }
            }
            is PlanRoomDetailEvent.OnToggleTaskStatus -> toggleTaskStatus(event.task)
            is PlanRoomDetailEvent.OnQuickCreateTask -> quickCreateTask(event.title)

            // Room Finance Events (Premium)
            PlanRoomDetailEvent.OnNavigateToPremiumClick -> setEffect(PlanRoomDetailEffect.NavigateToPremium)
            is PlanRoomDetailEvent.OnCreateFinanceItem -> createFinanceItem(event)
            is PlanRoomDetailEvent.OnUpdateFinanceItem -> updateFinanceItem(event)
            is PlanRoomDetailEvent.OnAddToFinanceItem -> addToFinanceItem(event)
            is PlanRoomDetailEvent.OnDeleteFinanceItem -> deleteFinanceItem(event.itemId)

            // Room Finance Goal Events (Premium)
            is PlanRoomDetailEvent.OnCreateFinanceGoal -> createFinanceGoal(event)
            is PlanRoomDetailEvent.OnUpdateFinanceGoal -> updateFinanceGoal(event)
            is PlanRoomDetailEvent.OnDeleteFinanceGoal -> deleteFinanceGoal(event.goalId)
            PlanRoomDetailEvent.OnEstimateFinanceValuesClick -> estimateFinanceValues()
        }
    }

    /**
     * Triggers on-demand AI live market valuation for all finance assets in the current room.
     */
    private fun estimateFinanceValues() {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium || currentState.isEstimatingFinance) return
        if (currentState.financeItems.isEmpty()) return

        viewModelScope.launch {
            setState { copy(isEstimatingFinance = true) }
            val result = planRepository.estimateRoomFinanceValues(roomId)
            setState { copy(isEstimatingFinance = false) }

            result.onSuccess { response ->
                val msg = if (response.updatedCount > 0) {
                    getString(Res.string.room_finance_estimate_success_toast, response.updatedCount)
                } else {
                    getString(Res.string.room_finance_estimate_none_toast)
                }
                setEffect(PlanRoomDetailEffect.ShowToast(msg))
            }.onFailure { err ->
                setEffect(
                    PlanRoomDetailEffect.ShowToast(
                        err.message ?: getString(Res.string.room_finance_estimate_error_toast)
                    )
                )
            }
        }
    }

    /**
     * Creates a new shared finance purpose / goal (with optional target amount) for the current room.
     */
    private fun createFinanceGoal(event: PlanRoomDetailEvent.OnCreateFinanceGoal) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        val goalKey = event.name.trim().lowercase()
        viewModelScope.launch {
            if (event.imageBytes != null) {
                setState { copy(uploadingFinanceGoalNames = uploadingFinanceGoalNames + goalKey) }
            }
            try {
                val result = planRepository.createRoomFinanceGoal(
                    roomId = roomId,
                    request = com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest(
                        name = event.name,
                        targetAmount = event.targetAmount,
                        currency = event.currency
                    )
                )
                if (result.isSuccess) {
                    val createdGoal = result.getOrNull()
                    if (event.imageBytes != null && createdGoal != null && !createdGoal.id.startsWith("local_")) {
                        planRepository.uploadRoomFinanceGoalImage(roomId, createdGoal.id, event.imageBytes)
                    }
                    setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_goal_saved_toast)))
                } else {
                    setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
                }
            } finally {
                if (event.imageBytes != null) {
                    setState { copy(uploadingFinanceGoalNames = uploadingFinanceGoalNames - goalKey) }
                }
            }
        }
    }

    /**
     * Updates an existing shared finance purpose / goal in the current room.
     */
    private fun updateFinanceGoal(event: PlanRoomDetailEvent.OnUpdateFinanceGoal) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        val goalKey = event.name.trim().lowercase()
        viewModelScope.launch {
            if (event.imageBytes != null) {
                setState { copy(uploadingFinanceGoalNames = uploadingFinanceGoalNames + goalKey) }
            }
            try {
                val result = planRepository.updateRoomFinanceGoal(
                    roomId = roomId,
                    goalId = event.goalId,
                    request = com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest(
                        name = event.name,
                        targetAmount = event.targetAmount,
                        currency = event.currency
                    )
                )
                if (result.isSuccess) {
                    val updatedGoal = result.getOrNull()
                    val effectiveGoalId = updatedGoal?.id ?: event.goalId
                    if (!effectiveGoalId.startsWith("local_")) {
                        if (event.imageBytes != null) {
                            planRepository.uploadRoomFinanceGoalImage(roomId, effectiveGoalId, event.imageBytes)
                        } else if (event.removeImage) {
                            planRepository.deleteRoomFinanceGoalImage(roomId, effectiveGoalId)
                        }
                    }
                    setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_goal_updated_toast)))
                } else {
                    setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
                }
            } finally {
                if (event.imageBytes != null) {
                    setState { copy(uploadingFinanceGoalNames = uploadingFinanceGoalNames - goalKey) }
                }
            }
        }
    }

    /**
     * Deletes a shared finance purpose / goal from the current room.
     */
    private fun deleteFinanceGoal(goalId: String) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        viewModelScope.launch {
            val result = planRepository.deleteRoomFinanceGoal(roomId, goalId)
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_goal_deleted_toast)))
            } else {
                setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
            }
        }
    }

    /**
     * Creates a new shared finance item for the current Plan Room.
     */
    private fun createFinanceItem(event: PlanRoomDetailEvent.OnCreateFinanceItem) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        viewModelScope.launch {
            val result = planRepository.createRoomFinanceItem(
                roomId = roomId,
                request = com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest(
                    category = event.category,
                    title = event.title,
                    quantity = event.quantity,
                    unit = event.unit,
                    estimatedValue = event.estimatedValue,
                    currency = event.currency,
                    note = event.note,
                    colorHex = event.colorHex
                )
            )
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_saved_toast)))
            } else {
                setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
            }
        }
    }

    /**
     * Updates an existing shared finance item in the current Plan Room.
     */
    private fun updateFinanceItem(event: PlanRoomDetailEvent.OnUpdateFinanceItem) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        viewModelScope.launch {
            val result = planRepository.updateRoomFinanceItem(
                roomId = roomId,
                itemId = event.itemId,
                request = com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest(
                    category = event.category,
                    title = event.title,
                    quantity = event.quantity,
                    unit = event.unit,
                    estimatedValue = event.estimatedValue,
                    currency = event.currency,
                    note = event.note,
                    colorHex = event.colorHex
                )
            )
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_updated_toast)))
            } else {
                setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
            }
        }
    }

    /**
     * Adds an incremental quantity onto an existing finance item and updates its estimated total value.
     */
    private fun addToFinanceItem(event: PlanRoomDetailEvent.OnAddToFinanceItem) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        val newQuantity = (event.item.quantity + event.addedQuantity).coerceAtLeast(0.0)
        viewModelScope.launch {
            val result = planRepository.updateRoomFinanceItem(
                roomId = roomId,
                itemId = event.item.id,
                request = com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest(
                    category = event.item.category,
                    title = event.item.title,
                    quantity = newQuantity,
                    unit = event.item.unit,
                    estimatedValue = event.newEstimatedValue,
                    currency = event.item.currency,
                    note = event.note ?: event.item.note,
                    colorHex = event.item.colorHex
                )
            )
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_updated_toast)))
            } else {
                setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
            }
        }
    }

    /**
     * Deletes a shared finance item from the current Plan Room.
     */
    private fun deleteFinanceItem(itemId: String) {
        val roomId = currentState.roomId
        if (roomId.isBlank() || !currentState.isPremium) return
        viewModelScope.launch {
            val result = planRepository.deleteRoomFinanceItem(roomId, itemId)
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(getString(Res.string.room_finance_deleted_toast)))
            } else {
                setEffect(PlanRoomDetailEffect.ShowToast(result.exceptionOrNull()?.message ?: getString(Res.string.error_operation_failed)))
            }
        }
    }

    /**
     * Toggles completion status of a task in the room.
     *
     * @param task Target task entity to mark completed or pending.
     */
    private fun toggleTaskStatus(task: TaskDto) {
        viewModelScope.launch {
            val dateMs = (task.specificDetails as? ItemDetails.Task)?.deadline ?: task.startTime
            val isCurrentlyCompleted = task.status == TaskStatus.COMPLETED
            val baseId = task.id.extractBaseTaskId()

            val result = planRepository.completeTaskInstance(
                taskId = baseId,
                dateMs = dateMs,
                isCompleted = !isCurrentlyCompleted
            )
            if (result.isFailure) {
                setState { copy(error = result.exceptionOrNull()?.message ?: "Task durumu güncellenemedi") }
            }
        }
    }

    /**
     * Creates an unscheduled to-do (no timeline / deadline = null) attached to the current shared room.
     *
     * @param title Title of the unscheduled to-do item.
     */
    private fun quickCreateTask(title: String) {
        if (title.isBlank() || currentState.roomId.isBlank()) return
        viewModelScope.launch {
            val now = getCurrentTimeMs()
            val request = CreateTaskRequest(
                title = title.trim(),
                description = null,
                startTime = now,
                endTime = null,
                type = TaskType.TASK,
                status = TaskStatus.PENDING,
                visibility = TaskVisibility.ROOM_SHARED,
                sharedRoomIds = listOf(currentState.roomId),
                isRecurring = false,
                recurrenceRule = null,
                isFlexible = true,
                isOptional = false,
                isPostponable = true,
                isAllDay = false,
                reminders = emptyList(),
                participants = emptyMap(),
                specificDetails = ItemDetails.Task(
                    priority = TaskPriority.MEDIUM,
                    deadline = null
                ),
                parentId = null,
                tags = emptyList(),
                color = null,
                isPinned = false
            )
            val result = planRepository.createTask(request)
            if (result.isFailure) {
                setState { copy(error = result.exceptionOrNull()?.message ?: "Görev eklenemedi") }
            }
        }
    }
    
    private var loadRoomJob: kotlinx.coroutines.Job? = null

    private fun loadRoom(roomId: String) {
        if (currentState.roomId == roomId && loadRoomJob?.isActive == true) {
            // Already observing this room, just refresh network data once
            viewModelScope.launch { planRepository.fetchRoomTasks(roomId) }
            viewModelScope.launch { planRepository.fetchMyRooms() }
            if (currentState.isPremium) {
                viewModelScope.launch {
                    planRepository.fetchRoomFinanceGoals(roomId)
                    planRepository.fetchRoomFinanceItems(roomId)
                }
            }
            return
        }

        loadRoomJob?.cancel()
        setState { copy(roomId = roomId, isLoading = true, isMembersLoading = true) }
        
        // Default calendar month and date to today
        if (currentState.calendarCurrentMonth == null) {
            val nowMs = com.yusufteker.planora.core.utils.getCurrentTimeMs()
            val today = kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
            val monthStart = kotlinx.datetime.LocalDate(today.year, today.monthNumber, 1)
            setState { copy(calendarCurrentMonth = monthStart, calendarSelectedDate = today) }
        }
        
        loadRoomJob = viewModelScope.launch {
            // 0. Observe Premium status & Room Finance goals/items (offline-first)
            launch {
                sessionPreferences.isPremiumFlow.collect { isPremium ->
                    setState { copy(isPremium = isPremium) }
                    if (isPremium) {
                        setState { copy(isFinanceLoading = true) }
                        planRepository.fetchRoomFinanceGoals(roomId)
                        planRepository.fetchRoomFinanceItems(roomId)
                        setState { copy(isFinanceLoading = false) }
                    }
                }
            }
            launch {
                planRepository.observeRoomFinanceGoals(roomId).collect { goals ->
                    setState { copy(financeGoals = goals) }
                }
            }
            launch {
                planRepository.observeRoomFinanceItems(roomId).collect { items ->
                    setState { copy(financeItems = items) }
                }
            }

            // 1. Observe all rooms to get this room's details (name, members)
            launch {
                planRepository.observeAllPlanRooms().collect { rooms ->
                    val room = rooms.find { it.id == roomId }
                    if (room != null) {
                        val myUserId = sessionPreferences.getUserId() ?: ""
                        val isCreator = room.creatorId.toString() == myUserId
                        setState { 
                            copy(
                                roomName = room.name, 
                                roomImageUrl = room.imageUrl, 
                                isRoomCreator = isCreator, 
                                myUserId = myUserId,
                                creatorId = room.creatorId,
                                roomMembers = room.members,
                                isLoading = false
                            ) 
                        }
                        
                        // Fetch missing profiles for members concurrently
                        val currentProfiles = currentState.memberProfiles.toMutableMap()
                        val validMemberUserIds = room.members.map { it.userId }.toSet()
                        currentProfiles.keys.retainAll(validMemberUserIds)

                        val missingMemberIds = room.members.map { it.userId }.filter { !currentProfiles.containsKey(it) }
                        
                        if (missingMemberIds.isNotEmpty()) {
                            val deferredProfiles = missingMemberIds.map { userId ->
                                async {
                                    userId to profileRepository.getProfile(userId.toString())
                                }
                            }
                            val results = deferredProfiles.awaitAll()
                            results.forEach { (userId, result) ->
                                result.onSuccess { profile ->
                                    currentProfiles[userId] = profile
                                }.onFailure {
                                    if (!currentProfiles.containsKey(userId)) {
                                        val participantInfo = currentState.roomTasks
                                            .flatMap { it.participants }
                                            .find { it.userId == userId }
                                        currentProfiles[userId] = UserProfileResponse(
                                            id = userId,
                                            name = participantInfo?.name ?: "Kullanıcı $userId",
                                            username = "",
                                            email = "",
                                            avatarId = participantInfo?.avatarId ?: "default",
                                            profileImageUrl = participantInfo?.profileImageUrl
                                        )
                                    }
                                }
                            }
                            setState { copy(memberProfiles = currentProfiles.toMap(), isMembersLoading = false) }
                        } else {
                            setState { copy(memberProfiles = currentProfiles.toMap(), isMembersLoading = false) }
                        }
                    } else {
                        setState { copy(isLoading = false, isMembersLoading = false) }
                    }
                }
            }

            // 2. Observe all tasks to filter tasks belonging to this room
            launch {
                planRepository.observeAllTasks().collect { tasks ->
                    val roomTasks = tasks.filter { it.sharedRoomIds.contains(roomId) && it.parentId == null }
                    val nowMs = com.yusufteker.planora.core.utils.getCurrentTimeMs()
                    val today = kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
                        .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
                    val selectedDate = currentState.calendarSelectedDate ?: today

                    val currentProfiles = currentState.memberProfiles.toMutableMap()
                    var profilesUpdated = false
                    roomTasks.forEach { task ->
                        task.participants.forEach { participant ->
                            if (!currentProfiles.containsKey(participant.userId)) {
                                currentProfiles[participant.userId] = UserProfileResponse(
                                    id = participant.userId,
                                    name = participant.name,
                                    username = "",
                                    email = "",
                                    avatarId = participant.avatarId ?: "default",
                                    profileImageUrl = participant.profileImageUrl
                                )
                                profilesUpdated = true
                            }
                        }
                    }

                    val existingMemberUserIds = currentState.roomMembers.map { it.userId }.toSet()
                    val extraUserIds = roomTasks.flatMap { t -> t.participants.map { it.userId } + t.creatorId }
                        .filter { it > 0 && !existingMemberUserIds.contains(it) }
                        .toSet()

                    val updatedRoomMembers = if (extraUserIds.isNotEmpty()) {
                        currentState.roomMembers + extraUserIds.map { extraId ->
                            com.yusufteker.planora.shared.api.PlanRoomMemberDto(
                                roomId = roomId,
                                userId = extraId,
                                status = com.yusufteker.planora.shared.api.RoomMemberStatus.ACCEPTED,
                                role = com.yusufteker.planora.shared.api.RoomMemberRole.MEMBER,
                                joinedAt = null
                            )
                        }
                    } else {
                        currentState.roomMembers
                    }

                    if (profilesUpdated) {
                        setState { copy(roomTasks = roomTasks, calendarSelectedDate = selectedDate, memberProfiles = currentProfiles.toMap(), roomMembers = updatedRoomMembers) }
                    } else {
                        setState { copy(roomTasks = roomTasks, calendarSelectedDate = selectedDate, roomMembers = updatedRoomMembers) }
                    }
                }
            }
        }
        
        // 3. Fetch network data once on load
        viewModelScope.launch {
            planRepository.fetchRoomTasks(roomId)
        }
        viewModelScope.launch {
            planRepository.fetchMyRooms()
        }
    }
    
    private var searchJob: kotlinx.coroutines.Job? = null

    private fun openInviteDialog() {
        setState { copy(isInviteDialogOpen = true, isFollowingLoading = true, inviteError = null) }
        viewModelScope.launch {
            val result = profileRepository.getFollowingUsers()
            if (result.isSuccess) {
                val users = result.getOrThrow()
                allFollowingUsers = users
                setState { copy(
                        isFollowingLoading = false,
                        followingUsers = filterUsers(searchQuery)
                    ) 
                }
            } else {
                setState { copy(
                        isFollowingLoading = false,
                        followingUsers = emptyList(),
                        inviteError = null
                    ) 
                }
            }
        }
    }
    
    private fun updateSearchQuery(query: String) {
        setState { copy(searchQuery = query) }
        searchJob?.cancel()
        
        if (query.isBlank()) {
            setState { copy(followingUsers = allFollowingUsers, isFollowingLoading = false, inviteError = null) }
            return
        }
        
        val localFiltered = filterUsers(query)
        setState { copy(followingUsers = localFiltered) }
        
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            if (localFiltered.isEmpty()) {
                setState { copy(isFollowingLoading = true, inviteError = null) }
            }
            val result = profileRepository.searchUsers(query)
            if (result.isSuccess) {
                val remoteUsers = result.getOrThrow()
                val combined = (localFiltered + remoteUsers).distinctBy { it.id }
                setState { copy(followingUsers = combined, isFollowingLoading = false, inviteError = null) }
            } else {
                setState { copy(isFollowingLoading = false) }
            }
        }
    }
    
    private fun filterUsers(query: String) = 
        if (query.isBlank()) allFollowingUsers 
        else allFollowingUsers.filter { 
            it.name.contains(query, ignoreCase = true) || it.username.contains(query, ignoreCase = true) 
        }
        
    private fun inviteUser(userId: Int) {
        val roomId = currentState.roomId
        if (roomId.isBlank()) return
        if (currentState.invitingUserIds.contains(userId)) return
        
        setState { copy(invitingUserIds = invitingUserIds + userId) }

        viewModelScope.launch {
            val successMsg = getString(Res.string.room_user_invited_success)
            val failureMsg = getString(Res.string.error_operation_failed)
            val request = InviteUserRequest(userId = userId)
            val result = planRepository.inviteUserToRoom(roomId, request)
            
            setState { copy(invitingUserIds = invitingUserIds - userId) }
            
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
                loadRoom(roomId)
            } else {
                val e = result.exceptionOrNull()
                val errorMsg = e?.message?.takeIf { it.isNotBlank() } ?: failureMsg
                setEffect(PlanRoomDetailEffect.ShowToast(errorMsg))
            }
        }
    }

    private fun handleTaskClick(task: com.yusufteker.planora.shared.api.TaskDto) {
        when (task.type) {
            com.yusufteker.planora.shared.api.TaskType.TASK -> setEffect(PlanRoomDetailEffect.NavigateToTaskDetail(task.id))
            com.yusufteker.planora.shared.api.TaskType.EVENT -> setEffect(PlanRoomDetailEffect.NavigateToEventDetail(task.id))
            com.yusufteker.planora.shared.api.TaskType.NOTE -> setEffect(PlanRoomDetailEffect.NavigateToNoteEditor(task.id))
            com.yusufteker.planora.shared.api.TaskType.FOLDER -> {}
        }
    }

    private fun renameRoom() {
        val roomId = currentState.roomId
        val newName = currentState.renameRoomName
        if (roomId.isBlank() || newName.isBlank()) return
        
        viewModelScope.launch {
            val successMsg = getString(Res.string.room_renamed_success)
            val failureMsg = getString(Res.string.error_operation_failed)
            setState { copy(isLoading = true) }
            val result = planRepository.renameRoom(roomId, newName)
            setState { copy(isLoading = false, isRenameDialogOpen = false) }
            
            if (result.isSuccess) {
                setState { copy(roomName = newName) }
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
            } else {
                val e = result.exceptionOrNull()
                setEffect(PlanRoomDetailEffect.ShowToast(e?.message ?: failureMsg))
            }
        }
    }
    
    private fun deleteRoom() {
        val roomId = currentState.roomId
        if (roomId.isBlank()) return
        
        viewModelScope.launch {
            val successMsg = getString(Res.string.room_deleted_success)
            val failureMsg = getString(Res.string.error_delete_room_failed)
            setState { copy(isLoading = true) }
            val result = planRepository.deleteRoom(roomId)
            setState { copy(isLoading = false) }
            
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
                kotlinx.coroutines.delay(100)
                setEffect(PlanRoomDetailEffect.NavigateBack)
            } else {
                val e = result.exceptionOrNull()
                setEffect(PlanRoomDetailEffect.ShowToast(e?.message ?: failureMsg))
            }
        }
    }

    private fun leaveRoom() {
        val roomId = currentState.roomId
        if (roomId.isBlank()) return
        
        viewModelScope.launch {
            val successMsg = getString(Res.string.room_left_success)
            val failureMsg = getString(Res.string.error_leave_room_failed)
            setState { copy(isLoading = true) }
            val result = planRepository.leaveRoom(roomId)
            setState { copy(isLoading = false) }
            
            if (result.isSuccess) {
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
                kotlinx.coroutines.delay(100)
                setEffect(PlanRoomDetailEffect.NavigateBack)
            } else {
                val e = result.exceptionOrNull()
                setEffect(PlanRoomDetailEffect.ShowToast(e?.message ?: failureMsg))
            }
        }
    }

    private fun uploadRoomImage(imageBytes: ByteArray) {
        val roomId = currentState.roomId
        if (roomId.isBlank()) return

        viewModelScope.launch {
            val successMsg = getString(Res.string.toast_room_image_updated_success)
            val failureMsg = getString(Res.string.error_operation_failed)

            setState { copy(isUploadingImage = true) }
            val result = planRepository.uploadRoomImage(roomId, imageBytes)
            setState { copy(isUploadingImage = false) }

            if (result.isSuccess) {
                val imageUrl = result.getOrNull()
                setState { copy(roomImageUrl = imageUrl) }
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
            } else {
                val e = result.exceptionOrNull()
                setEffect(PlanRoomDetailEffect.ShowToast(e?.message ?: failureMsg))
            }
        }
    }

    private fun removeMember(targetUserId: Int) {
        val roomId = currentState.roomId
        if (roomId.isBlank()) return

        viewModelScope.launch {
            val successMsg = getString(Res.string.toast_member_removed_success)
            val failureMsg = getString(Res.string.error_operation_failed)

            setState { copy(isLoading = true) }
            val result = planRepository.removeMemberFromRoom(roomId, targetUserId)
            setState { copy(isLoading = false) }

            if (result.isSuccess) {
                val updatedProfiles = currentState.memberProfiles.toMutableMap().apply {
                    remove(targetUserId)
                }
                val updatedRoomMembers = currentState.roomMembers.filter { it.userId != targetUserId }
                val currentFilter = currentState.selectedMemberUserIdsFilter
                val nextFilter = currentFilter - targetUserId
                setState {
                    copy(
                        memberProfiles = updatedProfiles.toMap(),
                        roomMembers = updatedRoomMembers,
                        selectedMemberUserIdsFilter = nextFilter
                    )
                }
                setEffect(PlanRoomDetailEffect.ShowToast(successMsg))
            } else {
                val e = result.exceptionOrNull()
                setEffect(PlanRoomDetailEffect.ShowToast(e?.message ?: failureMsg))
            }
        }
    }
}

