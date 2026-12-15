package com.yusufteker.planora.admin.ui

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yusufteker.planora.admin.data.AdminAdjustStreakRequest
import com.yusufteker.planora.admin.data.AdminApiClient
import com.yusufteker.planora.admin.data.AdminNeonPresetDto
import com.yusufteker.planora.admin.data.AdminNeonQueryRequest
import com.yusufteker.planora.admin.data.AdminNeonQueryResponse
import com.yusufteker.planora.admin.data.AdminUserStreakDto
import com.yusufteker.planora.shared.api.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PushMessageHistoryItem(
    val title: String,
    val body: String,
    val imageUrl: String = "",
    val timestampMs: Long = 0L
)

enum class AdminTab {
    DASHBOARD,
    USERS,
    NEON,
    APPS,
    BROADCAST
}

enum class AdminLoginMode {
    SECRET_KEY,
    CREDENTIALS
}

enum class UserQuickFilter {
    ALL,
    PRO,
    HAS_DEVICES,
    ADMIN
}

data class AdminUiState(
    val isAuthenticated: Boolean = false,
    val currentTab: AdminTab = AdminTab.DASHBOARD,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,

    // Login State
    val serverUrl: String = "https://healthtrack-38ke.onrender.com",
    val adminSecretInput: String = "",
    val loginIdentifierInput: String = "",
    val loginPasswordInput: String = "",
    val loginMode: AdminLoginMode = AdminLoginMode.CREDENTIALS,

    // Dashboard
    val stats: AdminDashboardStatsDto? = null,

    // Users
    val searchQuery: String = "",
    val userFilter: UserQuickFilter = UserQuickFilter.ALL,
    val usersList: List<AdminUserSummaryDto> = emptyList(),
    val selectedUser: AdminUserSummaryDto? = null,
    val isMultiSelectMode: Boolean = false,
    val selectedPushUserIds: Set<Int> = emptySet(),

    // Tasks for selected user
    val selectedUserTasks: List<TaskDto> = emptyList(),
    val isLoadingTasks: Boolean = false,

    // Push dialog
    val pushDialogUsers: List<AdminUserSummaryDto> = emptyList(),
    val pushTargetApp: String = "PLANORA",
    val pushTitle: String = "",
    val pushBody: String = "",
    val pushImageUrl: String = "",
    val isUploadingPushImage: Boolean = false,
    val isSendingPush: Boolean = false,
    val pushMessageHistory: List<PushMessageHistoryItem> = emptyList(),
    val pushImageUrlHistory: List<String> = emptyList(),

    // Broadcast
    val broadcastTargetApp: String = "PLANORA",
    val broadcastTitle: String = "",
    val broadcastBody: String = "",
    val broadcastImageUrl: String = "",
    val isUploadingBroadcastImage: Boolean = false,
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
    val showAddAppDialog: Boolean = false,

    // Streaks & Neon SQL Console
    val streaksList: List<AdminUserStreakDto> = emptyList(),
    val isLoadingStreaks: Boolean = false,
    val adjustingStreakUserId: Int? = null,
    val neonPresets: List<AdminNeonPresetDto> = emptyList(),
    val customSqlInput: String = "",
    val allowNeonWrite: Boolean = false,
    val isRunningNeon: Boolean = false,
    val neonResult: AdminNeonQueryResponse? = null,

    // Dashboard Metric Detail Sheet
    val metricDetailTitle: String? = null,
    val metricDetailResult: AdminNeonQueryResponse? = null,
    val isLoadingMetricDetail: Boolean = false,

    // Selected User Detail Sheet (Streak + User-scoped SQL + Tasks)
    val detailUser: AdminUserSummaryDto? = null,
    val detailUserStreak: AdminUserStreakDto? = null,
    val detailUserSqlResult: AdminNeonQueryResponse? = null,
    val isRunningDetailUserSql: Boolean = false
)

class AdminViewModel(
    val apiClient: AdminApiClient = AdminApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var sessionInitialized = false
    private val historyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private companion object {
        const val KEY_PUSH_MESSAGE_HISTORY = "push_message_history"
        const val KEY_PUSH_IMAGE_URL_HISTORY = "push_image_url_history"
        const val MAX_HISTORY_ITEMS = 15
    }

    fun initSession(sharedPreferences: SharedPreferences) {
        prefs = sharedPreferences
        if (sessionInitialized) return
        sessionInitialized = true

        val savedUrl = sharedPreferences.getString("server_url", null)?.takeIf { it.isNotBlank() }
            ?: "https://healthtrack-38ke.onrender.com"
        val savedIdentifier = sharedPreferences.getString("login_identifier", "") ?: ""
        val savedModeName = sharedPreferences.getString("login_mode", AdminLoginMode.CREDENTIALS.name)
        val savedMode = runCatching { AdminLoginMode.valueOf(savedModeName ?: "") }.getOrDefault(AdminLoginMode.CREDENTIALS)
        val savedToken = sharedPreferences.getString("admin_token", null)?.takeIf { it.isNotBlank() }
        val savedSecret = sharedPreferences.getString("admin_secret", "") ?: ""
        val savedMessageHistory = sharedPreferences.getString(KEY_PUSH_MESSAGE_HISTORY, null)
            ?.let { raw -> runCatching { historyJson.decodeFromString<List<PushMessageHistoryItem>>(raw) }.getOrNull() }
            ?: emptyList()
        val savedImageUrlHistory = sharedPreferences.getString(KEY_PUSH_IMAGE_URL_HISTORY, null)
            ?.let { raw -> runCatching { historyJson.decodeFromString<List<String>>(raw) }.getOrNull() }
            ?: emptyList()

        apiClient.baseUrl = savedUrl
        apiClient.adminToken = savedToken
        apiClient.adminSecretKey = savedSecret

        _uiState.update {
            it.copy(
                serverUrl = savedUrl,
                loginIdentifierInput = savedIdentifier,
                loginMode = savedMode,
                adminSecretInput = savedSecret,
                pushMessageHistory = savedMessageHistory,
                pushImageUrlHistory = savedImageUrlHistory
            )
        }

        if (savedToken != null || savedSecret.isNotBlank()) {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true) }
                apiClient.getStats()
                    .onSuccess { stats ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isAuthenticated = true,
                                stats = stats
                            )
                        }
                        searchUsers()
                        loadStreaks()
                        loadNeonPresets()
                    }
                    .onFailure {
                        apiClient.adminToken = null
                        apiClient.adminSecretKey = ""
                        clearSessionAuth()
                        _uiState.update { it.copy(isLoading = false) }
                    }
            }
        }
    }

    private fun saveSessionAuth() {
        prefs?.edit()?.apply {
            putString("server_url", apiClient.baseUrl)
            putString("login_identifier", _uiState.value.loginIdentifierInput.trim())
            putString("login_mode", _uiState.value.loginMode.name)
            putString("admin_token", apiClient.adminToken ?: "")
            putString("admin_secret", apiClient.adminSecretKey)
            apply()
        }
    }

    private fun clearSessionAuth() {
        prefs?.edit()?.apply {
            remove("admin_token")
            remove("admin_secret")
            apply()
        }
    }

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
                saveSessionAuth()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        stats = stats,
                        successMessage = "Admin paneline başarıyla bağlanıldı!"
                    )
                }
                searchUsers()
                loadStreaks()
                loadNeonPresets()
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

                saveSessionAuth()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        successMessage = "Hoş geldiniz, Admin ${auth.name}!"
                    )
                }
                loadDashboardStats()
                searchUsers()
                loadStreaks()
                loadNeonPresets()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Giriş başarısız: ${err.message}")
                }
            }
        }
    }

    fun logout() {
        apiClient.adminToken = null
        apiClient.adminSecretKey = ""
        clearSessionAuth()
        _uiState.update {
            it.copy(
                isAuthenticated = false,
                stats = null,
                usersList = emptyList(),
                selectedUser = null,
                isMultiSelectMode = false,
                selectedPushUserIds = emptySet(),
                pushDialogUsers = emptyList()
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
        } else if (tab == AdminTab.NEON) {
            if (_uiState.value.neonPresets.isEmpty()) loadNeonPresets()
            if (_uiState.value.streaksList.isEmpty()) loadStreaks()
        }
    }

    // ── Streaks & Neon SQL Console ────────────────────────────────────────

    fun loadStreaks(query: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingStreaks = true) }
            apiClient.getHealthStreaks(query)
                .onSuccess { list ->
                    _uiState.update { current ->
                        val refreshedDetail = current.detailUser?.let { du ->
                            list.firstOrNull { it.userId == du.id } ?: current.detailUserStreak
                        }
                        current.copy(
                            isLoadingStreaks = false,
                            streaksList = list,
                            detailUserStreak = refreshedDetail
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingStreaks = false, errorMessage = err.message) }
                }
        }
    }

    fun adjustUserStreak(
        userId: Int,
        targetStreakDays: Int? = null,
        addDate: String? = null,
        clearAdminBackfills: Boolean = false
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(adjustingStreakUserId = userId, errorMessage = null) }
            apiClient.adjustHealthStreak(
                AdminAdjustStreakRequest(
                    userId = userId,
                    targetStreakDays = targetStreakDays,
                    addDate = addDate,
                    clearAdminBackfills = clearAdminBackfills
                )
            ).onSuccess { updated ->
                _uiState.update { current ->
                    val nextList = if (current.streaksList.any { it.userId == updated.userId }) {
                        current.streaksList.map { if (it.userId == updated.userId) updated else it }
                    } else {
                        listOf(updated) + current.streaksList
                    }
                    current.copy(
                        adjustingStreakUserId = null,
                        streaksList = nextList,
                        detailUserStreak = if (current.detailUser?.id == updated.userId) updated else current.detailUserStreak,
                        successMessage = "${updated.name} serisi güncellendi → 🔥 ${updated.currentStreakDays} gün"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(adjustingStreakUserId = null, errorMessage = err.message ?: "Seri güncellenemedi") }
            }
        }
    }

    fun loadNeonPresets() {
        viewModelScope.launch {
            apiClient.getNeonPresets()
                .onSuccess { presets -> _uiState.update { it.copy(neonPresets = presets) } }
                .onFailure { /* silent on initial boot */ }
        }
    }

    fun onCustomSqlChange(sql: String) = _uiState.update { it.copy(customSqlInput = sql) }
    fun onAllowNeonWriteChange(allow: Boolean) = _uiState.update { it.copy(allowNeonWrite = allow) }

    fun runNeonPreset(preset: AdminNeonPresetDto) {
        _uiState.update { it.copy(customSqlInput = preset.sql) }
        runNeonQuery(presetId = preset.id, sql = null, allowWrite = preset.isWrite)
    }

    fun runNeonQuery(
        presetId: String? = null,
        sql: String? = _uiState.value.customSqlInput,
        allowWrite: Boolean = _uiState.value.allowNeonWrite
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningNeon = true, errorMessage = null) }
            apiClient.runNeonQuery(
                AdminNeonQueryRequest(
                    presetId = presetId,
                    customSql = if (presetId != null) null else sql,
                    allowWrite = allowWrite
                )
            ).onSuccess { res ->
                _uiState.update { it.copy(isRunningNeon = false, neonResult = res) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRunningNeon = false,
                        neonResult = AdminNeonQueryResponse(success = false, error = err.message ?: "SQL hatası")
                    )
                }
            }
        }
    }

    // ── Dashboard Metric Detail Sheet ─────────────────────────────────────

    fun openMetricDetail(title: String, sql: String) {
        _uiState.update {
            it.copy(
                metricDetailTitle = title,
                metricDetailResult = null,
                isLoadingMetricDetail = true
            )
        }
        viewModelScope.launch {
            apiClient.runNeonQuery(AdminNeonQueryRequest(customSql = sql, allowWrite = false))
                .onSuccess { res ->
                    _uiState.update { it.copy(isLoadingMetricDetail = false, metricDetailResult = res) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingMetricDetail = false,
                            metricDetailResult = AdminNeonQueryResponse(success = false, error = err.message)
                        )
                    }
                }
        }
    }

    fun closeMetricDetail() {
        _uiState.update { it.copy(metricDetailTitle = null, metricDetailResult = null, isLoadingMetricDetail = false) }
    }

    // ── Clickable User Detail Sheet (Streak + User SQL + Tasks) ───────────

    fun openUserDetail(user: AdminUserSummaryDto) {
        val cachedStreak = _uiState.value.streaksList.firstOrNull { it.userId == user.id }
        _uiState.update {
            it.copy(
                detailUser = user,
                detailUserStreak = cachedStreak,
                detailUserSqlResult = null,
                selectedUserTasks = emptyList()
            )
        }
        loadUserTasks(user.id)
        if (cachedStreak == null) {
            viewModelScope.launch {
                apiClient.getHealthStreaks(user.id.toString()).onSuccess { list ->
                    val found = list.firstOrNull { it.userId == user.id }
                    if (found != null) {
                        _uiState.update { cur ->
                            if (cur.detailUser?.id == user.id) cur.copy(detailUserStreak = found) else cur
                        }
                    }
                }
            }
        }
    }

    fun closeUserDetail() {
        _uiState.update {
            it.copy(
                detailUser = null,
                detailUserStreak = null,
                detailUserSqlResult = null,
                isRunningDetailUserSql = false
            )
        }
    }

    fun runDetailUserSql(sql: String, allowWrite: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningDetailUserSql = true, detailUserSqlResult = null) }
            apiClient.runNeonQuery(AdminNeonQueryRequest(customSql = sql, allowWrite = allowWrite))
                .onSuccess { res ->
                    _uiState.update { it.copy(isRunningDetailUserSql = false, detailUserSqlResult = res) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRunningDetailUserSql = false,
                            detailUserSqlResult = AdminNeonQueryResponse(success = false, error = err.message)
                        )
                    }
                }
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

    fun onUserFilterChanged(filter: UserQuickFilter) {
        _uiState.update { it.copy(userFilter = filter) }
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

    fun toggleMultiSelectMode() {
        _uiState.update { state ->
            val next = !state.isMultiSelectMode
            state.copy(
                isMultiSelectMode = next,
                selectedPushUserIds = if (next) state.selectedPushUserIds else emptySet()
            )
        }
    }

    fun toggleUserSelection(userId: Int) {
        _uiState.update { state ->
            val nextSet = if (userId in state.selectedPushUserIds) {
                state.selectedPushUserIds - userId
            } else {
                state.selectedPushUserIds + userId
            }
            state.copy(
                isMultiSelectMode = true,
                selectedPushUserIds = nextSet
            )
        }
    }

    fun selectAllUsers(users: List<AdminUserSummaryDto>) {
        _uiState.update { state ->
            state.copy(
                isMultiSelectMode = true,
                selectedPushUserIds = state.selectedPushUserIds + users.map { it.id }
            )
        }
    }

    fun clearSelectedUsers() {
        _uiState.update { it.copy(selectedPushUserIds = emptySet()) }
    }

    fun openPushDialog(user: AdminUserSummaryDto) {
        val defaultTarget = if (user.healthTrackFcmDeviceCount > 0L && user.planoraFcmDeviceCount == 0L) {
            "HEALTHTRACK"
        } else {
            "PLANORA"
        }
        _uiState.update {
            it.copy(
                pushDialogUsers = listOf(user),
                pushTargetApp = defaultTarget,
                pushTitle = "",
                pushBody = "",
                pushImageUrl = ""
            )
        }
    }

    fun openMultiPushDialog() {
        val state = _uiState.value
        val selected = state.usersList.filter { it.id in state.selectedPushUserIds }
        if (selected.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Lütfen en az bir kullanıcı seçin.") }
            return
        }
        val defaultTarget = if (selected.all { it.healthTrackFcmDeviceCount > 0L && it.planoraFcmDeviceCount == 0L }) {
            "HEALTHTRACK"
        } else {
            "PLANORA"
        }
        _uiState.update {
            it.copy(
                pushDialogUsers = selected,
                pushTargetApp = defaultTarget,
                pushTitle = "",
                pushBody = "",
                pushImageUrl = ""
            )
        }
    }

    fun removePushRecipient(userId: Int) {
        _uiState.update { state ->
            val remaining = state.pushDialogUsers.filter { it.id != userId }
            val nextSelected = state.selectedPushUserIds - userId
            if (remaining.isEmpty()) {
                state.copy(
                    pushDialogUsers = emptyList(),
                    selectedPushUserIds = nextSelected,
                    pushTitle = "",
                    pushBody = "",
                    pushImageUrl = ""
                )
            } else {
                state.copy(
                    pushDialogUsers = remaining,
                    selectedPushUserIds = nextSelected
                )
            }
        }
    }

    fun closePushDialog() {
        _uiState.update { it.copy(pushDialogUsers = emptyList(), pushTitle = "", pushBody = "", pushImageUrl = "") }
    }

    fun onPushTargetAppChanged(targetApp: String) = _uiState.update { it.copy(pushTargetApp = targetApp) }
    fun onPushTitleChanged(v: String) = _uiState.update { it.copy(pushTitle = v) }
    fun onPushBodyChanged(v: String) = _uiState.update { it.copy(pushBody = v) }
    fun onPushImageUrlChanged(v: String) = _uiState.update { it.copy(pushImageUrl = v) }

    fun sendPushToUser() {
        val targets = _uiState.value.pushDialogUsers
        if (targets.isEmpty()) return
        val targetApp = _uiState.value.pushTargetApp
        val title = _uiState.value.pushTitle.trim()
        val body = _uiState.value.pushBody.trim()
        val imageUrl = _uiState.value.pushImageUrl.trim().ifBlank { null }
        if (title.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Başlık zorunludur.") }
            return
        }
        if (body.isBlank() && imageUrl == null) {
            _uiState.update { it.copy(errorMessage = "Görsel yoksa mesaj zorunludur.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingPush = true) }
            var successCount = 0
            var failCount = 0
            var lastSingleMessage: String? = null
            var lastError: String? = null

            for (user in targets) {
                val result = apiClient.sendPushToUser(user.id, title, body, targetApp = targetApp, imageUrl = imageUrl)
                result.onSuccess { res ->
                    successCount++
                    lastSingleMessage = res.message
                }.onFailure { err ->
                    failCount++
                    lastError = err.message
                }
            }

            if (successCount > 0) {
                recordPushHistory(title, body, imageUrl)
            }

            if (targets.size == 1) {
                if (successCount == 1) {
                    _uiState.update {
                        it.copy(
                            isSendingPush = false,
                            pushDialogUsers = emptyList(),
                            pushImageUrl = "",
                            successMessage = lastSingleMessage ?: "Bildirim gönderildi."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isSendingPush = false,
                            errorMessage = lastError ?: "Bildirim iletilemedi"
                        )
                    }
                }
            } else {
                if (successCount > 0) {
                    val summary = buildString {
                        append("$successCount/${targets.size} kullanıcıya bildirim gönderildi.")
                        if (failCount > 0) append(" ($failCount başarısız)")
                    }
                    _uiState.update {
                        it.copy(
                            isSendingPush = false,
                            pushDialogUsers = emptyList(),
                            pushImageUrl = "",
                            selectedPushUserIds = emptySet(),
                            isMultiSelectMode = false,
                            successMessage = summary
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isSendingPush = false,
                            errorMessage = lastError ?: "Bildirimler iletilemedi"
                        )
                    }
                }
            }
        }
    }

    fun onBroadcastTargetAppChanged(targetApp: String) = _uiState.update { it.copy(broadcastTargetApp = targetApp) }
    fun onBroadcastTitleChanged(v: String) = _uiState.update { it.copy(broadcastTitle = v) }
    fun onBroadcastBodyChanged(v: String) = _uiState.update { it.copy(broadcastBody = v) }
    fun onBroadcastImageUrlChanged(v: String) = _uiState.update { it.copy(broadcastImageUrl = v) }

    fun uploadPushImage(imageBase64: String, contentType: String = "image/jpeg", forBroadcast: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                if (forBroadcast) it.copy(isUploadingBroadcastImage = true, errorMessage = null)
                else it.copy(isUploadingPushImage = true, errorMessage = null)
            }
            apiClient.uploadPushImage(imageBase64, contentType)
                .onSuccess { res ->
                    recordImageUrlHistory(res.imageUrl)
                    _uiState.update {
                        if (forBroadcast) {
                            it.copy(
                                isUploadingBroadcastImage = false,
                                broadcastImageUrl = res.imageUrl,
                                successMessage = "Görsel yüklendi!"
                            )
                        } else {
                            it.copy(
                                isUploadingPushImage = false,
                                pushImageUrl = res.imageUrl,
                                successMessage = "Görsel yüklendi!"
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        if (forBroadcast) {
                            it.copy(isUploadingBroadcastImage = false, errorMessage = err.message ?: "Görsel yüklenemedi")
                        } else {
                            it.copy(isUploadingPushImage = false, errorMessage = err.message ?: "Görsel yüklenemedi")
                        }
                    }
                }
        }
    }

    fun sendBroadcast() {
        val targetApp = _uiState.value.broadcastTargetApp
        val title = _uiState.value.broadcastTitle.trim()
        val body = _uiState.value.broadcastBody.trim()
        val imageUrl = _uiState.value.broadcastImageUrl.trim().ifBlank { null }
        if (title.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Duyuru başlığı zorunludur.") }
            return
        }
        if (body.isBlank() && imageUrl == null) {
            _uiState.update { it.copy(errorMessage = "Görsel yoksa duyuru metni zorunludur.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingBroadcast = true) }
            val result = apiClient.sendBroadcastPush(title, body, targetApp = targetApp, imageUrl = imageUrl)
            result.onSuccess { res ->
                recordPushHistory(title, body, imageUrl)
                _uiState.update {
                    it.copy(
                        isSendingBroadcast = false,
                        broadcastTitle = "",
                        broadcastBody = "",
                        broadcastImageUrl = "",
                        successMessage = res.message
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSendingBroadcast = false, errorMessage = err.message ?: "Toplu bildirim başarısız") }
            }
        }
    }

    private fun recordPushHistory(title: String, body: String, imageUrl: String?) {
        val normalizedUrl = imageUrl?.trim().orEmpty()
        val newItem = PushMessageHistoryItem(
            title = title,
            body = body,
            imageUrl = normalizedUrl,
            timestampMs = System.currentTimeMillis()
        )
        val updated = (listOf(newItem) + _uiState.value.pushMessageHistory)
            .distinctBy { Triple(it.title, it.body, it.imageUrl) }
            .take(MAX_HISTORY_ITEMS)
        _uiState.update { it.copy(pushMessageHistory = updated) }
        saveMessageHistory(updated)
        if (normalizedUrl.isNotBlank()) {
            recordImageUrlHistory(normalizedUrl)
        }
    }

    private fun recordImageUrlHistory(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        val updated = (listOf(trimmed) + _uiState.value.pushImageUrlHistory)
            .distinct()
            .take(MAX_HISTORY_ITEMS)
        _uiState.update { it.copy(pushImageUrlHistory = updated) }
        saveImageUrlHistory(updated)
    }

    fun deleteMessageHistoryItem(item: PushMessageHistoryItem) {
        val updated = _uiState.value.pushMessageHistory.filterNot {
            it.title == item.title && it.body == item.body && it.imageUrl == item.imageUrl
        }
        _uiState.update { it.copy(pushMessageHistory = updated) }
        saveMessageHistory(updated)
    }

    fun clearMessageHistory() {
        _uiState.update { it.copy(pushMessageHistory = emptyList()) }
        saveMessageHistory(emptyList())
    }

    fun deleteImageUrlHistoryItem(url: String) {
        val updated = _uiState.value.pushImageUrlHistory.filterNot { it == url }
        _uiState.update { it.copy(pushImageUrlHistory = updated) }
        saveImageUrlHistory(updated)
    }

    fun clearImageUrlHistory() {
        _uiState.update { it.copy(pushImageUrlHistory = emptyList()) }
        saveImageUrlHistory(emptyList())
    }

    private fun saveMessageHistory(list: List<PushMessageHistoryItem>) {
        prefs?.edit()?.putString(KEY_PUSH_MESSAGE_HISTORY, historyJson.encodeToString(list))?.apply()
    }

    private fun saveImageUrlHistory(list: List<String>) {
        prefs?.edit()?.putString(KEY_PUSH_IMAGE_URL_HISTORY, historyJson.encodeToString(list))?.apply()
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
                        selectedPushUserIds = state.selectedPushUserIds - user.id,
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
