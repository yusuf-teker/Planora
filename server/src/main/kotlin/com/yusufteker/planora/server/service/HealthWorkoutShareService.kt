package com.yusufteker.planora.server.service

import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.FollowerEntity
import com.yusufteker.planora.server.database.tables.FollowersTable
import com.yusufteker.planora.server.database.tables.HealthSharedWorkoutProgramsTable
import com.yusufteker.planora.server.database.tables.UserEntity
import com.yusufteker.planora.server.database.tables.UsersTable
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.UUID

@Serializable
data class ShareWorkoutProgramRequestDto(
    val recipientUserIds: List<Int>,
    val programName: String,
    val note: String? = null,
    val daysPerWeek: Int = 4,
    val exerciseCount: Int = 0,
    val environment: String = "GYM",
    val splitType: String = "CUSTOM",
    val goal: String = "BUILD_MUSCLE",
    val level: String = "INTERMEDIATE",
    val duration: String = "WEEKLY",
    val programJson: String
)

@Serializable
data class RespondSharedWorkoutProgramRequestDto(
    val action: String // ACCEPT | SAVE | DECLINE
)

@Serializable
data class SharedWorkoutProgramDto(
    val id: String,
    val senderUserId: Int,
    val senderName: String,
    val senderUsername: String = "",
    val senderProfileImageUrl: String? = null,
    val recipientUserId: Int,
    val recipientName: String,
    val recipientUsername: String = "",
    val recipientProfileImageUrl: String? = null,
    val programName: String,
    val note: String? = null,
    val daysPerWeek: Int = 4,
    val exerciseCount: Int = 0,
    val environment: String = "GYM",
    val splitType: String = "CUSTOM",
    val goal: String = "BUILD_MUSCLE",
    val level: String = "INTERMEDIATE",
    val duration: String = "WEEKLY",
    val programJson: String,
    val status: String = "PENDING", // PENDING | ACCEPTED | SAVED | DECLINED
    val createdAt: Long = 0L,
    val respondedAt: Long? = null
)

@Serializable
data class SharedWorkoutProgramsOverviewDto(
    val incoming: List<SharedWorkoutProgramDto> = emptyList(),
    val sent: List<SharedWorkoutProgramDto> = emptyList(),
    val pendingCount: Int = 0
)

@Serializable
data class ShareWorkoutProgramResponseDto(
    val sharedCount: Int = 0,
    val shares: List<SharedWorkoutProgramDto> = emptyList()
)

object HealthWorkoutShareService {
    private const val MAX_RECIPIENTS_PER_SHARE = 20
    private const val MAX_PROGRAM_JSON_CHARS = 150_000
    private const val MAX_LIST_LIMIT = 40

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    internal fun validateSharePayload(
        senderUserId: Int,
        request: ShareWorkoutProgramRequestDto
    ): List<Int> {
        val cleanRecipientIds = request.recipientUserIds
            .distinct()
            .filter { it > 0 && it != senderUserId }
        if (cleanRecipientIds.isEmpty()) {
            throw IllegalArgumentException("Paylaşmak için en az 1 arkadaş seçmelisin.")
        }
        if (cleanRecipientIds.size > MAX_RECIPIENTS_PER_SHARE) {
            throw IllegalArgumentException("Tek seferde en fazla $MAX_RECIPIENTS_PER_SHARE arkadaşla paylaşabilirsin.")
        }
        if (request.programName.trim().isBlank()) {
            throw IllegalArgumentException("Program adı boş olamaz.")
        }
        if (request.programJson.isBlank()) {
            throw IllegalArgumentException("Program içeriği boş olamaz.")
        }
        if (request.programJson.length > MAX_PROGRAM_JSON_CHARS) {
            throw IllegalArgumentException("Program verisi izin verilen boyutu aşıyor.")
        }
        val parsedJson = runCatching { lenientJson.parseToJsonElement(request.programJson) }.getOrNull()
        if (parsedJson !is JsonObject) {
            throw IllegalArgumentException("Program JSON formatı geçersiz.")
        }
        return cleanRecipientIds
    }

    internal fun normalizeRespondAction(action: String): String = when (action.trim().uppercase()) {
        "ACCEPT", "ACCEPTED", "START" -> "ACCEPTED"
        "SAVE", "SAVED" -> "SAVED"
        "DECLINE", "DECLINED", "REJECT" -> "DECLINED"
        else -> throw IllegalArgumentException("Geçersiz yanıt işlemi: $action")
    }

    suspend fun shareProgram(
        senderUserId: Int,
        request: ShareWorkoutProgramRequestDto
    ): ShareWorkoutProgramResponseDto {
        val recipientIds = validateSharePayload(senderUserId, request)
        val cleanName = request.programName.trim().take(120)
        val cleanNote = request.note?.trim()?.takeIf { it.isNotBlank() }?.take(250)
        val cleanDays = request.daysPerWeek.coerceIn(1, 7)
        val cleanExercises = request.exerciseCount.coerceIn(0, 200)
        val cleanEnv = request.environment.trim().uppercase().take(20).ifBlank { "GYM" }
        val cleanSplit = request.splitType.trim().uppercase().take(30).ifBlank { "CUSTOM" }
        val cleanGoal = request.goal.trim().uppercase().take(30).ifBlank { "BUILD_MUSCLE" }
        val cleanLevel = request.level.trim().uppercase().take(30).ifBlank { "INTERMEDIATE" }
        val cleanDuration = request.duration.trim().uppercase().take(20).ifBlank { "WEEKLY" }
        val nowMs = System.currentTimeMillis()

        data class UserMeta(
            val id: Int,
            val name: String,
            val username: String,
            val profileImageUrl: String?
        )

        val (createdShares, senderMeta) = dbQuery {
            val sender = UserEntity.findById(senderUserId)
                ?: throw NoSuchElementException("Gönderen kullanıcı bulunamadı.")

            val followedIds = FollowerEntity.find { FollowersTable.followerId eq senderUserId }
                .map { it.followed.id.value }.toSet()
            val followerIds = FollowerEntity.find { FollowersTable.followedId eq senderUserId }
                .map { it.follower.id.value }.toSet()
            val friendIds = followedIds + followerIds

            val invalidRecipients = recipientIds.filterNot { it in friendIds }
            if (invalidRecipients.isNotEmpty()) {
                throw IllegalArgumentException("Yalnızca takip ettiğin veya seni takip eden arkadaşlarınla program paylaşabilirsin.")
            }

            val recipientsMap = UsersTable
                .selectAll()
                .where { UsersTable.id inList recipientIds }
                .associate { row ->
                    val uid = row[UsersTable.id].value
                    uid to UserMeta(
                        id = uid,
                        name = row[UsersTable.name],
                        username = row[UsersTable.username].orEmpty(),
                        profileImageUrl = row[UsersTable.profileImageUrl]
                    )
                }

            if (recipientsMap.size != recipientIds.size) {
                throw IllegalArgumentException("Seçilen arkadaşlardan biri bulunamadı.")
            }

            val senderInfo = UserMeta(
                id = sender.id.value,
                name = sender.name,
                username = sender.username.orEmpty(),
                profileImageUrl = sender.profileImageUrl
            )

            val inserted = recipientIds.map { recipientId ->
                val shareId = UUID.randomUUID().toString()
                HealthSharedWorkoutProgramsTable.insert {
                    it[id] = shareId
                    it[HealthSharedWorkoutProgramsTable.senderUserId] = senderUserId
                    it[HealthSharedWorkoutProgramsTable.recipientUserId] = recipientId
                    it[programName] = cleanName
                    it[note] = cleanNote
                    it[daysPerWeek] = cleanDays
                    it[exerciseCount] = cleanExercises
                    it[environment] = cleanEnv
                    it[splitType] = cleanSplit
                    it[goal] = cleanGoal
                    it[level] = cleanLevel
                    it[duration] = cleanDuration
                    it[programJson] = request.programJson
                    it[status] = "PENDING"
                    it[createdAt] = nowMs
                    it[respondedAt] = null
                }
                val recipientInfo = recipientsMap.getValue(recipientId)
                SharedWorkoutProgramDto(
                    id = shareId,
                    senderUserId = senderInfo.id,
                    senderName = senderInfo.name,
                    senderUsername = senderInfo.username,
                    senderProfileImageUrl = senderInfo.profileImageUrl,
                    recipientUserId = recipientInfo.id,
                    recipientName = recipientInfo.name,
                    recipientUsername = recipientInfo.username,
                    recipientProfileImageUrl = recipientInfo.profileImageUrl,
                    programName = cleanName,
                    note = cleanNote,
                    daysPerWeek = cleanDays,
                    exerciseCount = cleanExercises,
                    environment = cleanEnv,
                    splitType = cleanSplit,
                    goal = cleanGoal,
                    level = cleanLevel,
                    duration = cleanDuration,
                    programJson = request.programJson,
                    status = "PENDING",
                    createdAt = nowMs,
                    respondedAt = null
                )
            }
            inserted to senderInfo
        }

        // Send push notifications to recipients (non-blocking if FCM is unconfigured)
        val senderDisplay = senderMeta.name.ifBlank { senderMeta.username.ifBlank { "Bir arkadaşın" } }
        val noteSnippet = cleanNote?.let { " — \"$it\"" }.orEmpty()
        createdShares.forEach { share ->
            runCatching {
                FcmService.sendPushToUser(
                    userId = share.recipientUserId,
                    title = "🏋️ $senderDisplay sana haftalık program paylaştı!",
                    body = "\"$cleanName\" ($cleanDays gün • $cleanExercises hareket)$noteSnippet",
                    data = mapOf(
                        "type" to "WORKOUT_PROGRAM_SHARED",
                        "targetTab" to "WORKOUT",
                        "shareId" to share.id,
                        "actorName" to senderDisplay,
                        "actorUserId" to senderUserId.toString(),
                        "notificationId" to "workout_share_${share.id}"
                    ),
                    targetApp = "HEALTHTRACK"
                )
            }
        }

        return ShareWorkoutProgramResponseDto(
            sharedCount = createdShares.size,
            shares = createdShares
        )
    }

    suspend fun getSharedProgramsOverview(userId: Int): SharedWorkoutProgramsOverviewDto = dbQuery {
        val incomingRows = HealthSharedWorkoutProgramsTable
            .selectAll()
            .where { HealthSharedWorkoutProgramsTable.recipientUserId eq userId }
            .orderBy(HealthSharedWorkoutProgramsTable.createdAt to SortOrder.DESC)
            .limit(MAX_LIST_LIMIT)
            .toList()

        val sentRows = HealthSharedWorkoutProgramsTable
            .selectAll()
            .where { HealthSharedWorkoutProgramsTable.senderUserId eq userId }
            .orderBy(HealthSharedWorkoutProgramsTable.createdAt to SortOrder.DESC)
            .limit(MAX_LIST_LIMIT)
            .toList()

        val allUserIds = buildSet {
            add(userId)
            incomingRows.forEach {
                add(it[HealthSharedWorkoutProgramsTable.senderUserId].value)
                add(it[HealthSharedWorkoutProgramsTable.recipientUserId].value)
            }
            sentRows.forEach {
                add(it[HealthSharedWorkoutProgramsTable.senderUserId].value)
                add(it[HealthSharedWorkoutProgramsTable.recipientUserId].value)
            }
        }.toList()

        val userLookup = UsersTable
            .selectAll()
            .where { UsersTable.id inList allUserIds }
            .associate { row ->
                row[UsersTable.id].value to Triple(
                    row[UsersTable.name],
                    row[UsersTable.username].orEmpty(),
                    row[UsersTable.profileImageUrl]
                )
            }

        fun mapRow(row: ResultRow): SharedWorkoutProgramDto {
            val sId = row[HealthSharedWorkoutProgramsTable.senderUserId].value
            val rId = row[HealthSharedWorkoutProgramsTable.recipientUserId].value
            val senderInfo = userLookup[sId]
            val recipientInfo = userLookup[rId]
            return SharedWorkoutProgramDto(
                id = row[HealthSharedWorkoutProgramsTable.id].value,
                senderUserId = sId,
                senderName = senderInfo?.first ?: "Kullanıcı",
                senderUsername = senderInfo?.second.orEmpty(),
                senderProfileImageUrl = senderInfo?.third,
                recipientUserId = rId,
                recipientName = recipientInfo?.first ?: "Kullanıcı",
                recipientUsername = recipientInfo?.second.orEmpty(),
                recipientProfileImageUrl = recipientInfo?.third,
                programName = row[HealthSharedWorkoutProgramsTable.programName],
                note = row[HealthSharedWorkoutProgramsTable.note],
                daysPerWeek = row[HealthSharedWorkoutProgramsTable.daysPerWeek],
                exerciseCount = row[HealthSharedWorkoutProgramsTable.exerciseCount],
                environment = row[HealthSharedWorkoutProgramsTable.environment],
                splitType = row[HealthSharedWorkoutProgramsTable.splitType],
                goal = row[HealthSharedWorkoutProgramsTable.goal],
                level = row[HealthSharedWorkoutProgramsTable.level],
                duration = row[HealthSharedWorkoutProgramsTable.duration],
                programJson = row[HealthSharedWorkoutProgramsTable.programJson],
                status = row[HealthSharedWorkoutProgramsTable.status],
                createdAt = row[HealthSharedWorkoutProgramsTable.createdAt],
                respondedAt = row[HealthSharedWorkoutProgramsTable.respondedAt]
            )
        }

        val incoming = incomingRows
            .map(::mapRow)
            .sortedWith(compareBy<SharedWorkoutProgramDto> { if (it.status == "PENDING") 0 else 1 }.thenByDescending { it.createdAt })
        val sent = sentRows.map(::mapRow)
        val pendingCount = incoming.count { it.status == "PENDING" }

        SharedWorkoutProgramsOverviewDto(
            incoming = incoming,
            sent = sent,
            pendingCount = pendingCount
        )
    }

    suspend fun respondToSharedProgram(
        userId: Int,
        shareId: String,
        action: String
    ): SharedWorkoutProgramDto {
        val nextStatus = normalizeRespondAction(action)
        val nowMs = System.currentTimeMillis()

        data class RespondResult(
            val dto: SharedWorkoutProgramDto,
            val notifySender: Boolean
        )

        val result = dbQuery {
            val existing = HealthSharedWorkoutProgramsTable
                .selectAll()
                .where { HealthSharedWorkoutProgramsTable.id eq shareId }
                .singleOrNull()
                ?: throw NoSuchElementException("Paylaşılan program bulunamadı.")

            val recipientId = existing[HealthSharedWorkoutProgramsTable.recipientUserId].value
            if (recipientId != userId) {
                throw IllegalArgumentException("Bu paylaşılan programa yanıt verme yetkin yok.")
            }

            val previousStatus = existing[HealthSharedWorkoutProgramsTable.status]
            HealthSharedWorkoutProgramsTable.update({ HealthSharedWorkoutProgramsTable.id eq shareId }) {
                it[status] = nextStatus
                it[respondedAt] = nowMs
            }

            val senderId = existing[HealthSharedWorkoutProgramsTable.senderUserId].value
            val userLookup = UsersTable
                .selectAll()
                .where { UsersTable.id inList listOf(senderId, recipientId) }
                .associate { row ->
                    row[UsersTable.id].value to Triple(
                        row[UsersTable.name],
                        row[UsersTable.username].orEmpty(),
                        row[UsersTable.profileImageUrl]
                    )
                }

            val senderInfo = userLookup[senderId]
            val recipientInfo = userLookup[recipientId]
            val dto = SharedWorkoutProgramDto(
                id = shareId,
                senderUserId = senderId,
                senderName = senderInfo?.first ?: "Kullanıcı",
                senderUsername = senderInfo?.second.orEmpty(),
                senderProfileImageUrl = senderInfo?.third,
                recipientUserId = recipientId,
                recipientName = recipientInfo?.first ?: "Kullanıcı",
                recipientUsername = recipientInfo?.second.orEmpty(),
                recipientProfileImageUrl = recipientInfo?.third,
                programName = existing[HealthSharedWorkoutProgramsTable.programName],
                note = existing[HealthSharedWorkoutProgramsTable.note],
                daysPerWeek = existing[HealthSharedWorkoutProgramsTable.daysPerWeek],
                exerciseCount = existing[HealthSharedWorkoutProgramsTable.exerciseCount],
                environment = existing[HealthSharedWorkoutProgramsTable.environment],
                splitType = existing[HealthSharedWorkoutProgramsTable.splitType],
                goal = existing[HealthSharedWorkoutProgramsTable.goal],
                level = existing[HealthSharedWorkoutProgramsTable.level],
                duration = existing[HealthSharedWorkoutProgramsTable.duration],
                programJson = existing[HealthSharedWorkoutProgramsTable.programJson],
                status = nextStatus,
                createdAt = existing[HealthSharedWorkoutProgramsTable.createdAt],
                respondedAt = nowMs
            )

            RespondResult(
                dto = dto,
                notifySender = previousStatus == "PENDING" && (nextStatus == "ACCEPTED" || nextStatus == "SAVED")
            )
        }

        if (result.notifySender) {
            val recipientDisplay = result.dto.recipientName.ifBlank { result.dto.recipientUsername.ifBlank { "Arkadaşın" } }
            val actionText = if (nextStatus == "ACCEPTED") "bu hafta için başlattı!" else "kayıtlı programlarına ekledi!"
            runCatching {
                FcmService.sendPushToUser(
                    userId = result.dto.senderUserId,
                    title = "💪 Programın beğenildi!",
                    body = "$recipientDisplay paylaştığın \"${result.dto.programName}\" programını $actionText",
                    data = mapOf(
                        "type" to "WORKOUT_PROGRAM_ACCEPTED",
                        "targetTab" to "WORKOUT",
                        "shareId" to shareId,
                        "actorName" to recipientDisplay,
                        "actorUserId" to userId.toString(),
                        "notificationId" to "workout_share_ack_${shareId}"
                    ),
                    targetApp = "HEALTHTRACK"
                )
            }
        }

        return result.dto
    }

    suspend fun deleteSharedProgram(userId: Int, shareId: String) = dbQuery {
        val existing = HealthSharedWorkoutProgramsTable
            .selectAll()
            .where { HealthSharedWorkoutProgramsTable.id eq shareId }
            .singleOrNull()
            ?: throw NoSuchElementException("Paylaşılan program bulunamadı.")

        val senderId = existing[HealthSharedWorkoutProgramsTable.senderUserId].value
        val recipientId = existing[HealthSharedWorkoutProgramsTable.recipientUserId].value
        if (userId != senderId && userId != recipientId) {
            throw IllegalArgumentException("Bu paylaşımı silme yetkin yok.")
        }

        HealthSharedWorkoutProgramsTable.deleteWhere {
            HealthSharedWorkoutProgramsTable.id eq shareId
        }
    }
}
