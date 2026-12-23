package com.yusufteker.planora.feature.home.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.utils.generateUUID
import com.yusufteker.planora.feature.home.data.api.PlanApi
import com.yusufteker.planora.feature.home.data.api.CalendarApi
import com.yusufteker.planora.feature.home.domain.repository.PlanRepository
import com.yusufteker.planora.shared.api.CreatePlanRoomRequest
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.TaskVisibility
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.yusufteker.planora.core.utils.RecurringTaskEvaluator
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.shared.api.RecurrenceRule
import com.yusufteker.planora.feature.home.data.mapper.insertTaskFromDto
import com.yusufteker.planora.feature.home.data.mapper.insertTaskFromRequest
import com.yusufteker.planora.core.database.clearAll
import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.shared.api.extractBaseTaskId
import kotlinx.coroutines.withContext
import io.github.aakira.napier.Napier

private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/**
 * Görev ve Plan Odası (PlanRoom) verilerinin kaynağını yöneten repository implementasyonu.
 *
 * Uygulama "offline-first" (çevrimdışı öncelikli) bir mimaride çalışır:
 * - Tüm yazma işlemleri (oluşturma, güncelleme, silme) önce yerel SQLite veritabanına yapılır.
 * - Değişiklikler `isSynced = 0` (senkronize edilmedi) olarak işaretlenir.
 * - Arka planda `syncPendingChanges()` çağrılarak bu bekleyen değişiklikler sunucuya gönderilir.
 * - Bu sayede ağ bağlantısı olmadığında bile uygulama sorunsuz çalışmaya devam eder.
 */
class PlanRepositoryImpl(
    private val planApi: PlanApi,
    private val calendarApi: CalendarApi,
    private val database: PlanoraDatabase,
    private val scope: CoroutineScope,
    private val sessionPreferences: SessionPreferences
) : PlanRepository {

    companion object {
        /**
         * Çöp kutusundaki verilerin cihazda tutulacağı maksimum gün sayısı (30 gün).
         * Bu süreden eski silinmiş öğeler veritabanından kalıcı olarak temizlenir.
         */
        const val TRASH_MAX_RETENTION_DAYS = 30L
    }

    /**
     * Senkronizasyon işleminin aynı anda birden fazla kez çalışmasını engeller.
     * `syncPendingChanges` çağrıları sıraya alınır; aynı anda sadece bir tanesi çalışır.
     */
    private val syncMutex = Mutex()
    private val financeSyncMutex = Mutex()

    /**
     * ID eşleme haritası için ayrı bir mutex.
     * Geçici yerel ID'lerin sunucu ID'leriyle eşlenmesi sırasında thread-safe erişim sağlar.
     */
    private val mapMutex = Mutex()

    /**
     * Geçici yerel ID'den sunucu tarafından atanan gerçek ID'ye eşleme haritası.
     *
     * Nasıl çalışır:
     * - Çevrimdışıyken oluşturulan görevler "local_xxxx" şeklinde geçici bir ID alır.
     * - Senkronizasyon sırasında sunucu kalıcı bir ID atar; bu eşleme burada saklanır.
     * - Görev üzerindeki sonraki işlemler (güncelleme, silme) için artık sunucu ID'si kullanılır.
     */
    private val localToRemoteIdMap = mutableMapOf<String, String>()

    /**
     * Verilen görev ID'si için gerçek (güncel) ID'yi döner.
     *
     * Bir görev çevrimdışıyken oluşturulup daha sonra senkronize edildiyse,
     * [localToRemoteIdMap] üzerinden asıl sunucu ID'sine ulaşırız.
     * Tekrarlayan görevlerin sanal ID'lerini (id_timestamp) ana görev ID'sine indirger ([extractBaseTaskId]).
     * Döngüsel referansları önlemek için `visited` seti kullanılır.
     */
    private suspend fun getActualTaskId(taskId: String): String {
        val baseTaskId = taskId.extractBaseTaskId()
        return mapMutex.withLock {
            var actualTaskId = baseTaskId
            val visited = mutableSetOf<String>()
            while (localToRemoteIdMap.containsKey(actualTaskId) && visited.add(actualTaskId)) {
                val next = localToRemoteIdMap[actualTaskId]
                if (next == null || next == actualTaskId) break
                actualTaskId = next
            }
            actualTaskId
        }
    }

    private var dataChangeListener: (() -> Unit)? = null

    init {
        cleanExpiredTrash()
    }

    /**
     * 30 günden eski silinmiş görevleri yerel SQLite veritabanından temizler.
     * Uygulama açılışında ([init]) ve çöp kutusu gözlemlenirken ([observeDeletedTasks])
     * kullanıcı arayüzünü bekletmeden [scope] üzerinde asenkron olarak çalışır.
     */
    fun cleanExpiredTrash() {
        val maxRetentionMs = TRASH_MAX_RETENTION_DAYS * 24L * 60L * 60L * 1000L
        val nowMs = getCurrentTimeMs()
        val expiredThreshold = nowMs - maxRetentionMs

        scope.launch(Dispatchers.IO) {
            try {
                database.planoraDatabaseQueries.deleteExpiredTrash(expiredThreshold)
            } catch (e: Exception) {
                Napier.e(e) { "Failed to delete expired trash: ${e.message}" }
            }
        }
    }

    fun setDataChangeListener(listener: (() -> Unit)?) {
        dataChangeListener = listener
    }

    private fun notifyDataChanged() {
        try {
            dataChangeListener?.invoke()
            com.yusufteker.planora.core.utils.NotificationSyncBridge.triggerWidgetUpdate()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ─────────────────────────────────────────
    // GÖREV YAZMA İŞLEMLERİ (Create / Update / Delete)
    // ─────────────────────────────────────────

    /**
     * Yeni bir görev oluşturur.
     *
     * Akış:
     * 1. Geçici bir "local_xxxx" ID'siyle görevi hemen yerel DB'ye kaydeder (isSynced = 0).
     * 2. Kullanıcıya anında başarı döner (optimistik güncelleme).
     * 3. Arka planda [syncPendingChanges] çağrılarak görev sunucuya gönderilir.
     */
    override suspend fun createTask(request: CreateTaskRequest, triggerSync: Boolean): Result<TaskDto> {
        return try {
            val currentUserId = 0L
            val localTaskId = "local_${generateUUID()}"
            val resolvedParentId = request.parentId?.let { getActualTaskId(it) } ?: request.parentId
            val requestToSave = if (resolvedParentId != request.parentId) request.copy(parentId = resolvedParentId) else request

            // Görevi ve oda bağlantısını tek bir transaction içinde kaydet (atomik)
            database.planoraDatabaseQueries.transaction { // herhangi biri hata alırsa tüm hepsi hata alır
                database.planoraDatabaseQueries.insertTaskFromRequest(
                    id = localTaskId, creatorId = currentUserId, request = requestToSave, isSynced = 0L
                )
                requestToSave.sharedRoomIds.forEach { roomId ->
                    database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = localTaskId, roomId = roomId)
                }
            }

            val localEntity = database.planoraDatabaseQueries.getTaskById(localTaskId).executeAsOne()
            val localDto = mapTaskEntityToDto(localEntity)

            // Arka planda sunucu senkronizasyonunu başlat (eğer triggerSync true ise)
            if (triggerSync) {
                scope.launch(Dispatchers.IO) { syncPendingChanges() }
            }
            notifyDataChanged()
            Result.success(localDto)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.createTask FAILED: ${e.message}" }
            Result.failure(e)
        }
    }

    /**
     * Mevcut bir görevi günceller.
     *
     * Akış:
     * 1. `getActualTaskId` ile geçici ID varsa sunucu ID'sine çevirir.
     * 2. Görevi yerel DB'de üzerine yazar ve isSynced = 0 yapar.
     * 3. Arka planda [syncPendingChanges] ile sunucuya gönderir.
     */
    override suspend fun updateTask(taskId: String, request: CreateTaskRequest, triggerSync: Boolean): Result<Unit> {
        return try {
            val actualTaskId = getActualTaskId(taskId)
            val resolvedParentId = request.parentId?.let { getActualTaskId(it) } ?: request.parentId
            val requestToSave = if (resolvedParentId != request.parentId) request.copy(parentId = resolvedParentId) else request

            val existingTask = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull()
            if (existingTask == null) {
                Napier.w { "PlanRepositoryImpl.updateTask: task not found in local DB: $actualTaskId" }
            }
            val currentUserId = existingTask?.creatorId ?: 0L

            // Preserve existing event moment photo metadata when editing other event fields
            val incomingEventDetails = requestToSave.specificDetails as? com.yusufteker.planora.shared.api.ItemDetails.Event
            val existingSpecificDetailsRaw = existingTask?.specificDetails
            val finalRequestToSave = if (
                incomingEventDetails != null &&
                incomingEventDetails.photoUrl == null &&
                existingSpecificDetailsRaw != null
            ) {
                val existingEventDetails = try {
                    json.decodeFromString<com.yusufteker.planora.shared.api.ItemDetails>(
                        existingSpecificDetailsRaw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")
                    ) as? com.yusufteker.planora.shared.api.ItemDetails.Event
                } catch (_: Exception) {
                    null
                }
                if (existingEventDetails?.photoUrl != null) {
                    requestToSave.copy(
                        specificDetails = incomingEventDetails.copy(
                            photoUrl = existingEventDetails.photoUrl,
                            photoUploadedByUserId = existingEventDetails.photoUploadedByUserId,
                            photoUploadedByName = existingEventDetails.photoUploadedByName,
                            photoUploadedAt = existingEventDetails.photoUploadedAt
                        )
                    )
                } else {
                    requestToSave
                }
            } else {
                requestToSave
            }

            // Görevi ve oda bağlantısını atomic transaction içinde güncelle
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.insertTaskFromRequest(
                    id = actualTaskId, creatorId = currentUserId, request = finalRequestToSave, isSynced = 0L
                )
                database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(actualTaskId)
                finalRequestToSave.sharedRoomIds.forEach { roomId ->
                    database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = actualTaskId, roomId = roomId)
                }
            }

            if (triggerSync) {
                scope.launch(Dispatchers.IO) { syncPendingChanges() }
            }
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.updateTask FAILED: taskId=$taskId, message=${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun toggleTaskPinLocal(taskId: String, isPinned: Boolean): Result<Unit> {
        return try {
            val actualTaskId = getActualTaskId(taskId)
            database.planoraDatabaseQueries.updateTaskPin(
                isPinned = if (isPinned) 1L else 0L,
                id = actualTaskId
            )
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.toggleTaskPinLocal FAILED: taskId=$taskId, message=${e.message}" }
            Result.failure(e)
        }
    }

    /**
     * Bir görevi önce yerel DB'den, ardından arka planda sunucudan siler.
     *
     * Önce yerel silme yapıldığı için kullanıcı anında silme geri bildirimini alır.
     * Sunucu silme başarısız olsa bile yerel veri temiz kalır.
     */
    override suspend fun deleteTask(taskId: String): Result<Unit> {
        return try {
            val actualTaskId = getActualTaskId(taskId)

            // Çöp Kutusu: Silinmeden önce kurtarılabilir çöp kutusuna arşivle (tüm kullanıcılar için)
            try {
                val existingEntity = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull()
                if (existingEntity != null) {
                    val taskDto = mapTaskEntityToDto(existingEntity)
                    val taskJson = json.encodeToString(TaskDto.serializer(), taskDto)
                    val ownerId = sessionPreferences.getOwnerId()
                    database.planoraDatabaseQueries.insertDeletedTask(
                        id = actualTaskId,
                        ownerId = ownerId,
                        originalTaskJson = taskJson,
                        taskTitle = taskDto.title,
                        deletedAt = getCurrentTimeMs()
                    )
                }
            } catch (e: Exception) {
                Napier.e(e) { "Failed to archive task $actualTaskId to trash: ${e.message}" }
            }

            // 1. Adım: Yerel veritabanından hemen sil
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.deleteTaskById(actualTaskId)
            }

            // 2. Adım: Arka planda sunucudan sil (ağ hatası kullanıcıyı etkilemez)
            scope.launch(Dispatchers.IO) {
                try {
                    planApi.deleteTask(actualTaskId)
                } catch (e: Exception) {
                    Napier.e(e) { "PlanRepositoryImpl.deleteTask remote sync failed for $actualTaskId: ${e.message}" }
                }
            }
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.deleteTask FAILED: taskId=$taskId, message=${e.message}" }
            Result.failure(e)
        }
    }

    // ─────────────────────────────────────────
    // SENKRONIZASYON (Offline → Sunucu)
    // ─────────────────────────────────────────

    /**
     * Yerel DB'de `isSynced = 0` olan tüm görevleri sunucuyla senkronize eder.
     *
     * Bu fonksiyon her yazma işlemi sonrası arka planda otomatik olarak çağrılır.
     * [syncMutex] sayesinde aynı anda sadece bir senkronizasyon çalışır.
     *
     * Senkronizasyon sırasında çakışma tespiti (Conflict Detection):
     * - Görev sunucuya gönderilirken, kullanıcı aynı görevi yerel olarak değiştirmiş olabilir.
     * - Ağ isteği tamamlandıktan sonra DB'deki güncel veriyle orijinal veri karşılaştırılır.
     * - Eğer değişiklik tespit edilirse `isSynced = 0` korunur, böylece görev bir sonraki
     *   senkronizasyonda tekrar sunucuya gönderilir.
     */
    override suspend fun syncPendingChanges(): Result<Unit> {
        return syncMutex.withLock {
            try {
                val pendingTasks = database.planoraDatabaseQueries.getUnsyncedTasks().executeAsList()

                pendingTasks.forEach { entity ->
                    try {
                        val currentLocalEntity = database.planoraDatabaseQueries.getTaskById(entity.id).executeAsOneOrNull() ?: entity
                        // DB entity'sini API isteğine dönüştür
                        val request = buildRequestFromEntity(currentLocalEntity)

                        if (currentLocalEntity.id.startsWith("local_")) {
                            // ── YENİ GÖREV: Sunucuda henüz oluşturulmadı, POST at ──
                            syncNewLocalTask(currentLocalEntity, request)
                        } else {
                            // ── VAR OLAN GÖREV: Sunucuda güncelle, PUT at ──
                            syncExistingTask(currentLocalEntity, request)
                        }
                    } catch (e: Exception) {
                        Napier.w("Failed to sync task ${entity.id}: ${e.message}")
                    }
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Napier.w("Sync pending changes failed: ${e.message}")
                Result.failure(e)
            }
        }
    }

    /**
     * Geçici yerel ID'li (local_xxxx) bir görevi sunucuya POST ederek oluşturur.
     *
     * Sunucu gerçek ID'yi atadıktan sonra:
     * 1. Yerel ID → Sunucu ID eşlemesi [localToRemoteIdMap]'e eklenir.
     * 2. Yerel görev silinir, sunucu ID'siyle tekrar eklenir.
     * 3. Alt görevlerin parentId'leri yeni ID ile güncellenir.
     * 4. Senkronizasyon sırasında görev yerel olarak değiştirildiyse `isSynced = 0` kalır.
     */
    private suspend fun syncNewLocalTask(
        entity: com.yusufteker.planora.core.database.TaskEntity,
        request: CreateTaskRequest
    ) {
        val remoteTask = planApi.createTask(request)

        // Geçici ID → Sunucu ID eşlemesini kaydet
        mapMutex.withLock {
            localToRemoteIdMap[entity.id] = remoteTask.id
        }

        database.planoraDatabaseQueries.transaction {
            val currentLocal = database.planoraDatabaseQueries.getTaskById(entity.id).executeAsOneOrNull()

            // Ağ isteği süresince yerel değişiklik olup olmadığını kontrol et
            val wasModifiedDuringSync = currentLocal != null && hasTaskChanged(currentLocal, entity)

            // Eski yerel kaydı sil
            database.planoraDatabaseQueries.deleteExceptionsForTask(entity.id)
            database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(entity.id)
            database.planoraDatabaseQueries.deleteTaskById(entity.id)

            if (wasModifiedDuringSync && currentLocal != null) {
                // Ağ isteği süresince değiştirildiyse: sunucu ID'si ile ama yerel içerik ile kaydet.
                // isSynced = 0 bırakılır ki bir sonraki sync bu değişikliği sunucuya gönderin.
                database.planoraDatabaseQueries.insertTask(
                    id = remoteTask.id,
                    creatorId = remoteTask.creatorId.toLong(),
                    title = currentLocal.title,
                    description = currentLocal.description,
                    startTime = currentLocal.startTime,
                    endTime = currentLocal.endTime,
                    type = currentLocal.type,
                    status = currentLocal.status,
                    visibility = currentLocal.visibility,
                    isRecurring = currentLocal.isRecurring,
                    recurrenceRule = currentLocal.recurrenceRule,
                    isFlexible = currentLocal.isFlexible,
                    isOptional = currentLocal.isOptional,
                    isPostponable = currentLocal.isPostponable,
                    isAllDay = currentLocal.isAllDay,
                    aiMetadata = currentLocal.aiMetadata,
                    reminders = currentLocal.reminders,
                    specificDetails = currentLocal.specificDetails,
                    tags = currentLocal.tags,
                    color = currentLocal.color,
                    parentId = currentLocal.parentId,
                    participants = currentLocal.participants,
                    isPinned = currentLocal.isPinned,
                    isSynced = 0L
                )
            } else {
                // Değişiklik yoksa sunucudan gelen DTO'yu direkt kaydet (isSynced = 1)
                val finalTask = remoteTask.copy(isPinned = currentLocal?.isPinned == 1L)
                database.planoraDatabaseQueries.insertTaskFromDto(finalTask, isSynced = 1L)
            }

            // Alt görevlerin parentId'sini eski yerel ID'den yeni sunucu ID'sine güncelle
            database.planoraDatabaseQueries.updateChildTaskParentIds(
                newParentId = remoteTask.id,
                oldParentId = entity.id
            )
            remoteTask.sharedRoomIds.forEach { roomId ->
                database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = remoteTask.id, roomId = roomId)
            }
        }
    }

    /**
     * Sunucuda zaten var olan bir görevi PUT isteğiyle günceller.
     *
     * 404/403 hata durumunda fallback olarak görevi yeniden oluşturmayı dener.
     * Bu, sunucudan silinen veya izin kaldırılan görevler için geriye dönük uyumluluk sağlar.
     */
    private suspend fun syncExistingTask(
        entity: com.yusufteker.planora.core.database.TaskEntity,
        request: CreateTaskRequest
    ) {
        try {
            planApi.updateTask(entity.id, request)

            database.planoraDatabaseQueries.transaction {
                val currentLocal = database.planoraDatabaseQueries.getTaskById(entity.id).executeAsOneOrNull()

                // Senkronizasyon sırasında yerel değişiklik olmadıysa isSynced = 1 yap
                val wasModifiedDuringSync = currentLocal != null && hasTaskChanged(currentLocal, entity)
                if (!wasModifiedDuringSync) {
                    database.planoraDatabaseQueries.updateTaskSyncStatus(1L, entity.id)
                }
                // Değişiklik tespit edildiyse isSynced = 0 kalır → sonraki sync bunu tekrar gönderir
            }
        } catch (e: io.ktor.client.plugins.ClientRequestException) {
            if (e.response.status.value == 404 || e.response.status.value == 403) {
                // Sunucuda bulunamayan veya erişim reddedilen görev için yeniden oluşturma dene.
                // Timeout durumunda sonsuz döngüyle veri çoğalmasını önlemek için localId ekliyoruz.
                val fallbackRequest = request.copy(localId = entity.id)
                syncNewLocalTask(entity, fallbackRequest)
            } else {
                throw e
            }
        }
    }

    /**
     * DB entity'sindeki bir alanın senkronizasyon sırasında değişip değişmediğini kontrol eder.
     * Senkronize edilmesi gereken kritik alanları karşılaştırır.
     */
    private fun hasTaskChanged(
        current: com.yusufteker.planora.core.database.TaskEntity,
        original: com.yusufteker.planora.core.database.TaskEntity
    ): Boolean {
        return current.title != original.title ||
            current.description != original.description ||
            current.startTime != original.startTime ||
            current.endTime != original.endTime ||
            current.status != original.status ||
            current.specificDetails != original.specificDetails ||
            current.isPinned != original.isPinned ||
            current.participants != original.participants
    }

    /**
     * Bir DB entity'sini sunucuya gönderilebilecek [CreateTaskRequest] nesnesine dönüştürür.
     */
    private suspend fun buildRequestFromEntity(entity: com.yusufteker.planora.core.database.TaskEntity): CreateTaskRequest {
        val resolvedParentId = entity.parentId?.let { getActualTaskId(it) } ?: entity.parentId
        return CreateTaskRequest(
            title = entity.title,
            description = entity.description,
            startTime = entity.startTime,
            endTime = entity.endTime,
            type = com.yusufteker.planora.shared.api.TaskType.valueOf(entity.type),
            status = com.yusufteker.planora.shared.api.TaskStatus.valueOf(entity.status),
            visibility = com.yusufteker.planora.shared.api.TaskVisibility.valueOf(entity.visibility),
            sharedRoomIds = database.planoraDatabaseQueries.getSharedRoomsForTask(entity.id).executeAsList(),
            isRecurring = entity.isRecurring == 1L,
            recurrenceRule = entity.recurrenceRule,
            isFlexible = entity.isFlexible == 1L,
            isOptional = entity.isOptional == 1L,
            isPostponable = entity.isPostponable == 1L,
            isAllDay = entity.isAllDay == 1L,
            parentId = resolvedParentId,
            aiMetadata = entity.aiMetadata?.let { try { json.decodeFromString(it) } catch (e: Exception) { null } },
            reminders = entity.reminders?.let { try { json.decodeFromString(it) } catch (e: Exception) { emptyList() } } ?: emptyList(),
            specificDetails = entity.specificDetails?.let { try { json.decodeFromString(it.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) } catch (e: Exception) { null } },
            tags = entity.tags?.let { try { json.decodeFromString(it) } catch (e: Exception) { emptyList() } } ?: emptyList(),
            color = entity.color,
            participants = entity.participants?.let {
                try {
                    Json.decodeFromString<List<com.yusufteker.planora.shared.api.TaskParticipantDto>>(it)
                        .associate { p -> p.userId to p.name }
                } catch (e: Exception) { emptyMap() }
            } ?: emptyMap(),
            isPinned = entity.isPinned == 1L,
            localId = if (entity.id.startsWith("local_")) entity.id else null
        )
    }

    // ─────────────────────────────────────────
    // OTOMATİK PLANLAMA
    // ─────────────────────────────────────────

    override suspend fun autoScheduleTasks(taskIds: List<String>): Result<Unit> {
        return try {
            val request = com.yusufteker.planora.shared.api.AutoScheduleRequest(taskIds = taskIds)
            planApi.autoScheduleTasks(request)
            // Sunucu görevleri yeniden zamanladıktan sonra yerel DB'yi güncelle
            fetchMyTasks()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ─────────────────────────────────────────
    // GÖREV OKUMA / FETCH İŞLEMLERİ
    // ─────────────────────────────────────────

    /**
     * Sunucudan kişisel görevleri çeker ve yerel DB ile senkronize eder.
     *
     * - Sunucuda olmayan ancak yerel `isSynced = 1` olan görevler silinir (sunucudan silinmiş demektir).
     * - Henüz senkronize edilmemiş (`isSynced = 0`) yerel görevlerin üzerine yazılmaz.
     */
    override suspend fun fetchMyTasks(fromTime: Long?, toTime: Long?): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val tasks = planApi.getMyTasks(fromTime, toTime)

            database.planoraDatabaseQueries.transaction {
                val remoteTaskIds = tasks.map { it.id }.toSet()
                val localTasks = if (fromTime != null && toTime != null) {
                    database.planoraDatabaseQueries.getTasksByTimeRange(fromTime, toTime).executeAsList()
                } else {
                    database.planoraDatabaseQueries.getAllTasks().executeAsList()
                }

                // Sunucuda olmayan ama isSynced=1 olan görevleri sil (sunucu sili tetikledi)
                localTasks.forEach { localTask ->
                    if (!remoteTaskIds.contains(localTask.id) && localTask.isSynced == 1L) {
                        database.planoraDatabaseQueries.deleteExceptionsForTask(localTask.id)
                        database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(localTask.id)
                        database.planoraDatabaseQueries.deleteTaskById(localTask.id)
                    }
                }

                // Sunucudan gelen görevleri ekle/güncelle (bekleyen yerel değişikliklere dokunma)
                tasks.forEach { task ->
                    val existingTask = database.planoraDatabaseQueries.getTaskById(task.id).executeAsOneOrNull()
                    if (existingTask != null && existingTask.isSynced == 0L) {
                        return@forEach // Senkronize edilmemiş yerel değişikliği koru
                    }
                    val finalTask = if (existingTask != null) task.copy(isPinned = existingTask.isPinned == 1L) else task
                    database.planoraDatabaseQueries.insertTaskFromDto(finalTask, isSynced = 1L)
                    database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(task.id)
                    task.sharedRoomIds.forEach { roomId ->
                        database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = task.id, roomId = roomId)
                    }
                }
            }
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Belirli bir plan odasına ait görevleri sunucudan çekip yerel DB ile senkronize eder.
     */
    override suspend fun fetchRoomTasks(roomId: String, fromTime: Long?, toTime: Long?): Result<Unit> {
        return try {
            val tasks = planApi.getRoomTasks(roomId, fromTime, toTime)
            database.planoraDatabaseQueries.transaction {
                val remoteTaskIds = tasks.map { it.id }.toSet()
                val localTasks = if (fromTime != null && toTime != null) {
                    database.planoraDatabaseQueries.getTasksByTimeRange(fromTime, toTime).executeAsList()
                } else {
                    database.planoraDatabaseQueries.getAllTasks().executeAsList()
                }
                val roomLocalTaskIds = database.planoraDatabaseQueries.getTaskIdsForRoom(roomId).executeAsList().toSet()

                // Bu odaya ait olup sunucudan kaldırılmış görevleri sil
                localTasks.forEach { localTask ->
                    if (roomLocalTaskIds.contains(localTask.id) &&
                        !remoteTaskIds.contains(localTask.id) &&
                        localTask.isSynced == 1L
                    ) {
                        database.planoraDatabaseQueries.deleteExceptionsForTask(localTask.id)
                        database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(localTask.id)
                        database.planoraDatabaseQueries.deleteTaskById(localTask.id)
                    }
                }

                // Sunucudan gelen görevleri ekle/güncelle
                tasks.forEach { task ->
                    val existingTask = database.planoraDatabaseQueries.getTaskById(task.id).executeAsOneOrNull()
                    if (existingTask != null && existingTask.isSynced == 0L) {
                        return@forEach // Senkronize edilmemiş yerel değişikliği koru
                    }
                    val finalTask = if (existingTask != null) task.copy(isPinned = existingTask.isPinned == 1L) else task
                    database.planoraDatabaseQueries.insertTaskFromDto(finalTask, isSynced = 1L)
                    database.planoraDatabaseQueries.deleteTaskSharedRoomsForTask(task.id)
                    task.sharedRoomIds.forEach { room ->
                        database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = task.id, roomId = room)
                    }
                    // API bazen sharedRoomIds listesini boş döndürebilir; odanın bağlantısını garantile
                    database.planoraDatabaseQueries.insertTaskSharedRoom(taskId = task.id, roomId = roomId)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ─────────────────────────────────────────
    // GÖREV TAMAMLAMA (Tekrarlı / Tekrarsız)
    // ─────────────────────────────────────────

    /**
     * Bir görev örneğini tamamlandı/tamamlanmadı olarak işaretler.
     *
     * - Tekrarsız görevler: Durum direkt güncellenir ve arka planda sunucuya gönderilir.
     * - Tekrarlı görevler: Sadece o tarih için bir "exception" kaydı oluşturulur.
     *   Bu sayede diğer tekrar günleri etkilenmez.
     */
    override suspend fun completeTaskInstance(taskId: String, dateMs: Long, isCompleted: Boolean): Result<Unit> {
        return try {
            val actualTaskId = getActualTaskId(taskId)
            val task = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull()

            if (task != null && task.isRecurring == 0L) {
                // ── TEKRARSız GÖREV: Status'u güncelle ──
                val newStatus = if (isCompleted) TaskStatus.COMPLETED.name else TaskStatus.PENDING.name
                database.planoraDatabaseQueries.updateTaskStatus(newStatus, 0L, actualTaskId)

                // Arka planda sunucuya senkronize et — buildRequestFromEntity ile request oluştur
                val updatedTask = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull() ?: task
                val request = buildRequestFromEntity(updatedTask)
                scope.launch(Dispatchers.IO) {
                    try {
                        planApi.updateTask(actualTaskId, request)
                        database.planoraDatabaseQueries.updateTaskStatus(newStatus, 1L, actualTaskId)
                    } catch (e: Exception) {
                        Napier.w("Failed to sync task status completion: ${e.message}")
                    }
                }
            } else if (task != null) {
                // ── TEKRARLI GÖREV: Sadece bu gün için exception ekle ──
                // Diğer tekrar günleri etkilenmez. Her gün bağımsız olarak tamamlanabilir.
                database.planoraDatabaseQueries.insertTaskException(
                    taskId = actualTaskId,
                    dateMs = dateMs,
                    isCompleted = if (isCompleted) 1L else 0L,
                    isSynced = 0L
                )
                // TODO: Recurring task exception'larını sunucuya senkronize et.
            }
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun joinTask(taskId: String, roomId: String): Result<Unit> {
        return try {
            planApi.joinTask(taskId, roomId)
            
            // Sync current task list locally from server to pull the task we just joined.
            // Or we could wait for FCM. Since they click a link and open the app, 
            // fetching the room tasks right away is a safe approach.
            fetchRoomTasks(roomId)
            
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.joinTask FAILED: taskId=$taskId, roomId=$roomId, message=${e.message}" }
            Result.failure(e)
        }
    }

    // ─────────────────────────────────────────
    // GÖREV OKUMA / GÖZLEMLEME (Observe)
    // ─────────────────────────────────────────

    /**
     * Belirli bir zaman aralığındaki görevleri gözlemler.
     *
     * Tekrarlı görevler için özel işlem:
     * - Her tekrarlı görev [RecurringTaskEvaluator] aracılığıyla belirtilen aralıkta
     *   kaç kez tekrar edeceği hesaplanır.
     * - Her tekrar için "sanal" bir TaskDto oluşturulur. Bu sanal görev ID'si
     *   "anaId_zamanDamgası" formatındadır (örn: "abc123_1720000000000").
     * - Kullanıcının o gün için tamamladığı/tamamlamadığı istisna (exception) kaydı
     *   varsa o tekrarın durumu buna göre ayarlanır.
     */
    override fun observeTasksForRange(fromTimeMs: Long, toTimeMs: Long): Flow<List<TaskDto>> {
        // Performans: getAllTasks() yerine tarih filtreli sorgu kullanılır.
        // Recurring görevler her zaman dahil edilir çünkü occurrence'ları aralık içine düşebilir.
        val tasksFlow = database.planoraDatabaseQueries.getTasksForRangeOrRecurring(fromTime = fromTimeMs, toTime = toTimeMs).asFlow().mapToList(Dispatchers.IO)
        val exceptionsFlow = database.planoraDatabaseQueries.getAllTaskExceptions().asFlow().mapToList(Dispatchers.IO)
        // Performans: Shared room eşlemelerini de reactive Flow olarak gözlemle (senkron sorgu yerine)
        val sharedRoomsFlow = database.planoraDatabaseQueries.getAllTaskSharedRooms().asFlow().mapToList(Dispatchers.IO)

        return combine(tasksFlow, exceptionsFlow, sharedRoomsFlow) { taskEntities, exceptionEntities, allSharedRooms ->
            val sharedRoomsByTaskId = allSharedRooms.groupBy({ it.taskId }, { it.roomId })
            val result = mutableListOf<TaskDto>()

            taskEntities.forEach { entity ->
                val baseTaskDto = mapTaskEntityToDto(entity, sharedRoomsByTaskId)
                val ruleStr = baseTaskDto.recurrenceRule

                if (baseTaskDto.isRecurring && ruleStr != null) {
                    // Tekrarlı görev: Kuralı parse et ve belirtilen aralıktaki tekrarları hesapla
                    val rule = try {
                        Json.decodeFromString<RecurrenceRule>(ruleStr)
                    } catch (e: Exception) { null }

                    if (rule != null) {
                        val occurrences = RecurringTaskEvaluator.generateOccurrences(
                            startTimeMs = baseTaskDto.startTime,
                            rule = rule,
                            rangeStartMs = fromTimeMs,
                            rangeEndMs = toTimeMs
                        )

                        occurrences.forEach { occurrenceMs ->
                            // Bu tekrar için exception (tamamlama istisnası) var mı?
                            val exception = exceptionEntities.find {
                                it.taskId == baseTaskDto.id && it.dateMs == occurrenceMs
                            }
                            val status = if (exception != null && exception.isCompleted == 1L) {
                                TaskStatus.COMPLETED
                            } else {
                                baseTaskDto.status
                            }

                            // Sanal görev ID'si: "anaId_occurrenceMs"
                            val virtualId = "${baseTaskDto.id}_$occurrenceMs"

                            // Bitiş zamanını orijinal süreye göre hesapla
                            val endTime = baseTaskDto.endTime
                            val durationMs = if (endTime != null) endTime - baseTaskDto.startTime else 0L
                            val newEndTime = if (durationMs > 0) occurrenceMs + durationMs else null

                            // Deadline'ı da orijinal ofset ile ilerlet
                            val newSpecificDetails = when (val details = baseTaskDto.specificDetails) {
                                is com.yusufteker.planora.shared.api.ItemDetails.Task -> {
                                    val oldDeadline = details.deadline
                                    val newDeadline = if (oldDeadline != null) {
                                        val deadlineDiff = oldDeadline - baseTaskDto.startTime
                                        occurrenceMs + deadlineDiff
                                    } else null
                                    details.copy(deadline = newDeadline)
                                }
                                else -> details
                            }

                            result.add(
                                baseTaskDto.copy(
                                    id = virtualId,
                                    startTime = occurrenceMs,
                                    endTime = newEndTime,
                                    status = status,
                                    specificDetails = newSpecificDetails
                                )
                            )
                        }
                    } else {
                        // Kural parse edilemezse görevi başlangıç zamanına göre ekle
                        val effectiveDate = (baseTaskDto.specificDetails as? com.yusufteker.planora.shared.api.ItemDetails.Task)?.deadline ?: baseTaskDto.startTime
                        val effectiveEndDate = baseTaskDto.endTime ?: effectiveDate
                        if (effectiveDate in fromTimeMs..toTimeMs || effectiveEndDate in fromTimeMs..toTimeMs || (effectiveDate <= fromTimeMs && effectiveEndDate >= toTimeMs)) {
                            result.add(baseTaskDto)
                        }
                    }
                } else {
                    // Tekrarsız görev: Sadece aralıkta başlıyorsa ekle
                    val effectiveDate = (baseTaskDto.specificDetails as? com.yusufteker.planora.shared.api.ItemDetails.Task)?.deadline ?: baseTaskDto.startTime
                    val effectiveEndDate = baseTaskDto.endTime ?: effectiveDate
                    if (effectiveDate in fromTimeMs..toTimeMs || effectiveEndDate in fromTimeMs..toTimeMs || (effectiveDate <= fromTimeMs && effectiveEndDate >= toTimeMs)) {
                        result.add(baseTaskDto)
                    }
                }
            }

            result.sortedBy { it.startTime }
        }
    }

    /**
     * Tüm görevleri gerçek zamanlı olarak gözlemler (tarih filtresi olmadan).
     * TaskEditor ve NoteEditor gibi detay ekranlarında kullanılır.
     */
    override fun observeAllTasks(): Flow<List<TaskDto>> {
        return database.planoraDatabaseQueries.getAllTasks()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { entities ->
                // Performans: Tüm shared room eşlemelerini tek sorguda al (N+1 sorgu çözümü)
                val allSharedRooms = database.planoraDatabaseQueries.getAllTaskSharedRooms().executeAsList()
                val sharedRoomsByTaskId = allSharedRooms.groupBy({ it.taskId }, { it.roomId })
                entities.map { entity -> mapTaskEntityToDto(entity, sharedRoomsByTaskId) }
            }
    }

    /**
     * DB entity'sini sunucu DTO'suna dönüştüren yardımcı fonksiyon.
     * JSON alanlarını parse ederken olası hataları güvenli şekilde yakalar.
     *
     * @param entity Dönüştürülecek veritabanı entity'si
     * @param sharedRoomsByTaskId Batch olarak alınmış shared room eşlemeleri haritası.
     *   Verilmezse per-task sorgu kullanılır (geriye uyumluluk).
     */
    private fun mapTaskEntityToDto(
        entity: com.yusufteker.planora.core.database.TaskEntity,
        sharedRoomsByTaskId: Map<String, List<String>>? = null
    ): TaskDto {
        val sharedRooms = sharedRoomsByTaskId?.get(entity.id) ?: database.planoraDatabaseQueries.getSharedRoomsForTask(taskId = entity.id).executeAsList()
        return TaskDto(
            id = entity.id,
            creatorId = entity.creatorId.toInt(),
            title = entity.title,
            description = entity.description,
            startTime = entity.startTime,
            endTime = entity.endTime,
            type = TaskType.valueOf(entity.type),
            status = TaskStatus.valueOf(entity.status),
            visibility = TaskVisibility.valueOf(entity.visibility),
            sharedRoomIds = sharedRooms,
            isRecurring = entity.isRecurring == 1L,
            recurrenceRule = entity.recurrenceRule,
            isFlexible = entity.isFlexible == 1L,
            isOptional = entity.isOptional == 1L,
            isPostponable = entity.isPostponable == 1L,
            isAllDay = entity.isAllDay == 1L,
            aiMetadata = entity.aiMetadata?.let { try { json.decodeFromString(it) } catch (e: Exception) { null } },
            reminders = entity.reminders?.let { try { json.decodeFromString(it) } catch (e: Exception) { emptyList() } } ?: emptyList(),
            specificDetails = entity.specificDetails?.let { try { json.decodeFromString(it.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) } catch (e: Exception) { null } },
            tags = entity.tags?.let { try { json.decodeFromString(it) } catch (e: Exception) { emptyList() } } ?: emptyList(),
            color = entity.color,
            parentId = entity.parentId,
            participants = entity.participants?.let { try { Json.decodeFromString<List<com.yusufteker.planora.shared.api.TaskParticipantDto>>(it) } catch (e: Exception) { emptyList() } } ?: emptyList(),
            isPinned = entity.isPinned == 1L,
            isSynced = entity.isSynced == 1L
        )
    }

    // ─────────────────────────────────────────
    // PLAN ODASI (PlanRoom) İŞLEMLERİ
    // ─────────────────────────────────────────

    override suspend fun fetchMyRooms(): Result<Unit> {
        return try {
            val rooms = planApi.getMyRooms()
            database.planoraDatabaseQueries.transaction {
                val remoteRoomIds = rooms.map { it.id }.toSet()
                val localRooms = database.planoraDatabaseQueries.getAllPlanRooms().executeAsList()

                // Sunucuda olmayan ama isSynced=1 olan odaları ve onlara ait görevleri sil
                localRooms.forEach { localRoom ->
                    if (!remoteRoomIds.contains(localRoom.id) && localRoom.isSynced == 1L) {
                        val taskIds = database.planoraDatabaseQueries.getTaskIdsForRoom(localRoom.id).executeAsList()
                        database.planoraDatabaseQueries.deleteTaskSharedRoomsForRoom(localRoom.id)
                        if (taskIds.isNotEmpty()) {
                            database.planoraDatabaseQueries.deleteTasksById(taskIds)
                        }
                        database.planoraDatabaseQueries.deleteMembersForRoom(localRoom.id)
                        database.planoraDatabaseQueries.deletePlanRoom(localRoom.id)
                    }
                }

                // Sunucudan gelen odaları ve üyeleri ekle/güncelle
                rooms.forEach { room ->
                    database.planoraDatabaseQueries.insertPlanRoom(
                        id = room.id,
                        name = room.name,
                        creatorId = room.creatorId.toLong(),
                        createdAt = room.createdAt,
                        imageUrl = room.imageUrl,
                        isSynced = 1L
                    )
                    database.planoraDatabaseQueries.deleteMembersForRoom(room.id)
                    room.members.forEach { member ->
                        if (member.status != com.yusufteker.planora.shared.api.RoomMemberStatus.DECLINED) {
                            database.planoraDatabaseQueries.insertPlanRoomMember(
                                roomId = member.roomId,
                                userId = member.userId.toLong(),
                                status = member.status.name,
                                role = member.role.name,
                                joinedAt = member.joinedAt
                            )
                        }
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun createPlanRoom(request: CreatePlanRoomRequest): Result<PlanRoomDto> {
        return try {
            val room = planApi.createPlanRoom(request)
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.insertPlanRoom(
                    id = room.id,
                    name = room.name,
                    creatorId = room.creatorId.toLong(),
                    createdAt = room.createdAt,
                    imageUrl = room.imageUrl,
                    isSynced = 1L
                )
                room.members.forEach { member ->
                    database.planoraDatabaseQueries.insertPlanRoomMember(
                        roomId = member.roomId,
                        userId = member.userId.toLong(),
                        status = member.status.name,
                        role = member.role.name,
                        joinedAt = member.joinedAt
                    )
                }
            }
            Result.success(room)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun inviteUserToRoom(roomId: String, request: InviteUserRequest): Result<Unit> {
        return try {
            planApi.inviteUserToRoom(roomId, request)
            fetchMyRooms()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getMyPendingInvitations(): Result<List<PlanRoomDto>> {
        return try {
            Result.success(planApi.getMyPendingInvitations())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun respondToInvite(roomId: String, accept: Boolean): Result<Unit> {
        return try {
            planApi.respondToInvite(roomId, accept)
            fetchMyRooms()
            if (accept) {
                fetchRoomTasks(roomId)
                fetchMyTasks()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun renameRoom(roomId: String, name: String): Result<Unit> {
        return try {
            planApi.renameRoom(roomId, com.yusufteker.planora.shared.api.RenamePlanRoomRequest(name))
            database.planoraDatabaseQueries.updatePlanRoomName(name, roomId)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteRoom(roomId: String): Result<Unit> {
        return try {
            planApi.deleteRoom(roomId)
            database.planoraDatabaseQueries.transaction {
                val taskIds = database.planoraDatabaseQueries.getTaskIdsForRoom(roomId).executeAsList()
                database.planoraDatabaseQueries.deleteTaskSharedRoomsForRoom(roomId)
                if (taskIds.isNotEmpty()) {
                    val unsharedTaskIds = taskIds.filter { taskId ->
                        database.planoraDatabaseQueries.getSharedRoomsForTask(taskId).executeAsList().isEmpty()
                    }
                    if (unsharedTaskIds.isNotEmpty()) {
                        database.planoraDatabaseQueries.deleteTasksById(unsharedTaskIds)
                    }
                }
                database.planoraDatabaseQueries.deleteMembersForRoom(roomId)
                database.planoraDatabaseQueries.deletePlanRoom(roomId)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun leaveRoom(roomId: String): Result<Unit> {
        return try {
            planApi.leaveRoom(roomId)
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.deleteTaskSharedRoomsForRoom(roomId)
                database.planoraDatabaseQueries.deleteMembersForRoom(roomId)
                database.planoraDatabaseQueries.deletePlanRoom(roomId)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun removeMemberFromRoom(roomId: String, targetUserId: Int): Result<Unit> {
        return try {
            try {
                planApi.removeMemberFromRoom(roomId, targetUserId)
            } catch (e: Exception) {
                val msg = e.message ?: ""
                val isNotFound = msg.contains("404") || msg.contains("not found", ignoreCase = true) || msg.contains("Member not found", ignoreCase = true)
                if (!isNotFound) throw e
            }
            database.planoraDatabaseQueries.deleteMemberFromRoom(roomId = roomId, userId = targetUserId.toLong())
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadRoomImage(roomId: String, imageBytes: ByteArray): Result<String> {
        return try {
            val response = planApi.uploadRoomImage(roomId, imageBytes)
            val secureUrl = response["imageUrl"] ?: throw Exception("No imageUrl in upload response")
            database.planoraDatabaseQueries.updatePlanRoomImage(imageUrl = secureUrl, id = roomId)
            Result.success(secureUrl)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadEventPhoto(
        taskId: String,
        imageBytes: ByteArray
    ): Result<com.yusufteker.planora.shared.api.EventPhotoResponse> {
        return try {
            val actualTaskId = getActualTaskId(taskId)
            val response = planApi.uploadEventPhoto(actualTaskId, imageBytes)

            val existingTask = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull()
            val existingEventDetails = existingTask?.specificDetails?.let { raw ->
                try {
                    json.decodeFromString<com.yusufteker.planora.shared.api.ItemDetails>(
                        raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")
                    ) as? com.yusufteker.planora.shared.api.ItemDetails.Event
                } catch (_: Exception) {
                    null
                }
            } ?: com.yusufteker.planora.shared.api.ItemDetails.Event()

            val updatedDetails: com.yusufteker.planora.shared.api.ItemDetails = existingEventDetails.copy(
                photoUrl = response.photoUrl,
                photoUploadedByUserId = response.uploadedByUserId,
                photoUploadedByName = response.uploadedByName,
                photoUploadedAt = response.uploadedAt
            )
            database.planoraDatabaseQueries.updateTaskSpecificDetails(
                specificDetails = json.encodeToString(updatedDetails),
                id = actualTaskId
            )
            notifyDataChanged()
            Result.success(response)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.uploadEventPhoto FAILED: taskId=$taskId, message=${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun deleteEventPhoto(taskId: String): Result<Unit> {
        return try {
            val actualTaskId = getActualTaskId(taskId)
            planApi.deleteEventPhoto(actualTaskId)

            val existingTask = database.planoraDatabaseQueries.getTaskById(actualTaskId).executeAsOneOrNull()
            val existingEventDetails = existingTask?.specificDetails?.let { raw ->
                try {
                    json.decodeFromString<com.yusufteker.planora.shared.api.ItemDetails>(
                        raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")
                    ) as? com.yusufteker.planora.shared.api.ItemDetails.Event
                } catch (_: Exception) {
                    null
                }
            }
            if (existingEventDetails != null) {
                val clearedDetails: com.yusufteker.planora.shared.api.ItemDetails = existingEventDetails.copy(
                    photoUrl = null,
                    photoUploadedByUserId = null,
                    photoUploadedByName = null,
                    photoUploadedAt = null
                )
                database.planoraDatabaseQueries.updateTaskSpecificDetails(
                    specificDetails = json.encodeToString(clearedDetails),
                    id = actualTaskId
                )
                notifyDataChanged()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.deleteEventPhoto FAILED: taskId=$taskId, message=${e.message}" }
            Result.failure(e)
        }
    }

    override fun observeAllPlanRooms(): Flow<List<PlanRoomDto>> {
        return database.planoraDatabaseQueries.getAllPlanRooms()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { entities ->
                // Performans: Tüm üyeleri tek sorguda çek (N+1 sorgu çözümü)
                val allMembers = database.planoraDatabaseQueries.getAllPlanRoomMembers().executeAsList()
                val membersByRoom = allMembers.groupBy { it.roomId }

                entities.map { entity ->
                    val members = (membersByRoom[entity.id] ?: emptyList()).map { memberEntity ->
                        com.yusufteker.planora.shared.api.PlanRoomMemberDto(
                            roomId = memberEntity.roomId,
                            userId = memberEntity.userId.toInt(),
                            status = com.yusufteker.planora.shared.api.RoomMemberStatus.valueOf(memberEntity.status),
                            role = com.yusufteker.planora.shared.api.RoomMemberRole.valueOf(memberEntity.role),
                            joinedAt = memberEntity.joinedAt
                        )
                    }
                    PlanRoomDto(
                        id = entity.id,
                        name = entity.name,
                        creatorId = entity.creatorId.toInt(),
                        createdAt = entity.createdAt,
                        imageUrl = entity.imageUrl,
                        members = members
                    )
                }
            }
    }

    // ─────────────────────────────────────────
    // TAKVİM ERİŞİMİ (Calendar Access)
    // ─────────────────────────────────────────

    override suspend fun fetchAccessibleUsers(): Result<Unit> {
        return try {
            calendarApi.getAccessibleUsers().onSuccess { dtos ->
                database.planoraDatabaseQueries.transaction {
                    database.planoraDatabaseQueries.deleteAllCalendarAccess()
                    dtos.forEach { dto ->
                        database.planoraDatabaseQueries.insertCalendarAccess(
                            userId = dto.userId.toLong(),
                            name = dto.name,
                            username = dto.username,
                            avatarId = dto.avatarId,
                            color = dto.color,
                            profileImageUrl = dto.profileImageUrl
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observeAccessibleUsers(): Flow<List<com.yusufteker.planora.core.database.CalendarAccessEntity>> {
        return database.planoraDatabaseQueries.getAllCalendarAccess().asFlow().mapToList(Dispatchers.IO)
    }

    override suspend fun fetchSharedTasks(userId: Int, from: Long?, to: Long?): Result<List<TaskDto>> {
        return calendarApi.getSharedTasks(userId, from, to)
    }

    override suspend fun deleteAccount(): Result<Unit> {
        return try {
            planApi.deleteAccount()
            database.planoraDatabaseQueries.clearAll()
            sessionPreferences.clearSession()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ─────────────────────────────────────────
    // GERİ DÖNÜŞÜM KUTUSU (RECYCLE BIN / TRASH)
    // ─────────────────────────────────────────

    override fun observeDeletedTasks(): Flow<List<com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem>> {
        // Otomatik temizleme: 30 günden eski öğeleri arka planda temizle
        cleanExpiredTrash()

        return try {
            database.planoraDatabaseQueries.getAllDeletedTasks()
                .asFlow()
                .mapToList(Dispatchers.IO)
                .map { entities ->
                    val currentMs = getCurrentTimeMs()
                    entities.map { entity ->
                        val elapsedMs = currentMs - entity.deletedAt
                        val daysRemaining = maxOf(0, (TRASH_MAX_RETENTION_DAYS - (elapsedMs / (1000L * 60 * 60 * 24))).toInt())
                        com.yusufteker.planora.feature.home.domain.model.DeletedTaskItem(
                            id = entity.id,
                            title = entity.taskTitle,
                            deletedAt = entity.deletedAt,
                            daysRemaining = daysRemaining
                        )
                    }
                }
                .catch { e ->
                    Napier.e(e) { "Error observing deleted tasks: ${e.message}" }
                    emit(emptyList())
                }
        } catch (e: Exception) {
            Napier.e(e) { "Error initiating observeDeletedTasks: ${e.message}" }
            flowOf(emptyList())
        }
    }

    override suspend fun restoreDeletedTask(taskId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val deletedItem = database.planoraDatabaseQueries.getDeletedTaskById(taskId).executeAsOneOrNull()
                ?: return@withContext Result.failure(IllegalStateException("Deleted task not found"))

            val taskDto = json.decodeFromString(TaskDto.serializer(), deletedItem.originalTaskJson)

            database.planoraDatabaseQueries.transaction {
                // 1. Görevi aktif görev tablosuna geri ekle (senkronizasyon için isSynced = 0)
                database.planoraDatabaseQueries.insertTaskFromDto(task = taskDto, isSynced = 0L)
                // 2. Çöp kutusundan kalıcı olarak kaldır
                database.planoraDatabaseQueries.permanentlyDeleteTrashItem(taskId)
            }

            // 3. Arka planda sunucuya senkronize et
            scope.launch(Dispatchers.IO) {
                syncPendingChanges()
            }
            notifyDataChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.restoreDeletedTask failed for $taskId: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun permanentlyDeleteTask(taskId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            database.planoraDatabaseQueries.permanentlyDeleteTrashItem(taskId)
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.permanentlyDeleteTask failed for $taskId: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun clearAllDeletedTasks(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            database.planoraDatabaseQueries.deleteAllDeletedTasks()
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.clearAllDeletedTasks failed: ${e.message}" }
            Result.failure(e)
        }
    }

    // --- ROOM FINANCE (PREMIUM, OFFLINE-FIRST) ---

    override fun observeRoomFinanceItems(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>> {
        return try {
            database.planoraDatabaseQueries
                .getRoomFinanceItemsByRoom(roomId)
                .asFlow()
                .mapToList(Dispatchers.IO)
                .map { entities ->
                    entities.map { entity ->
                        com.yusufteker.planora.shared.api.RoomFinanceItemDto(
                            id = entity.id,
                            roomId = entity.roomId,
                            category = entity.category,
                            title = entity.title,
                            quantity = entity.quantity,
                            unit = entity.unit,
                            estimatedValue = entity.estimatedValue,
                            currency = entity.currency,
                            note = entity.note,
                            colorHex = entity.colorHex,
                            createdBy = entity.createdBy.toInt(),
                            updatedBy = entity.updatedBy.toInt(),
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = entity.isSynced == 1L
                        )
                    }
                }
                .catch { e ->
                    Napier.e(e) { "Error observing room finance items for $roomId: ${e.message}" }
                    emit(emptyList())
                }
        } catch (e: Exception) {
            Napier.e(e) { "Error initiating observeRoomFinanceItems for $roomId: ${e.message}" }
            flowOf(emptyList())
        }
    }

    override suspend fun fetchRoomFinanceItems(roomId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // First push any offline / local-only finance items so they exist on the server
            syncUnsyncedRoomFinance(roomId)

            val remoteItems = planApi.getRoomFinanceItems(roomId)
            database.planoraDatabaseQueries.transaction {
                val unsyncedIds = database.planoraDatabaseQueries
                    .getUnsyncedRoomFinanceItems()
                    .executeAsList()
                    .map { it.id }
                    .toSet()

                // Only replace already-synced items so unsynced local changes are preserved
                database.planoraDatabaseQueries.deleteSyncedRoomFinanceItemsByRoom(roomId)

                remoteItems.forEach { item ->
                    if (item.id !in unsyncedIds) {
                        database.planoraDatabaseQueries.insertRoomFinanceItem(
                            id = item.id,
                            roomId = item.roomId,
                            category = item.category,
                            title = item.title,
                            quantity = item.quantity,
                            unit = item.unit,
                            estimatedValue = item.estimatedValue,
                            currency = item.currency,
                            note = item.note,
                            colorHex = item.colorHex,
                            createdBy = item.createdBy.toLong(),
                            updatedBy = item.updatedBy.toLong(),
                            createdAt = item.createdAt,
                            updatedAt = item.updatedAt,
                            isSynced = 1L
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.fetchRoomFinanceItems failed for $roomId: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun createRoomFinanceItem(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto> = withContext(Dispatchers.IO) {
        val localId = "local_${generateUUID()}"
        val now = getCurrentTimeMs()
        val myUserId = sessionPreferences.getUserId()?.toIntOrNull() ?: 0

        val localDto = com.yusufteker.planora.shared.api.RoomFinanceItemDto(
            id = localId,
            roomId = roomId,
            category = request.category.trim(),
            title = request.title.trim(),
            quantity = request.quantity,
            unit = request.unit.trim().ifBlank { "adet" },
            estimatedValue = request.estimatedValue,
            currency = request.currency.trim().uppercase().ifBlank { "TRY" },
            note = request.note?.trim()?.takeIf { it.isNotBlank() },
            colorHex = request.colorHex?.trim()?.takeIf { it.isNotBlank() },
            createdBy = myUserId,
            updatedBy = myUserId,
            createdAt = now,
            updatedAt = now,
            isSynced = false
        )

        // 1. Offline-first: save locally immediately with isSynced = 0L
        database.planoraDatabaseQueries.insertRoomFinanceItem(
            id = localDto.id,
            roomId = localDto.roomId,
            category = localDto.category,
            title = localDto.title,
            quantity = localDto.quantity,
            unit = localDto.unit,
            estimatedValue = localDto.estimatedValue,
            currency = localDto.currency,
            note = localDto.note,
            colorHex = localDto.colorHex,
            createdBy = localDto.createdBy.toLong(),
            updatedBy = localDto.updatedBy.toLong(),
            createdAt = localDto.createdAt,
            updatedAt = localDto.updatedAt,
            isSynced = 0L
        )

        // 2. Sync to backend and replace temporary local row with server-authoritative row
        try {
            val remote = planApi.createRoomFinanceItem(roomId, request.copy(localId = localId))
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.deleteRoomFinanceItemById(localId)
                database.planoraDatabaseQueries.insertRoomFinanceItem(
                    id = remote.id,
                    roomId = remote.roomId,
                    category = remote.category,
                    title = remote.title,
                    quantity = remote.quantity,
                    unit = remote.unit,
                    estimatedValue = remote.estimatedValue,
                    currency = remote.currency,
                    note = remote.note,
                    colorHex = remote.colorHex,
                    createdBy = remote.createdBy.toLong(),
                    updatedBy = remote.updatedBy.toLong(),
                    createdAt = remote.createdAt,
                    updatedAt = remote.updatedAt,
                    isSynced = 1L
                )
            }
            Result.success(remote)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.createRoomFinanceItem remote sync failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun updateRoomFinanceItem(
        roomId: String,
        itemId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceItemDto> = withContext(Dispatchers.IO) {
        val now = getCurrentTimeMs()
        val myUserId = sessionPreferences.getUserId()?.toIntOrNull() ?: 0
        val existing = database.planoraDatabaseQueries.getRoomFinanceItemById(itemId).executeAsOneOrNull()

        // 1. Offline-first: update locally with isSynced = 0L
        database.planoraDatabaseQueries.insertRoomFinanceItem(
            id = itemId,
            roomId = roomId,
            category = request.category.trim(),
            title = request.title.trim(),
            quantity = request.quantity,
            unit = request.unit.trim().ifBlank { "adet" },
            estimatedValue = request.estimatedValue,
            currency = request.currency.trim().uppercase().ifBlank { "TRY" },
            note = request.note?.trim()?.takeIf { it.isNotBlank() },
            colorHex = request.colorHex?.trim()?.takeIf { it.isNotBlank() },
            createdBy = existing?.createdBy ?: myUserId.toLong(),
            updatedBy = myUserId.toLong(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            isSynced = 0L
        )

        // 2. Sync to backend
        try {
            val remote = if (itemId.startsWith("local_")) {
                val created = planApi.createRoomFinanceItem(
                    roomId,
                    com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest(
                        category = request.category,
                        title = request.title,
                        quantity = request.quantity,
                        unit = request.unit,
                        estimatedValue = request.estimatedValue,
                        currency = request.currency,
                        note = request.note,
                        colorHex = request.colorHex,
                        localId = itemId
                    )
                )
                database.planoraDatabaseQueries.deleteRoomFinanceItemById(itemId)
                created
            } else {
                planApi.updateRoomFinanceItem(roomId, itemId, request)
            }

            database.planoraDatabaseQueries.insertRoomFinanceItem(
                id = remote.id,
                roomId = remote.roomId,
                category = remote.category,
                title = remote.title,
                quantity = remote.quantity,
                unit = remote.unit,
                estimatedValue = remote.estimatedValue,
                currency = remote.currency,
                note = remote.note,
                colorHex = remote.colorHex,
                createdBy = remote.createdBy.toLong(),
                updatedBy = remote.updatedBy.toLong(),
                createdAt = remote.createdAt,
                updatedAt = remote.updatedAt,
                isSynced = 1L
            )
            Result.success(remote)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.updateRoomFinanceItem remote sync failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun deleteRoomFinanceItem(roomId: String, itemId: String): Result<Unit> = withContext(Dispatchers.IO) {
        // 1. Delete locally first
        database.planoraDatabaseQueries.deleteRoomFinanceItemById(itemId)
        if (itemId.startsWith("local_")) {
            return@withContext Result.success(Unit)
        }

        // 2. Delete on backend
        try {
            planApi.deleteRoomFinanceItem(roomId, itemId)
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.deleteRoomFinanceItem remote delete failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override fun observeAllFinanceItems(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceItemDto>> {
        return try {
            database.planoraDatabaseQueries
                .getAllRoomFinanceItems()
                .asFlow()
                .mapToList(Dispatchers.IO)
                .map { entities ->
                    entities.map { entity ->
                        com.yusufteker.planora.shared.api.RoomFinanceItemDto(
                            id = entity.id,
                            roomId = entity.roomId,
                            category = entity.category,
                            title = entity.title,
                            quantity = entity.quantity,
                            unit = entity.unit,
                            estimatedValue = entity.estimatedValue,
                            currency = entity.currency,
                            note = entity.note,
                            colorHex = entity.colorHex,
                            createdBy = entity.createdBy.toInt(),
                            updatedBy = entity.updatedBy.toInt(),
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = entity.isSynced == 1L
                        )
                    }
                }
                .catch { e ->
                    Napier.e(e) { "Error observing all finance items: ${e.message}" }
                    emit(emptyList())
                }
        } catch (e: Exception) {
            Napier.e(e) { "Error initiating observeAllFinanceItems: ${e.message}" }
            flowOf(emptyList())
        }
    }

    // --- ROOM FINANCE GOALS (PREMIUM, OFFLINE-FIRST) ---

    override fun observeAllFinanceGoals(): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>> {
        return try {
            database.planoraDatabaseQueries
                .getAllRoomFinanceGoals()
                .asFlow()
                .mapToList(Dispatchers.IO)
                .map { entities ->
                    entities.map { entity ->
                        com.yusufteker.planora.shared.api.RoomFinanceGoalDto(
                            id = entity.id,
                            roomId = entity.roomId,
                            name = entity.name,
                            targetAmount = entity.targetAmount,
                            currency = entity.currency,
                            imageUrl = entity.imageUrl,
                            createdBy = entity.createdBy.toInt(),
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = entity.isSynced == 1L
                        )
                    }
                }
                .catch { e ->
                    Napier.e(e) { "Error observing all finance goals: ${e.message}" }
                    emit(emptyList())
                }
        } catch (e: Exception) {
            Napier.e(e) { "Error initiating observeAllFinanceGoals: ${e.message}" }
            flowOf(emptyList())
        }
    }

    override fun observeRoomFinanceGoals(roomId: String): Flow<List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto>> {
        return try {
            database.planoraDatabaseQueries
                .getRoomFinanceGoalsByRoom(roomId)
                .asFlow()
                .mapToList(Dispatchers.IO)
                .map { entities ->
                    entities.map { entity ->
                        com.yusufteker.planora.shared.api.RoomFinanceGoalDto(
                            id = entity.id,
                            roomId = entity.roomId,
                            name = entity.name,
                            targetAmount = entity.targetAmount,
                            currency = entity.currency,
                            imageUrl = entity.imageUrl,
                            createdBy = entity.createdBy.toInt(),
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = entity.isSynced == 1L
                        )
                    }
                }
                .catch { e ->
                    Napier.e(e) { "Error observing room finance goals for $roomId: ${e.message}" }
                    emit(emptyList())
                }
        } catch (e: Exception) {
            Napier.e(e) { "Error initiating observeRoomFinanceGoals for $roomId: ${e.message}" }
            flowOf(emptyList())
        }
    }

    override suspend fun fetchRoomFinanceGoals(roomId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            syncUnsyncedRoomFinance(roomId)

            val remoteGoals = planApi.getRoomFinanceGoals(roomId)
            database.planoraDatabaseQueries.transaction {
                val unsyncedIds = database.planoraDatabaseQueries
                    .getUnsyncedRoomFinanceGoals()
                    .executeAsList()
                    .map { it.id }
                    .toSet()

                database.planoraDatabaseQueries.deleteSyncedRoomFinanceGoalsByRoom(roomId)

                remoteGoals.forEach { goal ->
                    if (goal.id !in unsyncedIds) {
                        database.planoraDatabaseQueries.insertRoomFinanceGoal(
                            id = goal.id,
                            roomId = goal.roomId,
                            name = goal.name,
                            targetAmount = goal.targetAmount,
                            currency = goal.currency,
                            imageUrl = goal.imageUrl,
                            createdBy = goal.createdBy.toLong(),
                            createdAt = goal.createdAt,
                            updatedAt = goal.updatedAt,
                            isSynced = 1L
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.fetchRoomFinanceGoals failed for $roomId: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun createRoomFinanceGoal(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> = withContext(Dispatchers.IO) {
        val localId = "local_${generateUUID()}"
        val now = getCurrentTimeMs()
        val myUserId = sessionPreferences.getUserId()?.toIntOrNull() ?: 0
        val cleanName = request.name.trim()
        val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }
        val cleanTarget = request.targetAmount?.takeIf { it > 0.0 }

        val localDto = com.yusufteker.planora.shared.api.RoomFinanceGoalDto(
            id = localId,
            roomId = roomId,
            name = cleanName,
            targetAmount = cleanTarget,
            currency = cleanCurrency,
            createdBy = myUserId,
            createdAt = now,
            updatedAt = now,
            isSynced = false
        )

        database.planoraDatabaseQueries.insertRoomFinanceGoal(
            id = localDto.id,
            roomId = localDto.roomId,
            name = localDto.name,
            targetAmount = localDto.targetAmount,
            currency = localDto.currency,
            imageUrl = localDto.imageUrl,
            createdBy = localDto.createdBy.toLong(),
            createdAt = localDto.createdAt,
            updatedAt = localDto.updatedAt,
            isSynced = 0L
        )

        try {
            val remote = planApi.createRoomFinanceGoal(roomId, request.copy(localId = localId))
            database.planoraDatabaseQueries.transaction {
                database.planoraDatabaseQueries.deleteRoomFinanceGoalById(localId)
                database.planoraDatabaseQueries.insertRoomFinanceGoal(
                    id = remote.id,
                    roomId = remote.roomId,
                    name = remote.name,
                    targetAmount = remote.targetAmount,
                    currency = remote.currency,
                    imageUrl = remote.imageUrl,
                    createdBy = remote.createdBy.toLong(),
                    createdAt = remote.createdAt,
                    updatedAt = remote.updatedAt,
                    isSynced = 1L
                )
            }
            Result.success(remote)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.createRoomFinanceGoal remote sync failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun updateRoomFinanceGoal(
        roomId: String,
        goalId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest
    ): Result<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> = withContext(Dispatchers.IO) {
        val now = getCurrentTimeMs()
        val myUserId = sessionPreferences.getUserId()?.toIntOrNull() ?: 0
        val existing = database.planoraDatabaseQueries.getRoomFinanceGoalById(goalId).executeAsOneOrNull()
        val cleanName = request.name.trim()
        val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }
        val cleanTarget = request.targetAmount?.takeIf { it > 0.0 }

        database.planoraDatabaseQueries.transaction {
            database.planoraDatabaseQueries.insertRoomFinanceGoal(
                id = goalId,
                roomId = roomId,
                name = cleanName,
                targetAmount = cleanTarget,
                currency = cleanCurrency,
                imageUrl = existing?.imageUrl,
                createdBy = existing?.createdBy ?: myUserId.toLong(),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                isSynced = 0L
            )
            if (existing != null && existing.name != cleanName) {
                database.planoraDatabaseQueries.updateRoomFinanceItemsCategory(
                    newCategory = cleanName,
                    updatedAt = now,
                    roomId = roomId,
                    oldCategory = existing.name
                )
            }
        }

        try {
            val remote = if (goalId.startsWith("local_")) {
                val created = planApi.createRoomFinanceGoal(
                    roomId,
                    com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest(
                        name = cleanName,
                        targetAmount = cleanTarget,
                        currency = cleanCurrency,
                        localId = goalId
                    )
                )
                database.planoraDatabaseQueries.deleteRoomFinanceGoalById(goalId)
                created
            } else {
                planApi.updateRoomFinanceGoal(roomId, goalId, request)
            }

            database.planoraDatabaseQueries.insertRoomFinanceGoal(
                id = remote.id,
                roomId = remote.roomId,
                name = remote.name,
                targetAmount = remote.targetAmount,
                currency = remote.currency,
                imageUrl = remote.imageUrl,
                createdBy = remote.createdBy.toLong(),
                createdAt = remote.createdAt,
                updatedAt = remote.updatedAt,
                isSynced = 1L
            )
            Result.success(remote)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.updateRoomFinanceGoal remote sync failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun deleteRoomFinanceGoal(roomId: String, goalId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existingGoal = database.planoraDatabaseQueries.getRoomFinanceGoalById(goalId).executeAsOneOrNull()
        database.planoraDatabaseQueries.transaction {
            database.planoraDatabaseQueries.deleteRoomFinanceGoalById(goalId)
            if (existingGoal != null) {
                database.planoraDatabaseQueries.deleteRoomFinanceItemsByRoomAndCategory(
                    roomId = roomId,
                    category = existingGoal.name
                )
            }
        }
        if (goalId.startsWith("local_")) {
            return@withContext Result.success(Unit)
        }
        try {
            planApi.deleteRoomFinanceGoal(roomId, goalId)
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.deleteRoomFinanceGoal remote delete failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun uploadRoomFinanceGoalImage(
        roomId: String,
        goalId: String,
        imageBytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val response = planApi.uploadRoomFinanceGoalImage(roomId, goalId, imageBytes)
            val imageUrl = response["imageUrl"]
                ?: return@withContext Result.failure(IllegalStateException("Missing imageUrl in response"))
            database.planoraDatabaseQueries.updateRoomFinanceGoalImageUrl(
                imageUrl = imageUrl,
                updatedAt = getCurrentTimeMs(),
                id = goalId
            )
            Result.success(imageUrl)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.uploadRoomFinanceGoalImage failed: ${e.message}" }
            Result.failure(e)
        }
    }

    override suspend fun deleteRoomFinanceGoalImage(
        roomId: String,
        goalId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            planApi.deleteRoomFinanceGoalImage(roomId, goalId)
            database.planoraDatabaseQueries.updateRoomFinanceGoalImageUrl(
                imageUrl = null,
                updatedAt = getCurrentTimeMs(),
                id = goalId
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.deleteRoomFinanceGoalImage failed: ${e.message}" }
            Result.failure(e)
        }
    }

    /**
     * Pushes any locally saved (`isSynced = 0`) finance goals and items for [roomId] to the server
     * and replaces temporary `local_` IDs with server-authoritative IDs.
     */
    private suspend fun syncUnsyncedRoomFinance(roomId: String) = financeSyncMutex.withLock {
        try {
            val unsyncedGoals = database.planoraDatabaseQueries
                .getUnsyncedRoomFinanceGoals()
                .executeAsList()
                .filter { it.roomId == roomId }

            for (goal in unsyncedGoals) {
                try {
                    val remote = if (goal.id.startsWith("local_")) {
                        planApi.createRoomFinanceGoal(
                            roomId,
                            com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest(
                                name = goal.name,
                                targetAmount = goal.targetAmount,
                                currency = goal.currency,
                                localId = goal.id
                            )
                        )
                    } else {
                        planApi.updateRoomFinanceGoal(
                            roomId,
                            goal.id,
                            com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest(
                                name = goal.name,
                                targetAmount = goal.targetAmount,
                                currency = goal.currency
                            )
                        )
                    }
                    database.planoraDatabaseQueries.transaction {
                        if (goal.id != remote.id) {
                            database.planoraDatabaseQueries.deleteRoomFinanceGoalById(goal.id)
                        }
                        database.planoraDatabaseQueries.insertRoomFinanceGoal(
                            id = remote.id,
                            roomId = remote.roomId,
                            name = remote.name,
                            targetAmount = remote.targetAmount,
                            currency = remote.currency,
                            imageUrl = remote.imageUrl,
                            createdBy = remote.createdBy.toLong(),
                            createdAt = remote.createdAt,
                            updatedAt = remote.updatedAt,
                            isSynced = 1L
                        )
                    }
                } catch (e: Exception) {
                    Napier.w(e) { "Failed to sync unsynced finance goal ${goal.id}: ${e.message}" }
                }
            }

            val unsyncedItems = database.planoraDatabaseQueries
                .getUnsyncedRoomFinanceItems()
                .executeAsList()
                .filter { it.roomId == roomId }

            for (item in unsyncedItems) {
                try {
                    val remote = if (item.id.startsWith("local_")) {
                        planApi.createRoomFinanceItem(
                            roomId,
                            com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest(
                                category = item.category,
                                title = item.title,
                                quantity = item.quantity,
                                unit = item.unit,
                                estimatedValue = item.estimatedValue,
                                currency = item.currency,
                                note = item.note,
                                colorHex = item.colorHex,
                                localId = item.id
                            )
                        )
                    } else {
                        planApi.updateRoomFinanceItem(
                            roomId,
                            item.id,
                            com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest(
                                category = item.category,
                                title = item.title,
                                quantity = item.quantity,
                                unit = item.unit,
                                estimatedValue = item.estimatedValue,
                                currency = item.currency,
                                note = item.note,
                                colorHex = item.colorHex
                            )
                        )
                    }
                    database.planoraDatabaseQueries.transaction {
                        if (item.id != remote.id) {
                            database.planoraDatabaseQueries.deleteRoomFinanceItemById(item.id)
                        }
                        database.planoraDatabaseQueries.insertRoomFinanceItem(
                            id = remote.id,
                            roomId = remote.roomId,
                            category = remote.category,
                            title = remote.title,
                            quantity = remote.quantity,
                            unit = remote.unit,
                            estimatedValue = remote.estimatedValue,
                            currency = remote.currency,
                            note = remote.note,
                            colorHex = remote.colorHex,
                            createdBy = remote.createdBy.toLong(),
                            updatedBy = remote.updatedBy.toLong(),
                            createdAt = remote.createdAt,
                            updatedAt = remote.updatedAt,
                            isSynced = 1L
                        )
                    }
                } catch (e: Exception) {
                    Napier.w(e) { "Failed to sync unsynced finance item ${item.id}: ${e.message}" }
                }
            }
        } catch (e: Exception) {
            Napier.w(e) { "syncUnsyncedRoomFinance failed for $roomId: ${e.message}" }
        }
    }

    override suspend fun estimateRoomFinanceValues(
        roomId: String
    ): Result<com.yusufteker.planora.shared.api.FinanceValuationResponse> = withContext(Dispatchers.IO) {
        try {
            // Ensure any offline/local items (e.g. created before server deploy) are pushed first
            syncUnsyncedRoomFinance(roomId)

            val response = planApi.estimateRoomFinanceValues(roomId)
            if (response.updatedItems.isNotEmpty()) {
                database.planoraDatabaseQueries.transaction {
                    response.updatedItems.forEach { item ->
                        database.planoraDatabaseQueries.insertRoomFinanceItem(
                            id = item.id,
                            roomId = item.roomId,
                            category = item.category,
                            title = item.title,
                            quantity = item.quantity,
                            unit = item.unit,
                            estimatedValue = item.estimatedValue,
                            currency = item.currency,
                            note = item.note,
                            colorHex = item.colorHex,
                            createdBy = item.createdBy.toLong(),
                            updatedBy = item.updatedBy.toLong(),
                            createdAt = item.createdAt,
                            updatedAt = item.updatedAt,
                            isSynced = 1L
                        )
                    }
                }
            }
            Result.success(response)
        } catch (e: Exception) {
            Napier.e(e) { "PlanRepositoryImpl.estimateRoomFinanceValues failed: ${e.message}" }
            Result.failure(e)
        }
    }
}