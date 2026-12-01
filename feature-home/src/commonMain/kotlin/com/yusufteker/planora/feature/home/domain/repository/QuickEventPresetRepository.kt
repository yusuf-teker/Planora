package com.yusufteker.planora.feature.home.domain.repository

import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import kotlinx.coroutines.flow.Flow

/**
 * Offline-first repository managing user-saved [QuickEventPreset] items in local SQLite.
 */
interface QuickEventPresetRepository {
    /**
     * Observes all saved presets ordered by sort order, usage count, and recency.
     */
    fun observePresets(): Flow<List<QuickEventPreset>>

    /**
     * Returns a one-shot snapshot of all saved presets.
     */
    suspend fun getPresetsSnapshot(): List<QuickEventPreset>

    /**
     * Returns a single saved preset by [id], or `null` if not found.
     */
    suspend fun getPresetById(id: String): QuickEventPreset?

    /**
     * Inserts or updates [preset] in the local database and notifies widgets.
     */
    suspend fun savePreset(preset: QuickEventPreset): QuickEventPreset

    /**
     * Deletes the preset matching [id] and notifies widgets.
     */
    suspend fun deletePreset(id: String)

    /**
     * Increments usage statistics for preset [id] at [nowMs] and notifies widgets.
     */
    suspend fun incrementUsage(id: String, nowMs: Long)
}
