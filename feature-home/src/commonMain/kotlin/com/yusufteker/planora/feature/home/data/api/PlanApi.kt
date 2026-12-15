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
}

