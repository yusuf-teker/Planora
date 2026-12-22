package com.yusufteker.planora.feature.home.data.api

import com.yusufteker.planora.shared.api.CreatePlanRoomRequest
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.AutoScheduleRequest
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.RespondToInviteRequest
import com.yusufteker.planora.shared.api.TaskDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.delete
import io.ktor.client.request.setBody

import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders

class PlanApi(private val httpClient: HttpClient) {

    // --- TASK ENDPOINTS ---

    suspend fun createTask(request: CreateTaskRequest): TaskDto {
        return httpClient.post("tasks") {
            setBody(request)
        }.body()
    }

    suspend fun updateTask(taskId: String, request: CreateTaskRequest) {
        httpClient.put("tasks/$taskId") {
            setBody(request)
        }
    }

    suspend fun deleteTask(taskId: String) {
        httpClient.delete("tasks/$taskId")
    }

    suspend fun getMyTasks(fromTime: Long? = null, toTime: Long? = null): List<TaskDto> {
        return httpClient.get("tasks") {
            url {
                if (fromTime != null) parameters.append("from", fromTime.toString())
                if (toTime != null) parameters.append("to", toTime.toString())
            }
        }.body()
    }

    suspend fun getRoomTasks(roomId: String, fromTime: Long? = null, toTime: Long? = null): List<TaskDto> {
        return httpClient.get("rooms/$roomId/tasks") {
            url {
                if (fromTime != null) parameters.append("from", fromTime.toString())
                if (toTime != null) parameters.append("to", toTime.toString())
            }
        }.body()
    }
    
    suspend fun autoScheduleTasks(request: AutoScheduleRequest) {
        httpClient.post("tasks/auto-schedule") {
            setBody(request)
        }
    }

    ///tasks/123/join?roomId=room45
    suspend fun joinTask(taskId: String, roomId: String) {
        httpClient.post("tasks/$taskId/join") {
            url {
                parameters.append("roomId", roomId)
            }
        }
    }

    // --- PLAN ROOM ENDPOINTS ---

    suspend fun getMyRooms(): List<PlanRoomDto> {
        return httpClient.get("rooms").body()
    }

    suspend fun createPlanRoom(request: CreatePlanRoomRequest): PlanRoomDto {
        return httpClient.post("rooms") {
            setBody(request)
        }.body()
    }

    suspend fun inviteUserToRoom(roomId: String, request: InviteUserRequest) {
        httpClient.post("rooms/$roomId/invite") {
            setBody(request)
        }
    }
    
    suspend fun renameRoom(roomId: String, request: com.yusufteker.planora.shared.api.RenamePlanRoomRequest) {
        httpClient.put("rooms/$roomId") {
            setBody(request)
        }
    }
    
    suspend fun deleteRoom(roomId: String) {
        httpClient.delete("rooms/$roomId")
    }

    suspend fun leaveRoom(roomId: String) {
        httpClient.post("rooms/$roomId/leave")
    }

    suspend fun removeMemberFromRoom(roomId: String, targetUserId: Int) {
        httpClient.delete("rooms/$roomId/members/$targetUserId")
    }

    suspend fun uploadRoomImage(roomId: String, imageBytes: ByteArray): Map<String, String> {
        return httpClient.post("rooms/$roomId/image") {
            setBody(MultiPartFormDataContent(
                formData {
                    append("image", imageBytes, Headers.build {
                        append(HttpHeaders.ContentType, "image/jpeg")
                        append(HttpHeaders.ContentDisposition, "filename=\"room.jpg\"")
                    })
                }
            ))
        }.body()
    }

    /**
     * Uploads or replaces the single moment photo for a shared room event.
     *
     * @param taskId The unique identifier of the event.
     * @param imageBytes Raw JPEG image bytes to upload.
     * @return [com.yusufteker.planora.shared.api.EventPhotoResponse] containing the uploaded photo metadata.
     */
    suspend fun uploadEventPhoto(
        taskId: String,
        imageBytes: ByteArray
    ): com.yusufteker.planora.shared.api.EventPhotoResponse {
        return httpClient.post("tasks/$taskId/photo") {
            setBody(MultiPartFormDataContent(
                formData {
                    append("image", imageBytes, Headers.build {
                        append(HttpHeaders.ContentType, "image/jpeg")
                        append(HttpHeaders.ContentDisposition, "filename=\"event_photo.jpg\"")
                    })
                }
            ))
        }.body()
    }

    /**
     * Deletes the moment photo associated with a shared room event.
     *
     * @param taskId The unique identifier of the event.
     */
    suspend fun deleteEventPhoto(taskId: String) {
        httpClient.delete("tasks/$taskId/photo")
    }

    suspend fun getMyPendingInvitations(): List<PlanRoomDto> {
        return httpClient.get("rooms/invitations").body()
    }

    suspend fun respondToInvite(roomId: String, accept: Boolean) {
        httpClient.post("rooms/$roomId/invitations/respond") {
            setBody(RespondToInviteRequest(accept))
        }
    }

    suspend fun deleteAccount() {
        httpClient.delete("users/me")
    }

    // --- ROOM FINANCE ENDPOINTS (PREMIUM) ---

    /**
     * Fetches all shared finance / savings items belonging to the specified room.
     *
     * @param roomId Target Plan Room ID.
     * @return List of [com.yusufteker.planora.shared.api.RoomFinanceItemDto] records.
     */
    suspend fun getRoomFinanceItems(roomId: String): List<com.yusufteker.planora.shared.api.RoomFinanceItemDto> {
        return httpClient.get("rooms/$roomId/finance").body()
    }

    /**
     * Creates a new shared finance / savings item in the specified room.
     *
     * @param roomId Target Plan Room ID.
     * @param request Item details including category, title, quantity, unit, and estimated value.
     * @return Created [com.yusufteker.planora.shared.api.RoomFinanceItemDto] from the server.
     */
    suspend fun createRoomFinanceItem(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest
    ): com.yusufteker.planora.shared.api.RoomFinanceItemDto {
        return httpClient.post("rooms/$roomId/finance") {
            setBody(request)
        }.body()
    }

    /**
     * Updates an existing shared finance / savings item in the specified room.
     *
     * @param roomId Target Plan Room ID.
     * @param itemId Target finance item ID.
     * @param request Updated item details.
     * @return Updated [com.yusufteker.planora.shared.api.RoomFinanceItemDto] from the server.
     */
    suspend fun updateRoomFinanceItem(
        roomId: String,
        itemId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest
    ): com.yusufteker.planora.shared.api.RoomFinanceItemDto {
        return httpClient.put("rooms/$roomId/finance/$itemId") {
            setBody(request)
        }.body()
    }

    /**
     * Deletes a shared finance / savings item from the specified room.
     *
     * @param roomId Target Plan Room ID.
     * @param itemId Target finance item ID.
     */
    suspend fun deleteRoomFinanceItem(roomId: String, itemId: String) {
        httpClient.delete("rooms/$roomId/finance/$itemId")
    }

    /**
     * Fetches all shared finance purposes / goals for the specified room.
     */
    suspend fun getRoomFinanceGoals(roomId: String): List<com.yusufteker.planora.shared.api.RoomFinanceGoalDto> {
        return httpClient.get("rooms/$roomId/finance/goals").body()
    }

    /**
     * Creates a new shared finance purpose / goal in the specified room.
     */
    suspend fun createRoomFinanceGoal(
        roomId: String,
        request: com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest
    ): com.yusufteker.planora.shared.api.RoomFinanceGoalDto {
        return httpClient.post("rooms/$roomId/finance/goals") {
            setBody(request)
        }.body()
    }

    /**
     * Updates an existing shared finance purpose / goal in the specified room.
     */
    suspend fun updateRoomFinanceGoal(
        roomId: String,
        goalId: String,
        request: com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest
    ): com.yusufteker.planora.shared.api.RoomFinanceGoalDto {
        return httpClient.put("rooms/$roomId/finance/goals/$goalId") {
            setBody(request)
        }.body()
    }

    /**
     * Deletes a shared finance purpose / goal from the specified room.
     */
    suspend fun deleteRoomFinanceGoal(roomId: String, goalId: String) {
        httpClient.delete("rooms/$roomId/finance/goals/$goalId")
    }

    /**
     * Uploads or replaces the cover photo for a shared finance purpose / goal.
     */
    suspend fun uploadRoomFinanceGoalImage(
        roomId: String,
        goalId: String,
        imageBytes: ByteArray
    ): Map<String, String> {
        return httpClient.post("rooms/$roomId/finance/goals/$goalId/image") {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("image", imageBytes, Headers.build {
                            append(HttpHeaders.ContentType, "image/jpeg")
                            append(HttpHeaders.ContentDisposition, "filename=\"finance_goal.jpg\"")
                        })
                    }
                )
            )
        }.body()
    }

    /**
     * Deletes the cover photo for a shared finance purpose / goal.
     */
    suspend fun deleteRoomFinanceGoalImage(roomId: String, goalId: String) {
        httpClient.delete("rooms/$roomId/finance/goals/$goalId/image")
    }

    /**
     * Triggers on-demand AI live market valuation for all finance items in the room.
     */
    suspend fun estimateRoomFinanceValues(
        roomId: String
    ): com.yusufteker.planora.shared.api.FinanceValuationResponse {
        return httpClient.post("rooms/$roomId/finance/estimate-values").body()
    }
}

