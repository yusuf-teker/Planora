package com.yusufteker.planora.feature.home.data.repository

import com.yusufteker.planora.core.database.CalendarAccessEntity
import com.yusufteker.planora.feature.home.domain.repository.PlanRepository
import com.yusufteker.planora.shared.api.CreatePlanRoomRequest
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.extractBaseTaskId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

/**
 * 4. KONU: Test Çiftleri (Test Doubles) - Fake vs Mock Deseni
 *
 * InMemory Fake PlanRepository implementasyonu.
 *
 * Mock vs Fake Neden Önemlidir?
 * 1. Mock (MockK, Mockito):
 *    - Bir nesnenin davranışını yapay olarak stub'lar (`every { repo.get() } returns x`).
 *    - Testleri kodun iç implementasyon detayına (implementation details) bağımlı kılar.
 *    - Kotlin Multiplatform (KMP) ortak kodunda (commonTest) Mockito çalışmaz, MockK ise
 *      iOS / Native hedeflerinde stabil değildir ve bytecode manipülasyonuna muhtaçtır.
 *
 * 2. Fake (InMemory Test Double):
 *    - Gerçek arayüzü (interface PlanRepository) uygulayan, veriyi bellekte (RAM) tutan
 *      minyatür ve çalışan bir veritabanı gibidir.
 *    - Sıfır 3rd party bağımlılık: %100 saf Kotlin Multiplatform (Android, iOS, Desktop) uyumludur.
 *    - State tabanlı test yapılmasını sağlar; kodun nasıl çalıştığına değil, sonucuna odaklanır.
 */
open class FakePlanRepository : PlanRepository {

    // --- Simülasyon Kontrol Bayrakları ---
    var shouldFailNetwork: Boolean = false
    var networkErrorMessage: String = "Simüle edilmiş ağ bağlantısı hatası"
    var completeTaskResultOverride: Result<Unit>? = null
    var createTaskResultOverride: Result<TaskDto>? = null
    var completeTaskDelayMs: Long = 0L

    // --- InMemory Veri Havuzları (Single Source of Truth) ---
    private val tasksMap = mutableMapOf<String, TaskDto>()
    private val _tasksFlow = MutableStateFlow<List<TaskDto>>(emptyList())

    private val roomsMap = mutableMapOf<String, PlanRoomDto>()
    private val _roomsFlow = MutableStateFlow<List<PlanRoomDto>>(emptyList())

    private val _deletedTasksFlow = MutableStateFlow<List<com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem>>(emptyList())

    /**
     * Test senaryolarında başlangıç silinen görevleri yüklemek için yardımcı fonksiyon.
     */
    fun seedDeletedTasks(items: List<com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem>) {
        _deletedTasksFlow.value = items
    }

    /**
     * Test senaryolarında başlangıç verisi yüklemek için yardımcı fonksiyon.
     */
    fun seedTasks(tasks: List<TaskDto>) {
        tasksMap.clear()
        tasks.forEach { tasksMap[it.id] = it }
        _tasksFlow.value = tasksMap.values.toList()
    }

    /**
     * Test senaryolarında başlangıç odaları yüklemek için yardımcı fonksiyon.
     */
    fun seedRooms(rooms: List<PlanRoomDto>) {
        roomsMap.clear()
        rooms.forEach { roomsMap[it.id] = it }
        _roomsFlow.value = roomsMap.values.toList()
    }

    /**
     * Test kontrolleri için mevcut tüm InMemory görevleri döner.
     */
    fun getStoredTasks(): List<TaskDto> = tasksMap.values.toList()

    /**
     * Bellekteki tüm verileri sıfırlar.
     */
    fun clearAll() {
        tasksMap.clear()
        _tasksFlow.value = emptyList()
        roomsMap.clear()
        _roomsFlow.value = emptyList()
        shouldFailNetwork = false
        completeTaskResultOverride = null
        createTaskResultOverride = null
    }

    // ==========================================
    // TASKS İŞLEMLERİ
    // ==========================================

    override suspend fun createTask(request: CreateTaskRequest, triggerSync: Boolean): Result<TaskDto> {
        createTaskResultOverride?.let { return it }
        if (shouldFailNetwork) {
            return Result.failure(RuntimeException(networkErrorMessage))
        }

        val newId = request.localId ?: "task_${tasksMap.size + 1}"
        val createdTask = TaskDto(
            id = newId,
            creatorId = 1,
            title = request.title,
            description = request.description,
            startTime = request.startTime,
            endTime = request.endTime,
            type = request.type,
            status = request.status,
            visibility = request.visibility,
            sharedRoomIds = request.sharedRoomIds,
            isRecurring = request.isRecurring,
            recurrenceRule = request.recurrenceRule,
            isFlexible = request.isFlexible,
            isOptional = request.isOptional,
            isPostponable = request.isPostponable,
            isAllDay = request.isAllDay,
            parentId = request.parentId,
            aiMetadata = request.aiMetadata,
            reminders = request.reminders,
            specificDetails = request.specificDetails,
            tags = request.tags,
            color = request.color,
            participants = emptyList(),
            isPinned = request.isPinned,
            isSynced = triggerSync
        )

        tasksMap[newId] = createdTask
        _tasksFlow.value = tasksMap.values.toList()
        return Result.success(createdTask)
    }

    override suspend fun updateTask(taskId: String, request: CreateTaskRequest, triggerSync: Boolean): Result<Unit> {
        if (shouldFailNetwork) {
            return Result.failure(RuntimeException(networkErrorMessage))
        }
        val existing = tasksMap[taskId] ?: tasksMap[taskId.extractBaseTaskId()] ?: return Result.failure(NoSuchElementException("Görev bulunamadı: $taskId"))
        val updated = existing.copy(
            title = request.title,
            description = request.description,
            startTime = request.startTime,
            endTime = request.endTime,
            type = request.type,
            visibility = request.visibility,
            sharedRoomIds = request.sharedRoomIds,
            isPinned = request.isPinned
        )
        tasksMap[taskId] = updated
        _tasksFlow.value = tasksMap.values.toList()
        return Result.success(Unit)
    }

    override suspend fun toggleTaskPinLocal(taskId: String, isPinned: Boolean): Result<Unit> {
        val existing = tasksMap[taskId] ?: tasksMap[taskId.extractBaseTaskId()] ?: return Result.failure(NoSuchElementException("Görev bulunamadı: $taskId"))
        tasksMap[taskId] = existing.copy(isPinned = isPinned)
        _tasksFlow.value = tasksMap.values.toList()
        return Result.success(Unit)
    }

    override suspend fun deleteTask(taskId: String): Result<Unit> {
        if (shouldFailNetwork) {
            return Result.failure(RuntimeException(networkErrorMessage))
        }
        val baseId = taskId.extractBaseTaskId()
        val removed = tasksMap.remove(taskId) ?: tasksMap.remove(baseId)
        _tasksFlow.value = tasksMap.values.toList()
        return if (removed != null) Result.success(Unit) else Result.failure(NoSuchElementException("Görev silinemedi: $taskId"))
    }

    override suspend fun completeTaskInstance(taskId: String, dateMs: Long, isCompleted: Boolean): Result<Unit> {
        completeTaskResultOverride?.let { return it }
        if (completeTaskDelayMs > 0) {
            delay(completeTaskDelayMs)
        }
        if (shouldFailNetwork) {
            return Result.failure(RuntimeException(networkErrorMessage))
        }
        val task = tasksMap[taskId]
        if (task != null) {
            tasksMap[taskId] = task.copy(status = if (isCompleted) TaskStatus.COMPLETED else TaskStatus.PENDING)
            _tasksFlow.value = tasksMap.values.toList()
        }
        return Result.success(Unit)
    }

    override suspend fun joinTask(taskId: String, roomId: String): Result<Unit> {
        val task = tasksMap[taskId] ?: return Result.failure(NoSuchElementException("Görev bulunamadı"))
        val updatedRooms = (task.sharedRoomIds + roomId).distinct()
        tasksMap[taskId] = task.copy(sharedRoomIds = updatedRooms)
        _tasksFlow.value = tasksMap.values.toList()
        return Result.success(Unit)
    }

    override suspend fun fetchMyTasks(fromTime: Long?, toTime: Long?): Result<Unit> = Result.success(Unit)

    override suspend fun fetchRoomTasks(roomId: String, fromTime: Long?, toTime: Long?): Result<Unit> = Result.success(Unit)

    override suspend fun syncPendingChanges(): Result<Unit> = Result.success(Unit)

    override suspend fun autoScheduleTasks(taskIds: List<String>): Result<Unit> = Result.success(Unit)

    override fun observeAllTasks(): Flow<List<TaskDto>> = _tasksFlow.asStateFlow()

    override fun observeTasksForRange(fromTimeMs: Long, toTimeMs: Long): Flow<List<TaskDto>> {
        return _tasksFlow.map { tasks ->
            tasks.filter { it.startTime in fromTimeMs..toTimeMs }
        }
    }

    // ==========================================
    // PLAN ROOMS İŞLEMLERİ
    // ==========================================

    override suspend fun fetchMyRooms(): Result<Unit> = Result.success(Unit)

    override suspend fun createPlanRoom(request: CreatePlanRoomRequest): Result<PlanRoomDto> {
        if (shouldFailNetwork) {
            return Result.failure(RuntimeException(networkErrorMessage))
        }
        val newRoomId = "room_${roomsMap.size + 1}"
        val room = PlanRoomDto(
            id = newRoomId,
            name = request.name,
            creatorId = 1,
            createdAt = 1000L,
            members = emptyList()
        )
        roomsMap[newRoomId] = room
        _roomsFlow.value = roomsMap.values.toList()
        return Result.success(room)
    }

    override suspend fun inviteUserToRoom(roomId: String, request: InviteUserRequest): Result<Unit> = Result.success(Unit)

    override suspend fun getMyPendingInvitations(): Result<List<PlanRoomDto>> = Result.success(emptyList())

    override suspend fun respondToInvite(roomId: String, accept: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun renameRoom(roomId: String, name: String): Result<Unit> {
        val existing = roomsMap[roomId] ?: return Result.failure(NoSuchElementException("Oda bulunamadı"))
        roomsMap[roomId] = existing.copy(name = name)
        _roomsFlow.value = roomsMap.values.toList()
        return Result.success(Unit)
    }

    override suspend fun deleteRoom(roomId: String): Result<Unit> {
        roomsMap.remove(roomId)
        _roomsFlow.value = roomsMap.values.toList()
        return Result.success(Unit)
    }

    override suspend fun leaveRoom(roomId: String): Result<Unit> = Result.success(Unit)

    override suspend fun removeMemberFromRoom(roomId: String, targetUserId: Int): Result<Unit> = Result.success(Unit)

    override suspend fun uploadRoomImage(roomId: String, imageBytes: ByteArray): Result<String> = Result.success("https://planora.mock/image.png")

    override suspend fun uploadEventPhoto(taskId: String, imageBytes: ByteArray): Result<com.yusufteker.planora.shared.api.EventPhotoResponse> =
        Result.success(com.yusufteker.planora.shared.api.EventPhotoResponse("https://planora.mock/event.jpg", 1, "User", 1000L))

    override suspend fun deleteEventPhoto(taskId: String): Result<Unit> = Result.success(Unit)

    override fun observeAllPlanRooms(): Flow<List<PlanRoomDto>> = _roomsFlow.asStateFlow()

    // ==========================================
    // DİĞER İŞLEMLER
    // ==========================================

    override suspend fun fetchAccessibleUsers(): Result<Unit> = Result.success(Unit)

    override fun observeAccessibleUsers(): Flow<List<CalendarAccessEntity>> = emptyFlow()

    override suspend fun fetchSharedTasks(userId: Int, from: Long?, to: Long?): Result<List<TaskDto>> = Result.success(emptyList())

    override suspend fun deleteAccount(): Result<Unit> {
        clearAll()
        return Result.success(Unit)
    }

    override fun observeDeletedTasks(): Flow<List<com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem>> = _deletedTasksFlow.asStateFlow()

    override suspend fun restoreDeletedTask(taskId: String): Result<Unit> = Result.success(Unit)

    override suspend fun permanentlyDeleteTask(taskId: String): Result<Unit> = Result.success(Unit)

    override suspend fun clearAllDeletedTasks(): Result<Unit> = Result.success(Unit)

    // ==========================================
    // ROOM FINANCE (PREMIUM)
    // ==========================================

    private val financeItemsFlow = MutableStateFlow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>>(emptyList())

    override fun observeRoomFinanceItems(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>> =
        financeItemsFlow.map { items -> items.filter { it.roomId == roomId } }

    override suspend fun fetchRoomFinanceItems(roomId: String): Result<Unit> = Result.success(Unit)

    override suspend fun createRoomFinanceItem(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto> {
        val dto = com.yusufteker.planora.shared.api.RoomFinanceItemDto(
            id = "fin_${financeItemsFlow.value.size + 1}",
            roomId = roomId,
            category = request.category,
            title = request.title,
            quantity = request.quantity,
            unit = request.unit,
            estimatedValue = request.estimatedValue,
            currency = request.currency,
            note = request.note,
            colorHex = request.colorHex,
            createdBy = 1,
            updatedBy = 1,
            createdAt = 1000L,
            updatedAt = 1000L,
            isSynced = true
        )
        financeItemsFlow.value = financeItemsFlow.value + dto
        return Result.success(dto)
    }

    override suspend fun updateRoomFinanceItem(
        roomId: String,
        itemId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto> {
        val existing = financeItemsFlow.value.firstOrNull { it.id == itemId }
            ?: return Result.failure(NoSuchElementException("Item not found"))
        val updated = existing.copy(
            category = request.category,
            title = request.title,
            quantity = request.quantity,
            unit = request.unit,
            estimatedValue = request.estimatedValue,
            currency = request.currency,
            note = request.note,
            colorHex = request.colorHex,
            updatedAt = existing.updatedAt + 1L
        )
        financeItemsFlow.value = financeItemsFlow.value.map { if (it.id == itemId) updated else it }
        return Result.success(updated)
    }

    override suspend fun deleteRoomFinanceItem(roomId: String, itemId: String): Result<Unit> {
        financeItemsFlow.value = financeItemsFlow.value.filterNot { it.id == itemId }
        return Result.success(Unit)
    }

    override fun observeAllFinanceItems(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>> =
        financeItemsFlow

    private val financeGoalsFlow = MutableStateFlow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>>(emptyList())

    override fun observeAllFinanceGoals(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>> =
        financeGoalsFlow

    override fun observeRoomFinanceGoals(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>> =
        financeGoalsFlow.map { goals -> goals.filter { it.roomId == roomId } }

    override suspend fun fetchRoomFinanceGoals(roomId: String): Result<Unit> = Result.success(Unit)

    override suspend fun createRoomFinanceGoal(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> {
        val dto = com.yusufteker.planora.shared.api.RoomFinanceGoalDto(
            id = "goal_${financeGoalsFlow.value.size + 1}",
            roomId = roomId,
            name = request.name,
            targetAmount = request.targetAmount,
            currency = request.currency,
            createdBy = 1,
            createdAt = 1000L,
            updatedAt = 1000L,
            isSynced = true
        )
        financeGoalsFlow.value = financeGoalsFlow.value + dto
        return Result.success(dto)
    }

    override suspend fun updateRoomFinanceGoal(
        roomId: String,
        goalId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> {
        val existing = financeGoalsFlow.value.firstOrNull { it.id == goalId }
            ?: return Result.failure(NoSuchElementException("Goal not found"))
        val updated = existing.copy(
            name = request.name,
            targetAmount = request.targetAmount,
            currency = request.currency,
            updatedAt = existing.updatedAt + 1L
        )
        financeGoalsFlow.value = financeGoalsFlow.value.map { if (it.id == goalId) updated else it }
        return Result.success(updated)
    }

    override suspend fun deleteRoomFinanceGoal(roomId: String, goalId: String): Result<Unit> {
        financeGoalsFlow.value = financeGoalsFlow.value.filterNot { it.id == goalId }
        return Result.success(Unit)
    }

    override suspend fun uploadRoomFinanceGoalImage(roomId: String, goalId: String, imageBytes: ByteArray): Result<String> {
        val url = "https://planora.mock/goal_$goalId.jpg"
        financeGoalsFlow.value = financeGoalsFlow.value.map { if (it.id == goalId) it.copy(imageUrl = url) else it }
        return Result.success(url)
    }

    override suspend fun deleteRoomFinanceGoalImage(roomId: String, goalId: String): Result<Unit> {
        financeGoalsFlow.value = financeGoalsFlow.value.map { if (it.id == goalId) it.copy(imageUrl = null) else it }
        return Result.success(Unit)
    }

    override suspend fun estimateRoomFinanceValues(roomId: String): Result<com.yusufteker.planora.shared.api.FinanceValuationResponse> =
        Result.success(com.yusufteker.planora.shared.api.FinanceValuationResponse(emptyList(), 0))
}
