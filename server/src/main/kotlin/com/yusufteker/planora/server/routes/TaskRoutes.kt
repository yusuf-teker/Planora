package com.yusufteker.planora.server.routes

import org.jetbrains.exposed.sql.update
import com.yusufteker.planora.server.database.tables.UsersTable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.PlanRoomMembersTable
import com.yusufteker.planora.server.database.tables.TaskEntity
import com.yusufteker.planora.server.database.tables.TaskParticipantsTable
import com.yusufteker.planora.server.database.tables.TaskSharedRoomsTable
import com.yusufteker.planora.server.database.tables.TasksTable
import com.yusufteker.planora.server.database.tables.UserEntity
import com.yusufteker.planora.shared.api.CreateTaskRequest
import com.yusufteker.planora.shared.api.AutoScheduleRequest
import com.yusufteker.planora.shared.api.RoomMemberStatus
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskVisibility
import com.yusufteker.planora.shared.api.ApiErrorCode
import com.yusufteker.planora.server.util.respondError
import com.yusufteker.planora.shared.validation.validate
import com.yusufteker.planora.shared.validation.sanitize
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.content.streamProvider
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.request.receiveNullable
import com.yusufteker.planora.server.service.CloudinaryService
import com.yusufteker.planora.shared.api.EventPhotoResponse
import com.yusufteker.planora.shared.api.ItemDetails
import com.yusufteker.planora.shared.api.TaskType
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.deleteWhere
import io.ktor.server.routing.put
import io.ktor.server.routing.delete
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import org.apache.commons.logging.Log
import org.jetbrains.exposed.sql.transactions.transaction

fun Route.taskRoutes() {
    val routeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    authenticate("auth-jwt") {

        route("/tasks") {
            post("/auto-schedule") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                if (userId == null) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }
                
                val request = call.receive<AutoScheduleRequest>()
                request.validate()
                
                var success = false
                dbQuery {
                    val tasksToSchedule = TaskEntity.find { 
                        (TasksTable.id inList request.taskIds) and (TasksTable.creatorId eq userId)
                    }.toList()
                    
                    var currentTime = System.currentTimeMillis()
                    
                    tasksToSchedule.forEach { task ->
                        // Schedule each task for 30 mins sequentially
                        task.startTime = currentTime
                        task.endTime = currentTime + (30 * 60 * 1000)
                        task.isFlexible = false
                        
                        currentTime += (30 * 60 * 1000)
                    }
                    success = true
                }
                
                if (success) {
                    call.respond(HttpStatusCode.OK, "Tasks scheduled successfully")
                } else {
                    call.respond(HttpStatusCode.InternalServerError)
                }
            }

            // 1. Task/Not oluşturma
            post {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                if (userId == null) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }
                val request = call.receive<CreateTaskRequest>().sanitize()
                request.validate()

                var newTaskDto: TaskDto? = null
                dbQuery {
                    val localId = request.localId

                    if (localId != null) {
                        val existingTask = TaskEntity.findById(localId)
                        if (existingTask != null) {
                            if (existingTask.creator.id.value == userId) {
                                // Already created, this is an idempotent retry / sync of local changes: update the task and return
                                existingTask.updateFromRequest(request, userId)

                                val participantsList = UsersTable.selectAll().where { UsersTable.id inList request.participants.keys }.map {
                                    com.yusufteker.planora.shared.api.TaskParticipantDto(
                                        userId = it[UsersTable.id].value,
                                        name = it[UsersTable.name],
                                        avatarId = it[UsersTable.avatarId],
                                        profileImageUrl = it[UsersTable.profileImageUrl]
                                    )
                                }
                                newTaskDto = TaskDto(
                                    id = existingTask.id.value,
                                    creatorId = existingTask.creator.id.value,
                                    title = existingTask.title,
                                    description = existingTask.description,
                                    startTime = existingTask.startTime,
                                    endTime = existingTask.endTime,
                                    type = existingTask.type,
                                    status = existingTask.status,
                                    visibility = existingTask.visibility,
                                    isRecurring = existingTask.isRecurring,
                                    recurrenceRule = existingTask.recurrenceRule,
                                    isFlexible = existingTask.isFlexible,
                                    isOptional = existingTask.isOptional,
                                    isPostponable = existingTask.isPostponable,
                                    isAllDay = existingTask.isAllDay,
                                    aiMetadata = existingTask.aiMetadata?.let { Json.decodeFromString(it) },
                                    reminders = request.reminders,
                                    specificDetails = existingTask.specificDetails?.let { Json.decodeFromString(it) },
                                    tags = existingTask.tags?.let { Json.decodeFromString(it) } ?: emptyList(),
                                    color = existingTask.color,
                                    parentId = existingTask.parentId,
                                    participants = participantsList,
                                    sharedRoomIds = request.sharedRoomIds
                                )
                                return@dbQuery
                            }
                        }
                    }

                    val newTaskId = UUID.randomUUID().toString()

                    TaskEntity.new(newTaskId) {
                        this.creator = UserEntity[userId]
                        this.title = request.title
                        this.description = request.description
                        this.startTime = request.startTime
                        this.endTime = request.endTime
                        this.type = request.type
                        this.status = request.status
                        this.visibility = request.visibility
                        this.isRecurring = request.isRecurring
                        this.recurrenceRule = request.recurrenceRule
                        this.isFlexible = request.isFlexible
                        this.isOptional = request.isOptional
                        this.isPostponable = request.isPostponable
                        this.isAllDay = request.isAllDay
                        this.aiMetadata = request.aiMetadata?.let { Json.encodeToString(it) }
                        this.reminders = if (request.reminders.isNotEmpty()) Json.encodeToString(request.reminders) else null
                        this.specificDetails = request.specificDetails?.let { Json.encodeToString(it) }
                        this.tags = if (request.tags.isNotEmpty()) Json.encodeToString(request.tags) else null
                        this.color = request.color
                        this.parentId = request.parentId
                    }

                    // Insert shared rooms
                    request.sharedRoomIds.forEach { roomIdToInsert ->
                        TaskSharedRoomsTable.insert {
                            it[taskId] = newTaskId
                            it[roomId] = roomIdToInsert
                        }
                    }

                    // Insert participants
                    request.participants.keys.forEach { pId ->
                        TaskParticipantsTable.insert {
                            it[taskId] = newTaskId
                            it[TaskParticipantsTable.userId] = pId
                            it[status] = "ACCEPTED"
                            it[reminders] = if (request.reminders.isNotEmpty()) kotlinx.serialization.json.Json.encodeToString(request.reminders) else null
                        }
                    }

                    val participantsList = UsersTable.selectAll().where { UsersTable.id inList request.participants.keys }.map {
                        com.yusufteker.planora.shared.api.TaskParticipantDto(
                            userId = it[UsersTable.id].value,
                            name = it[UsersTable.name],
                            avatarId = it[UsersTable.avatarId],
                            profileImageUrl = it[UsersTable.profileImageUrl]
                        )
                    }

                    newTaskDto = TaskDto(
                        id = newTaskId,
                        creatorId = userId,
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
                        aiMetadata = request.aiMetadata,
                        reminders = request.reminders,
                        specificDetails = request.specificDetails,
                        tags = request.tags,
                        color = request.color,
                        parentId = request.parentId,
                        participants = participantsList
                    )
                }

                if (newTaskDto != null) {
                    val creatorName = org.jetbrains.exposed.sql.transactions.transaction {
                        com.yusufteker.planora.server.database.tables.UsersTable.selectAll().where { com.yusufteker.planora.server.database.tables.UsersTable.id eq userId }.firstOrNull()?.get(com.yusufteker.planora.server.database.tables.UsersTable.name) ?: "Birisi"
                    }
                    val isEvent = request.type == com.yusufteker.planora.shared.api.TaskType.EVENT
                    val currentTimeMs = System.currentTimeMillis()
                    val isPastEvent = isEvent && (((request.endTime ?: request.startTime) <= currentTimeMs) || (request.startTime <= currentTimeMs))

                    // Send push notifications to newly added participants (only if not a past event)
                    val toAdd = request.participants.keys.filter { it != userId }
                    if (toAdd.isNotEmpty() && !isPastEvent) {
                        val titleStr = if (isEvent) "Yeni Etkinlik" else "Yeni Görev"
                        val bodyStr = if (isEvent) "$creatorName seni '${request.title}' etkinliğine ekledi." else "$creatorName seni '${request.title}' görevine atadı."
                        val pushType = if (isEvent) "event_assignment" else "task_assignment"
                        val deepLinkStr = if (isEvent) "planora://share/event?eventId=${newTaskDto.id}" else "planora://share/task?taskId=${newTaskDto.id}"
                        
                        toAdd.forEach { addedUserId ->
                            routeScope.launch {
                                com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                                    userId = addedUserId,
                                    title = titleStr,
                                    body = bodyStr,
                                    data = mapOf(
                                        "type" to pushType,
                                        "taskId" to (newTaskDto.id),
                                        "taskType" to request.type.name,
                                        "deepLink" to deepLinkStr
                                    )
                                )
                            }
                        }
                    }

                    // Trigger FCM sync and room notifications for room members if shared
                    if (request.visibility == TaskVisibility.ROOM_SHARED && request.sharedRoomIds.isNotEmpty()) {
                        request.sharedRoomIds.forEach { roomId ->
                            routeScope.launch {
                                com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)

                                // Notify room members who are not direct participants (only if not a past event)
                                if (!isPastEvent) {
                                    val (roomName, otherMemberIds) = org.jetbrains.exposed.sql.transactions.transaction {
                                        val rName = com.yusufteker.planora.server.database.tables.PlanRoomEntity.findById(roomId)?.name ?: "Oda"
                                        val members = com.yusufteker.planora.server.database.tables.PlanRoomMembersTable.selectAll().where {
                                            (com.yusufteker.planora.server.database.tables.PlanRoomMembersTable.roomId eq roomId) and
                                            (com.yusufteker.planora.server.database.tables.PlanRoomMembersTable.status eq com.yusufteker.planora.shared.api.RoomMemberStatus.ACCEPTED)
                                        }.map { it[com.yusufteker.planora.server.database.tables.PlanRoomMembersTable.userId] }
                                            .filter { it != userId && !toAdd.contains(it) }
                                        Pair(rName, members)
                                    }

                                    if (otherMemberIds.isNotEmpty()) {
                                        val roomTitle = if (isEvent) "Yeni Oda Etkinliği" else "Yeni Oda Görevi"
                                        val itemLabel = if (isEvent) "etkinlik" else "görev"
                                        val roomBody = "$creatorName, '$roomName' odasında yeni bir $itemLabel paylaştı: '${request.title}'"
                                        val roomPushType = if (isEvent) "room_event" else "room_task"
                                        val roomDeepLink = if (isEvent) "planora://share/event?eventId=${newTaskDto.id}&roomId=$roomId" else "planora://share/task?taskId=${newTaskDto.id}&roomId=$roomId"

                                        otherMemberIds.forEach { memberId ->
                                            com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                                                userId = memberId,
                                                title = roomTitle,
                                                body = roomBody,
                                                data = mapOf(
                                                    "type" to roomPushType,
                                                    "taskId" to newTaskDto.id,
                                                    "roomId" to roomId,
                                                    "taskType" to request.type.name,
                                                    "deepLink" to roomDeepLink
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    call.respond(HttpStatusCode.Created, newTaskDto)
                } else {
                    call.respond(HttpStatusCode.InternalServerError)
                }
            }


            // Update Task
            put("/{id}") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val taskId = call.parameters["id"]
                
                if (userId == null || taskId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@put
                }
                
                // Offline first yapısına geçtiğimiz için, gelen CreateTaskRequest modelini
                // UpdateTaskRequest gibi kullanıyoruz.
                val request = call.receiveNullable<CreateTaskRequest>()
                if (request == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request body")
                    return@put
                }

                var hasPermission = false
                var toAdd = emptyList<Int>()
                dbQuery {
                    val taskEntity = TaskEntity.findById(taskId)
                    if (taskEntity != null) {
                        val isOwner = taskEntity.creator.id.value == userId
                        
                        val sharedRoomIds = TaskSharedRoomsTable.selectAll()
                            .where { TaskSharedRoomsTable.taskId eq taskId }
                            .map { it[TaskSharedRoomsTable.roomId] }

                        val isRoomMember = if (sharedRoomIds.isNotEmpty()) {
                            PlanRoomMembersTable.selectAll().where { 
                                (PlanRoomMembersTable.roomId inList sharedRoomIds) and 
                                (PlanRoomMembersTable.userId eq userId) and 
                                (PlanRoomMembersTable.status eq com.yusufteker.planora.shared.api.RoomMemberStatus.ACCEPTED) 
                            }.count() > 0
                        } else false

                        hasPermission = isOwner || isRoomMember

                        if (hasPermission) {
                            toAdd = taskEntity.updateFromRequest(request, userId)
                        }
                    }
                }

                if (!hasPermission) {
                    call.respond(HttpStatusCode.Forbidden, "Not owner or room member")
                    return@put
                }

                // Send push notifications to newly added users
                if (toAdd.isNotEmpty()) {
                    val creatorName = org.jetbrains.exposed.sql.transactions.transaction {
                        UsersTable.selectAll().where { UsersTable.id eq userId }.firstOrNull()?.get(UsersTable.name) ?: "Birisi"
                    }
                    val isEvent = request.type == com.yusufteker.planora.shared.api.TaskType.EVENT
                    val currentTimeMs = System.currentTimeMillis()
                    val isPastEvent = isEvent && (((request.endTime ?: request.startTime) <= currentTimeMs) || (request.startTime <= currentTimeMs))

                    if (!isPastEvent) {
                        val titleStr = if (isEvent) "Yeni Etkinlik" else "Yeni Görev"
                        val bodyStr = if (isEvent) "$creatorName seni '${request.title}' etkinliğine ekledi." else "$creatorName seni '${request.title}' görevine atadı."
                        val pushType = if (isEvent) "event_assignment" else "task_assignment"
                        val taskIdStr = taskId
                        val deepLinkStr = if (isEvent) "planora://share/event?eventId=$taskIdStr" else "planora://share/task?taskId=$taskIdStr"
                        
                        toAdd.forEach { addedUserId ->
                            if (addedUserId != userId) {
                                routeScope.launch {
                                    com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                                        userId = addedUserId,
                                        title = titleStr,
                                        body = bodyStr,
                                        data = mapOf(
                                            "type" to pushType,
                                            "taskId" to taskIdStr,
                                            "taskType" to request.type.name,
                                            "deepLink" to deepLinkStr
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                if (request.visibility == TaskVisibility.ROOM_SHARED && request.sharedRoomIds.isNotEmpty()) {
                    request.sharedRoomIds.forEach { roomId ->
                        routeScope.launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                        }
                    }
                }
                call.respond(HttpStatusCode.OK, "Updated successfully")
            }

            // Delete Task
            delete("/{id}") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val taskId = call.parameters["id"]
                
                if (userId == null || taskId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@delete
                }

                var sharedRoomIdsForDeletedTask = emptyList<String>()
                var existingPhotoUrlToDelete: String? = null

                var hasPermission = false

                dbQuery {
                    // Önce task sahibinin kullanıcı olduğunu doğrula
                    val isOwner = TasksTable.selectAll().where { 
                        (TasksTable.id eq taskId) and (TasksTable.creatorId eq userId)
                    }.count() > 0

                    val taskSharedRoomIds = TaskSharedRoomsTable.selectAll()
                        .where { TaskSharedRoomsTable.taskId eq taskId }
                        .map { it[TaskSharedRoomsTable.roomId] }

                    val isRoomMember = if (taskSharedRoomIds.isNotEmpty()) {
                        PlanRoomMembersTable.selectAll().where { 
                            (PlanRoomMembersTable.roomId inList taskSharedRoomIds) and 
                            (PlanRoomMembersTable.userId eq userId) and 
                            (PlanRoomMembersTable.status eq com.yusufteker.planora.shared.api.RoomMemberStatus.ACCEPTED) 
                        }.count() > 0
                    } else false

                    hasPermission = isOwner || isRoomMember

                    if (hasPermission) {
                        sharedRoomIdsForDeletedTask = TaskSharedRoomsTable.selectAll()
                            .where { TaskSharedRoomsTable.taskId eq taskId }
                            .map { it[TaskSharedRoomsTable.roomId] }

                        val existingDetails = TaskEntity.findById(taskId)?.specificDetails
                        existingPhotoUrlToDelete = existingDetails?.let { raw ->
                            try {
                                (Json.decodeFromString<ItemDetails>(raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) as? ItemDetails.Event)?.photoUrl
                            } catch (_: Exception) {
                                null
                            }
                        }

                        TaskSharedRoomsTable.deleteWhere { TaskSharedRoomsTable.taskId eq taskId }
                        TaskParticipantsTable.deleteWhere { TaskParticipantsTable.taskId eq taskId }
                        TasksTable.deleteWhere { TasksTable.id eq taskId }
                    }
                }

                if (!hasPermission) {
                    call.respond(HttpStatusCode.Forbidden, "Not owner or room member")
                    return@delete
                }

                if (!existingPhotoUrlToDelete.isNullOrBlank()) {
                    routeScope.launch {
                        CloudinaryService.deleteImageByUrl(existingPhotoUrlToDelete!!)
                    }
                }

                if (sharedRoomIdsForDeletedTask.isNotEmpty()) {
                    sharedRoomIdsForDeletedTask.forEach { roomId ->
                        routeScope.launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                        }
                    }
                }

                call.respond(HttpStatusCode.OK, "Deleted successfully")
            }

            // Upload or replace the single moment photo for a shared room event
            post("/{id}/photo") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val taskId = call.parameters["id"]

                if (userId == null || taskId.isNullOrBlank()) {
                    call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
                    return@post
                }

                var hasAccess = false
                var isSharedEvent = false
                var oldPhotoUrl: String? = null
                var uploaderName = ""
                var sharedRoomIds = emptyList<String>()

                dbQuery {
                    val taskEntity = TaskEntity.findById(taskId) ?: return@dbQuery
                    sharedRoomIds = TaskSharedRoomsTable.selectAll()
                        .where { TaskSharedRoomsTable.taskId eq taskId }
                        .map { it[TaskSharedRoomsTable.roomId] }

                    isSharedEvent = taskEntity.type == TaskType.EVENT && sharedRoomIds.isNotEmpty()
                    if (!isSharedEvent) return@dbQuery

                    val isOwner = taskEntity.creator.id.value == userId
                    val isRoomMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId inList sharedRoomIds) and
                        (PlanRoomMembersTable.userId eq userId) and
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0

                    hasAccess = isOwner || isRoomMember
                    if (!hasAccess) return@dbQuery

                    uploaderName = UserEntity.findById(userId)?.name ?: ""
                    oldPhotoUrl = taskEntity.specificDetails?.let { raw ->
                        try {
                            (Json.decodeFromString<ItemDetails>(raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) as? ItemDetails.Event)?.photoUrl
                        } catch (_: Exception) {
                            null
                        }
                    }
                }

                if (!isSharedEvent) {
                    call.respond(HttpStatusCode.BadRequest, "Photos can only be added to shared room events")
                    return@post
                }
                if (!hasAccess) {
                    call.respond(HttpStatusCode.Forbidden, "You must be an accepted member of this room")
                    return@post
                }

                val multipartData = call.receiveMultipart()
                var imageBytes: ByteArray? = null
                multipartData.forEachPart { part ->
                    if (part is PartData.FileItem) {
                        imageBytes = part.streamProvider().readBytes()
                    }
                    part.dispose()
                }

                if (imageBytes == null) {
                    call.respond(HttpStatusCode.BadRequest, "No image file provided")
                    return@post
                }

                val secureUrl = try {
                    CloudinaryService.uploadEventPhoto(imageBytes!!, taskId)
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.InternalServerError, "Failed to upload event photo: ${e.message}")
                    return@post
                }

                // Delete previous photo from Cloudinary if one existed (1 photo per event rule)
                if (!oldPhotoUrl.isNullOrBlank()) {
                    routeScope.launch {
                        CloudinaryService.deleteImageByUrl(oldPhotoUrl!!)
                    }
                }

                val uploadedAt = System.currentTimeMillis()
                dbQuery {
                    val taskEntity = TaskEntity.findById(taskId) ?: return@dbQuery
                    val existingEventDetails = taskEntity.specificDetails?.let { raw ->
                        try {
                            Json.decodeFromString<ItemDetails>(raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) as? ItemDetails.Event
                        } catch (_: Exception) {
                            null
                        }
                    } ?: ItemDetails.Event()

                    val updatedDetails: ItemDetails = existingEventDetails.copy(
                        photoUrl = secureUrl,
                        photoUploadedByUserId = userId,
                        photoUploadedByName = uploaderName,
                        photoUploadedAt = uploadedAt
                    )
                    taskEntity.specificDetails = Json.encodeToString(updatedDetails)
                }

                sharedRoomIds.forEach { roomId ->
                    routeScope.launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }
                }

                call.respond(
                    HttpStatusCode.OK,
                    EventPhotoResponse(
                        photoUrl = secureUrl,
                        uploadedByUserId = userId,
                        uploadedByName = uploaderName,
                        uploadedAt = uploadedAt
                    )
                )
            }

            // Delete the moment photo for a shared room event
            delete("/{id}/photo") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val taskId = call.parameters["id"]

                if (userId == null || taskId.isNullOrBlank()) {
                    call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
                    return@delete
                }

                var hasAccess = false
                var oldPhotoUrl: String? = null
                var sharedRoomIds = emptyList<String>()

                dbQuery {
                    val taskEntity = TaskEntity.findById(taskId) ?: return@dbQuery
                    sharedRoomIds = TaskSharedRoomsTable.selectAll()
                        .where { TaskSharedRoomsTable.taskId eq taskId }
                        .map { it[TaskSharedRoomsTable.roomId] }

                    val isOwner = taskEntity.creator.id.value == userId
                    val isRoomMember = if (sharedRoomIds.isNotEmpty()) {
                        PlanRoomMembersTable.selectAll().where {
                            (PlanRoomMembersTable.roomId inList sharedRoomIds) and
                            (PlanRoomMembersTable.userId eq userId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                        }.count() > 0
                    } else false

                    hasAccess = isOwner || isRoomMember
                    if (!hasAccess) return@dbQuery

                    val existingEventDetails = taskEntity.specificDetails?.let { raw ->
                        try {
                            Json.decodeFromString<ItemDetails>(raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) as? ItemDetails.Event
                        } catch (_: Exception) {
                            null
                        }
                    } ?: return@dbQuery

                    oldPhotoUrl = existingEventDetails.photoUrl
                    val clearedDetails: ItemDetails = existingEventDetails.copy(
                        photoUrl = null,
                        photoUploadedByUserId = null,
                        photoUploadedByName = null,
                        photoUploadedAt = null
                    )
                    taskEntity.specificDetails = Json.encodeToString(clearedDetails)
                }

                if (!hasAccess) {
                    call.respond(HttpStatusCode.Forbidden, "Not owner or room member")
                    return@delete
                }

                if (!oldPhotoUrl.isNullOrBlank()) {
                    routeScope.launch {
                        CloudinaryService.deleteImageByUrl(oldPhotoUrl!!)
                    }
                }

                sharedRoomIds.forEach { roomId ->
                    routeScope.launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }
                }

                call.respond(HttpStatusCode.OK, "Event photo deleted")
            }

            // Join Task via DeepLink (e.g. from WhatsApp)
            post("/{id}/join") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val taskId = call.parameters["id"]
                val roomId = call.request.queryParameters["roomId"]
                
                if (userId == null || taskId == null || roomId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@post
                }

                var success = false
                var creatorId: Int? = null
                var taskTitle = ""
                var isPastEvent = false
                
                dbQuery {
                    // 1. Check if user is an accepted member of the room
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                        (PlanRoomMembersTable.userId eq userId) and
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0

                    if (!isMember) { // odaya üye değilse birşey yapma
                        return@dbQuery
                    }

                    // 2. Check if the task is shared in this room
                    val taskInRoom = TaskSharedRoomsTable.selectAll().where {
                        (TaskSharedRoomsTable.taskId eq taskId) and
                        (TaskSharedRoomsTable.roomId eq roomId)
                    }.count() > 0

                    if (!taskInRoom) { // paylaşılan task bu odada değilse birşey yapma
                        return@dbQuery
                    }

                    //Eğer paylaşılan odada o kullanıcı var o eventi o kullanıcıyıda ekle
                    // 3. Add to participants if not already added
                    val alreadyParticipant = TaskParticipantsTable.selectAll().where {
                        (TaskParticipantsTable.taskId eq taskId) and
                        (TaskParticipantsTable.userId eq userId)
                    }.count() > 0

                    if (!alreadyParticipant) {
                        TaskParticipantsTable.insert {
                            it[TaskParticipantsTable.taskId] = taskId
                            it[TaskParticipantsTable.userId] = userId
                            it[status] = "ACCEPTED"
                        }
                    }

                    val taskEntity = TaskEntity.findById(taskId)
                    if (taskEntity != null) {
                        creatorId = taskEntity.creator.id.value
                        taskTitle = taskEntity.title
                        val currentTimeMs = System.currentTimeMillis()
                        isPastEvent = ((taskEntity.endTime ?: taskEntity.startTime) <= currentTimeMs) || (taskEntity.startTime <= currentTimeMs)
                    }
                    success = true
                }

                if (success) {
                    // Send push notification to the creator (only if event has not passed)
                    if (creatorId != null && creatorId != userId && !isPastEvent) {
                        val joinerName = transaction {
                            UsersTable.selectAll().where { UsersTable.id eq userId }.firstOrNull()?.get(UsersTable.name) ?: "Birisi"
                        }
                        routeScope.launch {
                            com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                                userId = creatorId,
                                title = "Yeni Katılımcı",
                                body = "$joinerName '${taskTitle}' etkinliğine katıldı.",
                                data = mapOf(
                                    "type" to "event_assignment",
                                    "taskId" to taskId,
                                    "deepLink" to "planora://share/event?eventId=$taskId"
                                )
                            )
                        }
                    }
                    
                    routeScope.launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }

                    call.respond(HttpStatusCode.OK, "Joined successfully")
                } else {
                    call.respond(HttpStatusCode.Forbidden, "Invalid permissions or task not found")
                }
            }

            // 2. Kişinin kendi görevlerini VE odalar aracılığıyla paylaşılan görevleri getirme
            get {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@get
                }

                // Optional time filters for weekly/monthly queries
                val fromTime = call.request.queryParameters["from"]?.toLongOrNull()
                val toTime = call.request.queryParameters["to"]?.toLongOrNull()

                val tasks = dbQuery {
                    // 1. Kullanıcının kendi oluşturduğu görevler
                    val ownTaskIds = TasksTable.selectAll()
                        .where { TasksTable.creatorId eq userId }
                        .map { it[TasksTable.id].value }
                        .toSet()

                    // 2. Kullanıcının katılımcı olduğu görevler
                    val participantTaskIds = TaskParticipantsTable.selectAll()
                        .where { TaskParticipantsTable.userId eq userId }
                        .map { it[TaskParticipantsTable.taskId] }
                        .toSet()

                    // 3. Kullanıcının üye olduğu odalar aracılığıyla paylaşılan görevler
                    val memberRoomIds = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.userId eq userId) and
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.map { it[PlanRoomMembersTable.roomId] }

                    val sharedViaRoomTaskIds = if (memberRoomIds.isNotEmpty()) {
                        TaskSharedRoomsTable.selectAll()
                            .where { TaskSharedRoomsTable.roomId inList memberRoomIds }
                            .map { it[TaskSharedRoomsTable.taskId] }
                            .toSet()
                    } else {
                        emptySet()
                    }

                    // Tüm benzersiz görev ID'leri
                    val allTaskIds = (ownTaskIds + participantTaskIds + sharedViaRoomTaskIds).toList()

                    if (allTaskIds.isEmpty()) {
                        return@dbQuery emptyList<TaskDto>()
                    }

                    val query = TasksTable.selectAll().where { TasksTable.id inList allTaskIds }
                    val entities = TaskEntity.wrapRows(query).toList()
                    
                    // In-memory filter for time (can also be done in DB query)
                    val filteredEntities = entities.filter {
                        if (it.type == com.yusufteker.planora.shared.api.TaskType.FOLDER) return@filter true
                        
                        var include = true
                        if (fromTime != null) {
                            include = include && (it.startTime >= fromTime)
                        }
                        if (toTime != null) {
                            include = include && (it.startTime <= toTime)
                        }
                        include
                    }

                    filteredEntities.map { entity ->
                        // If it's shared, fetch the room IDs
                        val roomIds = if (entity.visibility == TaskVisibility.ROOM_SHARED) {
                            TaskSharedRoomsTable.selectAll()
                                .where { TaskSharedRoomsTable.taskId eq entity.id.value }
                                .map { it[TaskSharedRoomsTable.roomId] }
                        } else {
                            emptyList()
                        }
                        
                        val participantsList = (TaskParticipantsTable innerJoin com.yusufteker.planora.server.database.tables.UsersTable).selectAll()
                            .where { TaskParticipantsTable.taskId eq entity.id.value }
                            .map { 
                                com.yusufteker.planora.shared.api.TaskParticipantDto(
                                    userId = it[TaskParticipantsTable.userId],
                                    name = it[com.yusufteker.planora.server.database.tables.UsersTable.name],
                                    avatarId = it[com.yusufteker.planora.server.database.tables.UsersTable.avatarId],
                                    profileImageUrl = it[com.yusufteker.planora.server.database.tables.UsersTable.profileImageUrl]
                                ) 
                            }

                        val taskCreatorId = try {
                            entity.readValues[com.yusufteker.planora.server.database.tables.TasksTable.creatorId].value
                        } catch (e: Exception) {
                            try { entity.creator.id.value } catch (e2: Exception) { 0 }
                        }

                        TaskDto(
                            id = entity.id.value,
                            creatorId = taskCreatorId,
                            title = entity.title,
                            description = entity.description,
                            startTime = entity.startTime,
                            endTime = entity.endTime,
                            type = entity.type,
                            status = entity.status,
                            visibility = entity.visibility,
                            sharedRoomIds = roomIds,
                            isRecurring = entity.isRecurring,
                            recurrenceRule = entity.recurrenceRule,
                            isFlexible = entity.isFlexible,
                            isOptional = entity.isOptional,
                            isPostponable = entity.isPostponable,
                            isAllDay = entity.isAllDay,
                            aiMetadata = entity.aiMetadata?.let { try { Json.decodeFromString(it) } catch(e: Exception) { null } },
                            reminders = TaskParticipantsTable.selectAll()
                                .where { (TaskParticipantsTable.taskId eq entity.id.value) and (TaskParticipantsTable.userId eq userId) }
                                .firstOrNull()?.get(TaskParticipantsTable.reminders)?.let { 
                                    try { kotlinx.serialization.json.Json.decodeFromString<List<Int>>(it) } catch(e: Exception) { emptyList() } 
                                } ?: entity.reminders?.let { try { kotlinx.serialization.json.Json.decodeFromString<List<Int>>(it) } catch(e: Exception) { emptyList() } } ?: emptyList(),
                            specificDetails = entity.specificDetails?.let { try { Json.decodeFromString(it.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) } catch(e: Exception) { null } },
                            tags = entity.tags?.let { try { Json.decodeFromString(it) } catch(e: Exception) { emptyList() } } ?: emptyList(),
                            color = entity.color,
                            parentId = entity.parentId,
                            participants = participantsList
                        )
                    }
                }

                call.respond(HttpStatusCode.OK, tasks)
            }
        }

        // 3. Belirli bir Plan Odasındaki TÜM üyelerin o odada paylaşılmış görevleri
        get("/rooms/{roomId}/tasks") {
            val principal = call.principal<JWTPrincipal>()
            val userId = principal?.payload?.getClaim("userId")?.asInt()
            val roomId = call.parameters["roomId"]
            
            if (userId == null || roomId == null) {
                call.respond(HttpStatusCode.BadRequest, "Invalid request")
                return@get
            }

            val fromTime = call.request.queryParameters["from"]?.toLongOrNull()
            val toTime = call.request.queryParameters["to"]?.toLongOrNull()

            try {
                val tasks = dbQuery {
                    // Check if current user is an accepted member of this room
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                        (PlanRoomMembersTable.userId eq userId) and
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0

                    if (!isMember) {
                        return@dbQuery null
                    }

                    // Find all tasks that are shared in this room
                    val sharedTaskIds = TaskSharedRoomsTable.selectAll()
                        .where { TaskSharedRoomsTable.roomId eq roomId }
                        .map { it[TaskSharedRoomsTable.taskId] }

                    if (sharedTaskIds.isEmpty()) {
                        return@dbQuery emptyList<TaskDto>()
                    }

                    // Fetch those tasks
                    val query = TasksTable.selectAll().where { TasksTable.id inList sharedTaskIds }
                    val entities = TaskEntity.wrapRows(query).toList()

                    val filteredEntities = entities.filter {
                        if (it.type == com.yusufteker.planora.shared.api.TaskType.FOLDER) return@filter true
                        
                        var include = true
                        if (fromTime != null) {
                            include = include && (it.startTime >= fromTime)
                        }
                        if (toTime != null) {
                            include = include && (it.startTime <= toTime)
                        }
                        include
                    }

                    filteredEntities.map { entity ->
                        val roomIds = TaskSharedRoomsTable.selectAll()
                            .where { TaskSharedRoomsTable.taskId eq entity.id.value }
                            .map { it[TaskSharedRoomsTable.roomId] }

                        val participantsList = (TaskParticipantsTable innerJoin com.yusufteker.planora.server.database.tables.UsersTable).selectAll()
                            .where { TaskParticipantsTable.taskId eq entity.id.value }
                            .map { 
                                com.yusufteker.planora.shared.api.TaskParticipantDto(
                                    userId = it[TaskParticipantsTable.userId],
                                    name = it[com.yusufteker.planora.server.database.tables.UsersTable.name],
                                    avatarId = it[com.yusufteker.planora.server.database.tables.UsersTable.avatarId],
                                    profileImageUrl = it[com.yusufteker.planora.server.database.tables.UsersTable.profileImageUrl]
                                ) 
                            }

                        val taskCreatorId = try {
                            entity.readValues[com.yusufteker.planora.server.database.tables.TasksTable.creatorId].value
                        } catch (e: Exception) {
                            try { entity.creator.id.value } catch (e2: Exception) { 0 }
                        }

                        TaskDto(
                            id = entity.id.value,
                            creatorId = taskCreatorId,
                            title = entity.title,
                            description = entity.description,
                            startTime = entity.startTime,
                            endTime = entity.endTime,
                            type = entity.type,
                            status = entity.status,
                            visibility = entity.visibility,
                            sharedRoomIds = roomIds,
                            isRecurring = entity.isRecurring,
                            recurrenceRule = entity.recurrenceRule,
                            isFlexible = entity.isFlexible,
                            isOptional = entity.isOptional,
                            isPostponable = entity.isPostponable,
                            isAllDay = entity.isAllDay,
                            aiMetadata = entity.aiMetadata?.let { try { Json.decodeFromString(it) } catch(e: Exception) { null } },
                            reminders = TaskParticipantsTable.selectAll()
                                .where { (TaskParticipantsTable.taskId eq entity.id.value) and (TaskParticipantsTable.userId eq userId) }
                                .firstOrNull()?.get(TaskParticipantsTable.reminders)?.let { 
                                    try { kotlinx.serialization.json.Json.decodeFromString<List<Int>>(it) } catch(e: Exception) { emptyList() } 
                                } ?: entity.reminders?.let { try { kotlinx.serialization.json.Json.decodeFromString<List<Int>>(it) } catch(e: Exception) { emptyList() } } ?: emptyList(),
                            specificDetails = entity.specificDetails?.let { try { Json.decodeFromString(it.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) } catch(e: Exception) { null } },
                            tags = entity.tags?.let { try { Json.decodeFromString(it) } catch(e: Exception) { emptyList() } } ?: emptyList(),
                            color = entity.color,
                            parentId = entity.parentId,
                            participants = participantsList
                        )
                    }
                }

                if (tasks != null) {
                    call.respond(HttpStatusCode.OK, tasks)
                } else {
                    // Respond with an empty list instead of 403 to prevent client deserialization crashes
                    // if the client doesn't handle 403 properly.
                    call.respond(HttpStatusCode.OK, emptyList<TaskDto>())
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // Return an empty list on failure so the client doesn't crash trying to parse HTML
                call.respond(HttpStatusCode.OK, emptyList<TaskDto>())
            }
        }
    }
}

private fun TaskEntity.updateFromRequest(request: CreateTaskRequest, userId: Int): List<Int> {
    this.title = request.title
    this.description = request.description
    this.startTime = request.startTime
    this.endTime = request.endTime
    this.type = request.type
    this.status = request.status
    this.visibility = request.visibility
    this.isRecurring = request.isRecurring
    this.recurrenceRule = request.recurrenceRule
    this.isFlexible = request.isFlexible
    this.isOptional = request.isOptional
    this.isPostponable = request.isPostponable
    this.isAllDay = request.isAllDay
    this.aiMetadata = request.aiMetadata?.let { Json.encodeToString(it) }
    this.reminders = if (request.reminders.isNotEmpty()) Json.encodeToString(request.reminders) else null
    val incomingEventDetails = request.specificDetails as? ItemDetails.Event
    val mergedSpecificDetails = if (incomingEventDetails != null && incomingEventDetails.photoUrl == null) {
        val existingEventDetails = this.specificDetails?.let { raw ->
            try {
                Json.decodeFromString<ItemDetails>(raw.replace("com.yusufteker.pulse.", "com.yusufteker.planora.")) as? ItemDetails.Event
            } catch (_: Exception) {
                null
            }
        }
        if (existingEventDetails?.photoUrl != null) {
            incomingEventDetails.copy(
                photoUrl = existingEventDetails.photoUrl,
                photoUploadedByUserId = existingEventDetails.photoUploadedByUserId,
                photoUploadedByName = existingEventDetails.photoUploadedByName,
                photoUploadedAt = existingEventDetails.photoUploadedAt
            )
        } else {
            incomingEventDetails
        }
    } else {
        request.specificDetails
    }
    this.specificDetails = mergedSpecificDetails?.let { Json.encodeToString<ItemDetails>(it) }
    this.tags = if (request.tags.isNotEmpty()) Json.encodeToString(request.tags) else null
    this.color = request.color
    this.parentId = request.parentId

    val taskIdVal = this.id.value

    // Update shared rooms
    TaskSharedRoomsTable.deleteWhere { TaskSharedRoomsTable.taskId eq taskIdVal }
    request.sharedRoomIds.forEach { roomIdToInsert ->
        TaskSharedRoomsTable.insert {
            it[TaskSharedRoomsTable.taskId] = taskIdVal
            it[roomId] = roomIdToInsert
        }
    }

    // Update participants safely
    val existingParticipantIds = TaskParticipantsTable.selectAll()
        .where { TaskParticipantsTable.taskId eq taskIdVal }
        .map { it[TaskParticipantsTable.userId] }
    
    val requestedParticipantIds = request.participants.keys
    val toRemove = existingParticipantIds - requestedParticipantIds
    val toAdd = requestedParticipantIds - existingParticipantIds

    if (toRemove.isNotEmpty()) {
        TaskParticipantsTable.deleteWhere { 
            (TaskParticipantsTable.taskId eq taskIdVal) and (TaskParticipantsTable.userId inList toRemove) 
        }
    }

    toAdd.forEach { pId ->
        TaskParticipantsTable.insert {
            it[TaskParticipantsTable.taskId] = taskIdVal
            it[TaskParticipantsTable.userId] = pId
            it[TaskParticipantsTable.status] = "ACCEPTED"
            it[TaskParticipantsTable.reminders] = if (request.reminders.isNotEmpty()) kotlinx.serialization.json.Json.encodeToString(request.reminders) else null
        }
    }

    // Update reminders for the current user if they are a participant
    if (requestedParticipantIds.contains(userId)) {
        TaskParticipantsTable.update({ (TaskParticipantsTable.taskId eq taskIdVal) and (TaskParticipantsTable.userId eq userId) }) {
            it[TaskParticipantsTable.reminders] = if (request.reminders.isNotEmpty()) kotlinx.serialization.json.Json.encodeToString(request.reminders) else null
        }
    }

    return toAdd.toList()
}
