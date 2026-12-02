package com.yusufteker.planora.server.service

import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.floor

@Serializable
data class CreateChallengeRequestDto(
    val title: String = "",
    val type: String, // WORKOUT_DAYS | CALORIE_LIMIT
    val targetDaysPerWeek: Int,
    val minWorkoutMinutes: Int = 20,
    val calorieTolerancePercent: Int = 5,
    val durationWeeks: Int = 1,
    val inviteeUserIds: List<Int>,
    val note: String? = null
)

@Serializable
data class RespondChallengeRequestDto(
    val accept: Boolean
)

@Serializable
data class ChallengeDayProgressDto(
    val date: String,
    val dayIndex: Int,
    val isQualified: Boolean,
    val isFuture: Boolean,
    val actualValue: Int,
    val targetValue: Int
)

@Serializable
data class ChallengeParticipantDto(
    val userId: Int,
    val name: String,
    val username: String,
    val avatarId: String = "avatar_1",
    val profileImageUrl: String? = null,
    val role: String = "INVITEE",
    val inviteStatus: String = "PENDING",
    val roundPoints: Int = 0,
    val weekStars: Int = 0,
    val totalQualifiedDays: Int = 0,
    val totalMetricValue: Int = 0,
    val currentRoundQualifiedDays: Int = 0,
    val hasMetCurrentRoundTarget: Boolean = false,
    val isCurrentUser: Boolean = false,
    val currentRoundDays: List<ChallengeDayProgressDto> = emptyList()
)

@Serializable
data class ChallengeRoundParticipantResultDto(
    val userId: Int,
    val name: String,
    val qualifiedDays: Int,
    val targetDays: Int,
    val metricValue: Int,
    val earnedPoint: Int,
    val isWeekStar: Boolean
)

@Serializable
data class ChallengeRoundDto(
    val roundNumber: Int,
    val startDate: String,
    val endDate: String,
    val status: String,
    val starUserId: Int? = null,
    val results: List<ChallengeRoundParticipantResultDto> = emptyList()
)

@Serializable
data class ChallengeDto(
    val id: String,
    val creatorId: Int,
    val title: String,
    val type: String,
    val targetDaysPerWeek: Int,
    val minWorkoutMinutes: Int = 20,
    val calorieTolerancePercent: Int = 5,
    val durationWeeks: Int = 1,
    val startDate: String? = null,
    val endDate: String? = null,
    val status: String,
    val note: String? = null,
    val winnerUserId: Int? = null,
    val isTie: Boolean = false,
    val currentRoundNumber: Int = 1,
    val daysRemainingInRound: Int = 0,
    val isGroup: Boolean = false,
    val myInviteStatus: String = "PENDING",
    val participants: List<ChallengeParticipantDto> = emptyList(),
    val createdAt: Long = 0L,
    val nextNudgeAvailableAtMs: Long? = null,
    val nudgeCooldownRemainingSeconds: Long = 0L
)

@Serializable
data class ChallengeDetailDto(
    val challenge: ChallengeDto,
    val rounds: List<ChallengeRoundDto> = emptyList()
)

@Serializable
data class ChallengeChampionDto(
    val rank: Int,
    val userId: Int,
    val name: String,
    val username: String,
    val avatarId: String = "avatar_1",
    val profileImageUrl: String? = null,
    val championshipsWon: Int = 0,
    val tieChampionships: Int = 0,
    val totalRoundPoints: Int = 0,
    val totalWeekStars: Int = 0,
    val totalChallengesCompleted: Int = 0,
    val isCurrentUser: Boolean = false
)

@Serializable
data class FriendChallengeH2HDto(
    val friendUserId: Int,
    val name: String,
    val username: String,
    val avatarId: String = "avatar_1",
    val profileImageUrl: String? = null,
    val totalChallengesTogether: Int = 0,
    val duelWins: Int = 0,
    val duelLosses: Int = 0,
    val duelTies: Int = 0,
    val myTotalRoundPoints: Int = 0,
    val friendTotalRoundPoints: Int = 0
)

@Serializable
data class ChallengesOverviewResponseDto(
    val pendingInvites: List<ChallengeDto> = emptyList(),
    val activeChallenges: List<ChallengeDto> = emptyList(),
    val completedChallenges: List<ChallengeDto> = emptyList(),
    val champions: List<ChallengeChampionDto> = emptyList(),
    val headToHead: List<FriendChallengeH2HDto> = emptyList(),
    val pendingInviteCount: Int = 0
)

@Serializable
data class ChallengeNudgeResponseDto(
    val sent: Boolean,
    val nudgedCount: Int = 0,
    val message: String = "",
    val nextNudgeAvailableAtMs: Long? = null,
    val retryAfterSeconds: Long = 0L
)

object HealthChallengeService {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val istanbulZone = ZoneId.of("Europe/Istanbul")
    private val nudgeCooldownMap = ConcurrentHashMap<String, Long>()
    internal const val NUDGE_COOLDOWN_MS = 6 * 60 * 60 * 1000L

    internal fun computeNudgeCooldown(lastNudgeAtMs: Long?, nowMs: Long): Pair<Long?, Long> {
        if (lastNudgeAtMs == null || lastNudgeAtMs <= 0L) return null to 0L
        val unlockAtMs = lastNudgeAtMs + NUDGE_COOLDOWN_MS
        val remainingMs = unlockAtMs - nowMs
        if (remainingMs <= 0L) return null to 0L
        val remainingSeconds = (remainingMs + 999L) / 1000L
        return unlockAtMs to remainingSeconds
    }

    data class DayEvaluationResult(
        val isQualified: Boolean,
        val actualValue: Int,
        val targetValue: Int,
        val adherenceMetric: Int
    )

    data class RoundParticipantInput(
        val userId: Int,
        val name: String,
        val qualifiedDays: Int,
        val metricValue: Int
    )

    data class OverallWinnerCandidate(
        val userId: Int,
        val roundPoints: Int,
        val totalQualifiedDays: Int,
        val totalMetricValue: Int
    )

    data class OverallWinnerDecision(
        val winnerUserId: Int?,
        val isTie: Boolean
    )

    fun isStepWorkoutRow(id: String, rawText: String): Boolean {
        return id.endsWith("_steps") ||
            id.contains("daily_steps", ignoreCase = true) ||
            rawText.contains("Adım • Günlük Hareket", ignoreCase = true) ||
            rawText.contains("Steps • Daily Movement", ignoreCase = true) ||
            rawText.contains("Steps • Daily Activity", ignoreCase = true)
    }

    fun evaluateWorkoutDay(totalWorkoutMinutes: Int, minWorkoutMinutes: Int): DayEvaluationResult {
        val safeTarget = minWorkoutMinutes.coerceAtLeast(1)
        val safeMinutes = totalWorkoutMinutes.coerceAtLeast(0)
        return DayEvaluationResult(
            isQualified = safeMinutes >= safeTarget,
            actualValue = safeMinutes,
            targetValue = safeTarget,
            adherenceMetric = safeMinutes
        )
    }

    fun evaluateCalorieDay(
        mealCount: Int,
        totalCalories: Int,
        goalCalories: Int,
        calorieTolerancePercent: Int
    ): DayEvaluationResult {
        val safeGoal = goalCalories.coerceAtLeast(800)
        val safeTol = calorieTolerancePercent.coerceIn(0, 50)
        val maxAllowed = floor(safeGoal * (1.0 + safeTol / 100.0)).toInt()
        val safeCalories = totalCalories.coerceAtLeast(0)
        val qualified = mealCount >= 1 && safeCalories <= maxAllowed
        val adherence = if (qualified) {
            100 - ((abs(safeCalories - safeGoal) * 100) / safeGoal).coerceIn(0, 100)
        } else {
            0
        }
        return DayEvaluationResult(
            isQualified = qualified,
            actualValue = safeCalories,
            targetValue = maxAllowed,
            adherenceMetric = adherence
        )
    }

    fun evaluateRoundResults(
        inputs: List<RoundParticipantInput>,
        targetDaysPerWeek: Int
    ): Pair<Int?, List<ChallengeRoundParticipantResultDto>> {
        if (inputs.isEmpty()) return null to emptyList()
        val winnersOfTarget = inputs.filter { it.qualifiedDays >= targetDaysPerWeek }
        val starUserId: Int? = if (winnersOfTarget.isNotEmpty()) {
            val sorted = winnersOfTarget.sortedWith(
                compareByDescending<RoundParticipantInput> { it.qualifiedDays }
                    .thenByDescending { it.metricValue }
            )
            val top = sorted.first()
            val second = sorted.getOrNull(1)
            if (second != null && second.qualifiedDays == top.qualifiedDays && second.metricValue == top.metricValue) {
                null
            } else {
                top.userId
            }
        } else {
            null
        }

        val results = inputs.map { input ->
            val earnedPoint = if (input.qualifiedDays >= targetDaysPerWeek) 1 else 0
            ChallengeRoundParticipantResultDto(
                userId = input.userId,
                name = input.name,
                qualifiedDays = input.qualifiedDays,
                targetDays = targetDaysPerWeek,
                metricValue = input.metricValue,
                earnedPoint = earnedPoint,
                isWeekStar = starUserId != null && input.userId == starUserId
            )
        }
        return starUserId to results
    }

    fun determineOverallWinner(candidates: List<OverallWinnerCandidate>): OverallWinnerDecision {
        if (candidates.isEmpty()) return OverallWinnerDecision(winnerUserId = null, isTie = false)
        if (candidates.size == 1) return OverallWinnerDecision(winnerUserId = candidates.first().userId, isTie = false)
        val sorted = candidates.sortedWith(
            compareByDescending<OverallWinnerCandidate> { it.roundPoints }
                .thenByDescending { it.totalQualifiedDays }
                .thenByDescending { it.totalMetricValue }
        )
        val top = sorted[0]
        val second = sorted[1]
        val isTie = top.roundPoints == second.roundPoints &&
            top.totalQualifiedDays == second.totalQualifiedDays &&
            top.totalMetricValue == second.totalMetricValue
        return if (isTie) {
            OverallWinnerDecision(winnerUserId = null, isTie = true)
        } else {
            OverallWinnerDecision(winnerUserId = top.userId, isTie = false)
        }
    }

    suspend fun getOverview(currentUserId: Int): ChallengesOverviewResponseDto {
        val today = LocalDate.now(istanbulZone)
        val overview = dbQuery {
            val myChallengeIds = HealthChallengeParticipantsTable
                .selectAll()
                .where { HealthChallengeParticipantsTable.userId eq currentUserId }
                .map { it[HealthChallengeParticipantsTable.challengeId].value }
                .distinct()

            if (myChallengeIds.isEmpty()) {
                return@dbQuery ChallengesOverviewResponseDto()
            }

            // Settle any active challenges whose rounds or end date have passed
            settleActiveChallengesInTx(myChallengeIds, today)

            val myChallenges = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id inList myChallengeIds }
                .orderBy(HealthChallengesTable.updatedAt to SortOrder.DESC)
                .map { rowToChallengeRecord(it) }

            val participantsByChallenge = loadParticipantsMap(myChallengeIds)
            val userIdsNeeded = participantsByChallenge.values.flatten().map { it.userId }.distinct()
            val usersMap = loadUsersMap(userIdsNeeded)

            // Build DTOs
            val allDtos = myChallenges.mapNotNull { ch ->
                val pRows = participantsByChallenge[ch.id].orEmpty()
                val myRow = pRows.firstOrNull { it.userId == currentUserId } ?: return@mapNotNull null
                if (myRow.inviteStatus == "LEFT" || myRow.inviteStatus == "DECLINED") {
                    return@mapNotNull null
                }
                buildChallengeDto(ch, pRows, usersMap, currentUserId, today)
            }

            val pendingInvites = allDtos.filter {
                (it.status == "PENDING" || it.status == "ACTIVE") && it.myInviteStatus == "PENDING"
            }
            val activeChallenges = allDtos.filter {
                it.myInviteStatus == "ACCEPTED" && (it.status == "ACTIVE" || it.status == "PENDING")
            }.sortedBy { it.status != "ACTIVE" }
            val completedChallenges = allDtos.filter { it.status == "COMPLETED" }

            // Compute Champions & Head-to-Head across user + their friends
            val followedIds = FollowerEntity.find { FollowersTable.followerId eq currentUserId }
                .map { it.followed.id.value }.toSet()
            val followerIds = FollowerEntity.find { FollowersTable.followedId eq currentUserId }
                .map { it.follower.id.value }.toSet()
            val socialUserIds = (followedIds + followerIds + currentUserId).toSet()

            // Find all completed challenges involving anyone in socialUserIds
            val socialChallengeIds = HealthChallengeParticipantsTable
                .selectAll()
                .where {
                    (HealthChallengeParticipantsTable.userId inList socialUserIds.toList()) and
                        (HealthChallengeParticipantsTable.inviteStatus eq "ACCEPTED")
                }
                .map { it[HealthChallengeParticipantsTable.challengeId].value }
                .distinct()

            if (socialChallengeIds.isNotEmpty()) {
                settleActiveChallengesInTx(socialChallengeIds, today)
            }

            val completedSocialChallenges = if (socialChallengeIds.isEmpty()) {
                emptyList()
            } else {
                HealthChallengesTable
                    .selectAll()
                    .where {
                        (HealthChallengesTable.id inList socialChallengeIds) and
                            (HealthChallengesTable.status eq "COMPLETED")
                    }
                    .map { rowToChallengeRecord(it) }
            }

            val completedSocialIds = completedSocialChallenges.map { it.id }
            val socialParticipantsMap = if (completedSocialIds.isEmpty()) {
                emptyMap()
            } else {
                loadParticipantsMap(completedSocialIds)
            }
            val socialAllUserIds = (socialUserIds + socialParticipantsMap.values.flatten().map { it.userId }).distinct()
            val socialUsersMap = loadUsersMap(socialAllUserIds)

            val champions = computeChampions(
                completedChallenges = completedSocialChallenges,
                participantsMap = socialParticipantsMap,
                usersMap = socialUsersMap,
                allowedUserIds = socialUserIds,
                currentUserId = currentUserId
            )

            val headToHead = computeHeadToHead(
                completedChallenges = completedSocialChallenges,
                participantsMap = socialParticipantsMap,
                usersMap = socialUsersMap,
                currentUserId = currentUserId
            )

            ChallengesOverviewResponseDto(
                pendingInvites = pendingInvites,
                activeChallenges = activeChallenges,
                completedChallenges = completedChallenges,
                champions = champions,
                headToHead = headToHead,
                pendingInviteCount = pendingInvites.size
            )
        }
        return overview
    }

    suspend fun getChallengeDetail(currentUserId: Int, challengeId: String): ChallengeDetailDto {
        val today = LocalDate.now(istanbulZone)
        return dbQuery {
            val chRow = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id eq challengeId }
                .firstOrNull()
                ?: throw NoSuchElementException("Challenge bulunamadı.")

            val participants = loadParticipantsMap(listOf(challengeId))[challengeId].orEmpty()
            if (participants.none { it.userId == currentUserId }) {
                throw IllegalArgumentException("Bu challenge'a erişim yetkiniz yok.")
            }

            settleActiveChallengesInTx(listOf(challengeId), today)

            val refreshedRow = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id eq challengeId }
                .first()
            val ch = rowToChallengeRecord(refreshedRow)
            val refreshedParticipants = loadParticipantsMap(listOf(challengeId))[challengeId].orEmpty()
            val usersMap = loadUsersMap(refreshedParticipants.map { it.userId }.distinct())

            val dto = buildChallengeDto(ch, refreshedParticipants, usersMap, currentUserId, today)
            val rounds = loadRounds(challengeId, ch, refreshedParticipants, usersMap, today)
            ChallengeDetailDto(challenge = dto, rounds = rounds)
        }
    }

    suspend fun createChallenge(creatorId: Int, request: CreateChallengeRequestDto): ChallengeDto {
        val normalizedType = request.type.trim().uppercase()
        if (normalizedType != "WORKOUT_DAYS" && normalizedType != "CALORIE_LIMIT") {
            throw IllegalArgumentException("Geçersiz challenge türü.")
        }
        val targetDays = request.targetDaysPerWeek.coerceIn(1, 7)
        val durationWeeks = request.durationWeeks.coerceIn(1, 52)
        val minWorkoutMinutes = request.minWorkoutMinutes.coerceIn(5, 300)
        val calorieTolerance = request.calorieTolerancePercent.coerceIn(0, 25)

        val inviteeIds = request.inviteeUserIds.distinct().filter { it != creatorId }
        if (inviteeIds.isEmpty()) {
            throw IllegalArgumentException("En az 1 arkadaş seçmelisin.")
        }
        if (inviteeIds.size > 10) {
            throw IllegalArgumentException("Bir challenge'a en fazla 10 arkadaş davet edebilirsin.")
        }

        val challengeId = UUID.randomUUID().toString()
        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now(istanbulZone)

        val defaultTitle = if (normalizedType == "WORKOUT_DAYS") {
            "Haftada $targetDays Gün Spor (${minWorkoutMinutes}dk)"
        } else {
            "Haftada $targetDays Gün Kalori (%$calorieTolerance)"
        }
        val finalTitle = request.title.trim().takeIf { it.isNotBlank() }?.take(120) ?: defaultTitle
        val finalNote = request.note?.trim()?.takeIf { it.isNotBlank() }?.take(250)

        val (createdDto, creatorName) = dbQuery {
            val creator = UserEntity.findById(creatorId)
                ?: throw NoSuchElementException("Kullanıcı bulunamadı.")

            val followedIds = FollowerEntity.find { FollowersTable.followerId eq creatorId }
                .map { it.followed.id.value }.toSet()
            val followerIds = FollowerEntity.find { FollowersTable.followedId eq creatorId }
                .map { it.follower.id.value }.toSet()
            val friendIds = followedIds + followerIds

            val invalidInvitees = inviteeIds.filterNot { friendIds.contains(it) }
            if (invalidInvitees.isNotEmpty()) {
                throw IllegalArgumentException("Yalnızca takip ettiğin veya seni takip eden arkadaşlarını davet edebilirsin.")
            }

            val existingInvitees = UsersTable
                .selectAll()
                .where { UsersTable.id inList inviteeIds }
                .map { it[UsersTable.id].value }
                .toSet()
            if (existingInvitees.size != inviteeIds.size) {
                throw IllegalArgumentException("Seçilen arkadaşlardan biri bulunamadı.")
            }

            HealthChallengesTable.insert {
                it[id] = challengeId
                it[HealthChallengesTable.creatorId] = creatorId
                it[title] = finalTitle
                it[type] = normalizedType
                it[targetDaysPerWeek] = targetDays
                it[HealthChallengesTable.minWorkoutMinutes] = minWorkoutMinutes
                it[calorieTolerancePercent] = calorieTolerance
                it[HealthChallengesTable.durationWeeks] = durationWeeks
                it[startDate] = null
                it[endDate] = null
                it[status] = "PENDING"
                it[note] = finalNote
                it[winnerUserId] = null
                it[isTie] = false
                it[createdAt] = nowMs
                it[updatedAt] = nowMs
            }

            HealthChallengeParticipantsTable.insert {
                it[HealthChallengeParticipantsTable.challengeId] = challengeId
                it[userId] = creatorId
                it[role] = "CREATOR"
                it[inviteStatus] = "ACCEPTED"
                it[joinedAt] = nowMs
                it[respondedAt] = nowMs
            }

            inviteeIds.forEach { inviteeId ->
                HealthChallengeParticipantsTable.insert {
                    it[HealthChallengeParticipantsTable.challengeId] = challengeId
                    it[userId] = inviteeId
                    it[role] = "INVITEE"
                    it[inviteStatus] = "PENDING"
                }
            }

            val chRow = HealthChallengesTable.selectAll().where { HealthChallengesTable.id eq challengeId }.first()
            val ch = rowToChallengeRecord(chRow)
            val pRows = loadParticipantsMap(listOf(challengeId))[challengeId].orEmpty()
            val usersMap = loadUsersMap(pRows.map { it.userId }.distinct())
            buildChallengeDto(ch, pRows, usersMap, creatorId, today) to creator.name
        }

        // Send push notification to invitees
        val cleanCreatorName = creatorName.substringBefore(" ").ifBlank { creatorName }
        val durationLabel = when (durationWeeks) {
            1 -> "1 haftalık"
            4 -> "1 aylık"
            12 -> "3 aylık"
            52 -> "1 yıllık"
            else -> "$durationWeeks haftalık"
        }
        val pushBody = "$cleanCreatorName sana $durationLabel \"$finalTitle\" challenge daveti gönderdi!"
        FcmService.sendPushToUsers(
            userIds = inviteeIds,
            title = "⚔️ Yeni Challenge Daveti",
            body = pushBody,
            data = mapOf(
                "type" to "CHALLENGE_INVITE",
                "targetTab" to "CHALLENGE",
                "challengeId" to challengeId,
                "actorName" to creatorName,
                "actorUserId" to creatorId.toString()
            ),
            targetApp = "HEALTHTRACK"
        )

        return createdDto
    }

    suspend fun respondToInvite(currentUserId: Int, challengeId: String, accept: Boolean): ChallengeDto {
        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now(istanbulZone)
        val todayIso = today.toString()

        data class RespondSideEffect(
            val dto: ChallengeDto,
            val creatorId: Int,
            val responderName: String,
            val challengeTitle: String,
            val notifyCreator: Boolean
        )

        val result = dbQuery {
            val chRow = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id eq challengeId }
                .firstOrNull()
                ?: throw NoSuchElementException("Challenge bulunamadı.")
            val ch = rowToChallengeRecord(chRow)

            val myParticipant = HealthChallengeParticipantsTable
                .selectAll()
                .where {
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.userId eq currentUserId)
                }
                .firstOrNull()
                ?: throw IllegalArgumentException("Bu challenge'a davetli değilsin.")

            val currentStatus = myParticipant[HealthChallengeParticipantsTable.inviteStatus]
            if (currentStatus != "PENDING") {
                throw IllegalStateException("Bu daveti zaten yanıtladın.")
            }

            if (ch.status == "CANCELLED" || ch.status == "COMPLETED" || ch.status == "DECLINED") {
                throw IllegalStateException("Bu challenge artık aktif değil.")
            }

            val responderName = UserEntity.findById(currentUserId)?.name ?: "Arkadaşın"

            if (accept) {
                HealthChallengeParticipantsTable.update({
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.userId eq currentUserId)
                }) {
                    it[inviteStatus] = "ACCEPTED"
                    it[joinedAt] = nowMs
                    it[respondedAt] = nowMs
                }

                if (ch.status == "PENDING") {
                    val endDate = today.plusDays(ch.durationWeeks * 7L - 1L).toString()
                    HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                        it[status] = "ACTIVE"
                        it[startDate] = todayIso
                        it[HealthChallengesTable.endDate] = endDate
                        it[updatedAt] = nowMs
                    }
                    // Create Round 1 record
                    HealthChallengeRoundsTable.insert {
                        it[HealthChallengeRoundsTable.challengeId] = challengeId
                        it[roundNumber] = 1
                        it[startDate] = todayIso
                        it[HealthChallengeRoundsTable.endDate] = today.plusDays(6).toString()
                        it[status] = "ACTIVE"
                    }
                } else {
                    HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                        it[updatedAt] = nowMs
                    }
                }
            } else {
                HealthChallengeParticipantsTable.update({
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.userId eq currentUserId)
                }) {
                    it[inviteStatus] = "DECLINED"
                    it[respondedAt] = nowMs
                }

                val remainingInvitees = HealthChallengeParticipantsTable
                    .selectAll()
                    .where {
                        (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                            (HealthChallengeParticipantsTable.role eq "INVITEE") and
                            (HealthChallengeParticipantsTable.inviteStatus inList listOf("PENDING", "ACCEPTED"))
                    }
                    .count()

                if (ch.status == "PENDING" && remainingInvitees == 0L) {
                    HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                        it[status] = "DECLINED"
                        it[updatedAt] = nowMs
                    }
                } else {
                    HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                        it[updatedAt] = nowMs
                    }
                }
            }

            val refreshedRow = HealthChallengesTable.selectAll().where { HealthChallengesTable.id eq challengeId }.first()
            val refreshed = rowToChallengeRecord(refreshedRow)
            val pRows = loadParticipantsMap(listOf(challengeId))[challengeId].orEmpty()
            val usersMap = loadUsersMap(pRows.map { it.userId }.distinct())
            val dto = buildChallengeDto(refreshed, pRows, usersMap, currentUserId, today)

            RespondSideEffect(
                dto = dto,
                creatorId = refreshed.creatorId,
                responderName = responderName,
                challengeTitle = refreshed.title,
                notifyCreator = refreshed.creatorId != currentUserId
            )
        }

        if (result.notifyCreator) {
            val cleanName = result.responderName.substringBefore(" ").ifBlank { result.responderName }
            val title = if (accept) "🔥 Challenge Başladı!" else "Challenge Daveti Yanıtlandı"
            val body = if (accept) {
                "$cleanName \"${result.challengeTitle}\" davetini kabul etti. 1. Hafta başladı!"
            } else {
                "$cleanName \"${result.challengeTitle}\" davetini reddetti."
            }
            FcmService.sendPushToUser(
                userId = result.creatorId,
                title = title,
                body = body,
                data = mapOf(
                    "type" to "CHALLENGE_UPDATE",
                    "targetTab" to "CHALLENGE",
                    "challengeId" to challengeId,
                    "actorName" to result.responderName,
                    "actorUserId" to currentUserId.toString()
                ),
                targetApp = "HEALTHTRACK"
            )
        }

        return result.dto
    }

    suspend fun leaveOrCancelChallenge(currentUserId: Int, challengeId: String) {
        val nowMs = System.currentTimeMillis()
        dbQuery {
            val chRow = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id eq challengeId }
                .firstOrNull()
                ?: throw NoSuchElementException("Challenge bulunamadı.")
            val ch = rowToChallengeRecord(chRow)

            val participant = HealthChallengeParticipantsTable
                .selectAll()
                .where {
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.userId eq currentUserId)
                }
                .firstOrNull()
                ?: throw IllegalArgumentException("Bu challenge'ın katılımcısı değilsin.")

            if (ch.status == "PENDING" && ch.creatorId == currentUserId) {
                HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                    it[status] = "CANCELLED"
                    it[updatedAt] = nowMs
                }
                return@dbQuery
            }

            if (ch.status != "ACTIVE" && ch.status != "PENDING") {
                throw IllegalStateException("Tamamlanmış bir challenge'dan ayrılınamaz.")
            }

            if (participant[HealthChallengeParticipantsTable.inviteStatus] != "LEFT") {
                HealthChallengeParticipantsTable.update({
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.userId eq currentUserId)
                }) {
                    it[inviteStatus] = "LEFT"
                    it[respondedAt] = nowMs
                }
            }

            val activeAcceptedCount = HealthChallengeParticipantsTable
                .selectAll()
                .where {
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.inviteStatus eq "ACCEPTED")
                }
                .count()

            val pendingCount = HealthChallengeParticipantsTable
                .selectAll()
                .where {
                    (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                        (HealthChallengeParticipantsTable.inviteStatus eq "PENDING")
                }
                .count()

            if (activeAcceptedCount < 2L && (ch.status == "ACTIVE" || pendingCount == 0L)) {
                HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                    it[status] = "CANCELLED"
                    it[updatedAt] = nowMs
                }
            } else {
                HealthChallengesTable.update({ HealthChallengesTable.id eq challengeId }) {
                    it[updatedAt] = nowMs
                }
            }
        }
    }

    suspend fun nudgeParticipants(currentUserId: Int, challengeId: String): ChallengeNudgeResponseDto {
        val cooldownKey = "$currentUserId:$challengeId"
        val nowMs = System.currentTimeMillis()
        val cachedLastNudge = nudgeCooldownMap[cooldownKey]
        val (cachedUnlockAtMs, cachedRemainingSec) = computeNudgeCooldown(cachedLastNudge, nowMs)
        if (cachedUnlockAtMs != null) {
            return ChallengeNudgeResponseDto(
                sent = false,
                nudgedCount = 0,
                message = "Aynı challenge için 6 saatte bir hatırlatma gönderebilirsin.",
                nextNudgeAvailableAtMs = cachedUnlockAtMs,
                retryAfterSeconds = cachedRemainingSec
            )
        }

        val today = LocalDate.now(istanbulZone)
        val (targetUserIds, senderName, challengeTitle, dbLastNudgeAt) = dbQuery {
            val chRow = HealthChallengesTable
                .selectAll()
                .where { HealthChallengesTable.id eq challengeId }
                .firstOrNull()
                ?: throw NoSuchElementException("Challenge bulunamadı.")
            val ch = rowToChallengeRecord(chRow)
            if (ch.status != "ACTIVE") {
                throw IllegalStateException("Yalnızca aktif challenge'larda dürtme gönderebilirsin.")
            }
            val pRows = loadParticipantsMap(listOf(challengeId))[challengeId].orEmpty()
            val me = pRows.firstOrNull { it.userId == currentUserId && it.inviteStatus == "ACCEPTED" }
                ?: throw IllegalArgumentException("Bu challenge'ın aktif katılımcısı değilsin.")

            val (_, dbCooldownRemainingSec) = computeNudgeCooldown(me.lastNudgeAt, nowMs)
            if (dbCooldownRemainingSec > 0L) {
                return@dbQuery NudgeLookupResult(emptyList(), "", ch.title, me.lastNudgeAt)
            }

            val startLocal = ch.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
            val roundNum = computeCurrentRoundNumber(ch, today)
            val rStart = startLocal.plusDays((roundNum - 1) * 7L)
            val rEnd = rStart.plusDays(6)

            val otherAccepted = pRows.filter { it.userId != currentUserId && it.inviteStatus == "ACCEPTED" }
            val behindUsers = otherAccepted.filter { p ->
                val qualified = countQualifiedDaysInRange(p.userId, ch, rStart, minOf(today, rEnd))
                qualified < ch.targetDaysPerWeek
            }.map { it.userId }

            val finalTargets = if (behindUsers.isNotEmpty()) behindUsers else otherAccepted.map { it.userId }
            val sender = UserEntity.findById(currentUserId)?.name ?: me.userId.toString()
            NudgeLookupResult(finalTargets, sender, ch.title, me.lastNudgeAt)
        }

        val effectiveLastNudge = maxOf(cachedLastNudge ?: 0L, dbLastNudgeAt ?: 0L).takeIf { it > 0L }
        val (unlockAtMs, remainingSec) = computeNudgeCooldown(effectiveLastNudge, nowMs)
        if (unlockAtMs != null) {
            if (effectiveLastNudge != null) {
                nudgeCooldownMap[cooldownKey] = effectiveLastNudge
            }
            return ChallengeNudgeResponseDto(
                sent = false,
                nudgedCount = 0,
                message = "Aynı challenge için 6 saatte bir hatırlatma gönderebilirsin.",
                nextNudgeAvailableAtMs = unlockAtMs,
                retryAfterSeconds = remainingSec
            )
        }

        if (targetUserIds.isEmpty()) {
            return ChallengeNudgeResponseDto(
                sent = false,
                nudgedCount = 0,
                message = "Dürtülecek aktif katılımcı bulunamadı."
            )
        }

        nudgeCooldownMap[cooldownKey] = nowMs
        dbQuery {
            HealthChallengeParticipantsTable.update({
                (HealthChallengeParticipantsTable.challengeId eq challengeId) and
                    (HealthChallengeParticipantsTable.userId eq currentUserId)
            }) {
                it[lastNudgeAt] = nowMs
            }
        }
        val cleanName = senderName.substringBefore(" ").ifBlank { senderName }
        FcmService.sendPushToUsers(
            userIds = targetUserIds,
            title = "⚡ $cleanName seni dürttü!",
            body = "\"$challengeTitle\" challenge'ında bu haftanın hedefi için harekete geçme zamanı!",
            data = mapOf(
                "type" to "CHALLENGE_UPDATE",
                "targetTab" to "CHALLENGE",
                "challengeId" to challengeId,
                "actorName" to senderName,
                "actorUserId" to currentUserId.toString()
            ),
            targetApp = "HEALTHTRACK"
        )

        return ChallengeNudgeResponseDto(
            sent = true,
            nudgedCount = targetUserIds.size,
            message = "${targetUserIds.size} kişiye hatırlatma gönderildi ⚡",
            nextNudgeAvailableAtMs = nowMs + NUDGE_COOLDOWN_MS,
            retryAfterSeconds = NUDGE_COOLDOWN_MS / 1000L
        )
    }

    private data class NudgeLookupResult(
        val targetUserIds: List<Int>,
        val senderName: String,
        val challengeTitle: String,
        val dbLastNudgeAt: Long?
    )

    // ───────────────────────────────────────────────────────────────
    // Internal Database Records & Helpers
    // ───────────────────────────────────────────────────────────────

    private data class ChallengeRecord(
        val id: String,
        val creatorId: Int,
        val title: String,
        val type: String,
        val targetDaysPerWeek: Int,
        val minWorkoutMinutes: Int,
        val calorieTolerancePercent: Int,
        val durationWeeks: Int,
        val startDate: String?,
        val endDate: String?,
        val status: String,
        val note: String?,
        val winnerUserId: Int?,
        val isTie: Boolean,
        val createdAt: Long
    )

    private data class ParticipantRecord(
        val challengeId: String,
        val userId: Int,
        val role: String,
        val inviteStatus: String,
        val roundPoints: Int,
        val weekStars: Int,
        val totalQualifiedDays: Int,
        val totalMetricValue: Int,
        val lastNudgeAt: Long? = null
    )

    private data class UserSummary(
        val id: Int,
        val name: String,
        val username: String,
        val avatarId: String,
        val profileImageUrl: String?
    )

    private fun rowToChallengeRecord(row: ResultRow): ChallengeRecord = ChallengeRecord(
        id = row[HealthChallengesTable.id].value,
        creatorId = row[HealthChallengesTable.creatorId].value,
        title = row[HealthChallengesTable.title],
        type = row[HealthChallengesTable.type],
        targetDaysPerWeek = row[HealthChallengesTable.targetDaysPerWeek],
        minWorkoutMinutes = row[HealthChallengesTable.minWorkoutMinutes],
        calorieTolerancePercent = row[HealthChallengesTable.calorieTolerancePercent],
        durationWeeks = row[HealthChallengesTable.durationWeeks],
        startDate = row[HealthChallengesTable.startDate],
        endDate = row[HealthChallengesTable.endDate],
        status = row[HealthChallengesTable.status],
        note = row[HealthChallengesTable.note],
        winnerUserId = row[HealthChallengesTable.winnerUserId]?.value,
        isTie = row[HealthChallengesTable.isTie],
        createdAt = row[HealthChallengesTable.createdAt]
    )

    private fun loadParticipantsMap(challengeIds: List<String>): Map<String, List<ParticipantRecord>> {
        if (challengeIds.isEmpty()) return emptyMap()
        return HealthChallengeParticipantsTable
            .selectAll()
            .where { HealthChallengeParticipantsTable.challengeId inList challengeIds }
            .orderBy(HealthChallengeParticipantsTable.id to SortOrder.ASC)
            .map {
                ParticipantRecord(
                    challengeId = it[HealthChallengeParticipantsTable.challengeId].value,
                    userId = it[HealthChallengeParticipantsTable.userId].value,
                    role = it[HealthChallengeParticipantsTable.role],
                    inviteStatus = it[HealthChallengeParticipantsTable.inviteStatus],
                    roundPoints = it[HealthChallengeParticipantsTable.roundPoints],
                    weekStars = it[HealthChallengeParticipantsTable.weekStars],
                    totalQualifiedDays = it[HealthChallengeParticipantsTable.totalQualifiedDays],
                    totalMetricValue = it[HealthChallengeParticipantsTable.totalMetricValue],
                    lastNudgeAt = it[HealthChallengeParticipantsTable.lastNudgeAt]
                )
            }
            .groupBy { it.challengeId }
    }

    private fun loadUsersMap(userIds: List<Int>): Map<Int, UserSummary> {
        if (userIds.isEmpty()) return emptyMap()
        return UsersTable
            .selectAll()
            .where { UsersTable.id inList userIds }
            .associate {
                val id = it[UsersTable.id].value
                id to UserSummary(
                    id = id,
                    name = it[UsersTable.name],
                    username = it[UsersTable.username],
                    avatarId = it[UsersTable.avatarId],
                    profileImageUrl = it[UsersTable.profileImageUrl]
                )
            }
    }

    private fun settleActiveChallengesInTx(challengeIds: List<String>, today: LocalDate) {
        if (challengeIds.isEmpty()) return
        val activeChallenges = HealthChallengesTable
            .selectAll()
            .where {
                (HealthChallengesTable.id inList challengeIds) and
                    (HealthChallengesTable.status eq "ACTIVE")
            }
            .map { rowToChallengeRecord(it) }

        if (activeChallenges.isEmpty()) return

        val participantsMap = loadParticipantsMap(activeChallenges.map { it.id })
        val allUserIds = participantsMap.values.flatten().map { it.userId }.distinct()
        val usersMap = loadUsersMap(allUserIds)
        val nowMs = System.currentTimeMillis()

        activeChallenges.forEach { ch ->
            val startStr = ch.startDate ?: return@forEach
            val startLocal = runCatching { LocalDate.parse(startStr) }.getOrNull() ?: return@forEach
            val endLocal = ch.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: startLocal.plusDays(ch.durationWeeks * 7L - 1L)

            val acceptedParticipants = participantsMap[ch.id].orEmpty()
                .filter { it.inviteStatus == "ACCEPTED" }
            if (acceptedParticipants.isEmpty()) return@forEach

            val existingRounds = HealthChallengeRoundsTable
                .selectAll()
                .where { HealthChallengeRoundsTable.challengeId eq ch.id }
                .associateBy { it[HealthChallengeRoundsTable.roundNumber] }

            var anyRoundSettled = false
            for (r in 1..ch.durationWeeks) {
                val rStart = startLocal.plusDays((r - 1) * 7L)
                val rEnd = rStart.plusDays(6)
                val existing = existingRounds[r]
                val existingStatus = existing?.get(HealthChallengeRoundsTable.status)

                if (today.isAfter(rEnd) && existingStatus != "COMPLETED") {
                    val inputs = acceptedParticipants.map { p ->
                        val days = evaluateParticipantDaysInRange(p.userId, ch, rStart, rEnd, today)
                        RoundParticipantInput(
                            userId = p.userId,
                            name = usersMap[p.userId]?.name ?: "Kullanıcı",
                            qualifiedDays = days.count { it.isQualified },
                            metricValue = days.sumOf { it.metricValue }
                        )
                    }
                    val (starUserId, results) = evaluateRoundResults(inputs, ch.targetDaysPerWeek)
                    val resultsJsonStr = json.encodeToString(results)

                    if (existing == null) {
                        HealthChallengeRoundsTable.insert {
                            it[HealthChallengeRoundsTable.challengeId] = ch.id
                            it[roundNumber] = r
                            it[startDate] = rStart.toString()
                            it[endDate] = rEnd.toString()
                            it[status] = "COMPLETED"
                            it[HealthChallengeRoundsTable.starUserId] = starUserId
                            it[resultsJson] = resultsJsonStr
                            it[completedAt] = nowMs
                        }
                    } else {
                        HealthChallengeRoundsTable.update({
                            (HealthChallengeRoundsTable.challengeId eq ch.id) and
                                (HealthChallengeRoundsTable.roundNumber eq r)
                        }) {
                            it[status] = "COMPLETED"
                            it[HealthChallengeRoundsTable.starUserId] = starUserId
                            it[resultsJson] = resultsJsonStr
                            it[completedAt] = nowMs
                        }
                    }
                    anyRoundSettled = true
                }
            }

            if (anyRoundSettled) {
                // Recompute cumulative participant totals cleanly from all COMPLETED rounds (idempotent)
                val completedRounds = HealthChallengeRoundsTable
                    .selectAll()
                    .where {
                        (HealthChallengeRoundsTable.challengeId eq ch.id) and
                            (HealthChallengeRoundsTable.status eq "COMPLETED")
                    }
                    .map { row ->
                        runCatching {
                            json.decodeFromString<List<ChallengeRoundParticipantResultDto>>(
                                row[HealthChallengeRoundsTable.resultsJson]
                            )
                        }.getOrDefault(emptyList())
                    }
                    .flatten()

                val totalsByUser = completedRounds.groupBy { it.userId }
                acceptedParticipants.forEach { p ->
                    val userResults = totalsByUser[p.userId].orEmpty()
                    HealthChallengeParticipantsTable.update({
                        (HealthChallengeParticipantsTable.challengeId eq ch.id) and
                            (HealthChallengeParticipantsTable.userId eq p.userId)
                    }) {
                        it[roundPoints] = userResults.sumOf { r -> r.earnedPoint }
                        it[weekStars] = userResults.count { r -> r.isWeekStar }
                        it[totalQualifiedDays] = userResults.sumOf { r -> r.qualifiedDays }
                        it[totalMetricValue] = userResults.sumOf { r -> r.metricValue }
                    }
                }
            }

            // Ensure current active round row exists if challenge hasn't ended yet
            if (!today.isAfter(endLocal)) {
                val activeRoundNum = computeCurrentRoundNumber(ch, today)
                val activeRoundExists = HealthChallengeRoundsTable
                    .selectAll()
                    .where {
                        (HealthChallengeRoundsTable.challengeId eq ch.id) and
                            (HealthChallengeRoundsTable.roundNumber eq activeRoundNum)
                    }
                    .count() > 0
                if (!activeRoundExists) {
                    val rStart = startLocal.plusDays((activeRoundNum - 1) * 7L)
                    val rEnd = rStart.plusDays(6)
                    HealthChallengeRoundsTable.insert {
                        it[HealthChallengeRoundsTable.challengeId] = ch.id
                        it[roundNumber] = activeRoundNum
                        it[startDate] = rStart.toString()
                        it[endDate] = rEnd.toString()
                        it[status] = "ACTIVE"
                    }
                }
            } else {
                // Complete the challenge and compute overall winner
                val refreshedParticipants = loadParticipantsMap(listOf(ch.id))[ch.id].orEmpty()
                    .filter { it.inviteStatus == "ACCEPTED" }
                val decision = determineOverallWinner(
                    refreshedParticipants.map {
                        OverallWinnerCandidate(
                            userId = it.userId,
                            roundPoints = it.roundPoints,
                            totalQualifiedDays = it.totalQualifiedDays,
                            totalMetricValue = it.totalMetricValue
                        )
                    }
                )
                HealthChallengesTable.update({ HealthChallengesTable.id eq ch.id }) {
                    it[status] = "COMPLETED"
                    it[winnerUserId] = decision.winnerUserId
                    it[isTie] = decision.isTie
                    it[updatedAt] = nowMs
                }
            }
        }
    }

    private data class EvaluatedDayInternal(
        val dateIso: String,
        val dayIndex: Int,
        val isQualified: Boolean,
        val isFuture: Boolean,
        val actualValue: Int,
        val targetValue: Int,
        val metricValue: Int
    )

    private fun evaluateParticipantDaysInRange(
        userId: Int,
        ch: ChallengeRecord,
        rStart: LocalDate,
        rEnd: LocalDate,
        today: LocalDate
    ): List<EvaluatedDayInternal> {
        val startIso = rStart.toString()
        val endIso = rEnd.toString()

        return if (ch.type == "WORKOUT_DAYS") {
            val minutesByDate = HealthWorkoutsTable
                .selectAll()
                .where {
                    (HealthWorkoutsTable.userId eq userId) and
                        (HealthWorkoutsTable.isDeleted eq false) and
                        (HealthWorkoutsTable.date greaterEq startIso) and
                        (HealthWorkoutsTable.date lessEq endIso)
                }
                .mapNotNull { row ->
                    val wId = row[HealthWorkoutsTable.id].value
                    val rawText = row[HealthWorkoutsTable.rawText]
                    if (isStepWorkoutRow(wId, rawText)) {
                        null
                    } else {
                        row[HealthWorkoutsTable.date] to row[HealthWorkoutsTable.durationMinutes]
                    }
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, list) -> list.sum() }

            (0..6).map { offset ->
                val d = rStart.plusDays(offset.toLong())
                val dIso = d.toString()
                val isFuture = d.isAfter(today)
                val eval = evaluateWorkoutDay(minutesByDate[dIso] ?: 0, ch.minWorkoutMinutes)
                EvaluatedDayInternal(
                    dateIso = dIso,
                    dayIndex = offset + 1,
                    isQualified = if (isFuture) false else eval.isQualified,
                    isFuture = isFuture,
                    actualValue = if (isFuture) 0 else eval.actualValue,
                    targetValue = eval.targetValue,
                    metricValue = if (isFuture) 0 else eval.adherenceMetric
                )
            }
        } else {
            val goalCalories = HealthNutritionGoalsTable
                .selectAll()
                .where {
                    (HealthNutritionGoalsTable.userId eq userId) and
                        (HealthNutritionGoalsTable.isDeleted eq false)
                }
                .firstOrNull()
                ?.get(HealthNutritionGoalsTable.calories)
                ?: 2000

            data class FoodAgg(var calories: Int = 0, var mealCount: Int = 0)
            val foodByDate = HashMap<String, FoodAgg>()
            HealthFoodLogsTable
                .selectAll()
                .where {
                    (HealthFoodLogsTable.userId eq userId) and
                        (HealthFoodLogsTable.isDeleted eq false) and
                        (HealthFoodLogsTable.date greaterEq startIso) and
                        (HealthFoodLogsTable.date lessEq endIso)
                }
                .forEach { row ->
                    val cal = row[HealthFoodLogsTable.totalCalories]
                    val itemsJson = row[HealthFoodLogsTable.itemsJson].trim()
                    if (cal > 0 || (itemsJson.isNotEmpty() && itemsJson != "[]")) {
                        val agg = foodByDate.getOrPut(row[HealthFoodLogsTable.date]) { FoodAgg() }
                        agg.calories += cal.coerceAtLeast(0)
                        agg.mealCount += 1
                    }
                }

            (0..6).map { offset ->
                val d = rStart.plusDays(offset.toLong())
                val dIso = d.toString()
                val isFuture = d.isAfter(today)
                val agg = foodByDate[dIso]
                val eval = evaluateCalorieDay(
                    mealCount = agg?.mealCount ?: 0,
                    totalCalories = agg?.calories ?: 0,
                    goalCalories = goalCalories,
                    calorieTolerancePercent = ch.calorieTolerancePercent
                )
                EvaluatedDayInternal(
                    dateIso = dIso,
                    dayIndex = offset + 1,
                    isQualified = if (isFuture) false else eval.isQualified,
                    isFuture = isFuture,
                    actualValue = if (isFuture) 0 else eval.actualValue,
                    targetValue = eval.targetValue,
                    metricValue = if (isFuture) 0 else eval.adherenceMetric
                )
            }
        }
    }

    private fun countQualifiedDaysInRange(
        userId: Int,
        ch: ChallengeRecord,
        rStart: LocalDate,
        rEndInclusive: LocalDate
    ): Int {
        val days = evaluateParticipantDaysInRange(userId, ch, rStart, rStart.plusDays(6), rEndInclusive)
        return days.count { it.isQualified }
    }

    private fun computeCurrentRoundNumber(ch: ChallengeRecord, today: LocalDate): Int {
        val startLocal = ch.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return 1
        if (today.isBefore(startLocal)) return 1
        val daysElapsed = ChronoUnit.DAYS.between(startLocal, today).toInt()
        return ((daysElapsed / 7) + 1).coerceIn(1, ch.durationWeeks)
    }

    private fun buildChallengeDto(
        ch: ChallengeRecord,
        pRows: List<ParticipantRecord>,
        usersMap: Map<Int, UserSummary>,
        currentUserId: Int,
        today: LocalDate
    ): ChallengeDto {
        val currentRound = if (ch.status == "ACTIVE") computeCurrentRoundNumber(ch, today) else ch.durationWeeks
        val startLocal = ch.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val currentRoundStart = startLocal?.plusDays((currentRound - 1) * 7L)
        val currentRoundEnd = currentRoundStart?.plusDays(6)

        val daysRemaining = if (ch.status == "ACTIVE" && currentRoundEnd != null && !today.isAfter(currentRoundEnd)) {
            ChronoUnit.DAYS.between(today, currentRoundEnd).toInt() + 1
        } else {
            0
        }

        val participantDtos = pRows
            .filter { it.inviteStatus != "LEFT" }
            .map { p ->
                val u = usersMap[p.userId]
                val currentDays = if (ch.status == "ACTIVE" && p.inviteStatus == "ACCEPTED" && currentRoundStart != null && currentRoundEnd != null) {
                    evaluateParticipantDaysInRange(p.userId, ch, currentRoundStart, currentRoundEnd, today).map {
                        ChallengeDayProgressDto(
                            date = it.dateIso,
                            dayIndex = it.dayIndex,
                            isQualified = it.isQualified,
                            isFuture = it.isFuture,
                            actualValue = it.actualValue,
                            targetValue = it.targetValue
                        )
                    }
                } else {
                    emptyList()
                }
                val currentRoundQualified = currentDays.count { it.isQualified }

                ChallengeParticipantDto(
                    userId = p.userId,
                    name = u?.name ?: "Kullanıcı",
                    username = u?.username ?: "",
                    avatarId = u?.avatarId ?: "avatar_1",
                    profileImageUrl = u?.profileImageUrl,
                    role = p.role,
                    inviteStatus = p.inviteStatus,
                    roundPoints = p.roundPoints,
                    weekStars = p.weekStars,
                    totalQualifiedDays = p.totalQualifiedDays,
                    totalMetricValue = p.totalMetricValue,
                    currentRoundQualifiedDays = currentRoundQualified,
                    hasMetCurrentRoundTarget = currentRoundQualified >= ch.targetDaysPerWeek,
                    isCurrentUser = p.userId == currentUserId,
                    currentRoundDays = currentDays
                )
            }
            .sortedWith(
                compareByDescending<ChallengeParticipantDto> { it.inviteStatus == "ACCEPTED" }
                    .thenByDescending { it.roundPoints }
                    .thenByDescending { it.currentRoundQualifiedDays }
                    .thenByDescending { it.isCurrentUser }
            )

        val myParticipantRecord = pRows.firstOrNull { it.userId == currentUserId }
        val myInviteStatus = myParticipantRecord?.inviteStatus ?: "PENDING"
        val nonDeclinedCount = pRows.count { it.inviteStatus != "DECLINED" && it.inviteStatus != "LEFT" }
        val lastNudge = maxOf(
            myParticipantRecord?.lastNudgeAt ?: 0L,
            nudgeCooldownMap["$currentUserId:${ch.id}"] ?: 0L
        ).takeIf { it > 0L }
        val (nextNudgeAt, cooldownSec) = if (ch.status == "ACTIVE") {
            computeNudgeCooldown(lastNudge, System.currentTimeMillis())
        } else {
            null to 0L
        }

        return ChallengeDto(
            id = ch.id,
            creatorId = ch.creatorId,
            title = ch.title,
            type = ch.type,
            targetDaysPerWeek = ch.targetDaysPerWeek,
            minWorkoutMinutes = ch.minWorkoutMinutes,
            calorieTolerancePercent = ch.calorieTolerancePercent,
            durationWeeks = ch.durationWeeks,
            startDate = ch.startDate,
            endDate = ch.endDate,
            status = ch.status,
            note = ch.note,
            winnerUserId = ch.winnerUserId,
            isTie = ch.isTie,
            currentRoundNumber = if (ch.status == "PENDING") 1 else currentRound,
            daysRemainingInRound = daysRemaining,
            isGroup = nonDeclinedCount >= 3 || pRows.size >= 3,
            myInviteStatus = myInviteStatus,
            participants = participantDtos,
            createdAt = ch.createdAt,
            nextNudgeAvailableAtMs = nextNudgeAt,
            nudgeCooldownRemainingSeconds = cooldownSec
        )
    }

    private fun loadRounds(
        challengeId: String,
        ch: ChallengeRecord,
        pRows: List<ParticipantRecord>,
        usersMap: Map<Int, UserSummary>,
        today: LocalDate
    ): List<ChallengeRoundDto> {
        val dbRounds = HealthChallengeRoundsTable
            .selectAll()
            .where { HealthChallengeRoundsTable.challengeId eq challengeId }
            .orderBy(HealthChallengeRoundsTable.roundNumber to SortOrder.ASC)
            .map { row ->
                val roundNum = row[HealthChallengeRoundsTable.roundNumber]
                val status = row[HealthChallengeRoundsTable.status]
                val rStartStr = row[HealthChallengeRoundsTable.startDate]
                val rEndStr = row[HealthChallengeRoundsTable.endDate]
                val results = if (status == "COMPLETED") {
                    runCatching {
                        json.decodeFromString<List<ChallengeRoundParticipantResultDto>>(
                            row[HealthChallengeRoundsTable.resultsJson]
                        )
                    }.getOrDefault(emptyList())
                } else {
                    val rStart = LocalDate.parse(rStartStr)
                    val rEnd = LocalDate.parse(rEndStr)
                    pRows.filter { it.inviteStatus == "ACCEPTED" }.map { p ->
                        val days = evaluateParticipantDaysInRange(p.userId, ch, rStart, rEnd, today)
                        ChallengeRoundParticipantResultDto(
                            userId = p.userId,
                            name = usersMap[p.userId]?.name ?: "Kullanıcı",
                            qualifiedDays = days.count { it.isQualified },
                            targetDays = ch.targetDaysPerWeek,
                            metricValue = days.sumOf { it.metricValue },
                            earnedPoint = if (days.count { it.isQualified } >= ch.targetDaysPerWeek) 1 else 0,
                            isWeekStar = false
                        )
                    }
                }
                ChallengeRoundDto(
                    roundNumber = roundNum,
                    startDate = rStartStr,
                    endDate = rEndStr,
                    status = status,
                    starUserId = row[HealthChallengeRoundsTable.starUserId]?.value,
                    results = results
                )
            }
        return dbRounds
    }

    private fun computeChampions(
        completedChallenges: List<ChallengeRecord>,
        participantsMap: Map<String, List<ParticipantRecord>>,
        usersMap: Map<Int, UserSummary>,
        allowedUserIds: Set<Int>,
        currentUserId: Int
    ): List<ChallengeChampionDto> {
        data class Acc(
            var championshipsWon: Int = 0,
            var tieChampionships: Int = 0,
            var totalRoundPoints: Int = 0,
            var totalWeekStars: Int = 0,
            var totalCompleted: Int = 0
        )
        val stats = HashMap<Int, Acc>()

        completedChallenges.forEach { ch ->
            val accepted = participantsMap[ch.id].orEmpty().filter { it.inviteStatus == "ACCEPTED" }
            if (accepted.isEmpty()) return@forEach

            val topPoints = accepted.maxOfOrNull { it.roundPoints } ?: 0
            val topQual = accepted.filter { it.roundPoints == topPoints }.maxOfOrNull { it.totalQualifiedDays } ?: 0
            val topMetric = accepted.filter { it.roundPoints == topPoints && it.totalQualifiedDays == topQual }
                .maxOfOrNull { it.totalMetricValue } ?: 0

            accepted.forEach { p ->
                if (!allowedUserIds.contains(p.userId)) return@forEach
                val acc = stats.getOrPut(p.userId) { Acc() }
                acc.totalCompleted += 1
                acc.totalRoundPoints += p.roundPoints
                acc.totalWeekStars += p.weekStars
                if (!ch.isTie && ch.winnerUserId == p.userId) {
                    acc.championshipsWon += 1
                } else if (ch.isTie && p.roundPoints == topPoints && p.totalQualifiedDays == topQual && p.totalMetricValue == topMetric) {
                    acc.tieChampionships += 1
                }
            }
        }

        val sorted = stats.entries
            .mapNotNull { (userId, acc) ->
                val user = usersMap[userId] ?: return@mapNotNull null
                ChallengeChampionDto(
                    rank = 0,
                    userId = userId,
                    name = user.name,
                    username = user.username,
                    avatarId = user.avatarId,
                    profileImageUrl = user.profileImageUrl,
                    championshipsWon = acc.championshipsWon,
                    tieChampionships = acc.tieChampionships,
                    totalRoundPoints = acc.totalRoundPoints,
                    totalWeekStars = acc.totalWeekStars,
                    totalChallengesCompleted = acc.totalCompleted,
                    isCurrentUser = userId == currentUserId
                )
            }
            .sortedWith(
                compareByDescending<ChallengeChampionDto> { it.championshipsWon }
                    .thenByDescending { it.totalRoundPoints }
                    .thenByDescending { it.totalWeekStars }
                    .thenByDescending { it.totalChallengesCompleted }
            )

        return sorted.mapIndexed { idx, item -> item.copy(rank = idx + 1) }
    }

    private fun computeHeadToHead(
        completedChallenges: List<ChallengeRecord>,
        participantsMap: Map<String, List<ParticipantRecord>>,
        usersMap: Map<Int, UserSummary>,
        currentUserId: Int
    ): List<FriendChallengeH2HDto> {
        data class H2HAcc(
            var totalTogether: Int = 0,
            var duelWins: Int = 0,
            var duelLosses: Int = 0,
            var duelTies: Int = 0,
            var myPoints: Int = 0,
            var friendPoints: Int = 0
        )
        val map = HashMap<Int, H2HAcc>()

        completedChallenges.forEach { ch ->
            val accepted = participantsMap[ch.id].orEmpty().filter { it.inviteStatus == "ACCEPTED" }
            val me = accepted.firstOrNull { it.userId == currentUserId } ?: return@forEach
            val isDuel = accepted.size == 2

            accepted.filter { it.userId != currentUserId }.forEach { opponent ->
                val acc = map.getOrPut(opponent.userId) { H2HAcc() }
                acc.totalTogether += 1
                acc.myPoints += me.roundPoints
                acc.friendPoints += opponent.roundPoints
                if (isDuel) {
                    when {
                        ch.isTie -> acc.duelTies += 1
                        ch.winnerUserId == currentUserId -> acc.duelWins += 1
                        ch.winnerUserId == opponent.userId -> acc.duelLosses += 1
                    }
                }
            }
        }

        return map.entries
            .mapNotNull { (friendId, acc) ->
                val user = usersMap[friendId] ?: return@mapNotNull null
                FriendChallengeH2HDto(
                    friendUserId = friendId,
                    name = user.name,
                    username = user.username,
                    avatarId = user.avatarId,
                    profileImageUrl = user.profileImageUrl,
                    totalChallengesTogether = acc.totalTogether,
                    duelWins = acc.duelWins,
                    duelLosses = acc.duelLosses,
                    duelTies = acc.duelTies,
                    myTotalRoundPoints = acc.myPoints,
                    friendTotalRoundPoints = acc.friendPoints
                )
            }
            .sortedWith(
                compareByDescending<FriendChallengeH2HDto> { it.totalChallengesTogether }
                    .thenByDescending { it.duelWins }
            )
    }
}
