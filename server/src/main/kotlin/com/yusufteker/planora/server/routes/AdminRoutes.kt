package com.yusufteker.planora.server.routes

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.yusufteker.planora.server.AppConfig
import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.*
import com.yusufteker.planora.server.service.CloudinaryService
import com.yusufteker.planora.server.service.FcmService
import com.yusufteker.planora.shared.api.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.time.Instant
import java.time.temporal.ChronoUnit

private fun isHealthTrackPlatform(platform: String): Boolean =
    platform.startsWith("HEALTHTRACK", ignoreCase = true)

private fun matchesTargetApp(platform: String, targetApp: String): Boolean =
    when (targetApp.uppercase()) {
        "HEALTHTRACK" -> isHealthTrackPlatform(platform)
        "BOTH" -> true
        else -> !isHealthTrackPlatform(platform)
    }

private fun targetAppDisplayName(targetApp: String): String =
    when (targetApp.uppercase()) {
        "HEALTHTRACK" -> "HealthTrack"
        "BOTH" -> "Planora & HealthTrack"
        else -> "Planora"
    }

private data class UserFcmDeviceCounts(
    val total: Long,
    val planora: Long,
    val healthTrack: Long
)

private fun countUserFcmDevices(userId: Int): UserFcmDeviceCounts {
    val platforms = FcmTokensTable.selectAll()
        .where { FcmTokensTable.userId eq userId }
        .map { it[FcmTokensTable.platform] }
    val healthCount = platforms.count { isHealthTrackPlatform(it) }.toLong()
    val total = platforms.size.toLong()
    return UserFcmDeviceCounts(
        total = total,
        planora = total - healthCount,
        healthTrack = healthCount
    )
}

/**
 * Admin yönetim rotaları.
 * Hem `X-Admin-Secret` başlığı hem de `ADMIN` (veya bildirim rotaları için `NOTIFIER`) rolüne sahip JWT Bearer token ile korunur.
 */
fun Route.adminRoutes() {

    /**
     * İstek sahibinin yetki rolünü ("ADMIN", "NOTIFIER" vb.) çözümler.
     * `X-Admin-Secret` geçerliyse doğrudan "ADMIN" döner; aksi halde JWT doğrulanır ve veritabanındaki güncel rolü kontrol edilir.
     */
    suspend fun ApplicationCall.resolveAuthorizedRole(): String? {
        // 1. X-Admin-Secret başlığı kontrolü
        val secretHeader = request.headers["X-Admin-Secret"]
        if (!secretHeader.isNullOrBlank() && secretHeader == AppConfig.adminSecretKey) {
            return "ADMIN"
        }

        // 2. JWT Bearer token doğrulaması ve veritabanından anlık rol kontrolü
        val authHeader = request.headers["Authorization"]
        if (!authHeader.isNullOrBlank() && authHeader.startsWith("Bearer ", ignoreCase = true)) {
            val token = authHeader.removePrefix("Bearer ").trim()
            try {
                val verifier = JWT.require(Algorithm.HMAC256(AppConfig.jwtSecret))
                    .withIssuer(AppConfig.jwtIssuer)
                    .build()
                val decoded = verifier.verify(token)
                val userId = decoded.getClaim("userId")?.asInt()
                if (userId != null) {
                    val dbRole = dbQuery {
                        UserEntity.findById(userId)?.role
                    }
                    if (dbRole != null) {
                        return dbRole.uppercase().trim()
                    }
                }
                val claimRole = decoded.getClaim("role")?.asString()
                if (!claimRole.isNullOrBlank()) {
                    return claimRole.uppercase().trim()
                }
            } catch (_: Exception) {}
        }

        return null
    }

    /**
     * Yalnızca tam yetkili ADMIN kullanıcıların erişebileceği rotaları korur.
     */
    suspend fun ApplicationCall.ensureAdminAuthorized(): Boolean {
        val role = resolveAuthorizedRole()
        if (role == "ADMIN") return true

        respond(HttpStatusCode.Forbidden, "Yetkisiz erişim: Bu işlem yalnızca ADMIN yetkisiyle gerçekleştirilebilir.")
        return false
    }

    /**
     * Hem ADMIN hem de bildirim gönderme yetkisi verilmiş NOTIFIER rolündeki kullanıcıların erişebileceği rotaları korur.
     */
    suspend fun ApplicationCall.ensurePushAuthorized(): Boolean {
        val role = resolveAuthorizedRole()
        if (role == "ADMIN" || role == "NOTIFIER") return true

        respond(HttpStatusCode.Forbidden, "Yetkisiz erişim: Bu işlem için ADMIN veya NOTIFIER yetkisi gereklidir.")
        return false
    }

    /**
     * Web tabanlı Bildirim Konsolu ve Sağlık/Görev Yönetim Portalı (HTML) sayfasını sunar.
     * Hem `/` hem de `/push-panel` ve `/admin/panel` adreslerinden doğrudan tarayıcıyla erişilebilir.
     */
    suspend fun ApplicationCall.servePushPanelHtml() {
        val webStream = this::class.java.classLoader.getResourceAsStream("web/index.html")
        if (webStream != null) {
            val htmlContent = webStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            respondText(htmlContent, ContentType.Text.Html.withCharset(Charsets.UTF_8), HttpStatusCode.OK)
            return
        }
        val htmlStream = this::class.java.classLoader.getResourceAsStream("admin/push-panel.html")
        if (htmlStream == null) {
            respond(HttpStatusCode.NotFound, "Portal kaynağı bulunamadı.")
            return
        }
        val htmlContent = htmlStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        respondText(htmlContent, ContentType.Text.Html.withCharset(Charsets.UTF_8), HttpStatusCode.OK)
    }

    get("/push-panel") {
        call.respondRedirect("/portal", permanent = false)
    }

    get("/admin-panel") {
        call.respondRedirect("/portal", permanent = false)
    }

    get("/portal") {
        call.servePushPanelHtml()
    }

    get("/legacy-push-panel") {
        val htmlStream = this::class.java.classLoader.getResourceAsStream("admin/push-panel.html")
        if (htmlStream == null) {
            call.respond(HttpStatusCode.NotFound, "Eski push paneli bulunamadı.")
            return@get
        }
        val htmlContent = htmlStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        call.respondText(htmlContent, ContentType.Text.Html.withCharset(Charsets.UTF_8), HttpStatusCode.OK)
    }

    route("/admin") {
        get("/panel") {
            call.servePushPanelHtml()
        }

        /**
         * GET /admin/stats
         * Sistem genelindeki toplam kullanıcı, görev, oda, post ve premium kullanıcı sayılarını döner.
         */
        get("/stats") {
            if (!call.ensureAdminAuthorized()) return@get

            val stats = dbQuery {
                val totalUsers = UserEntity.count()
                val totalTasks = TaskEntity.count()
                val totalRooms = PlanRoomEntity.count()
                val totalPosts = PostEntity.count()
                val totalPremiumUsers = UserEntity.find { UsersTable.isPremium eq true }.count()
                val platforms = FcmTokensTable.selectAll().map { it[FcmTokensTable.platform] }
                val totalFcmDevices = platforms.size.toLong()
                val healthTrackFcmDevices = platforms.count { isHealthTrackPlatform(it) }.toLong()
                val planoraFcmDevices = totalFcmDevices - healthTrackFcmDevices

                AdminDashboardStatsDto(
                    totalUsers = totalUsers,
                    totalTasks = totalTasks,
                    totalRooms = totalRooms,
                    totalPosts = totalPosts,
                    totalPremiumUsers = totalPremiumUsers,
                    totalFcmDevices = totalFcmDevices,
                    planoraFcmDevices = planoraFcmDevices,
                    healthTrackFcmDevices = healthTrackFcmDevices
                )
            }

            call.respond(HttpStatusCode.OK, stats)
        }

        /**
         * GET /admin/users
         * Kullanıcıları arar ve listeler. İsteğe bağlı `?query=ahmet` parametresi alır.
         */
        get("/users") {
            if (!call.ensureAdminAuthorized()) return@get

            val queryParam = call.request.queryParameters["query"]?.trim()?.lowercase()

            val users = dbQuery {
                val entities = if (!queryParam.isNullOrBlank()) {
                    UserEntity.find {
                        (UsersTable.username.lowerCase() like "%$queryParam%") or
                        (UsersTable.email.lowerCase() like "%$queryParam%") or
                        (UsersTable.name.lowerCase() like "%$queryParam%")
                    }.limit(100)
                } else {
                    UserEntity.all().limit(100)
                }

                entities.map { user ->
                    val taskCount = TasksTable.selectAll().where { TasksTable.creatorId eq user.id.value }.count()
                    val roomCount = PlanRoomMembersTable.selectAll().where { PlanRoomMembersTable.userId eq user.id.value }.count()
                    val fcmCounts = countUserFcmDevices(user.id.value)

                    AdminUserSummaryDto(
                        id = user.id.value,
                        name = user.name,
                        username = user.username,
                        email = user.email,
                        role = user.role,
                        isPremium = user.isPremiumActive(),
                        premiumUntil = user.premiumUntil?.toString(),
                        createdAt = user.createdAt.toString(),
                        taskCount = taskCount,
                        roomCount = roomCount,
                        fcmDeviceCount = fcmCounts.total,
                        planoraFcmDeviceCount = fcmCounts.planora,
                        healthTrackFcmDeviceCount = fcmCounts.healthTrack
                    )
                }
            }

            call.respond(HttpStatusCode.OK, users)
        }

        /**
         * GET /admin/users/{id}/tasks
         * Belirtilen kullanıcının görevlerini listeler.
         */
        get("/users/{id}/tasks") {
            if (!call.ensureAdminAuthorized()) return@get

            val targetId = call.parameters["id"]?.toIntOrNull()
            if (targetId == null) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz kullanıcı ID")
                return@get
            }

            val result = dbQuery {
                val user = UserEntity.findById(targetId) ?: return@dbQuery null
                val taskEntities = TaskEntity.find { TasksTable.creatorId eq targetId }.toList()

                val tasksList = taskEntities.map { entity ->
                    TaskDto(
                        id = entity.id.value,
                        creatorId = targetId,
                        title = entity.title,
                        description = entity.description,
                        startTime = entity.startTime,
                        endTime = entity.endTime,
                        type = entity.type,
                        status = entity.status,
                        visibility = entity.visibility,
                        sharedRoomIds = emptyList(),
                        isRecurring = entity.isRecurring,
                        recurrenceRule = entity.recurrenceRule,
                        isFlexible = entity.isFlexible,
                        isOptional = entity.isOptional,
                        isPostponable = entity.isPostponable,
                        isAllDay = entity.isAllDay,
                        aiMetadata = null,
                        reminders = emptyList(),
                        specificDetails = null,
                        tags = emptyList(),
                        color = entity.color,
                        parentId = entity.parentId,
                        participants = emptyList()
                    )
                }

                AdminUserTasksResponse(
                    userId = user.id.value,
                    username = user.username,
                    tasks = tasksList
                )
            }

            if (result == null) {
                call.respond(HttpStatusCode.NotFound, "Kullanıcı bulunamadı")
            } else {
                call.respond(HttpStatusCode.OK, result)
            }
        }

        /**
         * PUT /admin/users/{id}/role
         * Kullanıcının rolünü (ADMIN, NOTIFIER veya USER) günceller.
         */
        put("/users/{id}/role") {
            if (!call.ensureAdminAuthorized()) return@put

            val targetId = call.parameters["id"]?.toIntOrNull()
            if (targetId == null) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz kullanıcı ID")
                return@put
            }

            val request = try {
                call.receive<UpdateUserRoleRequest>()
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz istek gövdesi")
                return@put
            }

            val targetRole = request.role.uppercase().trim()
            if (targetRole != "ADMIN" && targetRole != "NOTIFIER" && targetRole != "USER") {
                call.respond(HttpStatusCode.BadRequest, "Rol sadece 'ADMIN', 'NOTIFIER' veya 'USER' olabilir")
                return@put
            }

            val updatedUser = dbQuery {
                val user = UserEntity.findById(targetId) ?: return@dbQuery null
                user.role = targetRole

                val taskCount = TasksTable.selectAll().where { TasksTable.creatorId eq user.id.value }.count()
                val roomCount = PlanRoomMembersTable.selectAll().where { PlanRoomMembersTable.userId eq user.id.value }.count()
                val fcmCounts = countUserFcmDevices(user.id.value)

                AdminUserSummaryDto(
                    id = user.id.value,
                    name = user.name,
                    username = user.username,
                    email = user.email,
                    role = user.role,
                    isPremium = user.isPremiumActive(),
                    premiumUntil = user.premiumUntil?.toString(),
                    createdAt = user.createdAt.toString(),
                    taskCount = taskCount,
                    roomCount = roomCount,
                    fcmDeviceCount = fcmCounts.total,
                    planoraFcmDeviceCount = fcmCounts.planora,
                    healthTrackFcmDeviceCount = fcmCounts.healthTrack
                )
            }

            if (updatedUser == null) {
                call.respond(HttpStatusCode.NotFound, "Kullanıcı bulunamadı")
            } else {
                call.respond(HttpStatusCode.OK, updatedUser)
            }
        }

        /**
         * DELETE /admin/users/{id}
         * Kullanıcıyı ve onunla ilişkili olan tüm görevleri, odaları, katılımları,
         * postları ve hesap verilerini veritabanından kalıcı olarak siler.
         */
        delete("/users/{id}") {
            if (!call.ensureAdminAuthorized()) return@delete

            val targetId = call.parameters["id"]?.toIntOrNull()
            if (targetId == null) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz kullanıcı ID")
                return@delete
            }

            val deletedInfo = dbQuery {
                val user = UserEntity.findById(targetId) ?: return@dbQuery null
                val username = user.username
                val profileImageUrl = deleteUserAccountInternal(targetId)
                username to profileImageUrl
            }

            if (deletedInfo == null) {
                call.respond(HttpStatusCode.NotFound, "Silinecek kullanıcı bulunamadı.")
            } else {
                val (deletedUsername, deletedProfileImageUrl) = deletedInfo
                if (!deletedProfileImageUrl.isNullOrBlank()) {
                    CloudinaryService.deleteImageByUrl(deletedProfileImageUrl)
                }
                call.respond(
                    HttpStatusCode.OK,
                    AdminDeleteUserResponse(
                        success = true,
                        message = "'@$deletedUsername' kullanıcısı ve ona ait tüm görev, grup ve veri kayıtları başarıyla silindi."
                    )
                )
            }
        }

        /**
         * POST /admin/users/set-premium
         * Belirtilen kullanıcıya (email veya userId) manuel olarak Premium tanımlar veya kaldırır.
         */
        post("/users/set-premium") {
            if (!call.ensureAdminAuthorized()) return@post

            val request = try {
                call.receive<SetPremiumRequest>()
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz istek gövdesi: ${e.message}")
                return@post
            }

            val userEntity = dbQuery {
                if (request.userId != null) {
                    UserEntity.findById(request.userId!!)
                } else if (!request.email.isNullOrBlank()) {
                    UserEntity.find { UsersTable.email eq request.email!!.lowercase().trim() }.firstOrNull()
                } else {
                    null
                }
            }

            if (userEntity == null) {
                call.respond(HttpStatusCode.NotFound, "Belirtilen kullanıcı (email veya ID) bulunamadı.")
                return@post
            }

            val premiumUntil = if (request.isPremium && request.days != null && request.days!! > 0) {
                Instant.now().plus(request.days!!.toLong(), ChronoUnit.DAYS)
            } else {
                null
            }

            dbQuery {
                userEntity.isPremium = request.isPremium
                userEntity.premiumUntil = premiumUntil

                val now = Instant.now()
                if (request.isPremium) {
                    SubscriptionEntity.new {
                        this.user = userEntity
                        this.appId = "ecosystem"
                        this.planId = if (request.days != null && request.days!! > 0) "admin_grant_${request.days}d" else "admin_grant_lifetime"
                        this.provider = "ADMIN_GRANT"
                        this.status = "ACTIVE"
                        this.autoRenew = false
                        this.startedAt = now
                        this.expiresAt = premiumUntil
                        this.createdAt = now
                        this.updatedAt = now
                    }
                } else {
                    SubscriptionEntity.find {
                        (SubscriptionsTable.userId eq userEntity.id) and (SubscriptionsTable.status eq "ACTIVE")
                    }.forEach { sub ->
                        sub.status = "CANCELLED"
                        sub.autoRenew = false
                        sub.updatedAt = now
                    }
                }
            }

            val message = if (request.isPremium) {
                if (premiumUntil != null) {
                    "Kullanıcıya ${request.days} günlük Premium başarıyla tanımlandı."
                } else {
                    "Kullanıcıya süresiz/kalıcı Premium başarıyla tanımlandı."
                }
            } else {
                "Kullanıcının Premium durumu başarıyla kaldırıldı."
            }

            call.respond(
                HttpStatusCode.OK,
                SetPremiumResponse(
                    success = true,
                    message = message,
                    userId = userEntity.id.value,
                    email = userEntity.email,
                    isPremium = userEntity.isPremium,
                    premiumUntil = premiumUntil?.toString()
                )
            )
        }

        /**
         * GET /admin/push-targets
         * Bildirim gönderme yetkisi olanların (ADMIN veya NOTIFIER) alıcı seçebilmesi için
         * kullanıcıların özet bilgilerini ve aktif FCM cihaz sayılarını listeler.
         */
        get("/push-targets") {
            if (!call.ensurePushAuthorized()) return@get

            val queryParam = call.request.queryParameters["query"]?.trim()?.lowercase()

            val targets = dbQuery {
                val entities = if (!queryParam.isNullOrBlank()) {
                    UserEntity.find {
                        (UsersTable.username.lowerCase() like "%$queryParam%") or
                        (UsersTable.email.lowerCase() like "%$queryParam%") or
                        (UsersTable.name.lowerCase() like "%$queryParam%")
                    }.limit(100)
                } else {
                    UserEntity.all().limit(100)
                }

                entities.map { user ->
                    val fcmCounts = countUserFcmDevices(user.id.value)

                    AdminUserSummaryDto(
                        id = user.id.value,
                        name = user.name,
                        username = user.username,
                        email = user.email,
                        role = user.role,
                        isPremium = user.isPremiumActive(),
                        premiumUntil = null,
                        createdAt = user.createdAt.toString(),
                        taskCount = 0,
                        roomCount = 0,
                        fcmDeviceCount = fcmCounts.total,
                        planoraFcmDeviceCount = fcmCounts.planora,
                        healthTrackFcmDeviceCount = fcmCounts.healthTrack
                    )
                }
            }

            call.respond(HttpStatusCode.OK, targets)
        }

        /**
         * POST /admin/push
         * Belirli bir kullanıcıya (userId, username veya email) ya da tüm kullanıcılara push bildirimi gönderir.
         * Hem ADMIN hem de NOTIFIER rolündeki kullanıcılar tarafından çağrılabilir.
         */
        post("/push") {
            if (!call.ensurePushAuthorized()) return@post

            val request = try {
                call.receive<AdminSendPushRequest>()
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz istek gövdesi: ${e.message}")
                return@post
            }

            if (request.title.isBlank() || request.body.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, "Başlık (title) ve içerik (body) boş bırakılamaz.")
                return@post
            }

            val targetApp = request.targetApp.uppercase().trim().ifBlank { "PLANORA" }
            if (targetApp !in setOf("PLANORA", "HEALTHTRACK", "BOTH")) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    "Geçersiz hedef uygulama (targetApp). 'PLANORA', 'HEALTHTRACK' veya 'BOTH' olmalıdır."
                )
                return@post
            }

            val targetAppLabel = targetAppDisplayName(targetApp)
            val pushData = request.data ?: emptyMap()

            if (request.broadcastAll) {
                val targetUserIds = dbQuery {
                    FcmTokensTable.selectAll()
                        .filter { matchesTargetApp(it[FcmTokensTable.platform], targetApp) }
                        .map { it[FcmTokensTable.userId].value }
                        .distinct()
                }

                if (targetUserIds.isEmpty()) {
                    call.respond(
                        HttpStatusCode.OK,
                        AdminSendPushResponse(
                            success = false,
                            message = "$targetAppLabel için kayıtlı aktif FCM cihazı olan kullanıcı bulunamadı.",
                            recipientCount = 0
                        )
                    )
                    return@post
                }

                FcmService.sendPushToUsers(targetUserIds, request.title, request.body, pushData, targetApp = targetApp)

                call.respond(
                    HttpStatusCode.OK,
                    AdminSendPushResponse(
                        success = true,
                        message = "$targetAppLabel üzerinden ${targetUserIds.size} kullanıcıya genel bildirim başarıyla iletildi.",
                        recipientCount = targetUserIds.size
                    )
                )
                return@post
            }

            // Tekil kullanıcı arama (userId, username veya email)
            val targetUserId = request.userId
            val targetUsername = request.username?.trim()
            val targetEmail = request.email?.lowercase()?.trim()

            val user = dbQuery {
                if (targetUserId != null) {
                    UserEntity.findById(targetUserId)
                } else if (!targetUsername.isNullOrBlank()) {
                    UserEntity.find { UsersTable.username eq targetUsername }.firstOrNull()
                } else if (!targetEmail.isNullOrBlank()) {
                    UserEntity.find { UsersTable.email eq targetEmail }.firstOrNull()
                } else {
                    null
                }
            }

            if (user == null) {
                call.respond(HttpStatusCode.NotFound, "Belirtilen kullanıcı bulunamadı.")
                return@post
            }

            val matchingTokenCount = dbQuery {
                FcmTokenEntity.find { FcmTokensTable.userId eq user.id.value }
                    .count { matchesTargetApp(it.platform, targetApp) }
                    .toLong()
            }

            if (matchingTokenCount == 0L) {
                call.respond(
                    HttpStatusCode.OK,
                    AdminSendPushResponse(
                        success = false,
                        message = "'${user.username}' kullanıcısı bulundu fakat $targetAppLabel için kayıtlı aktif FCM cihaz/token'ı yok.",
                        recipientCount = 0
                    )
                )
                return@post
            }

            FcmService.sendPushToUser(user.id.value, request.title, request.body, pushData, targetApp = targetApp)

            call.respond(
                HttpStatusCode.OK,
                AdminSendPushResponse(
                    success = true,
                    message = "'${user.username}' kullanıcısına $targetAppLabel üzerinden ($matchingTokenCount cihaz) bildirim başarıyla gönderildi.",
                    recipientCount = 1
                )
            )
        }

        /**
         * GET /admin/app-configs
         * Tüm kayıtlı uygulamalar (Planora, HealthTrack ve sonradan eklenenler) için Force Update ayarlarını döner.
         */
        get("/app-configs") {
            if (!call.ensureAdminAuthorized()) return@get

            val configs = dbQuery {
                val existing = AppConfigEntity.all().associateBy { it.id.value }
                val allAppIds = (listOf("planora", "healthtrack") + existing.keys).distinct()
                allAppIds.map { appId ->
                    val entity = existing[appId]
                    val appLabel = when (appId) {
                        "healthtrack" -> "HealthTrack"
                        "planora" -> "Planora"
                        else -> appId.replaceFirstChar { it.uppercase() }
                    }
                    AdminAppConfigDto(
                        appId = appId,
                        minSupportedVersion = entity?.minSupportedVersion ?: "1.0.0",
                        latestVersion = entity?.latestVersion ?: "1.0.0",
                        forceUpdateTitleTr = entity?.forceUpdateTitleTr ?: "Zorunlu Güncelleme",
                        forceUpdateTitleEn = entity?.forceUpdateTitleEn ?: "Update Required",
                        forceUpdateMessageTr = entity?.forceUpdateMessageTr
                            ?: "$appLabel uygulamasını kullanmaya devam edebilmek için lütfen son sürüme güncelleyin.",
                        forceUpdateMessageEn = entity?.forceUpdateMessageEn
                            ?: "Please update $appLabel to the latest version to continue using the application.",
                        storeUrlAndroid = entity?.storeUrlAndroid ?: "",
                        storeUrlIos = entity?.storeUrlIos ?: "",
                        updatedAt = entity?.updatedAt?.toString()
                    )
                }
            }
            call.respond(HttpStatusCode.OK, configs)
        }

        /**
         * PUT /admin/app-configs/{appId}
         * Belirtilen uygulama için Force Update versiyonlarını oluşturur veya günceller.
         */
        put("/app-configs/{appId}") {
            if (!call.ensureAdminAuthorized()) return@put

            val appId = call.parameters["appId"]?.lowercase()?.trim()
            if (appId.isNullOrBlank() || !appId.matches(Regex("^[a-z0-9_-]{2,50}$"))) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz appId. Sadece küçük harf, rakam, '-' ve '_' içermelidir (2-50 karakter).")
                return@put
            }

            val req = try {
                call.receive<UpdateAppConfigRequest>()
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz istek gövdesi: ${e.message}")
                return@put
            }

            val updated = dbQuery {
                val now = Instant.now()
                val existing = AppConfigEntity.findById(appId)
                val appLabel = when (appId) {
                    "healthtrack" -> "HealthTrack"
                    "planora" -> "Planora"
                    else -> appId.replaceFirstChar { it.uppercase() }
                }
                val entity = existing ?: AppConfigEntity.new(appId) {
                    forceUpdateTitleTr = "Zorunlu Güncelleme"
                    forceUpdateTitleEn = "Update Required"
                    forceUpdateMessageTr = "$appLabel uygulamasını kullanmaya devam edebilmek için lütfen son sürüme güncelleyin."
                    forceUpdateMessageEn = "Please update $appLabel to the latest version to continue using the application."
                }
                entity.minSupportedVersion = req.minSupportedVersion.trim()
                entity.latestVersion = req.latestVersion.trim()
                req.forceUpdateTitleTr?.trim()?.takeIf { it.isNotBlank() }?.let { entity.forceUpdateTitleTr = it }
                req.forceUpdateTitleEn?.trim()?.takeIf { it.isNotBlank() }?.let { entity.forceUpdateTitleEn = it }
                req.forceUpdateMessageTr?.trim()?.takeIf { it.isNotBlank() }?.let { entity.forceUpdateMessageTr = it }
                req.forceUpdateMessageEn?.trim()?.takeIf { it.isNotBlank() }?.let { entity.forceUpdateMessageEn = it }
                req.storeUrlAndroid?.trim()?.let { entity.storeUrlAndroid = it }
                req.storeUrlIos?.trim()?.let { entity.storeUrlIos = it }
                entity.updatedAt = now

                AdminAppConfigDto(
                    appId = entity.id.value,
                    minSupportedVersion = entity.minSupportedVersion,
                    latestVersion = entity.latestVersion,
                    forceUpdateTitleTr = entity.forceUpdateTitleTr,
                    forceUpdateTitleEn = entity.forceUpdateTitleEn,
                    forceUpdateMessageTr = entity.forceUpdateMessageTr,
                    forceUpdateMessageEn = entity.forceUpdateMessageEn,
                    storeUrlAndroid = entity.storeUrlAndroid,
                    storeUrlIos = entity.storeUrlIos,
                    updatedAt = entity.updatedAt.toString()
                )
            }

            call.respond(HttpStatusCode.OK, updated)
        }

        /**
         * GET /admin/subscription-plans
         * Tüm uygulamaların (veya ?appId= ile filtrelenmiş) abonelik planlarını listeler.
         */
        get("/subscription-plans") {
            if (!call.ensureAdminAuthorized()) return@get

            val appIdFilter = call.request.queryParameters["appId"]?.lowercase()?.trim()?.takeIf { it.isNotBlank() }
            val plans = dbQuery {
                val query = if (appIdFilter != null) {
                    SubscriptionPlanEntity.find { SubscriptionPlansTable.appId eq appIdFilter }
                } else {
                    SubscriptionPlanEntity.all()
                }
                query.orderBy(
                    SubscriptionPlansTable.appId to SortOrder.ASC,
                    SubscriptionPlansTable.sortOrder to SortOrder.ASC
                ).map { entity ->
                    AdminSubscriptionPlanDto(
                        id = entity.id.value,
                        appId = entity.appId,
                        name = entity.name,
                        priceText = entity.priceText,
                        priceAmount = entity.priceAmount,
                        currency = entity.currency,
                        period = entity.period,
                        discountPercentage = entity.discountPercentage,
                        isPopular = entity.isPopular,
                        description = entity.description,
                        originalPriceText = entity.originalPriceText,
                        isLimitedTimeOffer = entity.isLimitedTimeOffer,
                        offerBadgeText = entity.offerBadgeText,
                        storeOfferId = entity.storeOfferId,
                        isActive = entity.isActive,
                        sortOrder = entity.sortOrder,
                        updatedAt = entity.updatedAt.toString()
                    )
                }
            }
            call.respond(HttpStatusCode.OK, plans)
        }

        /**
         * PUT /admin/subscription-plans/{planId}
         * Abonelik planı oluşturur veya mevcut planı günceller.
         */
        put("/subscription-plans/{planId}") {
            if (!call.ensureAdminAuthorized()) return@put

            val planId = call.parameters["planId"]?.trim()
            if (planId.isNullOrBlank() || !planId.matches(Regex("^[a-zA-Z0-9_-]{3,100}$"))) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz planId. 3-100 karakter, harf/rakam/'-'/'_' olmalıdır.")
                return@put
            }

            val req = try {
                call.receive<UpsertSubscriptionPlanRequest>()
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz istek gövdesi: ${e.message}")
                return@put
            }

            val normalizedAppId = req.appId.lowercase().trim()
            if (!normalizedAppId.matches(Regex("^[a-z0-9_-]{2,50}$"))) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz appId.")
                return@put
            }
            val normalizedPeriod = if (req.period.uppercase().trim() == "ANNUAL") "ANNUAL" else "MONTHLY"

            val saved = dbQuery {
                val now = Instant.now()
                val entity = SubscriptionPlanEntity.findById(planId) ?: SubscriptionPlanEntity.new(planId) {
                    appId = normalizedAppId
                    name = req.name.trim()
                    priceText = req.priceText.trim()
                    priceAmount = req.priceAmount
                }
                entity.appId = normalizedAppId
                entity.name = req.name.trim()
                entity.priceText = req.priceText.trim()
                entity.priceAmount = req.priceAmount
                entity.currency = req.currency.trim().ifBlank { "₺" }
                entity.period = normalizedPeriod
                entity.discountPercentage = req.discountPercentage.coerceIn(0, 99)
                entity.isPopular = req.isPopular
                entity.description = req.description.trim()
                entity.originalPriceText = req.originalPriceText?.trim()?.takeIf { it.isNotBlank() }
                entity.isLimitedTimeOffer = req.isLimitedTimeOffer
                entity.offerBadgeText = req.offerBadgeText?.trim()?.takeIf { it.isNotBlank() }
                entity.storeOfferId = req.storeOfferId?.trim()?.takeIf { it.isNotBlank() }
                entity.isActive = req.isActive
                entity.sortOrder = req.sortOrder
                entity.updatedAt = now

                AdminSubscriptionPlanDto(
                    id = entity.id.value,
                    appId = entity.appId,
                    name = entity.name,
                    priceText = entity.priceText,
                    priceAmount = entity.priceAmount,
                    currency = entity.currency,
                    period = entity.period,
                    discountPercentage = entity.discountPercentage,
                    isPopular = entity.isPopular,
                    description = entity.description,
                    originalPriceText = entity.originalPriceText,
                    isLimitedTimeOffer = entity.isLimitedTimeOffer,
                    offerBadgeText = entity.offerBadgeText,
                    storeOfferId = entity.storeOfferId,
                    isActive = entity.isActive,
                    sortOrder = entity.sortOrder,
                    updatedAt = entity.updatedAt.toString()
                )
            }
            call.respond(HttpStatusCode.OK, saved)
        }

        /**
         * DELETE /admin/subscription-plans/{planId}
         * Belirtilen abonelik planını siler.
         */
        delete("/subscription-plans/{planId}") {
            if (!call.ensureAdminAuthorized()) return@delete

            val planId = call.parameters["planId"]?.trim()
            if (planId.isNullOrBlank()) {
                call.respond(HttpStatusCode.BadRequest, "Geçersiz planId.")
                return@delete
            }

            val deleted = dbQuery {
                val entity = SubscriptionPlanEntity.findById(planId)
                if (entity != null) {
                    entity.delete()
                    true
                } else false
            }

            if (!deleted) {
                call.respond(HttpStatusCode.NotFound, "Plan bulunamadı: $planId")
                return@delete
            }

            call.respond(HttpStatusCode.OK, mapOf("deleted" to true, "planId" to planId))
        }
    }
}
