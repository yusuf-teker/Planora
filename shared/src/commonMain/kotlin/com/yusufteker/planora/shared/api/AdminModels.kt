package com.yusufteker.planora.shared.api

import kotlinx.serialization.Serializable

/**
 * Admin tarafından bir kullanıcıya Premium atama veya kaldırma isteği.
 *
 * @property email Hedef kullanıcının e-posta adresi (opsiyonel)
 * @property userId Hedef kullanıcının sayısal ID'si (opsiyonel)
 * @property isPremium Premium aktif mi pasif mi yapılacağı
 * @property days Kaç gün süreyle verileceği (null ise süresiz/kalıcı)
 */
@Serializable
data class SetPremiumRequest(
    val email: String? = null,
    val userId: Int? = null,
    val isPremium: Boolean = true,
    val days: Int? = null
)

/**
 * Admin tarafından gerçekleştirilen Premium işlemi sonucu.
 */
@Serializable
data class SetPremiumResponse(
    val success: Boolean,
    val message: String,
    val userId: Int,
    val email: String,
    val isPremium: Boolean,
    val premiumUntil: String? = null
)

/**
 * Admin tarafından belirli bir kullanıcıya veya tüm kullanıcılara push bildirimi gönderme isteği.
 *
 * @property userId Hedef kullanıcının sayısal ID'si (opsiyonel)
 * @property username Hedef kullanıcının kullanıcı adı (opsiyonel)
 * @property email Hedef kullanıcının e-posta adresi (opsiyonel)
 * @property broadcastAll Tüm aktif FCM token sahibi kullanıcılara gönderilsin mi
 * @property targetApp Bildirimin gönderileceği hedef uygulama: `"PLANORA"`, `"HEALTHTRACK"` veya `"BOTH"`
 * @property title Bildirim başlığı
 * @property body Bildirim metni
 * @property imageUrl Bildirimde gösterilecek opsiyonel görsel URL'si
 * @property data İstemciye iletilecek opsiyonel ekstra anahtar-değer haritası
 */
@Serializable
data class AdminSendPushRequest(
    val userId: Int? = null,
    val username: String? = null,
    val email: String? = null,
    val broadcastAll: Boolean = false,
    val targetApp: String = "PLANORA",
    val title: String,
    val body: String,
    val imageUrl: String? = null,
    val data: Map<String, String>? = null
)

/**
 * Admin panelinden push bildirimi için görsel yükleme isteği (Base64).
 */
@Serializable
data class AdminUploadPushImageRequest(
    val imageBase64: String,
    val contentType: String = "image/jpeg"
)

/**
 * Admin panelinden push bildirimi için yüklenen görselin yanıtı.
 */
@Serializable
data class AdminUploadPushImageResponse(
    val success: Boolean,
    val imageUrl: String,
    val message: String = "Görsel yüklendi."
)

/**
 * Admin push bildirimi gönderim sonucu.
 *
 * @property success İşlem başarılı mı
 * @property message İşlem detay mesajı
 * @property recipientCount Bildirimin ulaştırıldığı kullanıcı sayısı
 */
@Serializable
data class AdminSendPushResponse(
    val success: Boolean,
    val message: String,
    val recipientCount: Int = 0
)

/**
 * Admin panelinde sistem geneli metrikleri ve istatistikleri temsil eden veri modeli.
 */
@Serializable
data class AdminDashboardStatsDto(
    val totalUsers: Long,
    val totalTasks: Long,
    val totalRooms: Long,
    val totalPosts: Long,
    val totalPremiumUsers: Long,
    val totalFcmDevices: Long,
    val planoraFcmDevices: Long = 0,
    val healthTrackFcmDevices: Long = 0
)

/**
 * Admin panelinde kullanıcı arama ve listeleme sonuçlarında kullanılan özet veri modeli.
 */
@Serializable
data class AdminUserSummaryDto(
    val id: Int,
    val name: String,
    val username: String,
    val email: String,
    val role: String,
    val isPremium: Boolean,
    val premiumUntil: String? = null,
    val createdAt: String,
    val taskCount: Long = 0,
    val roomCount: Long = 0,
    val fcmDeviceCount: Long = 0,
    val planoraFcmDeviceCount: Long = 0,
    val healthTrackFcmDeviceCount: Long = 0
)

/**
 * Admin panelinde uygulama bazlı (planora / healthtrack) Force Update ve versiyon konfigürasyonu.
 */
@Serializable
data class AdminAppConfigDto(
    val appId: String,
    val minSupportedVersion: String,
    val latestVersion: String,
    val forceUpdateTitleTr: String,
    val forceUpdateTitleEn: String,
    val forceUpdateMessageTr: String,
    val forceUpdateMessageEn: String,
    val storeUrlAndroid: String,
    val storeUrlIos: String,
    val updatedAt: String? = null
)

/**
 * Admin panelinden uygulama versiyon / force update ayarlarını güncelleme isteği.
 */
@Serializable
data class UpdateAppConfigRequest(
    val minSupportedVersion: String,
    val latestVersion: String,
    val forceUpdateTitleTr: String? = null,
    val forceUpdateTitleEn: String? = null,
    val forceUpdateMessageTr: String? = null,
    val forceUpdateMessageEn: String? = null,
    val storeUrlAndroid: String? = null,
    val storeUrlIos: String? = null
)

/**
 * Kullanıcı rolünü değiştirmek için kullanılan istek modeli.
 */
@Serializable
data class UpdateUserRoleRequest(
    val role: String // "ADMIN", "NOTIFIER" veya "USER"
)

/**
 * Admin tarafından belirli bir kullanıcının görevlerini inceleme yanıtı.
 */
@Serializable
data class AdminUserTasksResponse(
    val userId: Int,
    val username: String,
    val tasks: List<TaskDto>
)

/**
 * Admin tarafından kullanıcı silme işlemi sonucu.
 */
@Serializable
data class AdminDeleteUserResponse(
    val success: Boolean,
    val message: String
)

/**
 * Admin panelinde uygulama bazlı abonelik planı ve fiyat yapılandırması.
 */
@Serializable
data class AdminSubscriptionPlanDto(
    val id: String,
    val appId: String,
    val name: String,
    val priceText: String,
    val priceAmount: Double,
    val currency: String = "₺",
    val period: String = "MONTHLY",
    val discountPercentage: Int = 0,
    val isPopular: Boolean = false,
    val description: String = "",
    val originalPriceText: String? = null,
    val isLimitedTimeOffer: Boolean = false,
    val offerBadgeText: String? = null,
    val storeOfferId: String? = null,
    val isActive: Boolean = true,
    val sortOrder: Int = 0,
    val updatedAt: String? = null
)

/**
 * Admin panelinden abonelik planı oluşturma / güncelleme isteği.
 */
@Serializable
data class UpsertSubscriptionPlanRequest(
    val appId: String,
    val name: String,
    val priceText: String,
    val priceAmount: Double,
    val currency: String = "₺",
    val period: String = "MONTHLY",
    val discountPercentage: Int = 0,
    val isPopular: Boolean = false,
    val description: String = "",
    val originalPriceText: String? = null,
    val isLimitedTimeOffer: Boolean = false,
    val offerBadgeText: String? = null,
    val storeOfferId: String? = null,
    val isActive: Boolean = true,
    val sortOrder: Int = 0
)
