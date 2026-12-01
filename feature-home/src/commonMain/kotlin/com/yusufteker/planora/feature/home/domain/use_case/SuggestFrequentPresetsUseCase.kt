package com.yusufteker.planora.feature.home.domain.use_case

import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.utils.HistoricalEventSample
import com.yusufteker.planora.core.utils.QuickPresetAnalyzer
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone

/**
 * Analyzes the user's last 90 days of calendar events offline to suggest
 * frequent Quick Event Presets along with their most commonly used clock ranges.
 */
class SuggestFrequentPresetsUseCase(
    private val database: PlanoraDatabase? = null
) {
    /**
     * Computes suggested presets directly from an in-memory list of [TaskDto]s.
     *
     * @param tasks Source tasks/events already loaded in memory.
     * @param existingPresets Saved presets whose titles should be excluded from suggestions.
     * @param nowMs Reference timestamp in epoch milliseconds.
     * @param timeZone Target timezone used to resolve clock hours and minutes.
     */
    fun fromTasks(
        tasks: List<TaskDto>,
        existingPresets: List<QuickEventPreset> = emptyList(),
        nowMs: Long = getCurrentTimeMs(),
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): List<QuickEventPreset> {
        val samples = tasks
            .filter { it.type == TaskType.EVENT && it.parentId == null && it.title.isNotBlank() }
            .map {
                HistoricalEventSample(
                    title = it.title,
                    startTimeMs = it.startTime,
                    endTimeMs = it.endTime,
                    isAllDay = it.isAllDay
                )
            }
        return fromSamples(samples, existingPresets, nowMs, timeZone)
    }

    /**
     * Reads `taskEntity` directly from [PlanoraDatabase] and derives 90-day suggestions.
     * Useful in background contexts such as Android home screen widgets.
     */
    suspend fun fromDatabase(
        existingPresets: List<QuickEventPreset> = emptyList(),
        nowMs: Long = getCurrentTimeMs(),
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): List<QuickEventPreset> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext emptyList()
        val samples = db.planoraDatabaseQueries
            .getAllTasks()
            .executeAsList()
            .filter { it.type == TaskType.EVENT.name && it.parentId == null && it.title.isNotBlank() }
            .map {
                HistoricalEventSample(
                    title = it.title,
                    startTimeMs = it.startTime,
                    endTimeMs = it.endTime,
                    isAllDay = it.isAllDay == 1L
                )
            }
        fromSamples(samples, existingPresets, nowMs, timeZone)
    }

    private fun fromSamples(
        samples: List<HistoricalEventSample>,
        existingPresets: List<QuickEventPreset>,
        nowMs: Long,
        timeZone: TimeZone
    ): List<QuickEventPreset> {
        val excluded = existingPresets.map { it.title.trim().lowercase() }.toSet()
        return QuickPresetAnalyzer.analyze(
            events = samples,
            excludedTitlesNormalized = excluded,
            nowMs = nowMs,
            maxResults = 6,
            timeZone = timeZone
        ).mapIndexed { index, candidate ->
            QuickEventPreset(
                id = "suggested_${candidate.title.trim().lowercase().replace(" ", "_")}",
                title = candidate.title,
                iconKey = candidate.iconKey,
                color = null,
                timeSlots = candidate.timeSlots,
                usageCount = candidate.occurrenceCount,
                lastUsedAt = candidate.lastUsedAt,
                sortOrder = index,
                isSuggested = true
            )
        }
    }
}
