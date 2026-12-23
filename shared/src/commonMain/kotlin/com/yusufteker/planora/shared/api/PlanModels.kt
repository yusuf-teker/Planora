package com.yusufteker.planora.shared.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TaskType {
    NOTE,
    TASK,
    EVENT,
    FOLDER
}

@Serializable
sealed class RecurrenceRule {
    @Serializable @SerialName("com.yusufteker.planora.shared.api.RecurrenceRule.Daily") data class Daily(val interval: Int = 1) : RecurrenceRule()
    @Serializable @SerialName("com.yusufteker.planora.shared.api.RecurrenceRule.Weekly") data class Weekly(val daysOfWeek: Set<Int>) : RecurrenceRule()
    @Serializable @SerialName("com.yusufteker.planora.shared.api.RecurrenceRule.Monthly") data class Monthly(val dayOfMonth: Int? = null, val isLastDay: Boolean = false) : RecurrenceRule()
    @Serializable @SerialName("com.yusufteker.planora.shared.api.RecurrenceRule.Yearly") data class Yearly(val month: Int, val dayOfMonth: Int) : RecurrenceRule()
}

@Serializable
data class TaskException(
    val taskId: String,
    val dateMs: Long,
    val isCompleted: Boolean
)

@Serializable
enum class TaskStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED
}

@Serializable
enum class TaskVisibility {
    PRIVATE,
    ROOM_SHARED
}

@Serializable
enum class RoomMemberStatus {
    PENDING,
    ACCEPTED,
    DECLINED
}

@Serializable
enum class RoomMemberRole {
    ADMIN,
    MEMBER
}

@Serializable
enum class TaskPriority {
    LOW,
    MEDIUM,
    HIGH,
    URGENT
}

@Serializable
enum class RsvpState {
    ATTENDING,
    MAYBE,
    DECLINED,
    PENDING
}

@Serializable
data class SubTask(
    val id: String,
    val title: String,
    val isDone: Boolean
)

@Serializable
data class AiMetadata(
    val summary: String? = null,
    val extractedActionItems: List<String> = emptyList(),
    val semanticEmbedding: List<Float> = emptyList(),
    val autoScheduledConfidence: Float? = null,
    val sentiment: String? = null
)

@Serializable
sealed class ItemDetails {
    @Serializable
    @SerialName("com.yusufteker.planora.shared.api.ItemDetails.Note")
    data class Note(
        val content: String = "",
        val attachments: List<String> = emptyList(),
        val checklist: List<SubTask> = emptyList()
    ) : ItemDetails()

    @Serializable
    @SerialName("com.yusufteker.planora.shared.api.ItemDetails.Task")
    data class Task(
        val priority: TaskPriority = TaskPriority.MEDIUM,
        val subtasks: List<SubTask> = emptyList(),
        val deadline: Long? = null,
        val estimatedMinutes: Int? = null
    ) : ItemDetails()

    @Serializable
    @SerialName("com.yusufteker.planora.shared.api.ItemDetails.Event")
    data class Event(
        val location: String? = null,
        val meetingUrl: String? = null,
        val rsvpStatus: Map<Int, RsvpState> = emptyMap(),
        val photoUrl: String? = null,
        val photoUploadedByUserId: Int? = null,
        val photoUploadedByName: String? = null,
        val photoUploadedAt: Long? = null
    ) : ItemDetails()
}

/**
 * Response returned after uploading a moment photo for a shared room event.
 *
 * @property photoUrl Secure Cloudinary URL of the uploaded photo.
 * @property uploadedByUserId ID of the user who uploaded the photo.
 * @property uploadedByName Display name of the user who uploaded the photo.
 * @property uploadedAt Epoch timestamp in milliseconds when the photo was uploaded.
 */
@Serializable
data class EventPhotoResponse(
    val photoUrl: String,
    val uploadedByUserId: Int,
    val uploadedByName: String,
    val uploadedAt: Long
)

@Serializable
data class TaskDto(
    val id: String,
    val creatorId: Int,
    val title: String,
    val description: String?,
    val startTime: Long,
    val endTime: Long?,
    val type: TaskType,
    val status: TaskStatus,
    val visibility: TaskVisibility,
    val sharedRoomIds: List<String>,
    val isRecurring: Boolean = false,
    val recurrenceRule: String? = null,
    val isFlexible: Boolean = false,
    val isOptional: Boolean = false,
    val isPostponable: Boolean = true,
    val isAllDay: Boolean = false,
    
    // YENİ EKLENEN ESNEK ALANLAR
    val parentId: String? = null,
    val aiMetadata: AiMetadata? = null,
    val reminders: List<Int> = emptyList(),
    val specificDetails: ItemDetails? = null,
    val tags: List<String> = emptyList(),
    val color: String? = null,
    val participants: List<TaskParticipantDto> = emptyList(),
    val isPinned: Boolean = false,
    val isSynced: Boolean = true
)

/**
 * Görevin belirli bir tarih ve saati (teslim tarihi/deadline) bulunmayan
 * serbest/zamansız bir yapılacak iş (to-do backlog) olup olmadığını döner.
 */
fun TaskDto.isUnscheduled(): Boolean {
    if (type != TaskType.TASK) return false
    val details = specificDetails as? ItemDetails.Task
    return details?.deadline == null
}

@Serializable
data class TaskParticipantDto(
    val userId: Int,
    val name: String,
    val avatarId: String? = null,
    val profileImageUrl: String? = null
)

@Serializable
data class PlanRoomDto(
    val id: String,
    val name: String,
    val creatorId: Int,
    val createdAt: Long,
    val imageUrl: String? = null,
    val members: List<PlanRoomMemberDto> = emptyList()
)

@Serializable
data class PlanRoomMemberDto(
    val roomId: String,
    val userId: Int,
    val status: RoomMemberStatus,
    val role: RoomMemberRole,
    val joinedAt: Long?
)

@Serializable
data class CreatePlanRoomRequest(
    val name: String
)

@Serializable
data class RenamePlanRoomRequest(
    val name: String
)

@Serializable
data class InviteUserRequest(
    val userId: Int
)

@Serializable
data class RespondToInviteRequest(
    val accept: Boolean
)

@Serializable
data class CreateTaskRequest(
    val title: String,
    val description: String? = null,
    val startTime: Long,
    val endTime: Long? = null,
    val type: TaskType,
    val status: TaskStatus = TaskStatus.PENDING,
    val visibility: TaskVisibility = TaskVisibility.PRIVATE,
    val sharedRoomIds: List<String> = emptyList(),
    val isRecurring: Boolean = false,
    val recurrenceRule: String? = null,
    val isFlexible: Boolean = false,
    val isOptional: Boolean = false,
    val isPostponable: Boolean = true,
    val isAllDay: Boolean = false,
    
    // YENİ EKLENEN ESNEK ALANLAR
    val parentId: String? = null,
    val aiMetadata: AiMetadata? = null,
    val reminders: List<Int> = emptyList(),
    val specificDetails: ItemDetails? = null,
    val tags: List<String> = emptyList(),
    val color: String? = null,
    val participants: Map<Int, String> = emptyMap(),
    val isPinned: Boolean = false,
    val isSynced: Boolean = true,
    val localId: String? = null
)

@Serializable
data class AutoScheduleRequest(
    val taskIds: List<String>
)

/**
 * Shared finance / savings asset item belonging to a Plan Room (Premium feature).
 *
 * Groups assets by [category] (e.g. "Yatırım", "Tatil") and tracks manual [quantity],
 * [unit] (e.g. "adet", "$", "gr"), and [estimatedValue] in [currency].
 */
@Serializable
data class RoomFinanceItemDto(
    val id: String,
    val roomId: String,
    val category: String,
    val title: String,
    val quantity: Double,
    val unit: String,
    val estimatedValue: Double,
    val currency: String = "TRY",
    val note: String? = null,
    val colorHex: String? = null,
    val createdBy: Int,
    val updatedBy: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val isSynced: Boolean = true
)

/**
 * Request payload for creating a new shared finance item inside a Plan Room.
 */
@Serializable
data class CreateRoomFinanceItemRequest(
    val category: String,
    val title: String,
    val quantity: Double,
    val unit: String,
    val estimatedValue: Double,
    val currency: String = "TRY",
    val note: String? = null,
    val colorHex: String? = null,
    val localId: String? = null
)

/**
 * Request payload for updating an existing shared finance item inside a Plan Room.
 */
@Serializable
data class UpdateRoomFinanceItemRequest(
    val category: String,
    val title: String,
    val quantity: Double,
    val unit: String,
    val estimatedValue: Double,
    val currency: String = "TRY",
    val note: String? = null,
    val colorHex: String? = null
)

/**
 * Sentinel roomId representing a user's private/personal finance goals and items
 * (stored as `room_id = NULL` on the server and scoped exclusively to the authenticated user).
 */
const val PERSONAL_FINANCE_ROOM_ID: String = "personal"

/**
 * Returns `true` if this roomId represents personal (non-room) finance data.
 */
fun String.isPersonalFinanceRoom(): Boolean = this == PERSONAL_FINANCE_ROOM_ID

/**
 * Shared finance purpose / goal (e.g. "Yatırım", "Tatil") belonging to a Plan Room or personal scope (Premium feature).
 *
 * Optionally carries a [targetAmount] in [currency] so room members can track percentage progress
 * toward their savings goal as assets are added.
 */
@Serializable
data class RoomFinanceGoalDto(
    val id: String,
    val roomId: String,
    val name: String,
    val targetAmount: Double? = null,
    val currency: String = "TRY",
    val imageUrl: String? = null,
    val createdBy: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val isSynced: Boolean = true
)

/**
 * Request payload for creating a new shared finance purpose / goal inside a Plan Room.
 */
@Serializable
data class CreateRoomFinanceGoalRequest(
    val name: String,
    val targetAmount: Double? = null,
    val currency: String = "TRY",
    val localId: String? = null
)

/**
 * Request payload for updating an existing shared finance purpose / goal inside a Plan Room.
 */
@Serializable
data class UpdateRoomFinanceGoalRequest(
    val name: String,
    val targetAmount: Double? = null,
    val currency: String = "TRY"
)

/**
 * Response returned by on-demand AI live market valuation for a room's finance assets.
 *
 * @property updatedItems All updated [RoomFinanceItemDto] records saved on the server.
 * @property updatedCount Number of assets whose estimated values were refreshed by AI.
 * @property message Optional informational note from the valuation service.
 */
@Serializable
data class FinanceValuationResponse(
    val updatedItems: List<RoomFinanceItemDto> = emptyList(),
    val updatedCount: Int = 0,
    val message: String? = null
)

fun String.extractBaseTaskId(): String {
    val suffix = this.substringAfterLast("_")
    return if (suffix.length >= 10 && suffix.toLongOrNull() != null) {
        this.substringBeforeLast("_")
    } else {
        this
    }
}
