package com.yusufteker.planora.core.utils

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/**
 * Represents a selectable time range (start to end clock time) for a Quick Event Preset.
 *
 * Planora Quick-Add uses explicit clock ranges (e.g. `12:00-13:00`, `19:00-20:00`)
 * rather than separate duration pickers.
 */
@Serializable
data class TimeSlotRange(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
) {
    /**
     * Returns canonical storage format `"HH:mm-HH:mm"`.
     */
    fun toStorageString(): String =
        "${pad2(startHour)}:${pad2(startMinute)}-${pad2(endHour)}:${pad2(endMinute)}"

    /**
     * Returns readable display format `"HH:mm - HH:mm"`.
     */
    fun toDisplayString(): String =
        "${pad2(startHour)}:${pad2(startMinute)} - ${pad2(endHour)}:${pad2(endMinute)}"

    /**
     * Returns compact label suitable for tight widget buttons (e.g. `"19-20"` or `"19:30-20:30"`).
     */
    fun toCompactString(): String {
        val start = if (startMinute == 0) "$startHour" else "${pad2(startHour)}:${pad2(startMinute)}"
        val end = if (endMinute == 0) "$endHour" else "${pad2(endHour)}:${pad2(endMinute)}"
        return "$start-$end"
    }

    private fun pad2(value: Int): String = value.toString().padStart(2, '0')

    companion object {
        /** Fallback time slots when an event has no explicit history or user-configured ranges. */
        val DEFAULT_SLOTS: List<TimeSlotRange> = listOf(
            TimeSlotRange(12, 0, 13, 0),
            TimeSlotRange(19, 0, 20, 0),
            TimeSlotRange(20, 0, 21, 0)
        )

        /**
         * Parses `"HH:mm-HH:mm"` or `"HH:mm - HH:mm"` into a [TimeSlotRange].
         *
         * @return Parsed [TimeSlotRange] or `null` if malformed.
         */
        fun parse(raw: String): TimeSlotRange? {
            val cleaned = raw.trim().replace(" ", "")
            val parts = cleaned.split("-")
            if (parts.size != 2) return null
            val startParts = parts[0].split(":")
            val endParts = parts[1].split(":")
            if (startParts.size != 2 || endParts.size != 2) return null
            val sh = startParts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
            val sm = startParts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            val eh = endParts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
            val em = endParts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            return TimeSlotRange(sh, sm, eh, em)
        }
    }
}

/**
 * Lightweight input record representing an existing calendar event for offline frequency analysis.
 */
data class HistoricalEventSample(
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long?,
    val isAllDay: Boolean = false
)

/**
 * Suggested quick-add preset derived offline from the user's last 90 days of events.
 */
data class SuggestedPresetCandidate(
    val title: String,
    val iconKey: String,
    val timeSlots: List<TimeSlotRange>,
    val occurrenceCount: Int,
    val lastUsedAt: Long
)

/**
 * Shared offline analyzer that inspects the last 90 days of events to suggest
 * frequent Quick Event Presets and their most commonly used time ranges.
 */
object QuickPresetAnalyzer {

    const val ANALYSIS_WINDOW_DAYS = 90L
    private const val MILLIS_PER_DAY = 86_400_000L

    /**
     * Extracts up to [maxResults] frequent event suggestions from [events] within the last 90 days,
     * excluding titles present in [excludedTitlesNormalized].
     *
     * Events occurring 2+ times are prioritized; if fewer than 3 qualify, recent single events
     * with valid time ranges are also included so new/light users still get helpful suggestions.
     */
    fun analyze(
        events: List<HistoricalEventSample>,
        excludedTitlesNormalized: Set<String> = emptySet(),
        nowMs: Long = getCurrentTimeMs(),
        maxResults: Int = 6,
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): List<SuggestedPresetCandidate> {
        val cutoffMs = nowMs - (ANALYSIS_WINDOW_DAYS * MILLIS_PER_DAY)
        val recent = events.filter { it.startTimeMs >= cutoffMs && it.title.isNotBlank() }
        if (recent.isEmpty()) return emptyList()

        val grouped = recent.groupBy { it.title.trim().lowercase() }
            .filterKeys { it !in excludedTitlesNormalized }

        if (grouped.isEmpty()) return emptyList()

        val recurringGroups = grouped.values.filter { it.size >= 2 }
        val selectedGroups = if (recurringGroups.size >= 3) {
            recurringGroups
        } else {
            val remaining = grouped.values
                .filter { it.size == 1 && !it.first().isAllDay }
                .sortedByDescending { it.first().startTimeMs }
            recurringGroups + remaining
        }

        return selectedGroups
            .sortedWith(
                compareByDescending<List<HistoricalEventSample>> { it.size }
                    .thenByDescending { group -> group.maxOf { it.startTimeMs } }
            )
            .take(maxResults)
            .map { group ->
                // Preserve the most recently used casing of the title
                val displayTitle = group.maxByOrNull { it.startTimeMs }?.title?.trim().orEmpty()
                val lastUsed = group.maxOf { it.startTimeMs }

                val slotCounts = mutableMapOf<TimeSlotRange, Int>()
                val slotRecency = mutableMapOf<TimeSlotRange, Long>()

                group.filter { !it.isAllDay }.forEach { sample ->
                    val startLdt = Instant.fromEpochMilliseconds(sample.startTimeMs).toLocalDateTime(timeZone)
                    val effectiveEndMs = sample.endTimeMs?.takeIf { it > sample.startTimeMs }
                        ?: (sample.startTimeMs + 3_600_000L)
                    val endLdt = Instant.fromEpochMilliseconds(effectiveEndMs).toLocalDateTime(timeZone)
                    val slot = TimeSlotRange(
                        startHour = startLdt.hour,
                        startMinute = startLdt.minute,
                        endHour = endLdt.hour,
                        endMinute = endLdt.minute
                    )
                    slotCounts[slot] = (slotCounts[slot] ?: 0) + 1
                    val prevMax = slotRecency[slot] ?: 0L
                    if (sample.startTimeMs > prevMax) {
                        slotRecency[slot] = sample.startTimeMs
                    }
                }

                val topSlots = slotCounts.keys
                    .sortedWith(
                        compareByDescending<TimeSlotRange> { slotCounts[it] ?: 0 }
                            .thenByDescending { slotRecency[it] ?: 0L }
                    )
                    .take(4)
                    .ifEmpty { TimeSlotRange.DEFAULT_SLOTS }

                SuggestedPresetCandidate(
                    title = displayTitle,
                    iconKey = inferIconKey(displayTitle),
                    timeSlots = topSlots,
                    occurrenceCount = group.size,
                    lastUsedAt = lastUsed
                )
            }
    }

    /**
     * Infers a semantic icon key from an event title (supports Turkish and English keywords).
     */
    fun inferIconKey(title: String): String {
        val lower = title.trim().lowercase()
        return when {
            lower.contains("tenis") || lower.contains("tennis") || lower.contains("padel") -> "sports_tennis"
            lower.contains("pilates") || lower.contains("yoga") || lower.contains("esneme") -> "self_improvement"
            lower.contains("fitness") || lower.contains("gym") || lower.contains("spor") || lower.contains("antrenman") -> "fitness_center"
            lower.contains("koşu") || lower.contains("kosu") || lower.contains("run") || lower.contains("yürüyüş") -> "directions_run"
            lower.contains("yüzme") || lower.contains("yuzme") || lower.contains("swim") -> "pool"
            lower.contains("kahve") || lower.contains("coffee") || lower.contains("buluşma") || lower.contains("yemek") -> "local_cafe"
            lower.contains("toplantı") || lower.contains("toplanti") || lower.contains("meeting") || lower.contains("sync") -> "groups"
            lower.contains("ders") || lower.contains("study") || lower.contains("çalışma") || lower.contains("kurs") -> "school"
            else -> "event"
        }
    }
}
