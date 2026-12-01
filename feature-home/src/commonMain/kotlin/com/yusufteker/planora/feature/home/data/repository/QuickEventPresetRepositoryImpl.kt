package com.yusufteker.planora.feature.home.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.database.QuickEventPresetEntity
import com.yusufteker.planora.core.utils.NotificationSyncBridge
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.core.utils.generateUUID
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.domain.repository.QuickEventPresetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val presetJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * SQLDelight-backed implementation of [QuickEventPresetRepository].
 *
 * Stores quick event templates locally (offline-only) and refreshes home screen widgets
 * whenever presets change.
 */
class QuickEventPresetRepositoryImpl(
    private val database: PlanoraDatabase
) : QuickEventPresetRepository {

    override fun observePresets(): Flow<List<QuickEventPreset>> {
        return database.planoraDatabaseQueries
            .getAllQuickEventPresets()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { entities -> entities.map { it.toDomain() } }
    }

    override suspend fun getPresetsSnapshot(): List<QuickEventPreset> = withContext(Dispatchers.IO) {
        database.planoraDatabaseQueries
            .getAllQuickEventPresets()
            .executeAsList()
            .map { it.toDomain() }
    }

    override suspend fun getPresetById(id: String): QuickEventPreset? = withContext(Dispatchers.IO) {
        database.planoraDatabaseQueries
            .getQuickEventPresetById(id)
            .executeAsOneOrNull()
            ?.toDomain()
    }

    override suspend fun savePreset(preset: QuickEventPreset): QuickEventPreset = withContext(Dispatchers.IO) {
        val resolvedId = preset.id.ifBlank { generateUUID() }
        val normalizedSlots = preset.timeSlots.ifEmpty { TimeSlotRange.DEFAULT_SLOTS }
        val slotsJson = presetJson.encodeToString(normalizedSlots.map { it.toStorageString() })
        val participantsJson = preset.defaultParticipants
            .takeIf { it.isNotEmpty() }
            ?.let { map ->
                presetJson.encodeToString(map.mapKeys { it.key.toString() })
            }

        database.planoraDatabaseQueries.insertQuickEventPreset(
            id = resolvedId,
            title = preset.title.trim(),
            iconKey = preset.iconKey.ifBlank { "event" },
            color = preset.color,
            timeSlots = slotsJson,
            defaultRoomId = preset.defaultRoomId,
            defaultParticipants = participantsJson,
            usageCount = preset.usageCount.toLong(),
            lastUsedAt = preset.lastUsedAt,
            sortOrder = preset.sortOrder.toLong()
        )
        NotificationSyncBridge.triggerWidgetUpdate()
        preset.copy(id = resolvedId, title = preset.title.trim(), timeSlots = normalizedSlots, isSuggested = false)
    }

    override suspend fun deletePreset(id: String) = withContext(Dispatchers.IO) {
        database.planoraDatabaseQueries.deleteQuickEventPresetById(id)
        NotificationSyncBridge.triggerWidgetUpdate()
    }

    override suspend fun incrementUsage(id: String, nowMs: Long) = withContext(Dispatchers.IO) {
        database.planoraDatabaseQueries.incrementQuickEventPresetUsage(
            lastUsedAt = nowMs,
            id = id
        )
        NotificationSyncBridge.triggerWidgetUpdate()
    }

    private fun QuickEventPresetEntity.toDomain(): QuickEventPreset {
        val parsedSlots = runCatching {
            presetJson.decodeFromString<List<String>>(timeSlots)
                .mapNotNull { TimeSlotRange.parse(it) }
        }.getOrNull().orEmpty().ifEmpty { TimeSlotRange.DEFAULT_SLOTS }

        val parsedParticipants = defaultParticipants?.let { raw ->
            runCatching {
                presetJson.decodeFromString<Map<String, String>>(raw)
                    .mapNotNull { (k, v) -> k.toIntOrNull()?.let { id -> id to v } }
                    .toMap()
            }.getOrNull()
        } ?: emptyMap()

        return QuickEventPreset(
            id = id,
            title = title,
            iconKey = iconKey,
            color = color,
            timeSlots = parsedSlots,
            defaultRoomId = defaultRoomId,
            defaultParticipants = parsedParticipants,
            usageCount = usageCount.toInt(),
            lastUsedAt = lastUsedAt,
            sortOrder = sortOrder.toInt(),
            isSuggested = false
        )
    }
}
