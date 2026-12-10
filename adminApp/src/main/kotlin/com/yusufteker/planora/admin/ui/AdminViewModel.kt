package com.yusufteker.planora.admin.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yusufteker.planora.admin.data.AdminApiClient
import com.yusufteker.planora.shared.api.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AdminTab {
    DASHBOARD,
    USERS,
    APPS,
    BROADCAST
}

enum class AdminLoginMode {
    SECRET_KEY,
    CREDENTIALS
}

data class AdminUiState(
    val isAuthenticated: Boolean = false,
    val currentTab: AdminTab = AdminTab.DASHBOARD,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,

    // Login State
    val serverUrl: String = "https://pulse-7b4z.onrender.com",
    val adminSecretInput: String = "",
    val loginIdentifierInput: String = "",
    val loginPasswordInput: String = "",
    val loginMode: AdminLoginMode = AdminLoginMode.CREDENTIALS,

    // Dashboard
    val stats: AdminDashboardStatsDto? = null,

    // Users
    val searchQuery: String = "",
    val usersList: List<AdminUserSummaryDto> = emptyList(),
    val selectedUser: AdminUserSummaryDto? = null,

    // Tasks for selected user
    val selectedUserTasks: List<TaskDto> = emptyList(),
    val isLoadingTasks: Boolean = false,

    // Push dialog
    val pushDialogUser: AdminUserSummaryDto? = null,
    val pushTargetApp: String = "PLANORA",
    val pushTitle: String = "",
    val pushBody: String = "",
    val isSendingPush: Boolean = false,

    // Broadcast
    val broadcastTargetApp: String = "PLANORA",
    val broadcastTitle: String = "",
    val broadcastBody: String = "",
    val isSendingBroadcast: Boolean = false,

    // Delete dialog
    val userToDelete: AdminUserSummaryDto? = null,
    val isDeletingUser: Boolean = false,

    // Apps: Force Update & Subscription Plans
    val appConfigs: List<AdminAppConfigDto> = emptyList(),
    val subscriptionPlans: List<AdminSubscriptionPlanDto> = emptyList(),
    val selectedAppId: String = "planora",
    val isLoadingAppsData: Boolean = false,
    val isSavingAppConfig: Boolean = false,
    val isSavingPlan: Boolean = false,
    val editingPlan: AdminSubscriptionPlanDto? = null,
    val isCreatingNewPlan: Boolean = false,
    val showAddAppDialog: Boolean = false
)

class AdminViewModel(
    val apiClient: AdminApiClient = AdminApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    fun onServerUrlChange(url: String) = _uiState.update { it.copy(serverUrl = url) }
    fun onAdminSecretChange(secret: String) = _uiState.update { it.copy(adminSecretInput = secret) }
    fun onLoginIdentifierChange(v: String) = _uiState.update { it.copy(loginIdentifierInput = v) }
    fun onLoginPasswordChange(v: String) = _uiState.update { it.copy(loginPasswordInput = v) }
    fun onLoginModeChange(mode: AdminLoginMode) = _uiState.update { it.copy(loginMode = mode) }

    fun connectWithSecret() {
        val url = _uiState.value.serverUrl.trim().trimEnd('/')
        val secret = _uiState.value.adminSecretInput.trim()
        if (url.isBlank() || secret.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Sunucu URL ve Admin Secret zorunludur.") }
            return
        }

        apiClient.baseUrl = url
        apiClient.adminSecretKey = secret
        apiClient.adminToken = null

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = apiClient.getStats()
            result.onSuccess { stats ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        stats = stats,
                        successMessage = "Admin paneline başarıyla bağlanıldı!"
                    )
                }
                searchUsers()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Bağlantı hatası: ${err.message}. Sunucu adresini veya sunucunun çalıştığını kontrol edin."
                    )
                }
            }
        }
    }

    fun loginWithCredentials() {
        val url = _uiState.value.serverUrl.trim().trimEnd('/')
        val id = _uiState.value.loginIdentifierInput.trim()
        val pass = _uiState.value.loginPasswordInput.trim()

        if (url.isBlank() || id.isBlank() || pass.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Kullanıcı adı/e-posta ve şifre zorunludur.") }
            return
        }

        apiClient.baseUrl = url

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val loginResult = apiClient.login(id, pass)
            loginResult.onSuccess { auth ->
                if (auth.role != "ADMIN") {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "'${auth.username}' hesabınız henüz ADMIN rolüne sahip değil. Lütfen Admin Secret Key sekmesinden giriş yapıp kendinizi ADMIN yapın."
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        successMessage = "Hoş geldiniz, Admin ${auth.name}!"
                    )
                }
                loadDashboardStats()
                searchUsers()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Giriş başarısız: ${err.message}")
                }
            }
        }
    }

    fun logout() {
        apiClient.adminToken = null
        _uiState.update {
            it.copy(
                isAuthenticated = false,
                stats = null,
                usersList = emptyList(),
                selectedUser = null
            )
        }
    }

    fun setTab(tab: AdminTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == AdminTab.DASHBOARD && _uiState.value.stats == null) {
            loadDashboardStats()
        } else if (tab == AdminTab.USERS && _uiState.value.usersList.isEmpty()) {
            searchUsers()
        } else if (tab == AdminTab.APPS && (_uiState.value.appConfigs.isEmpty() || _uiState.value.subscriptionPlans.isEmpty())) {
            loadAppsData()
        }
    }

    fun loadDashboardStats() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = apiClient.getStats()
            result.onSuccess { stats ->
                _uiState.update { it.copy(isLoading = false, stats = stats) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "İstatistikler yüklenemedi") }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchUsers(query)
    }

    fun searchUsers(query: String? = _uiState.value.searchQuery) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = apiClient.searchUsers(query)
            result.onSuccess { list ->
                _uiState.update { it.copy(isLoading = false, usersList = list) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Kullanıcılar getirilemedi") }
            }
        }
    }

    fun selectUser(user: AdminUserSummaryDto?) {
        _uiState.update { it.copy(selectedUser = user, selectedUserTasks = emptyList()) }
        if (user != null) {
            loadUserTasks(user.id)
        }
    }

    private fun loadUserTasks(userId: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTasks = true) }
            val result = apiClient.getUserTasks(userId)
            result.onSuccess { response ->
                _uiState.update { it.copy(isLoadingTasks = false, selectedUserTasks = response.tasks) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingTasks = false, errorMessage = "Görevler yüklenemedi: ${err.message}") }
            }
        }
    }

    fun toggleRole(user: AdminUserSummaryDto) {
        val newRole = when (user.role) {
            "USER" -> "NOTIFIER"
            "NOTIFIER" -> "ADMIN"
            else -> "USER"
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = apiClient.updateUserRole(user.id, newRole)
            result.onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        successMessage = "${updated.username} kullanıcısının rolü '$newRole' yapıldı.",
                        usersList = state.usersList.map { if (it.id == updated.id) updated else it },
                        selectedUser = if (state.selectedUser?.id == updated.id) updated else state.selectedUser
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = "Rol güncellenemedi: ${err.message}") }
            }
        }
    }

    fun setPremium(user: AdminUserSummaryDto, isPremium: Boolean, days: Int? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = apiClient.setPremium(user.id, isPremium, days)
            result.onSuccess { res ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        successMessage = res.message,
                        usersList = state.usersList.map {
                            if (it.id == user.id) it.copy(isPremium = res.isPremium, premiumUntil = res.premiumUntil) else it
                        },
                        selectedUser = if (state.selectedUser?.id == user.id) {
                            state.selectedUser.copy(isPremium = res.isPremium, premiumUntil = res.premiumUntil)
                        } else state.selectedUser
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = "Premium güncellenemedi: ${err.message}") }
            }
        }
    }

    fun openPushDialog(user: AdminUserSummaryDto) {
        val defaultTarget = if (user.healthTrackFcmDeviceCount > 0L && user.planoraFcmDeviceCount == 0L) {
            "HEALTHTRACK"
        } else {
            "PLANORA"
        }
        _uiState.update {
            it.copy(
                pushDialogUser = user,
                pushTargetApp = defaultTarget,
                pushTitle = "",
                pushBody = ""
            )
        }
    }

    fun closePushDialog() {
        _uiState.update { it.copy(pushDialogUser = null, pushTitle = "", pushBody = "") }
    }

    fun onPushTargetAppChanged(targetApp: String) = _uiState.update { it.copy(pushTargetApp = targetApp) }
    fun onPushTitleChanged(v: String) = _uiState.update { it.copy(pushTitle = v) }
    fun onPushBodyChanged(v: String) = _uiState.update { it.copy(pushBody = v) }

    fun sendPushToUser() {
        val user = _uiState.value.pushDialogUser ?: return
        val targetApp = _uiState.value.pushTargetApp
        val title = _uiState.value.pushTitle.trim()
        val body = _uiState.value.pushBody.trim()
        if (title.isBlank() || body.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Başlık ve mesaj zorunludur.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingPush = true) }
            val result = apiClient.sendPushToUser(user.id, title, body, targetApp = targetApp)
            result.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isSendingPush = false,
                        pushDialogUser = null,
                        successMessage = res.message
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSendingPush = false, errorMessage = err.message ?: "Bildirim iletilemedi") }
            }
        }
    }

    fun onBroadcastTargetAppChanged(targetApp: String) = _uiState.update { it.copy(broadcastTargetApp = targetApp) }
    fun onBroadcastTitleChanged(v: String) = _uiState.update { it.copy(broadcastTitle = v) }
    fun onBroadcastBodyChanged(v: String) = _uiState.update { it.copy(broadcastBody = v) }

    fun sendBroadcast() {
        val targetApp = _uiState.value.broadcastTargetApp
        val title = _uiState.value.broadcastTitle.trim()
        val body = _uiState.value.broadcastBody.trim()
        if (title.isBlank() || body.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Duyuru başlığı ve metni zorunludur.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingBroadcast = true) }
            val result = apiClient.sendBroadcastPush(title, body, targetApp = targetApp)
            result.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isSendingBroadcast = false,
                        broadcastTitle = "",
                        broadcastBody = "",
                        successMessage = res.message
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSendingBroadcast = false, errorMessage = err.message ?: "Toplu bildirim başarısız") }
            }
        }
    }

    fun openDeleteDialog(user: AdminUserSummaryDto) {
        _uiState.update { it.copy(userToDelete = user) }
    }

    fun closeDeleteDialog() {
        _uiState.update { it.copy(userToDelete = null) }
    }

    fun confirmDeleteUser() {
        val user = _uiState.value.userToDelete ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingUser = true) }
            val result = apiClient.deleteUser(user.id)
            result.onSuccess { res ->
                _uiState.update { state ->
                    state.copy(
                        isDeletingUser = false,
                        userToDelete = null,
                        successMessage = res.message,
                        usersList = state.usersList.filter { it.id != user.id },
                        selectedUser = if (state.selectedUser?.id == user.id) null else state.selectedUser
                    )
                }
                loadDashboardStats()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDeletingUser = false,
                        errorMessage = err.message ?: "Kullanıcı silinemedi"
                    )
                }
            }
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    // ── Apps: Force Update & Subscription Plans ─────────────────────────

    fun selectApp(appId: String) {
        _uiState.update { it.copy(selectedAppId = appId) }
    }

    fun openAddAppDialog() = _uiState.update { it.copy(showAddAppDialog = true) }
    fun closeAddAppDialog() = _uiState.update { it.copy(showAddAppDialog = false) }

    fun loadAppsData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAppsData = true, errorMessage = null) }
            val configsResult = apiClient.getAppConfigs()
            val plansResult = apiClient.getSubscriptionPlans()

            val configs = configsResult.getOrElse { err ->
                _uiState.update { it.copy(isLoadingAppsData = false, errorMessage = err.message ?: "Uygulama ayarları yüklenemedi") }
                return@launch
            }
            val plans = plansResult.getOrElse { err ->
                _uiState.update { it.copy(isLoadingAppsData = false, errorMessage = err.message ?: "Fiyat planları yüklenemedi") }
                return@launch
            }

            _uiState.update { state ->
                val availableIds = (configs.map { it.appId } + plans.map { it.appId }).distinct()
                val nextSelected = if (state.selectedAppId in availableIds) state.selectedAppId else (availableIds.firstOrNull() ?: "planora")
                state.copy(
                    isLoadingAppsData = false,
                    appConfigs = configs,
                    subscriptionPlans = plans,
                    selectedAppId = nextSelected
                )
            }
        }
    }

    fun saveAppConfig(appId: String, req: UpdateAppConfigRequest, closeDialog: Boolean = false) {
        val normalized = appId.lowercase().trim()
        if (!normalized.matches(Regex("^[a-z0-9_-]{2,50}$"))) {
            _uiState.update { it.copy(errorMessage = "Geçersiz appId. Küçük harf, rakam, '-' veya '_' kullanın (min 2 karakter).") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingAppConfig = true) }
            apiClient.updateAppConfig(normalized, req).onSuccess { updated ->
                _uiState.update { state ->
                    val exists = state.appConfigs.any { it.appId == updated.appId }
                    val updatedList = if (exists) {
                        state.appConfigs.map { if (it.appId == updated.appId) updated else it }
                    } else {
                        state.appConfigs + updated
                    }
                    state.copy(
                        isSavingAppConfig = false,
                        appConfigs = updatedList,
                        selectedAppId = updated.appId,
                        showAddAppDialog = if (closeDialog) false else state.showAddAppDialog,
                        successMessage = "${updated.appId} Force Update ayarları kaydedildi."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSavingAppConfig = false, errorMessage = err.message ?: "Ayarlar kaydedilemedi") }
            }
        }
    }

    fun openEditPlanDialog(plan: AdminSubscriptionPlanDto) {
        _uiState.update { it.copy(editingPlan = plan, isCreatingNewPlan = false) }
    }

    fun openCreatePlanDialog(appId: String) {
        val prefix = appId.lowercase().trim()
        _uiState.update {
            it.copy(
                editingPlan = AdminSubscriptionPlanDto(
                    id = "${prefix}_premium_custom",
                    appId = prefix,
                    name = "",
                    priceText = "",
                    priceAmount = 0.0,
                    currency = "₺",
                    period = "MONTHLY",
                    discountPercentage = 0,
                    isPopular = false,
                    description = "",
                    isActive = true,
                    sortOrder = it.subscriptionPlans.count { p -> p.appId == prefix }
                ),
                isCreatingNewPlan = true
            )
        }
    }

    fun closePlanDialog() {
        _uiState.update { it.copy(editingPlan = null, isCreatingNewPlan = false) }
    }

    fun saveSubscriptionPlan(planId: String, req: UpsertSubscriptionPlanRequest) {
        val trimmedId = planId.trim()
        if (!trimmedId.matches(Regex("^[a-zA-Z0-9_-]{3,100}$"))) {
            _uiState.update { it.copy(errorMessage = "Plan ID geçersiz (3-100 karakter, harf/rakam/'-'/'_').") }
            return
        }
        if (req.name.isBlank() || req.priceText.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Plan adı ve fiyat metni zorunludur.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingPlan = true) }
            apiClient.upsertSubscriptionPlan(trimmedId, req).onSuccess { saved ->
                _uiState.update { state ->
                    val exists = state.subscriptionPlans.any { it.id == saved.id }
                    val updatedList = if (exists) {
                        state.subscriptionPlans.map { if (it.id == saved.id) saved else it }
                    } else {
                        state.subscriptionPlans + saved
                    }
                    state.copy(
                        isSavingPlan = false,
                        editingPlan = null,
                        isCreatingNewPlan = false,
                        subscriptionPlans = updatedList,
                        successMessage = "'${saved.name}' planı kaydedildi."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSavingPlan = false, errorMessage = err.message ?: "Plan kaydedilemedi") }
            }
        }
    }

    fun deleteSubscriptionPlan(planId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingPlan = true) }
            apiClient.deleteSubscriptionPlan(planId).onSuccess {
                _uiState.update { state ->
                    state.copy(
                        isSavingPlan = false,
                        editingPlan = null,
                        isCreatingNewPlan = false,
                        subscriptionPlans = state.subscriptionPlans.filter { it.id != planId },
                        successMessage = "Plan silindi."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSavingPlan = false, errorMessage = err.message ?: "Plan silinemedi") }
            }
        }
    }
}
