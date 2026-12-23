package com.yusufteker.planora.feature.home.domain.repository

import com.yusufteker.planora.shared.api.CreatePlanRoomRequest
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.TaskDto
import kotlinx.coroutines.flow.Flow

interface PlanRepository {
    // --- TASKS ---
    suspend fun createTask(request: CreateTaskRequest, triggerSync: Boolean = true): Result<TaskDto>
    suspend fun updateTask(taskId: String, request: CreateTaskRequest, triggerSync: Boolean = true): Result<Unit>
    suspend fun toggleTaskPinLocal(taskId: String, isPinned: Boolean): Result<Unit>
    suspend fun deleteTask(taskId: String): Result<Unit>
    suspend fun completeTaskInstance(taskId: String, dateMs: Long, isCompleted: Boolean): Result<Unit>
    suspend fun joinTask(taskId: String, roomId: String): Result<Unit>
    
    suspend fun fetchMyTasks(fromTime: Long? = null, toTime: Long? = null): Result<Unit>
    suspend fun fetchRoomTasks(roomId: String, fromTime: Long? = null, toTime: Long? = null): Result<Unit>
    suspend fun syncPendingChanges(): Result<Unit>
    suspend fun autoScheduleTasks(taskIds: List<String>): Result<Unit>
    
    /**
     * Local database'den tüm görevleri Flow olarak dinler (Offline-first)
     */
    fun observeAllTasks(): Flow<List<TaskDto>>

    /**
     * Verilen tarih aralığındaki sanal (virtual) tekrarlı görevleri ve normal görevleri
     * hesaplayıp Flow olarak döndürür.
     */
    fun observeTasksForRange(fromTimeMs: Long, toTimeMs: Long): Flow<List<TaskDto>>


    // --- PLAN ROOMS ---
    suspend fun fetchMyRooms(): Result<Unit>
    suspend fun createPlanRoom(request: CreatePlanRoomRequest): Result<PlanRoomDto>
    suspend fun inviteUserToRoom(roomId: String, request: InviteUserRequest): Result<Unit>
    suspend fun getMyPendingInvitations(): Result<List<PlanRoomDto>>
    suspend fun respondToInvite(roomId: String, accept: Boolean): Result<Unit>
    
    suspend fun renameRoom(roomId: String, name: String): Result<Unit>
    suspend fun deleteRoom(roomId: String): Result<Unit>
    suspend fun leaveRoom(roomId: String): Result<Unit>
    suspend fun removeMemberFromRoom(roomId: String, targetUserId: Int): Result<Unit>
    suspend fun uploadRoomImage(roomId: String, imageBytes: ByteArray): Result<String>

    /**
     * Uploads or replaces the single moment photo for a shared room event, updating the local
     * SQLDelight cache upon success.
     *
     * @param taskId Unique identifier of the shared event.
     * @param imageBytes Raw image bytes to upload.
     * @return [Result] containing the [com.yusufteker.planora.shared.api.EventPhotoResponse] on success.
     */
    suspend fun uploadEventPhoto(
        taskId: String,
        imageBytes: ByteArray
    ): Result<com.yusufteker.planora.shared.api.EventPhotoResponse>

    /**
     * Deletes the moment photo for a shared room event from both the server and local SQLDelight cache.
     *
     * @param taskId Unique identifier of the shared event.
     * @return [Result] indicating success or failure.
     */
    suspend fun deleteEventPhoto(taskId: String): Result<Unit>
    
    fun observeAllPlanRooms(): Flow<List<PlanRoomDto>>

    // --- CALENDAR ACCESS ---
    suspend fun fetchAccessibleUsers(): Result<Unit>
    fun observeAccessibleUsers(): Flow<List<com.yusufteker.planora.core.database.CalendarAccessEntity>>
    suspend fun fetchSharedTasks(userId: Int, from: Long?, to: Long?): Result<List<TaskDto>>

    /**
     * Permanently deletes the user's account and all associated backend & local data.
     */
    suspend fun deleteAccount(): Result<Unit>

    // --- RECYCLE BIN (TRASH) ---
    /**
     * Observes the list of soft-deleted tasks for the currently authenticated user.
     * Deleted tasks are kept for up to 30 days before being automatically purged.
     */
    fun observeDeletedTasks(): Flow<List<com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem>>

    /**
     * Restores a soft-deleted task from the Recycle Bin back to active tasks.
     *
     * @param taskId Unique identifier of the task to restore.
     * @return [Result] indicating success or failure.
     */
    suspend fun restoreDeletedTask(taskId: String): Result<Unit>

    /**
     * Permanently deletes a task from the Recycle Bin.
     *
     * @param taskId Unique identifier of the task to permanently remove.
     * @return [Result] indicating success or failure.
     */
    suspend fun permanentlyDeleteTask(taskId: String): Result<Unit>

    /**
     * Empties the Recycle Bin by permanently deleting all soft-deleted tasks for the user.
     *
     * @return [Result] indicating success or failure.
     */
    suspend fun clearAllDeletedTasks(): Result<Unit>

    // --- ROOM FINANCE (PREMIUM, OFFLINE-FIRST) ---

    /**
     * Observes all shared finance / savings items for a given Plan Room from local SQLDelight.
     *
     * @param roomId Target Plan Room ID.
     * @return Reactive [Flow] of [com.yusufteker.planora.shared.api.RoomFinanceItemDto] list.
     */
    fun observeRoomFinanceItems(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>>

    /**
     * Refreshes shared finance items for the given Plan Room from the backend and caches them locally,
     * preserving any unsynced local changes.
     *
     * @param roomId Target Plan Room ID.
     * @return [Result] indicating success or failure.
     */
    suspend fun fetchRoomFinanceItems(roomId: String): Result<Unit>

    /**
     * Creates a shared finance item locally first (offline-first with `isSynced = 0`) and syncs it to the server.
     *
     * @param roomId Target Plan Room ID.
     * @param request Item payload to create.
     * @return [Result] containing the created [com.yusufteker.planora.shared.api.RoomFinanceItemDto].
     */
    suspend fun createRoomFinanceItem(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto>

    /**
     * Updates an existing shared finance item locally first and syncs the change to the server.
     *
     * @param roomId Target Plan Room ID.
     * @param itemId Target finance item ID.
     * @param request Updated item payload.
     * @return [Result] containing the updated [com.yusufteker.planora.shared.api.RoomFinanceItemDto].
     */
    suspend fun updateRoomFinanceItem(
        roomId: String,
        itemId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto>

    /**
     * Deletes a shared finance item locally and from the backend.
     *
     * @param roomId Target Plan Room ID.
     * @param itemId Target finance item ID.
     * @return [Result] indicating success or failure.
     */
    suspend fun deleteRoomFinanceItem(roomId: String, itemId: String): Result<Unit>

    /**
     * Observes all finance items across personal scope and all joined Plan Rooms from local SQLDelight.
     */
    fun observeAllFinanceItems(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>>

    /**
     * Observes all shared finance purposes / goals for a given Plan Room from local SQLDelight.
     */
    fun observeRoomFinanceGoals(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>>

    /**
     * Observes all finance goals across personal scope and all joined Plan Rooms from local SQLDelight.
     */
    fun observeAllFinanceGoals(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>>

    /**
     * Refreshes shared finance purposes / goals for the given Plan Room from the backend.
     */
    suspend fun fetchRoomFinanceGoals(roomId: String): Result<Unit>

    /**
     * Creates a new shared finance purpose / goal locally first and syncs to the server.
     */
    suspend fun createRoomFinanceGoal(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>

    /**
     * Updates an existing shared finance purpose / goal locally first and syncs to the server.
     */
    suspend fun updateRoomFinanceGoal(
        roomId: String,
        goalId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>

    /**
     * Deletes a shared finance purpose / goal locally and from the backend.
     */
    suspend fun deleteRoomFinanceGoal(roomId: String, goalId: String): Result<Unit>

    /**
     * Uploads or replaces the cover photo for a shared finance purpose / goal and updates local cache.
     */
    suspend fun uploadRoomFinanceGoalImage(
        roomId: String,
        goalId: String,
        imageBytes: ByteArray
    ): Result<String>

    /**
     * Deletes the cover photo for a shared finance purpose / goal from server and local cache.
     */
    suspend fun deleteRoomFinanceGoalImage(roomId: String, goalId: String): Result<Unit>

    /**
     * Triggers on-demand AI live market valuation for the room's finance assets and updates local cache.
     */
    suspend fun estimateRoomFinanceValues(
        roomId: String
    ): Result<com.yusufteker.planora.shared.api.FinanceValuationResponse>
}

