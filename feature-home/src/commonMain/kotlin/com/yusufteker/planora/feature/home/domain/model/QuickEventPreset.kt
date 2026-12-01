package com.yusufteker.planora.feature.home.domain.model

import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.shared.api.TaskDto

/**
 * Domain model representing a Quick Event Add Preset (Hızlı Etkinlik Kartı).
 *
 * @property id Unique preset identifier (UUID or deterministic suggestion ID).
 * @property title Event title displayed on the quick-add card (e.g. "Tenis", "Pilates").
 * @property iconKey Semantic icon identifier (e.g. `"sports_tennis"`, `"fitness_center"`).
 * @property color Optional hex color string for the event card.
 * @property timeSlots List of frequently used clock ranges (e.g. `12:00-13:00`, `19:00-20:00`).
 * @property defaultRoomId Optional Plan Room ID selected by default when quick-adding.
 * @property defaultParticipants Optional map of userId to display name selected by default.
 * @property usageCount Total number of times this preset has been used.
 * @property lastUsedAt Epoch milliseconds of the last quick-add using this preset.
 * @property sortOrder Manual sort priority (lower appears first).
 * @property isSuggested True when derived automatically from 90-day history and not yet pinned by the user.
 */
data class QuickEventPreset(
    val id: String,
    val title: String,
    val iconKey: String = "event",
    val color: String? = null,
    val timeSlots: List<TimeSlotRange> = TimeSlotRange.DEFAULT_SLOTS,
    val defaultRoomId: String? = null,
    val defaultParticipants: Map<Int, String> = emptyMap(),
    val usageCount: Int = 0,
    val lastUsedAt: Long? = null,
    val sortOrder: Int = 0,
    val isSuggested: Boolean = false
)

/**
 * Result of executing a Quick Event Add action.
 */
sealed interface QuickAddResult {
    /** Event was created locally (and queued for sync) successfully. */
    data class Success(val task: TaskDto) : QuickAddResult

    /** Free user has reached their daily quick-add quota and must upgrade to Premium. */
    data object QuotaExceeded : QuickAddResult

    /** Unexpected failure while creating the event. */
    data class Error(val message: String) : QuickAddResult
}
