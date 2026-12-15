package com.yusufteker.planora.admin.data

import com.yusufteker.planora.shared.api.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AdminUserStreakDto(
    val userId: Int,
    val name: String,
    val username: String,
    val email: String,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val lastActiveDate: String? = null,
    val activeDatesLast14: List<String> = emptyList(),
    val foodDaysCount: Int = 0,
    val workoutDaysCount: Int = 0,
    val weightDaysCount: Int = 0,
    val adminBackfillCount: Int = 0
)

@Serializable
data class AdminAdjustStreakRequest(
    val userId: Int,
    val targetStreakDays: Int? = null,
    val addDate: String? = null,
    val clearAdminBackfills: Boolean = false
)

@Serializable
data class AdminNeonPresetDto(
    val id: String,
    val title: String,
    val description: String,
    val category: String = "READ",
    val sql: String,
    val isWrite: Boolean = false
)

@Serializable
data class AdminNeonQueryRequest(
    val presetId: String? = null,
    val customSql: String? = null,
    val allowWrite: Boolean = false
)

@Serializable
data class AdminNeonQueryResponse(
    val success: Boolean,
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val affectedRows: Int = 0,
    val durationMs: Long = 0,
    val executedSql: String = "",
    val error: String? = null
)

/**
 * Planora Admin API istemcisi.
 * Ktor backend'deki /admin rotaları ile haberleşir.
 */
class AdminApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    var baseUrl: String = "https://healthtrack-38ke.onrender.com"
    var adminToken: String? = null
    var adminSecretKey: String = ""

    private val client = HttpClient {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 30_000
        }
        defaultRequest {
            contentType(ContentType.Application.Json)
        }
    }

    private fun HttpRequestBuilder.attachAuth() {
        if (!adminToken.isNullOrBlank()) {
            header(HttpHeaders.Authorization, "Bearer $adminToken")
        }
        if (adminSecretKey.isNotBlank()) {
            header("X-Admin-Secret", adminSecretKey)
        }
    }

    /**
     * Admin hesabı ile giriş yapar ve dönen JWT token'ı saklar.
     */
    suspend fun login(identifier: String, password: String): Result<AuthResponse> = runCatching {
        val response = client.post("$baseUrl/auth/login") {
            setBody(AuthRequest(identifier = identifier, password = password))
        }
        if (!response.status.isSuccess()) {
            throw Exception("Giriş başarısız: HTTP ${response.status.value}")
        }
        val auth = response.body<AuthResponse>()
        if (auth.role != "ADMIN" && adminSecretKey.isBlank()) {
            throw Exception("Bu hesaba ait ADMIN rolü bulunmuyor!")
        }
        adminToken = auth.accessToken
        auth
    }

    /**
     * Genel sistem istatistiklerini getirir.
     */
    suspend fun getStats(): Result<AdminDashboardStatsDto> = runCatching {
        val response = client.get("$baseUrl/admin/stats") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("İstatistikler alınamadı: HTTP ${response.status.value}")
        }
        response.body<AdminDashboardStatsDto>()
    }

    /**
     * Kullanıcıları arar ve listeler.
     */
    suspend fun searchUsers(query: String? = null): Result<List<AdminUserSummaryDto>> = runCatching {
        val response = client.get("$baseUrl/admin/users") {
            attachAuth()
            if (!query.isNullOrBlank()) {
                parameter("query", query)
            }
        }
        if (!response.status.isSuccess()) {
            throw Exception("Kullanıcılar alınamadı: HTTP ${response.status.value}")
        }
        response.body<List<AdminUserSummaryDto>>()
    }

    /**
     * Seçilen kullanıcının görevlerini getirir.
     */
    suspend fun getUserTasks(userId: Int): Result<AdminUserTasksResponse> = runCatching {
        val response = client.get("$baseUrl/admin/users/$userId/tasks") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("Görevler alınamadı: HTTP ${response.status.value}")
        }
        response.body<AdminUserTasksResponse>()
    }

    /**
     * Kullanıcı rolünü günceller (ADMIN / USER).
     */
    suspend fun updateUserRole(userId: Int, newRole: String): Result<AdminUserSummaryDto> = runCatching {
        val response = client.put("$baseUrl/admin/users/$userId/role") {
            attachAuth()
            setBody(UpdateUserRoleRequest(role = newRole))
        }
        if (!response.status.isSuccess()) {
            throw Exception("Rol güncellenemedi: HTTP ${response.status.value}")
        }
        response.body<AdminUserSummaryDto>()
    }

    /**
     * Kullanıcıya Premium atar veya kaldırır.
     */
    suspend fun setPremium(userId: Int, isPremium: Boolean, days: Int? = null): Result<SetPremiumResponse> = runCatching {
        val response = client.post("$baseUrl/admin/users/set-premium") {
            attachAuth()
            setBody(SetPremiumRequest(userId = userId, isPremium = isPremium, days = days))
        }
        if (!response.status.isSuccess()) {
            throw Exception("Premium güncellenemedi: HTTP ${response.status.value}")
        }
        response.body<SetPremiumResponse>()
    }

    /**
     * Belirli bir kullanıcıya doğrudan Push bildirimi gönderir.
     */
    suspend fun sendPushToUser(
        userId: Int,
        title: String,
        body: String,
        targetApp: String = "PLANORA",
        imageUrl: String? = null
    ): Result<AdminSendPushResponse> = runCatching {
        val response = client.post("$baseUrl/admin/push") {
            attachAuth()
            setBody(
                AdminSendPushRequest(
                    userId = userId,
                    targetApp = targetApp,
                    title = title,
                    body = body,
                    imageUrl = imageUrl
                )
            )
        }
        if (!response.status.isSuccess()) {
            throw Exception("Bildirim gönderilemedi: HTTP ${response.status.value}")
        }
        response.body<AdminSendPushResponse>()
    }

    /**
     * Tüm aktif FCM cihazı olan kullanıcılara toplu duyuru gönderir.
     */
    suspend fun sendBroadcastPush(
        title: String,
        body: String,
        targetApp: String = "PLANORA",
        imageUrl: String? = null
    ): Result<AdminSendPushResponse> = runCatching {
        val response = client.post("$baseUrl/admin/push") {
            attachAuth()
            setBody(
                AdminSendPushRequest(
                    broadcastAll = true,
                    targetApp = targetApp,
                    title = title,
                    body = body,
                    imageUrl = imageUrl
                )
            )
        }
        if (!response.status.isSuccess()) {
            throw Exception("Toplu bildirim gönderilemedi: HTTP ${response.status.value}")
        }
        response.body<AdminSendPushResponse>()
    }

    /**
     * Push bildirimi için Base64 görseli sunucuya yükler ve genel URL döner.
     */
    suspend fun uploadPushImage(
        imageBase64: String,
        contentType: String = "image/jpeg"
    ): Result<AdminUploadPushImageResponse> = runCatching {
        val response = client.post("$baseUrl/admin/push/upload-image") {
            attachAuth()
            setBody(AdminUploadPushImageRequest(imageBase64 = imageBase64, contentType = contentType))
        }
        if (!response.status.isSuccess()) {
            throw Exception("Görsel yüklenemedi: HTTP ${response.status.value}")
        }
        response.body<AdminUploadPushImageResponse>()
    }

    /**
     * Kullanıcıyı ve ilişkili tüm verilerini (görevler, odalar, katılımlar, hesap) kalıcı olarak siler.
     */
    suspend fun deleteUser(userId: Int): Result<AdminDeleteUserResponse> = runCatching {
        val response = client.delete("$baseUrl/admin/users/$userId") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("Kullanıcı silinemedi: HTTP ${response.status.value}")
        }
        response.body<AdminDeleteUserResponse>()
    }

    /**
     * Tüm uygulamalar için Force Update & versiyon konfigürasyonlarını getirir.
     */
    suspend fun getAppConfigs(): Result<List<AdminAppConfigDto>> = runCatching {
        val response = client.get("$baseUrl/admin/app-configs") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("Uygulama ayarları alınamadı: HTTP ${response.status.value}")
        }
        response.body<List<AdminAppConfigDto>>()
    }

    /**
     * Belirtilen uygulama için Force Update & versiyon ayarlarını oluşturur veya günceller.
     */
    suspend fun updateAppConfig(appId: String, req: UpdateAppConfigRequest): Result<AdminAppConfigDto> = runCatching {
        val response = client.put("$baseUrl/admin/app-configs/$appId") {
            attachAuth()
            setBody(req)
        }
        if (!response.status.isSuccess()) {
            throw Exception("Ayar güncellenemedi: HTTP ${response.status.value}")
        }
        response.body<AdminAppConfigDto>()
    }

    /**
     * Abonelik planlarını ve fiyatlarını getirir.
     */
    suspend fun getSubscriptionPlans(appId: String? = null): Result<List<AdminSubscriptionPlanDto>> = runCatching {
        val response = client.get("$baseUrl/admin/subscription-plans") {
            attachAuth()
            if (!appId.isNullOrBlank()) {
                parameter("appId", appId)
            }
        }
        if (!response.status.isSuccess()) {
            throw Exception("Fiyat planları alınamadı: HTTP ${response.status.value}")
        }
        response.body<List<AdminSubscriptionPlanDto>>()
    }

    /**
     * Abonelik planı oluşturur veya günceller.
     */
    suspend fun upsertSubscriptionPlan(
        planId: String,
        req: UpsertSubscriptionPlanRequest
    ): Result<AdminSubscriptionPlanDto> = runCatching {
        val response = client.put("$baseUrl/admin/subscription-plans/$planId") {
            attachAuth()
            setBody(req)
        }
        if (!response.status.isSuccess()) {
            throw Exception("Fiyat planı kaydedilemedi: HTTP ${response.status.value}")
        }
        response.body<AdminSubscriptionPlanDto>()
    }

    /**
     * Belirtilen abonelik planını siler.
     */
    suspend fun deleteSubscriptionPlan(planId: String): Result<Unit> = runCatching {
        val response = client.delete("$baseUrl/admin/subscription-plans/$planId") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("Fiyat planı silinemedi: HTTP ${response.status.value}")
        }
    }

    suspend fun getHealthStreaks(query: String? = null): Result<List<AdminUserStreakDto>> = runCatching {
        val response = client.get("$baseUrl/admin/health/streaks") {
            attachAuth()
            if (!query.isNullOrBlank()) {
                parameter("q", query)
            }
        }
        if (!response.status.isSuccess()) {
            throw Exception("Seriler alınamadı: HTTP ${response.status.value}")
        }
        response.body<List<AdminUserStreakDto>>()
    }

    suspend fun adjustHealthStreak(req: AdminAdjustStreakRequest): Result<AdminUserStreakDto> = runCatching {
        val response = client.post("$baseUrl/admin/health/streaks/adjust") {
            attachAuth()
            setBody(req)
        }
        if (!response.status.isSuccess()) {
            throw Exception("Seri güncellenemedi: HTTP ${response.status.value}")
        }
        response.body<AdminUserStreakDto>()
    }

    suspend fun getNeonPresets(): Result<List<AdminNeonPresetDto>> = runCatching {
        val response = client.get("$baseUrl/admin/neon/presets") {
            attachAuth()
        }
        if (!response.status.isSuccess()) {
            throw Exception("Neon komutları alınamadı: HTTP ${response.status.value}")
        }
        response.body<List<AdminNeonPresetDto>>()
    }

    suspend fun runNeonQuery(req: AdminNeonQueryRequest): Result<AdminNeonQueryResponse> = runCatching {
        val response = client.post("$baseUrl/admin/neon/run") {
            attachAuth()
            setBody(req)
        }
        if (!response.status.isSuccess()) {
            val bodyText = runCatching { response.body<AdminNeonQueryResponse>().error }.getOrNull()
            throw Exception(bodyText ?: "SQL çalıştırılamadı: HTTP ${response.status.value}")
        }
        response.body<AdminNeonQueryResponse>()
    }
}
