package com.yusufteker.planora.server.routes

import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.PlanRoomEntity
import com.yusufteker.planora.server.database.tables.PlanRoomMembersTable
import com.yusufteker.planora.server.database.tables.PlanRoomsTable
import com.yusufteker.planora.server.database.tables.RoomFinanceGoalEntity
import com.yusufteker.planora.server.database.tables.RoomFinanceGoalsTable
import com.yusufteker.planora.server.database.tables.RoomFinanceItemEntity
import com.yusufteker.planora.server.database.tables.RoomFinanceItemsTable
import com.yusufteker.planora.server.database.tables.UserEntity
import com.yusufteker.planora.server.database.tables.isPremiumActive
import com.yusufteker.planora.server.database.tables.TaskSharedRoomsTable
import com.yusufteker.planora.server.database.tables.TaskEntity
import com.yusufteker.planora.server.util.respondError
import com.yusufteker.planora.shared.api.ApiErrorCode
import com.yusufteker.planora.shared.api.CreatePlanRoomRequest
import com.yusufteker.planora.shared.api.CreateRoomFinanceGoalRequest
import com.yusufteker.planora.shared.api.CreateRoomFinanceItemRequest
import com.yusufteker.planora.shared.api.FinanceValuationResponse
import com.yusufteker.planora.shared.api.InviteUserRequest
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.PlanRoomMemberDto
import com.yusufteker.planora.shared.api.RespondToInviteRequest
import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.RoomMemberRole
import com.yusufteker.planora.shared.api.RoomMemberStatus
import com.yusufteker.planora.shared.api.UpdateRoomFinanceGoalRequest
import com.yusufteker.planora.shared.api.UpdateRoomFinanceItemRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.request.receiveNullable
import io.ktor.server.response.respond
import com.yusufteker.planora.shared.validation.validate
import com.yusufteker.planora.shared.validation.sanitize
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.delete
import io.ktor.server.routing.route
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.select
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import io.ktor.server.request.receiveMultipart
import io.ktor.http.content.PartData
import io.ktor.http.content.streamProvider
import io.ktor.http.content.forEachPart
import com.yusufteker.planora.server.service.CloudinaryService
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

fun Route.planRoomRoutes() {
    authenticate("auth-jwt") {
        route("/rooms") {

            // 1. Kullanıcının dahil olduğu odaları listeleme
            get {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@get
                }

                val rooms = dbQuery {

                    // =========================================================================
                    // ADIM 1: KULLANICININ İÇİNDE OLDUĞU VE DAVETİNİ KABUL ETTİĞİ ODALARI BUL
                    // =========================================================================
                    // PlanRoomMembersTable, hangi kullanıcının hangi odada olduğunu tutan bir tablodur.
                    val acceptedRoomIds = PlanRoomMembersTable.selectAll().where {

                        // İstek atan kullanıcının ID'sini arıyoruz (Kullanıcı bu odada var mı?)
                        (PlanRoomMembersTable.userId eq userId) and

                                // Ve bu odadaki durumu 'ACCEPTED' (Kabul Edilmiş) mi?
                                // (Çünkü kullanıcı daveti reddetmiş veya bekletiyor olabilir, sadece aktif katıldığı odaları istiyoruz)
                                (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)

                    }.map { it[PlanRoomMembersTable.roomId] } // Bulunan sonuçlardan sadece "Oda Numaralarını (ID)" alıp bir liste yapıyoruz.

                    // =========================================================================
                    // ADIM 2: EĞER HİÇ ODA YOKSA İŞLEMİ BİTİR
                    // =========================================================================
                    // Eğer kullanıcının kabul ettiği hiçbir oda yoksa, veritabanını daha fazla yormaya gerek yok.
                    // Hemen boş bir liste döndürüp işlemi bitiriyoruz.
                    if (acceptedRoomIds.isEmpty()) {
                        return@dbQuery emptyList<PlanRoomDto>()
                    }

                    // =========================================================================
                    // ADIM 3: BULUNAN ODALARDAKİ "TÜM ÜYELERİ" TEK SEFERDE ÇEK
                    // =========================================================================
                    // Elimizde kullanıcının dahil olduğu odaların ID'leri var (Örn: Oda 1, Oda 3).
                    // Şimdi bu odalarda bulunan HERKESİ (sadece bizi değil, odadaki diğer insanları da) tek bir sorguyla çekiyoruz.
                    // Bunu yapmamızın sebebi: Her oda için ayrı ayrı sorgu atmak veritabanını çok yorar (Buna N+1 problemi denir).
                    val allMembers = PlanRoomMembersTable.selectAll().where { // Tüm üyelerin durumlarını çekiyoruz
                        PlanRoomMembersTable.roomId inList acceptedRoomIds // Sadece kullanıcının dahil olduğu odalara ait üyeleri çekiyoruz
                    }.toList()

                    // =========================================================================
                    // ADIM 4: ODALARI VE ÜYELERİNİ BİRLEŞTİRİP SONUÇ LİSTESİ OLUŞTUR
                    // =========================================================================
                    // Elimizdeki her bir oda ID'si için sırayla şu işlemleri yapıyoruz:
                    acceptedRoomIds.mapNotNull { roomId ->

                        // 4.1: Odanın temel bilgilerini (adı, ne zaman kurulduğu vs.) veritabanından çekiyoruz.
                        // Eğer oda silinmişse veya bulunamazsa 'null' dönerek bu odayı atlıyoruz (return@mapNotNull null).
                        val roomEntity = PlanRoomEntity.findById(roomId) ?: return@mapNotNull null

                        // 4.2: Adım 3'te çektiğimiz torba halindeki "tüm üyeler" listesinden,
                        // sadece "şu an işlem yaptığımız odaya (roomId) ait olanları" filtreleyip ayıklıyoruz.
                        // Ayıkladığımız verileri (satırları), mobil uygulamanın anlayabileceği veri paketine (PlanRoomMemberDto) çeviriyoruz.
                        val roomMembers = allMembers.filter { 
                            it[PlanRoomMembersTable.roomId] == roomId && 
                            it[PlanRoomMembersTable.status] != RoomMemberStatus.DECLINED 
                        }.map { memberRow ->
                            PlanRoomMemberDto(
                                roomId = memberRow[PlanRoomMembersTable.roomId],
                                userId = memberRow[PlanRoomMembersTable.userId],
                                status = memberRow[PlanRoomMembersTable.status],
                                role = memberRow[PlanRoomMembersTable.role],
                                joinedAt = memberRow[PlanRoomMembersTable.joinedAt]
                            )
                        }

                        // 4.3: Odanın temel bilgileri (roomEntity) ile o odanın ayıklanmış üyelerini (roomMembers)
                        // tek bir ana pakette (PlanRoomDto) birleştiriyoruz. Frontend'e gidecek olan asıl liste bu paketlerden oluşuyor.
                        val creatorId = try {
                            roomEntity.readValues[PlanRoomsTable.creatorId].value
                        } catch (e: Exception) {
                            try { roomEntity.creator.id.value } catch (e2: Exception) { 0 }
                        }

                        PlanRoomDto(
                            id = roomId,
                            name = roomEntity.name,
                            creatorId = creatorId,
                            createdAt = roomEntity.createdAt,
                            imageUrl = roomEntity.imageUrl,
                            members = roomMembers
                        )
                    }
                }


                call.respond(HttpStatusCode.OK, rooms)
            }

            // 2. Oda oluşturma
            post {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }

                val request = call.receive<CreatePlanRoomRequest>().sanitize()
                request.validate()

                val roomId = UUID.randomUUID().toString()

                val newRoom = dbQuery {
                    val user = UserEntity.findById(userId) ?: return@dbQuery null

                    // Create the PlanRoom
                    val room = PlanRoomEntity.new(roomId) {
                        this.name = request.name
                        this.creator = user
                        this.createdAt = Instant.now().toEpochMilli()
                    }
                    
                    // Flush it so it's inserted into the DB before we insert related records in PlanRoomMembersTable
                    room.flush()

                    // Add the creator as an ACCEPTED ADMIN member
                    PlanRoomMembersTable.insert {
                        it[PlanRoomMembersTable.roomId] = roomId
                        it[PlanRoomMembersTable.userId] = userId
                        it[status] = RoomMemberStatus.ACCEPTED
                        it[role] = RoomMemberRole.ADMIN
                        it[joinedAt] = Instant.now().toEpochMilli()
                    }

                    PlanRoomDto(
                        id = room.id.value,
                        name = room.name,
                        creatorId = user.id.value,
                        createdAt = room.createdAt,
                        imageUrl = room.imageUrl,
                        members = listOf(
                            PlanRoomMemberDto(
                                roomId = roomId,
                                userId = userId,
                                status = RoomMemberStatus.ACCEPTED,
                                role = RoomMemberRole.ADMIN,
                                joinedAt = Instant.now().toEpochMilli()
                            )
                        )
                    )
                }

                if (newRoom != null) {
                    call.respond(HttpStatusCode.Created, newRoom)
                } else {
                    call.respondError(HttpStatusCode.InternalServerError, ApiErrorCode.INTERNAL_SERVER_ERROR, "Failed to create room")
                }
            }

            // 3. Oda adını değiştirme
            put("/{roomId}") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@put
                }
                
                val roomId = call.parameters["roomId"]
                if (roomId == null) {
                    call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.BAD_REQUEST, "Missing roomId")
                    return@put
                }
                
                val request = call.receive<com.yusufteker.planora.shared.api.RenamePlanRoomRequest>().sanitize()
                request.validate()
                
                val updated = dbQuery {
                    val room = PlanRoomEntity.findById(roomId) ?: return@dbQuery false
                    
                    // Sadece ADMIN (veya kurucu) yetkisi olanlar değiştirebilir
                    val memberRecord = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq userId)
                    }.singleOrNull()
                    
                    val role = memberRecord?.get(PlanRoomMembersTable.role)
                    val status = memberRecord?.get(PlanRoomMembersTable.status)
                    
                    if ((status != RoomMemberStatus.ACCEPTED || role != RoomMemberRole.ADMIN) && room.creator.id.value != userId) {
                        return@dbQuery false
                    }
                    
                    room.name = request.name
                    true
                }
                
                if (updated) {
                    call.respond(HttpStatusCode.OK)
                } else {
                    call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "Room not found or you don't have permission to edit")
                }
            }

            // 4. Odayı silme
            delete("/{roomId}") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
                    return@delete
                }
                
                val roomId = call.parameters["roomId"]
                if (roomId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Missing roomId")
                    return@delete
                }
                
                val deleted = dbQuery {
                    val room = PlanRoomEntity.findById(roomId) ?: return@dbQuery false
                    
                    // Sadece kurucu odayı silebilir
                    if (room.creator.id.value != userId) {
                        return@dbQuery false
                    }
                    
                    // Odaya bağlı görev ID'lerini bul
                    val taskIdsInRoom = TaskSharedRoomsTable.selectAll()
                        .where { TaskSharedRoomsTable.roomId eq roomId }
                        .map { it[TaskSharedRoomsTable.taskId] }
                    
                    // 1. TaskSharedRoomsTable tablosundan bu odanın kayıtlarını temizle
                    TaskSharedRoomsTable.deleteWhere { TaskSharedRoomsTable.roomId eq roomId }
                    
                    // 2. Başka odalarda kalmayan görevleri tamamen veritabanından sil
                    if (taskIdsInRoom.isNotEmpty()) {
                        taskIdsInRoom.forEach { taskId ->
                            val remainingSharedRoomsCount = TaskSharedRoomsTable.selectAll()
                                .where { TaskSharedRoomsTable.taskId eq taskId }
                                .count()
                            if (remainingSharedRoomsCount == 0L) {
                                TaskEntity.findById(taskId)?.delete()
                            }
                        }
                    }
                    
                    // 3. PlanRoomMembersTable tablosundan odadaki tüm üyeleri temizle
                    PlanRoomMembersTable.deleteWhere { PlanRoomMembersTable.roomId eq roomId }

                    // 4. Odayı sil
                    room.delete()
                    true
                }
                
                if (deleted) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }
                    call.respond(HttpStatusCode.OK)
                } else {
                    call.respond(HttpStatusCode.Forbidden, "Room not found or you don't have permission to delete")
                }
            }


            // 2. Odaya birini davet etme
            post("/{roomId}/invite") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                
                if (userId == null || roomId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@post
                }

                val request = call.receiveNullable<InviteUserRequest>()
                if (request == null) {
                    call.respond(HttpStatusCode.BadRequest, "User ID to invite is missing")
                    return@post
                }

                var pushRoomName = ""
                var pushInviterName = ""

                val success = dbQuery {
                    val room = PlanRoomEntity.findById(roomId) ?: return@dbQuery false
                    val targetUser = UserEntity.findById(request.userId) ?: return@dbQuery false
                    val inviter = UserEntity.findById(userId) ?: return@dbQuery false

                    // Check if current user is an admin of the room
                    val isAdmin = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and 
                        (PlanRoomMembersTable.userId eq userId) and 
                        (PlanRoomMembersTable.role eq RoomMemberRole.ADMIN)
                    }.count() > 0

                    if (!isAdmin) return@dbQuery false

                    // Check if target user is already an ACCEPTED member of the room
                    val isAlreadyAccepted = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and 
                        (PlanRoomMembersTable.userId eq targetUser.id.value) and
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0

                    if (isAlreadyAccepted) return@dbQuery false

                    // If user was previously PENDING or DECLINED, delete old record first before re-inviting
                    PlanRoomMembersTable.deleteWhere {
                        (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq targetUser.id.value)
                    }

                    // Insert as PENDING
                    PlanRoomMembersTable.insert {
                        it[PlanRoomMembersTable.roomId] = roomId
                        it[PlanRoomMembersTable.userId] = targetUser.id.value
                        it[status] = RoomMemberStatus.PENDING
                        it[role] = RoomMemberRole.MEMBER
                        it[joinedAt] = null
                    }
                    
                    pushRoomName = room.name
                    pushInviterName = inviter.name
                    true
                }

                if (success) {
                    if (pushRoomName.isNotBlank()) {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                                userId = request.userId,
                                title = "Yeni Plan Odası Daveti",
                                body = "$pushInviterName sizi '$pushRoomName' adlı odaya davet etti.",
                                data = mapOf("type" to "room_invite", "roomId" to roomId)
                            )
                        }
                    }
                    call.respond(HttpStatusCode.OK, "User invited successfully")
                } else {
                    call.respond(HttpStatusCode.Forbidden, "Cannot invite user. User is already an accepted member.")
                }
            }

            // 3. Kullanıcının bekleyen davetlerini listeleme
            get("/invitations") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@get
                }

                val invitations = dbQuery {
                    PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.userId eq userId) and 
                        (PlanRoomMembersTable.status eq RoomMemberStatus.PENDING)
                    }.map { row ->
                        val roomId = row[PlanRoomMembersTable.roomId]
                        val roomEntity = PlanRoomEntity.findById(roomId)
                        
                        PlanRoomDto(
                            id = roomId,
                            name = roomEntity?.name ?: "Unknown Room",
                            creatorId = roomEntity?.creator?.id?.value ?: 0,
                            createdAt = roomEntity?.createdAt ?: 0L,
                            imageUrl = roomEntity?.imageUrl,
                            members = PlanRoomMembersTable.selectAll().where {
                                PlanRoomMembersTable.roomId eq roomId
                            }.map { memberRow ->
                                PlanRoomMemberDto(
                                    roomId = memberRow[PlanRoomMembersTable.roomId],
                                    userId = memberRow[PlanRoomMembersTable.userId],
                                    status = memberRow[PlanRoomMembersTable.status],
                                    role = memberRow[PlanRoomMembersTable.role],
                                    joinedAt = memberRow[PlanRoomMembersTable.joinedAt]
                                )
                            }
                        )
                    }
                }

                call.respond(HttpStatusCode.OK, invitations)
            }

            // 4. Daveti kabul etme veya reddetme
            post("/{roomId}/invitations/respond") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                
                if (userId == null || roomId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@post
                }

                val request = call.receiveNullable<RespondToInviteRequest>()
                if (request == null) {
                    call.respond(HttpStatusCode.BadRequest, "Accept/Decline status missing")
                    return@post
                }

                var pushCreatorId: Int? = null
                var pushRoomName: String = ""
                var pushUserName: String = ""

                val success = dbQuery {
                    val pendingInvite = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and 
                        (PlanRoomMembersTable.userId eq userId) and 
                        (PlanRoomMembersTable.status eq RoomMemberStatus.PENDING)
                    }.count() > 0

                    if (!pendingInvite) return@dbQuery false

                    val room = PlanRoomEntity.findById(roomId)
                    val respondingUser = UserEntity.findById(userId)
                    if (room != null && respondingUser != null) {
                        pushCreatorId = room.creator.id.value
                        pushRoomName = room.name
                        pushUserName = respondingUser.name
                    }

                    if (request.accept) {
                        PlanRoomMembersTable.update({
                            (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq userId)
                        }) {
                            it[status] = RoomMemberStatus.ACCEPTED
                            it[joinedAt] = Instant.now().toEpochMilli()
                        }
                    } else {
                        PlanRoomMembersTable.deleteWhere {
                            (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq userId)
                        }
                    }
                    true
                }

                if (success) {
                    if (pushCreatorId != null && pushCreatorId != userId) {
                        val isAccepted = request.accept
                        com.yusufteker.planora.server.service.FcmService.sendPushToUser(
                            userId = pushCreatorId,
                            title = if (isAccepted) "Oda Daveti Kabul Edildi" else "Oda Daveti Reddedildi",
                            body = if (isAccepted) "$pushUserName, '$pushRoomName' oda davetini kabul etti." else "$pushUserName, '$pushRoomName' oda davetini reddetti.",
                            data = mapOf("type" to "room_invite_response", "roomId" to roomId)
                        )
                    }
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }
                    call.respond(HttpStatusCode.OK, "Invitation responded successfully")
                } else {
                    call.respond(HttpStatusCode.BadRequest, "Invitation not found or already responded")
                }
            }

            // 5. Odadan ayrılma (Leave room)
            post("/{roomId}/leave") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                
                if (userId == null || roomId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid request")
                    return@post
                }

                val success = dbQuery {
                    val room = PlanRoomEntity.findById(roomId) ?: return@dbQuery false
                    // Odayı oluşturan kişi odadan ayrılamaz (odayı silmelidir)
                    if (room.creator.id.value == userId) {
                        return@dbQuery false
                    }

                    val deletedCount = PlanRoomMembersTable.deleteWhere {
                        (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq userId)
                    }
                    deletedCount > 0
                }

                if (success) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = userId)
                    }
                    call.respond(HttpStatusCode.OK, "Left room successfully")
                } else {
                    call.respond(HttpStatusCode.BadRequest, "Cannot leave room (creator or not a member)")
                }
            }

            // 6. Odadan üye çıkarma (Sadece kurucu/admin)
            delete("/{roomId}/members/{targetUserId}") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val targetUserId = call.parameters["targetUserId"]?.toIntOrNull()

                if (currentUserId == null || roomId == null || targetUserId == null) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid parameters")
                    return@delete
                }

                val result = dbQuery {
                    val room = PlanRoomEntity.findById(roomId) ?: return@dbQuery "ROOM_NOT_FOUND"

                    // Sadece odanın kurucusu veya ADMIN yetkisi olanlar üye çıkarabilir
                    val isCreator = room.creator.id.value == currentUserId
                    val callerMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq currentUserId)
                    }.singleOrNull()

                    val isAdmin = callerMember?.get(PlanRoomMembersTable.role) == RoomMemberRole.ADMIN &&
                                  callerMember.get(PlanRoomMembersTable.status) == RoomMemberStatus.ACCEPTED

                    if (!isCreator && !isAdmin) {
                        return@dbQuery "FORBIDDEN"
                    }

                    // Odayı kuran kişi odadan çıkarılamaz
                    if (targetUserId == room.creator.id.value) {
                        return@dbQuery "CANNOT_REMOVE_CREATOR"
                    }

                    val deletedCount = PlanRoomMembersTable.deleteWhere {
                        (PlanRoomMembersTable.roomId eq roomId) and (PlanRoomMembersTable.userId eq targetUserId)
                    }

                    if (deletedCount > 0) "SUCCESS" else "MEMBER_NOT_FOUND"
                }

                if (result == "SUCCESS") {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                    }
                }

                when (result) {
                    "SUCCESS" -> call.respond(HttpStatusCode.OK, "Member removed successfully")
                    "FORBIDDEN" -> call.respond(HttpStatusCode.Forbidden, "You do not have permission to remove members")
                    "CANNOT_REMOVE_CREATOR" -> call.respond(HttpStatusCode.BadRequest, "Cannot remove the room creator")
                    "ROOM_NOT_FOUND" -> call.respond(HttpStatusCode.NotFound, "Room not found")
                    else -> call.respond(HttpStatusCode.NotFound, "Member not found in room")
                }
            }

            // 7. Oda resmi yükleme / değiştirme (Cloudinary) - Herhangi bir üye yapabilir
            post("/{roomId}/image") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId == null) {
                    call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
                    return@post
                }

                // Kullanıcının odada aktif üye olduğunu kontrol et
                val isMember = dbQuery {
                    PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and 
                        (PlanRoomMembersTable.userId eq currentUserId) and 
                        (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                }

                if (!isMember) {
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

                var oldImageUrl: String? = null
                dbQuery {
                    val room = PlanRoomEntity.findById(roomId)
                    oldImageUrl = room?.imageUrl
                }

                val secureUrl = try {
                    CloudinaryService.uploadRoomImage(imageBytes!!, roomId)
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.InternalServerError, "Failed to upload room image: ${e.message}")
                    return@post
                }

                // Eski resim varsa Cloudinary'den sil
                if (!oldImageUrl.isNullOrBlank()) {
                    CloudinaryService.deleteImageByUrl(oldImageUrl!!)
                }

                dbQuery {
                    val room = PlanRoomEntity.findById(roomId)
                    room?.imageUrl = secureUrl
                }

                call.respond(HttpStatusCode.OK, mapOf("imageUrl" to secureUrl))
            }

            // =========================================================================
            // 8. ORTAK FİNANS / BİRİKİM (ROOM FINANCE - PREMIUM)
            // =========================================================================

            // 8.0 Odadaki ortak finans amaç / hedeflerini listeleme
            get("/{roomId}/finance/goals") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@get
                }

                val accessResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, List<RoomFinanceGoalDto>>("UNAUTHORIZED", emptyList())
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, List<RoomFinanceGoalDto>>("PREMIUM_REQUIRED", emptyList())
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, List<RoomFinanceGoalDto>>("FORBIDDEN", emptyList())
                    }

                    val goals = RoomFinanceGoalEntity.find {
                        RoomFinanceGoalsTable.roomId eq roomId
                    }.sortedBy { it.createdAt }.map { entity ->
                        RoomFinanceGoalDto(
                            id = entity.id.value,
                            roomId = entity.roomId,
                            name = entity.name,
                            targetAmount = entity.targetAmount,
                            currency = entity.currency,
                            imageUrl = entity.imageUrl,
                            createdBy = entity.createdBy,
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = true
                        )
                    }
                    Pair("OK", goals)
                }

                when (accessResult.first) {
                    "OK" -> call.respond(HttpStatusCode.OK, accessResult.second)
                    "PREMIUM_REQUIRED" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                    "FORBIDDEN" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.0.1 Odaya yeni ortak finans amacı / hedefi ekleme
            post("/{roomId}/finance/goals") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }

                val request = call.receive<CreateRoomFinanceGoalRequest>()
                val cleanName = request.name.trim().take(100)
                val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }.take(10)
                val rawTarget = request.targetAmount
                val cleanTarget = rawTarget?.takeIf { it > 0.0 }

                if (cleanName.isBlank() || (rawTarget != null && rawTarget < 0.0)) {
                    call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.VALIDATION_ERROR, "Goal name is required and target must be non-negative")
                    return@post
                }

                val now = Instant.now().toEpochMilli()
                val goalId = UUID.randomUUID().toString()

                val createResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, RoomFinanceGoalDto?>("UNAUTHORIZED", null)
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, RoomFinanceGoalDto?>("PREMIUM_REQUIRED", null)
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, RoomFinanceGoalDto?>("FORBIDDEN", null)
                    }

                    RoomFinanceGoalsTable.insert {
                        it[id] = goalId
                        it[RoomFinanceGoalsTable.roomId] = roomId
                        it[name] = cleanName
                        it[targetAmount] = cleanTarget
                        it[currency] = cleanCurrency
                        it[createdBy] = currentUserId
                        it[createdAt] = now
                        it[updatedAt] = now
                    }

                    Pair(
                        "OK",
                        RoomFinanceGoalDto(
                            id = goalId,
                            roomId = roomId,
                            name = cleanName,
                            targetAmount = cleanTarget,
                            currency = cleanCurrency,
                            createdBy = currentUserId,
                            createdAt = now,
                            updatedAt = now,
                            isSynced = true
                        )
                    )
                }

                when (createResult.first) {
                    "OK" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                        }
                        call.respond(HttpStatusCode.Created, createResult.second!!)
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                    "FORBIDDEN" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.0.2 Odadaki ortak finans amacını / hedefini güncelleme
            put("/{roomId}/finance/goals/{goalId}") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val goalId = call.parameters["goalId"]

                if (currentUserId == null || roomId.isNullOrBlank() || goalId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@put
                }

                val request = call.receive<UpdateRoomFinanceGoalRequest>()
                val cleanName = request.name.trim().take(100)
                val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }.take(10)
                val rawTarget = request.targetAmount
                val cleanTarget = rawTarget?.takeIf { it > 0.0 }

                if (cleanName.isBlank() || (rawTarget != null && rawTarget < 0.0)) {
                    call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.VALIDATION_ERROR, "Goal name is required and target must be non-negative")
                    return@put
                }

                val now = Instant.now().toEpochMilli()

                val updateResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, RoomFinanceGoalDto?>("UNAUTHORIZED", null)
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, RoomFinanceGoalDto?>("PREMIUM_REQUIRED", null)
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, RoomFinanceGoalDto?>("FORBIDDEN", null)
                    }

                    val entity = RoomFinanceGoalEntity.findById(goalId)
                    if (entity == null || entity.roomId != roomId) {
                        return@dbQuery Pair<String, RoomFinanceGoalDto?>("NOT_FOUND", null)
                    }

                    val oldName = entity.name
                    entity.name = cleanName
                    entity.targetAmount = cleanTarget
                    entity.currency = cleanCurrency
                    entity.updatedAt = now

                    // Keep existing finance items aligned if the purpose was renamed
                    if (oldName != cleanName) {
                        RoomFinanceItemsTable.update({
                            (RoomFinanceItemsTable.roomId eq roomId) and (RoomFinanceItemsTable.category eq oldName)
                        }) {
                            it[category] = cleanName
                            it[updatedAt] = now
                        }
                    }

                    Pair(
                        "OK",
                        RoomFinanceGoalDto(
                            id = entity.id.value,
                            roomId = entity.roomId,
                            name = entity.name,
                            targetAmount = entity.targetAmount,
                            currency = entity.currency,
                            imageUrl = entity.imageUrl,
                            createdBy = entity.createdBy,
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = true
                        )
                    )
                }

                when (updateResult.first) {
                    "OK" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                        }
                        call.respond(HttpStatusCode.OK, updateResult.second!!)
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                    "FORBIDDEN" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                    "NOT_FOUND" -> call.respondError(HttpStatusCode.NotFound, ApiErrorCode.BAD_REQUEST, "Finance goal not found")
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.0.3 Odadaki ortak finans amacını silme
            delete("/{roomId}/finance/goals/{goalId}") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val goalId = call.parameters["goalId"]

                if (currentUserId == null || roomId.isNullOrBlank() || goalId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@delete
                }

                val deleteResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, String?>("UNAUTHORIZED", null)
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, String?>("PREMIUM_REQUIRED", null)
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, String?>("FORBIDDEN", null)
                    }

                    val existingGoal = RoomFinanceGoalEntity.findById(goalId)
                    val matchingGoal = existingGoal?.takeIf { it.roomId == roomId }
                    val oldImageUrl = matchingGoal?.imageUrl

                    if (matchingGoal != null) {
                        val goalNameLower = matchingGoal.name.trim().lowercase()
                        val itemsToDelete = RoomFinanceItemEntity.find {
                            RoomFinanceItemsTable.roomId eq roomId
                        }.filter { it.category.trim().lowercase() == goalNameLower }
                        itemsToDelete.forEach { it.delete() }
                    }

                    val deleted = RoomFinanceGoalsTable.deleteWhere {
                        (RoomFinanceGoalsTable.id eq goalId) and (RoomFinanceGoalsTable.roomId eq roomId)
                    }
                    Pair(if (deleted > 0) "OK" else "NOT_FOUND", oldImageUrl)
                }

                when (deleteResult.first) {
                    "OK" -> {
                        val oldUrl = deleteResult.second
                        if (!oldUrl.isNullOrBlank()) {
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                CloudinaryService.deleteImageByUrl(oldUrl)
                            }
                        }
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                        }
                        call.respond(HttpStatusCode.OK, "Finance goal deleted")
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                    "FORBIDDEN" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                    "NOT_FOUND" -> call.respondError(HttpStatusCode.NotFound, ApiErrorCode.BAD_REQUEST, "Finance goal not found")
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.0.4 Ortak finans amacına fotoğraf yükleme / değiştirme (Cloudinary)
            post("/{roomId}/finance/goals/{goalId}/image") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val goalId = call.parameters["goalId"]

                if (currentUserId == null || roomId.isNullOrBlank() || goalId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }

                val accessCheck = dbQuery {
                    val user = UserEntity.findById(currentUserId) ?: return@dbQuery Pair("UNAUTHORIZED", null as String?)
                    if (!user.isPremiumActive()) return@dbQuery Pair("PREMIUM_REQUIRED", null)
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) return@dbQuery Pair("FORBIDDEN", null)

                    val entity = RoomFinanceGoalEntity.findById(goalId)
                    if (entity == null || entity.roomId != roomId) return@dbQuery Pair("NOT_FOUND", null)
                    Pair("OK", entity.imageUrl)
                }

                when (accessCheck.first) {
                    "PREMIUM_REQUIRED" -> {
                        call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                        return@post
                    }
                    "FORBIDDEN" -> {
                        call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                        return@post
                    }
                    "NOT_FOUND" -> {
                        call.respondError(HttpStatusCode.NotFound, ApiErrorCode.BAD_REQUEST, "Finance goal not found")
                        return@post
                    }
                    "UNAUTHORIZED" -> {
                        call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                        return@post
                    }
                }

                val multipartData = call.receiveMultipart()
                var imageBytes: ByteArray? = null
                multipartData.forEachPart { part ->
                    if (part is PartData.FileItem) {
                        imageBytes = part.streamProvider().readBytes()
                    }
                    part.dispose()
                }

                val rawBytes = imageBytes
                if (rawBytes == null) {
                    call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.BAD_REQUEST, "No image file provided")
                    return@post
                }

                val secureUrl = try {
                    CloudinaryService.uploadFinanceGoalImage(rawBytes, goalId)
                } catch (e: Exception) {
                    call.respondError(HttpStatusCode.InternalServerError, ApiErrorCode.INTERNAL_SERVER_ERROR, "Failed to upload goal image: ${e.message}")
                    return@post
                }

                val oldImageUrl = accessCheck.second
                if (!oldImageUrl.isNullOrBlank()) {
                    CloudinaryService.deleteImageByUrl(oldImageUrl)
                }

                val now = Instant.now().toEpochMilli()
                dbQuery {
                    val entity = RoomFinanceGoalEntity.findById(goalId)
                    if (entity != null && entity.roomId == roomId) {
                        entity.imageUrl = secureUrl
                        entity.updatedAt = now
                    }
                }

                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                }

                call.respond(HttpStatusCode.OK, mapOf("imageUrl" to secureUrl))
            }

            // 8.0.5 Ortak finans amacı fotoğrafını silme
            delete("/{roomId}/finance/goals/{goalId}/image") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val goalId = call.parameters["goalId"]

                if (currentUserId == null || roomId.isNullOrBlank() || goalId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@delete
                }

                val now = Instant.now().toEpochMilli()
                val result = dbQuery {
                    val user = UserEntity.findById(currentUserId) ?: return@dbQuery Pair("UNAUTHORIZED", null as String?)
                    if (!user.isPremiumActive()) return@dbQuery Pair("PREMIUM_REQUIRED", null)
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) return@dbQuery Pair("FORBIDDEN", null)

                    val entity = RoomFinanceGoalEntity.findById(goalId)
                    if (entity == null || entity.roomId != roomId) return@dbQuery Pair("NOT_FOUND", null)

                    val oldUrl = entity.imageUrl
                    entity.imageUrl = null
                    entity.updatedAt = now
                    Pair("OK", oldUrl)
                }

                when (result.first) {
                    "OK" -> {
                        val oldUrl = result.second
                        if (!oldUrl.isNullOrBlank()) {
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                CloudinaryService.deleteImageByUrl(oldUrl)
                            }
                        }
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(roomId, excludeUserId = currentUserId)
                        }
                        call.respond(HttpStatusCode.OK, "Finance goal image deleted")
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                    "FORBIDDEN" -> call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                    "NOT_FOUND" -> call.respondError(HttpStatusCode.NotFound, ApiErrorCode.BAD_REQUEST, "Finance goal not found")
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.1 Odadaki tüm ortak finans kalemlerini listeleme
            get("/{roomId}/finance") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@get
                }

                val accessResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, List<RoomFinanceItemDto>>("UNAUTHORIZED", emptyList())
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, List<RoomFinanceItemDto>>("PREMIUM_REQUIRED", emptyList())
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, List<RoomFinanceItemDto>>("FORBIDDEN", emptyList())
                    }

                    val items = RoomFinanceItemEntity.find {
                        RoomFinanceItemsTable.roomId eq roomId
                    }.sortedByDescending { it.updatedAt }.map { entity ->
                        RoomFinanceItemDto(
                            id = entity.id.value,
                            roomId = entity.roomId,
                            category = entity.category,
                            title = entity.title,
                            quantity = entity.quantity,
                            unit = entity.unit,
                            estimatedValue = entity.estimatedValue,
                            currency = entity.currency,
                            note = entity.note,
                            colorHex = entity.colorHex,
                            createdBy = entity.createdBy,
                            updatedBy = entity.updatedBy,
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = true
                        )
                    }
                    Pair("OK", items)
                }

                when (accessResult.first) {
                    "OK" -> call.respond(HttpStatusCode.OK, accessResult.second)
                    "PREMIUM_REQUIRED" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.FORBIDDEN,
                        "Planora Premium is required for shared room finance"
                    )
                    "FORBIDDEN" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.ROOM_PERMISSION_DENIED,
                        "You must be an accepted member of this room"
                    )
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.2 Odaya yeni ortak finans kalemi ekleme
            post("/{roomId}/finance") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }

                val request = call.receive<CreateRoomFinanceItemRequest>()
                val cleanCategory = request.category.trim().take(100)
                val cleanTitle = request.title.trim().take(150)
                val cleanUnit = request.unit.trim().ifBlank { "adet" }.take(30)
                val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }.take(10)
                val cleanNote = request.note?.trim()?.takeIf { it.isNotBlank() }?.take(500)
                val cleanColor = request.colorHex?.trim()?.takeIf { it.isNotBlank() }?.take(20)

                if (cleanCategory.isBlank() || cleanTitle.isBlank() || request.quantity < 0.0 || request.estimatedValue < 0.0) {
                    call.respondError(
                        HttpStatusCode.BadRequest,
                        ApiErrorCode.VALIDATION_ERROR,
                        "Category and title are required, and numeric values must be non-negative"
                    )
                    return@post
                }

                val now = Instant.now().toEpochMilli()
                val itemId = UUID.randomUUID().toString()

                val createResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, RoomFinanceItemDto?>("UNAUTHORIZED", null)
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, RoomFinanceItemDto?>("PREMIUM_REQUIRED", null)
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, RoomFinanceItemDto?>("FORBIDDEN", null)
                    }

                    RoomFinanceItemsTable.insert {
                        it[id] = itemId
                        it[RoomFinanceItemsTable.roomId] = roomId
                        it[category] = cleanCategory
                        it[title] = cleanTitle
                        it[quantity] = request.quantity
                        it[unit] = cleanUnit
                        it[estimatedValue] = request.estimatedValue
                        it[currency] = cleanCurrency
                        it[note] = cleanNote
                        it[colorHex] = cleanColor
                        it[createdBy] = currentUserId
                        it[updatedBy] = currentUserId
                        it[createdAt] = now
                        it[updatedAt] = now
                    }

                    val dto = RoomFinanceItemDto(
                        id = itemId,
                        roomId = roomId,
                        category = cleanCategory,
                        title = cleanTitle,
                        quantity = request.quantity,
                        unit = cleanUnit,
                        estimatedValue = request.estimatedValue,
                        currency = cleanCurrency,
                        note = cleanNote,
                        colorHex = cleanColor,
                        createdBy = currentUserId,
                        updatedBy = currentUserId,
                        createdAt = now,
                        updatedAt = now,
                        isSynced = true
                    )
                    Pair("OK", dto)
                }

                when (createResult.first) {
                    "OK" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(
                                roomId,
                                excludeUserId = currentUserId
                            )
                        }
                        call.respond(HttpStatusCode.Created, createResult.second!!)
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.FORBIDDEN,
                        "Planora Premium is required for shared room finance"
                    )
                    "FORBIDDEN" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.ROOM_PERMISSION_DENIED,
                        "You must be an accepted member of this room"
                    )
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.3 Odadaki mevcut ortak finans kalemini güncelleme (miktar/değer artırımı veya düzenleme)
            put("/{roomId}/finance/{itemId}") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val itemId = call.parameters["itemId"]

                if (currentUserId == null || roomId.isNullOrBlank() || itemId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@put
                }

                val request = call.receive<UpdateRoomFinanceItemRequest>()
                val cleanCategory = request.category.trim().take(100)
                val cleanTitle = request.title.trim().take(150)
                val cleanUnit = request.unit.trim().ifBlank { "adet" }.take(30)
                val cleanCurrency = request.currency.trim().uppercase().ifBlank { "TRY" }.take(10)
                val cleanNote = request.note?.trim()?.takeIf { it.isNotBlank() }?.take(500)
                val cleanColor = request.colorHex?.trim()?.takeIf { it.isNotBlank() }?.take(20)

                if (cleanCategory.isBlank() || cleanTitle.isBlank() || request.quantity < 0.0 || request.estimatedValue < 0.0) {
                    call.respondError(
                        HttpStatusCode.BadRequest,
                        ApiErrorCode.VALIDATION_ERROR,
                        "Category and title are required, and numeric values must be non-negative"
                    )
                    return@put
                }

                val now = Instant.now().toEpochMilli()

                val updateResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, RoomFinanceItemDto?>("UNAUTHORIZED", null)
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, RoomFinanceItemDto?>("PREMIUM_REQUIRED", null)
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, RoomFinanceItemDto?>("FORBIDDEN", null)
                    }

                    val entity = RoomFinanceItemEntity.findById(itemId)
                    if (entity == null || entity.roomId != roomId) {
                        return@dbQuery Pair<String, RoomFinanceItemDto?>("NOT_FOUND", null)
                    }

                    entity.category = cleanCategory
                    entity.title = cleanTitle
                    entity.quantity = request.quantity
                    entity.unit = cleanUnit
                    entity.estimatedValue = request.estimatedValue
                    entity.currency = cleanCurrency
                    entity.note = cleanNote
                    entity.colorHex = cleanColor
                    entity.updatedBy = currentUserId
                    entity.updatedAt = now

                    val dto = RoomFinanceItemDto(
                        id = entity.id.value,
                        roomId = entity.roomId,
                        category = entity.category,
                        title = entity.title,
                        quantity = entity.quantity,
                        unit = entity.unit,
                        estimatedValue = entity.estimatedValue,
                        currency = entity.currency,
                        note = entity.note,
                        createdBy = entity.createdBy,
                        updatedBy = entity.updatedBy,
                        createdAt = entity.createdAt,
                        updatedAt = entity.updatedAt,
                        isSynced = true
                    )
                    Pair("OK", dto)
                }

                when (updateResult.first) {
                    "OK" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(
                                roomId,
                                excludeUserId = currentUserId
                            )
                        }
                        call.respond(HttpStatusCode.OK, updateResult.second!!)
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.FORBIDDEN,
                        "Planora Premium is required for shared room finance"
                    )
                    "FORBIDDEN" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.ROOM_PERMISSION_DENIED,
                        "You must be an accepted member of this room"
                    )
                    "NOT_FOUND" -> call.respondError(
                        HttpStatusCode.NotFound,
                        ApiErrorCode.BAD_REQUEST,
                        "Finance item not found"
                    )
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.4 Odadaki ortak finans kalemini silme
            delete("/{roomId}/finance/{itemId}") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]
                val itemId = call.parameters["itemId"]

                if (currentUserId == null || roomId.isNullOrBlank() || itemId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@delete
                }

                val deleteResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery "UNAUTHORIZED"
                    if (!user.isPremiumActive()) {
                        return@dbQuery "PREMIUM_REQUIRED"
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery "FORBIDDEN"
                    }

                    val deleted = RoomFinanceItemsTable.deleteWhere {
                        (RoomFinanceItemsTable.id eq itemId) and (RoomFinanceItemsTable.roomId eq roomId)
                    }
                    if (deleted > 0) "OK" else "NOT_FOUND"
                }

                when (deleteResult) {
                    "OK" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(
                                roomId,
                                excludeUserId = currentUserId
                            )
                        }
                        call.respond(HttpStatusCode.OK, "Finance item deleted")
                    }
                    "PREMIUM_REQUIRED" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.FORBIDDEN,
                        "Planora Premium is required for shared room finance"
                    )
                    "FORBIDDEN" -> call.respondError(
                        HttpStatusCode.Forbidden,
                        ApiErrorCode.ROOM_PERMISSION_DENIED,
                        "You must be an accepted member of this room"
                    )
                    "NOT_FOUND" -> call.respondError(
                        HttpStatusCode.NotFound,
                        ApiErrorCode.BAD_REQUEST,
                        "Finance item not found"
                    )
                    else -> call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                }
            }

            // 8.5 Yapay zeka ile odadaki varlıkların güncel piyasa değerlerini hesaplama (On-Demand, Premium)
            post("/{roomId}/finance/estimate-values") {
                val principal = call.principal<JWTPrincipal>()
                val currentUserId = principal?.payload?.getClaim("userId")?.asInt()
                val roomId = call.parameters["roomId"]

                if (currentUserId == null || roomId.isNullOrBlank()) {
                    call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                    return@post
                }

                val accessResult = dbQuery {
                    val user = UserEntity.findById(currentUserId)
                        ?: return@dbQuery Pair<String, List<RoomFinanceItemDto>>("UNAUTHORIZED", emptyList())
                    if (!user.isPremiumActive()) {
                        return@dbQuery Pair<String, List<RoomFinanceItemDto>>("PREMIUM_REQUIRED", emptyList())
                    }
                    val isMember = PlanRoomMembersTable.selectAll().where {
                        (PlanRoomMembersTable.roomId eq roomId) and
                            (PlanRoomMembersTable.userId eq currentUserId) and
                            (PlanRoomMembersTable.status eq RoomMemberStatus.ACCEPTED)
                    }.count() > 0
                    if (!isMember) {
                        return@dbQuery Pair<String, List<RoomFinanceItemDto>>("FORBIDDEN", emptyList())
                    }

                    val items = RoomFinanceItemEntity.find {
                        RoomFinanceItemsTable.roomId eq roomId
                    }.map { entity ->
                        RoomFinanceItemDto(
                            id = entity.id.value,
                            roomId = entity.roomId,
                            category = entity.category,
                            title = entity.title,
                            quantity = entity.quantity,
                            unit = entity.unit,
                            estimatedValue = entity.estimatedValue,
                            currency = entity.currency,
                            note = entity.note,
                            colorHex = entity.colorHex,
                            createdBy = entity.createdBy,
                            updatedBy = entity.updatedBy,
                            createdAt = entity.createdAt,
                            updatedAt = entity.updatedAt,
                            isSynced = true
                        )
                    }
                    Pair("OK", items)
                }

                when (accessResult.first) {
                    "PREMIUM_REQUIRED" -> {
                        call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, "Planora Premium is required for shared room finance")
                        return@post
                    }
                    "FORBIDDEN" -> {
                        call.respondError(HttpStatusCode.Forbidden, ApiErrorCode.ROOM_PERMISSION_DENIED, "You must be an accepted member of this room")
                        return@post
                    }
                    "UNAUTHORIZED" -> {
                        call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, "Unauthorized")
                        return@post
                    }
                }

                val currentItems = accessResult.second
                if (currentItems.isEmpty()) {
                    call.respond(HttpStatusCode.OK, FinanceValuationResponse(emptyList(), 0))
                    return@post
                }

                // Check AI quota before making the external AI call
                val quota = com.yusufteker.planora.server.service.AiService.getUserQuota(currentUserId)
                if (quota.dailyRemaining <= 0 || quota.weeklyRemaining <= 0) {
                    call.respondError(
                        HttpStatusCode.TooManyRequests,
                        ApiErrorCode.TOO_MANY_REQUESTS,
                        "AI usage quota exceeded"
                    )
                    return@post
                }

                val estimates = com.yusufteker.planora.server.service.RoomFinanceValuationService
                    .estimateCurrentValues(currentItems)

                if (estimates.isEmpty()) {
                    call.respond(
                        HttpStatusCode.OK,
                        FinanceValuationResponse(updatedItems = currentItems, updatedCount = 0)
                    )
                    return@post
                }

                val now = Instant.now().toEpochMilli()
                val updatedItems = dbQuery {
                    val resultList = mutableListOf<RoomFinanceItemDto>()
                    estimates.forEach { (itemId, newValue) ->
                        val entity = RoomFinanceItemEntity.findById(itemId)
                        if (entity != null && entity.roomId == roomId) {
                            entity.estimatedValue = newValue
                            entity.updatedBy = currentUserId
                            entity.updatedAt = now
                            resultList.add(
                                RoomFinanceItemDto(
                                    id = entity.id.value,
                                    roomId = entity.roomId,
                                    category = entity.category,
                                    title = entity.title,
                                    quantity = entity.quantity,
                                    unit = entity.unit,
                                    estimatedValue = entity.estimatedValue,
                                    currency = entity.currency,
                                    note = entity.note,
                                    colorHex = entity.colorHex,
                                    createdBy = entity.createdBy,
                                    updatedBy = entity.updatedBy,
                                    createdAt = entity.createdAt,
                                    updatedAt = entity.updatedAt,
                                    isSynced = true
                                )
                            )
                        }
                    }

                    // Record AI usage
                    com.yusufteker.planora.server.database.tables.AiUsageLogsTable.insert {
                        it[userId] = currentUserId
                        it[actionType] = "ROOM_FINANCE_VALUATION"
                        it[createdAt] = Instant.now()
                    }

                    resultList
                }

                if (updatedItems.isNotEmpty()) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.yusufteker.planora.server.service.FcmService.sendSyncTriggerToRoomMembers(
                            roomId,
                            excludeUserId = currentUserId
                        )
                    }
                }

                call.respond(
                    HttpStatusCode.OK,
                    FinanceValuationResponse(
                        updatedItems = updatedItems,
                        updatedCount = updatedItems.size
                    )
                )
            }

        }
    }
}

