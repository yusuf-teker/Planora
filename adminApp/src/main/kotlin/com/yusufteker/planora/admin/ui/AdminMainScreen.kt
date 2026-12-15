package com.yusufteker.planora.admin.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.yusufteker.planora.core.ui.components.clearFocusOnTap
import com.yusufteker.planora.shared.api.AdminUserSummaryDto
import com.yusufteker.planora.shared.api.TaskDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminMainScreen(
    viewModel: AdminViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.errorMessage, uiState.successMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
        uiState.successMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    if (!uiState.isAuthenticated) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.imePadding()) }
        ) { padding ->
            AdminLoginScreen(
                uiState = uiState,
                onServerUrlChange = viewModel::onServerUrlChange,
                onAdminSecretChange = viewModel::onAdminSecretChange,
                onIdentifierChange = viewModel::onLoginIdentifierChange,
                onPasswordChange = viewModel::onLoginPasswordChange,
                onModeChange = viewModel::onLoginModeChange,
                onConnectSecret = viewModel::connectWithSecret,
                onLoginCredentials = viewModel::loginWithCredentials,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .clearFocusOnTap()
            )
        }
        return
    }

    val isImeVisible = WindowInsets.isImeVisible

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.imePadding()) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Planora Admin",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "SUPERUSER",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        when (uiState.currentTab) {
                            AdminTab.DASHBOARD -> {
                                viewModel.loadDashboardStats()
                                viewModel.loadStreaks()
                            }
                            AdminTab.USERS -> {
                                viewModel.searchUsers()
                                viewModel.loadStreaks()
                            }
                            AdminTab.NEON -> {
                                viewModel.loadNeonPresets()
                                viewModel.loadStreaks()
                            }
                            AdminTab.APPS -> viewModel.loadAppsData()
                            AdminTab.BROADCAST -> Unit
                        }
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Yenile")
                    }
                    IconButton(onClick = { viewModel.logout() }) {
                        Icon(Icons.Default.Logout, contentDescription = "Çıkış Yap")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isImeVisible,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = uiState.currentTab == AdminTab.DASHBOARD,
                        onClick = { viewModel.setTab(AdminTab.DASHBOARD) },
                        icon = { Icon(Icons.Default.Analytics, contentDescription = null) },
                        label = { Text("Genel", maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == AdminTab.USERS,
                        onClick = { viewModel.setTab(AdminTab.USERS) },
                        icon = { Icon(Icons.Default.People, contentDescription = null) },
                        label = { Text("Kullanıcılar", maxLines = 1, fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == AdminTab.NEON,
                        onClick = { viewModel.setTab(AdminTab.NEON) },
                        icon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                        label = { Text("Neon", maxLines = 1, fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == AdminTab.APPS,
                        onClick = { viewModel.setTab(AdminTab.APPS) },
                        icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                        label = { Text("Uygulamalar", maxLines = 1, fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == AdminTab.BROADCAST,
                        onClick = { viewModel.setTab(AdminTab.BROADCAST) },
                        icon = { Icon(Icons.Default.Campaign, contentDescription = null) },
                        label = { Text("Duyuru", maxLines = 1) }
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
                .clearFocusOnTap()
        ) {
            when (uiState.currentTab) {
                AdminTab.DASHBOARD -> DashboardTabContent(viewModel, uiState)
                AdminTab.USERS -> UsersTabContent(viewModel, uiState)
                AdminTab.NEON -> NeonSqlAndStreaksTab(viewModel, uiState)
                AdminTab.APPS -> AppsManagementTabContent(viewModel, uiState)
                AdminTab.BROADCAST -> BroadcastTabContent(viewModel, uiState)
            }

            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }

    // Seçili kullanıcının görevleri diyalogu
    if (uiState.selectedUser != null) {
        UserTasksDialog(
            user = uiState.selectedUser!!,
            tasks = uiState.selectedUserTasks,
            isLoading = uiState.isLoadingTasks,
            onDismiss = { viewModel.selectUser(null) }
        )
    }

    // Özel Push Bildirimi Gönderme Diyalogu (Tekli veya Çoklu Seçim)
    if (uiState.pushDialogUsers.isNotEmpty()) {
        SendPushDialog(
            users = uiState.pushDialogUsers,
            targetApp = uiState.pushTargetApp,
            title = uiState.pushTitle,
            body = uiState.pushBody,
            imageUrl = uiState.pushImageUrl,
            isUploadingImage = uiState.isUploadingPushImage,
            isSending = uiState.isSendingPush,
            messageHistory = uiState.pushMessageHistory,
            recentImageUrls = uiState.pushImageUrlHistory,
            onTargetAppChange = viewModel::onPushTargetAppChanged,
            onTitleChange = viewModel::onPushTitleChanged,
            onBodyChange = viewModel::onPushBodyChanged,
            onImageUrlChange = viewModel::onPushImageUrlChanged,
            onUploadImageBase64 = { base64, contentType ->
                viewModel.uploadPushImage(base64, contentType, forBroadcast = false)
            },
            onRemoveRecipient = viewModel::removePushRecipient,
            onDeleteMessageHistory = viewModel::deleteMessageHistoryItem,
            onClearMessageHistory = viewModel::clearMessageHistory,
            onDeleteRecentImageUrl = viewModel::deleteImageUrlHistoryItem,
            onSend = viewModel::sendPushToUser,
            onDismiss = viewModel::closePushDialog
        )
    }

    // Kullanıcı Kalıcı Silme Onay Diyalogu
    if (uiState.userToDelete != null) {
        ConfirmDeleteUserDialog(
            user = uiState.userToDelete!!,
            isDeleting = uiState.isDeletingUser,
            onConfirm = viewModel::confirmDeleteUser,
            onDismiss = viewModel::closeDeleteDialog
        )
    }

    // Tıklanan Kullanıcı Detay & Seri & SQL Bottom Sheet
    uiState.detailUser?.let { detailUser ->
        UserDetailBottomSheet(
            user = detailUser,
            streak = uiState.detailUserStreak,
            isAdjustingStreak = uiState.adjustingStreakUserId == detailUser.id,
            sqlResult = uiState.detailUserSqlResult,
            isRunningSql = uiState.isRunningDetailUserSql,
            onAdjustStreak = { targetDays, addDate, clearBackfills ->
                viewModel.adjustUserStreak(
                    userId = detailUser.id,
                    targetStreakDays = targetDays,
                    addDate = addDate,
                    clearAdminBackfills = clearBackfills
                )
            },
            onRunUserSql = { sql, allowWrite -> viewModel.runDetailUserSql(sql, allowWrite) },
            onViewTasks = {
                viewModel.closeUserDetail()
                viewModel.selectUser(detailUser)
            },
            onToggleRole = { viewModel.toggleRole(detailUser) },
            onSetPremiumDays = { isPremium, days -> viewModel.setPremium(detailUser, isPremium, days) },
            onSendPush = {
                viewModel.closeUserDetail()
                viewModel.openPushDialog(detailUser)
            },
            onDeleteUser = {
                viewModel.closeUserDetail()
                viewModel.openDeleteDialog(detailUser)
            },
            onDismiss = viewModel::closeUserDetail
        )
    }

    // Genel Sekmesi Metrik Detay Bottom Sheet
    uiState.metricDetailTitle?.let { title ->
        MetricDetailBottomSheet(
            title = title,
            result = uiState.metricDetailResult,
            isLoading = uiState.isLoadingMetricDetail,
            onDismiss = viewModel::closeMetricDetail
        )
    }
}

@Composable
fun AdminLoginScreen(
    uiState: AdminUiState,
    onServerUrlChange: (String) -> Unit,
    onAdminSecretChange: (String) -> Unit,
    onIdentifierChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onModeChange: (AdminLoginMode) -> Unit,
    onConnectSecret: () -> Unit,
    onLoginCredentials: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.AdminPanelSettings,
                contentDescription = null,
                modifier = Modifier.size(42.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Planora Admin Portal",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Yönetim paneline bağlanmak için sunucu ve kimlik bilgilerini doğrulayın",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
        )

        // 1. Sunucu URL'i (Varsayılan olarak kompakt, isteğe bağlı genişletilebilir)
        var showServerConfig by remember { mutableStateOf(false) }
        val serverShortLabel = when {
            uiState.serverUrl.contains("onrender.com") -> "Render (Canlı)"
            uiState.serverUrl.contains("10.0.2.2") -> "Emülatör"
            uiState.serverUrl.contains("localhost") -> "Localhost"
            else -> uiState.serverUrl.removePrefix("https://").removePrefix("http://")
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.CloudDone,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Sunucu: $serverShortLabel",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(
                        onClick = { showServerConfig = !showServerConfig },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(if (showServerConfig) "Gizle" else "Değiştir", fontSize = 12.sp)
                    }
                }

                AnimatedVisibility(visible = showServerConfig) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        OutlinedTextField(
                            value = uiState.serverUrl,
                            onValueChange = onServerUrlChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .keepVisibleAboveIme(),
                            label = { Text("API Base URL") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SuggestionChip(
                                onClick = { onServerUrlChange("http://10.0.2.2:8080") },
                                label = { Text("Emülatör", fontSize = 11.sp) }
                            )
                            SuggestionChip(
                                onClick = { onServerUrlChange("http://localhost:8080") },
                                label = { Text("Localhost", fontSize = 11.sp) }
                            )
                            SuggestionChip(
                                onClick = { onServerUrlChange("https://healthtrack-38ke.onrender.com") },
                                label = { Text("Render", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Giriş Modu Sekmeleri
        TabRow(
            selectedTabIndex = if (uiState.loginMode == AdminLoginMode.SECRET_KEY) 0 else 1,
            modifier = Modifier.fillMaxWidth()
        ) {
            Tab(
                selected = uiState.loginMode == AdminLoginMode.SECRET_KEY,
                onClick = { onModeChange(AdminLoginMode.SECRET_KEY) },
                text = { Text("🔑 Secret Key", fontSize = 13.sp) }
            )
            Tab(
                selected = uiState.loginMode == AdminLoginMode.CREDENTIALS,
                onClick = { onModeChange(AdminLoginMode.CREDENTIALS) },
                text = { Text("👤 Admin Hesabı", fontSize = 13.sp) }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (uiState.loginMode == AdminLoginMode.SECRET_KEY) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .keepVisibleAboveIme(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Admin Gizli Anahtarı (X-Admin-Secret)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Henüz veritabanında hesabınız ADMIN olmasa bile bu anahtarla anında bağlanabilir ve kendinizi tek tıkla ADMIN yapabilirsiniz.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    OutlinedTextField(
                        value = uiState.adminSecretInput,
                        onValueChange = onAdminSecretChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Admin Secret Key") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = onConnectSecret,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isLoading,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Doğrula ve Bağlan")
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .keepVisibleAboveIme(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Admin Kullanıcı Girişi",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )

                    OutlinedTextField(
                        value = uiState.loginIdentifierInput,
                        onValueChange = onIdentifierChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Kullanıcı Adı veya E-posta") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    OutlinedTextField(
                        value = uiState.loginPasswordInput,
                        onValueChange = onPasswordChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Şifre") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = onLoginCredentials,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isLoading,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Giriş Yap")
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTabContent(viewModel: AdminViewModel, uiState: AdminUiState) {
    val stats = uiState.stats
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Hızlı İşlemler",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.setTab(AdminTab.BROADCAST) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Duyuru Gönder", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = { viewModel.setTab(AdminTab.USERS) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kullanıcılar", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = { viewModel.setTab(AdminTab.APPS) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Uygulamalar", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = { viewModel.setTab(AdminTab.NEON) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Neon SQL", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sistem Metrikleri",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Detay için karta dokun",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (stats != null) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Toplam Kullanıcı",
                        value = "${stats.totalUsers}",
                        icon = Icons.Default.Group,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "Son 30 Kullanıcı",
                                sql = "SELECT id, name, username, role, is_premium, created_at FROM users ORDER BY id DESC LIMIT 30"
                            )
                        }
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Premium Üye",
                        value = "${stats.totalPremiumUsers}",
                        icon = Icons.Default.Star,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "Premium Üyeler",
                                sql = "SELECT id, name, username, email, premium_expires_at FROM users WHERE is_premium = true ORDER BY id DESC LIMIT 50"
                            )
                        }
                    )
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Toplam Görev",
                        value = "${stats.totalTasks}",
                        icon = Icons.Default.CheckCircle,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "En Çok Görev Ekleyenler",
                                sql = "SELECT u.id, u.username, COUNT(t.id) AS gorev_sayisi FROM tasks t JOIN users u ON u.id = t.user_id GROUP BY u.id, u.username ORDER BY gorev_sayisi DESC LIMIT 20"
                            )
                        }
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Plan Odaları",
                        value = "${stats.totalRooms}",
                        icon = Icons.Default.MeetingRoom,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "Son Plan Odaları",
                                sql = "SELECT id, title, created_at FROM plan_rooms ORDER BY created_at DESC LIMIT 20"
                            )
                        }
                    )
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Sosyal Postlar",
                        value = "${stats.totalPosts}",
                        icon = Icons.Default.Forum,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "Son Sosyal Postlar",
                                sql = "SELECT p.id, u.username, LEFT(p.content, 50) AS icerik, p.created_at FROM posts p JOIN users u ON u.id = p.user_id ORDER BY p.created_at DESC LIMIT 20"
                            )
                        }
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = if (stats.planoraFcmDevices > 0 || stats.healthTrackFcmDevices > 0) {
                            "FCM Cihazları (P:${stats.planoraFcmDevices} • H:${stats.healthTrackFcmDevices})"
                        } else {
                            "FCM Cihazları"
                        },
                        value = "${stats.totalFcmDevices}",
                        icon = Icons.Default.NotificationsActive,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        onClick = {
                            viewModel.openMetricDetail(
                                title = "Platform Bazlı FCM Dağılımı",
                                sql = "SELECT platform, COUNT(*) AS token_sayisi, COUNT(DISTINCT user_id) AS tekil_kullanici FROM fcm_tokens GROUP BY platform ORDER BY token_sayisi DESC"
                            )
                        }
                    )
                }
            }

            // HealthTrack En Yüksek Seriler Özeti
            if (uiState.streaksList.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🔥 En Aktif Seriler",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { viewModel.setTab(AdminTab.NEON) }) {
                            Text("Tümünü Gör & Neon", fontSize = 12.sp)
                        }
                    }
                }
                items(uiState.streaksList.take(5), key = { "dash_stk_${it.userId}" }) { s ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val summary = uiState.usersList.firstOrNull { it.id == s.userId } ?: AdminUserSummaryDto(
                                    id = s.userId,
                                    name = s.name,
                                    username = s.username,
                                    email = s.email,
                                    role = "USER",
                                    isPremium = false,
                                    taskCount = 0,
                                    roomCount = 0,
                                    fcmDeviceCount = 0,
                                    createdAt = ""
                                )
                                viewModel.openUserDetail(summary)
                            },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "@${s.username} • Son: ${s.lastActiveDate ?: "-"}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF97316).copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "🔥 ${s.currentStreakDays} gün",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = Color(0xFFFB923C)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("İstatistik verileri yükleniyor veya boş.")
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { viewModel.loadDashboardStats() }) {
                            Text("Tekrar Dene")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: ImageVector,
    containerColor: Color,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = containerColor.copy(alpha = 0.35f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = value, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UsersTabContent(viewModel: AdminViewModel, uiState: AdminUiState) {
    val filteredUsers = remember(uiState.usersList, uiState.userFilter) {
        when (uiState.userFilter) {
            UserQuickFilter.ALL -> uiState.usersList
            UserQuickFilter.PRO -> uiState.usersList.filter { it.isPremium }
            UserQuickFilter.HAS_DEVICES -> uiState.usersList.filter { it.fcmDeviceCount > 0 }
            UserQuickFilter.ADMIN -> uiState.usersList.filter { it.role == "ADMIN" || it.role == "NOTIFIER" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = viewModel::onSearchQueryChanged,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Kullanıcı adı, isim veya e-posta ara...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Temizle", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = listOf(
                UserQuickFilter.ALL to "Tümü (${uiState.usersList.size})",
                UserQuickFilter.PRO to "PRO (${uiState.usersList.count { it.isPremium }})",
                UserQuickFilter.HAS_DEVICES to "Cihazlı (${uiState.usersList.count { it.fcmDeviceCount > 0 }})",
                UserQuickFilter.ADMIN to "Admin/Yetkili"
            )
            filters.forEach { (filter, label) ->
                FilterChip(
                    selected = uiState.userFilter == filter,
                    onClick = { viewModel.onUserFilterChanged(filter) },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
            FilterChip(
                selected = uiState.isMultiSelectMode,
                onClick = viewModel::toggleMultiSelectMode,
                leadingIcon = {
                    Icon(
                        imageVector = if (uiState.isMultiSelectMode) Icons.Default.CheckBox else Icons.Default.DoneAll,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Çoklu Seçim", fontSize = 12.sp) }
            )
        }

        AnimatedVisibility(
            visible = uiState.isMultiSelectMode || uiState.selectedPushUserIds.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${uiState.selectedPushUserIds.size} kişi seçili",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { viewModel.selectAllUsers(filteredUsers) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Tümünü Seç", fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = viewModel::clearSelectedUsers,
                                enabled = uiState.selectedPushUserIds.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Temizle", fontSize = 12.sp)
                            }
                        }
                    }

                    Button(
                        onClick = viewModel::openMultiPushDialog,
                        enabled = uiState.selectedPushUserIds.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Bildirim Gönder (${uiState.selectedPushUserIds.size})",
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filteredUsers, key = { it.id }) { user ->
                val userStreak = uiState.streaksList.firstOrNull { it.userId == user.id }
                val isSelected = user.id in uiState.selectedPushUserIds
                UserCard(
                    user = user,
                    streakDays = userStreak?.currentStreakDays,
                    isMultiSelectMode = uiState.isMultiSelectMode,
                    isSelected = isSelected,
                    onToggleSelect = { viewModel.toggleUserSelection(user.id) },
                    onClick = { viewModel.openUserDetail(user) },
                    onSendPush = { viewModel.openPushDialog(user) }
                )
            }
        }
    }
}

@Composable
private fun UserCard(
    user: AdminUserSummaryDto,
    streakDays: Int? = null,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onClick: () -> Unit = {},
    onSendPush: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = if (isMultiSelectMode) onToggleSelect else onClick),
        shape = RoundedCornerShape(14.dp),
        border = if (isMultiSelectMode && isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = if (isMultiSelectMode && isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isMultiSelectMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = user.name.take(1).uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "@${user.username} • ${user.email}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Role Chip
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when (user.role) {
                        "ADMIN" -> MaterialTheme.colorScheme.primary
                        "NOTIFIER" -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.surface
                    }
                ) {
                    Text(
                        text = user.role,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = when (user.role) {
                            "ADMIN" -> MaterialTheme.colorScheme.onPrimary
                            "NOTIFIER" -> MaterialTheme.colorScheme.onTertiary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Premium Chip
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (user.isPremium) Color(0xFFFFD700) else MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = if (user.isPremium) "PRO" else "FREE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (user.isPremium) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // İstatistik ve Hızlı Eylem Satırı
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (streakDays != null) {
                        Text(
                            text = "🔥 ${streakDays}g",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFB923C)
                        )
                    }
                    Text("📋 ${user.taskCount}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (user.planoraFcmDeviceCount > 0 || user.healthTrackFcmDeviceCount > 0) {
                            "📱 P:${user.planoraFcmDeviceCount} H:${user.healthTrackFcmDeviceCount}"
                        } else {
                            "📱 ${user.fcmDeviceCount}"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onSendPush,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Bildirim", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Yönet", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private data class PushQuickTemplate(
    val chipLabel: String,
    val title: String,
    val body: String
)

private val PUSH_QUICK_TEMPLATES = listOf(
    PushQuickTemplate(
        chipLabel = "🍏 Öğün Hatırlatma",
        title = "🥗 Öğününü Kaydetmeyi Unutma!",
        body = "Bugünkü öğünlerini ve makrolarını HealthTrack ile saniyeler içinde takip et."
    ),
    PushQuickTemplate(
        chipLabel = "🏃 Antrenman Zamanı",
        title = "💪 Bugünkü Antrenmanını Ekledin mi?",
        body = "Aktif kal, yaktığın kaloriyi kaydet ve HealthTrack serini koru!"
    ),
    PushQuickTemplate(
        chipLabel = "🚀 Haftalık Plan",
        title = "Yeni Haftanı Planlama Zamanı! 📅",
        body = "Bu haftaki hedeflerini ve görevlerini Planora'ya ekleyerek haftaya düzenli ve odaklı başla."
    ),
    PushQuickTemplate(
        chipLabel = "✨ Yeni Özellik",
        title = "Planora'da Yeni Özellikler Seni Bekliyor! ✨",
        body = "Uygulamamızı senin için geliştirmeye devam ediyoruz. Hemen girip yenilikleri keşfet!"
    ),
    PushQuickTemplate(
        chipLabel = "⏰ Günlük Hatırlatma",
        title = "Bugünkü Görevlerine Göz Attın mı? ✅",
        body = "Günü tamamlamadan önce Planora'daki hedeflerini kontrol etmeyi unutma."
    ),
    PushQuickTemplate(
        chipLabel = "🤖 AI Asistan",
        title = "Planora AI ile Tanıştın mı? 🤖",
        body = "Yoğun günlerini saniyeler içinde planlamak için yapay zeka asistanına hemen bir mesaj gönder!"
    )
)

private fun targetAppDisplayLabel(targetApp: String): String = when (targetApp.uppercase()) {
    "HEALTHTRACK" -> "HealthTrack"
    "BOTH" -> "Planora & HealthTrack"
    else -> "Planora"
}

@Composable
private fun TargetAppSelector(
    selectedTargetApp: String,
    onSelectTargetApp: (String) -> Unit,
    planoraCount: Long? = null,
    healthTrackCount: Long? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Hedef Uygulama",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val options = listOf(
                Triple("PLANORA", "⚡ Planora", planoraCount),
                Triple("HEALTHTRACK", "🍏 HealthTrack", healthTrackCount),
                Triple(
                    "BOTH",
                    "🌐 Her İkisi",
                    if (planoraCount != null && healthTrackCount != null) planoraCount + healthTrackCount else null
                )
            )
            options.forEach { (key, label, count) ->
                val isSelected = selectedTargetApp.equals(key, ignoreCase = true)
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectTargetApp(key) },
                    modifier = Modifier.weight(1f),
                    label = {
                        Text(
                            text = if (count != null) "$label ($count)" else label,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

/**
 * Gerçek zamanlı mobil (iOS / Android) bildirim kartı önizleme bileşeni.
 * Başlık veya mesajın kilit ekranında kesilip kesilmeyeceğini (truncation) ve
 * genişletilmiş/daraltılmış görünümü canlı olarak simüle eder.
 */
@Composable
private fun MobileNotificationPreviewCard(
    title: String,
    body: String,
    targetApp: String = "PLANORA",
    imageUrl: String? = null,
    recipientBadgeText: String? = null
) {
    var isExpanded by remember { mutableStateOf(false) }
    var isIosStyle by remember { mutableStateOf(true) }

    val displayTitle = title.ifBlank { "Bildirim Başlığı Önizlemesi" }
    val displayBody = body.ifBlank { "Kullanıcının telefon kilit ekranında ve üst bildirim barında görünecek mesaj içeriği burada yer alacak..." }
    val isPlaceholder = title.isBlank() && body.isBlank()
    val appBadgeColor = when (targetApp.uppercase()) {
        "HEALTHTRACK" -> Color(0xFF10B981)
        "BOTH" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val iosAppLabel = when (targetApp.uppercase()) {
        "HEALTHTRACK" -> "HEALTHTRACK"
        "BOTH" -> "PLANORA & HEALTHTRACK"
        else -> "PLANORA"
    }
    val androidAppLabel = when (targetApp.uppercase()) {
        "HEALTHTRACK" -> "HealthTrack • Genel"
        "BOTH" -> "Planora & HealthTrack"
        else -> "Planora • Genel"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Üst Kontrol Çubuğu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.Smartphone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Canlı Mobil Önizleme",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (recipientBadgeText != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = recipientBadgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable { isIosStyle = !isIosStyle }
                    ) {
                        Text(
                            text = if (isIosStyle) "iOS Stili" else "Android Stili",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable { isExpanded = !isExpanded }
                    ) {
                        Text(
                            text = if (isExpanded) "Daralt ▲" else "Genişlet ▼",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Simüle Edilen Telefon Bildirim Kartı
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(if (isIosStyle) 18.dp else 14.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(appBadgeColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isIosStyle) iosAppLabel else androidAppLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "şimdi",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val cleanImageUrl = imageUrl?.trim()?.takeIf { it.isNotBlank() }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = if (isExpanded) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isPlaceholder) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(3.dp))

                            Text(
                                text = displayBody,
                                fontSize = 13.sp,
                                maxLines = if (isExpanded) 6 else 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isPlaceholder) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!isExpanded && cleanImageUrl != null) {
                            AsyncImage(
                                model = cleanImageUrl,
                                contentDescription = "Bildirim görseli",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                    }

                    if (isExpanded && cleanImageUrl != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        AsyncImage(
                            model = cleanImageUrl,
                            contentDescription = "Bildirim görseli",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
            }

            // Uzunluk / Kesilme (Truncation) İpuçları
            val titleWarn = title.length > 48
            val bodyWarn = body.length > 140
            if (titleWarn || bodyWarn) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (titleWarn && bodyWarn) {
                            "Başlık (48+) ve mesaj (140+) dar kilit ekranlarında '...' ile kesilebilir."
                        } else if (titleWarn) {
                            "Başlık 48 karakteri aştı; bazı telefonlarda sonu '...' ile kesilebilir."
                        } else {
                            "Mesaj 140 karakteri aştı; bildirim genişletilmeden tamamı görünmeyebilir."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTemplatesBar(
    onSelectTemplate: (title: String, body: String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Hazır Şablonlar (Tek Tıkla Doldur)",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PUSH_QUICK_TEMPLATES.forEach { tpl ->
                SuggestionChip(
                    onClick = { onSelectTemplate(tpl.title, tpl.body) },
                    label = { Text(tpl.chipLabel, fontSize = 12.sp) }
                )
            }
        }
    }
}

@Composable
private fun PushMessageHistoryBar(
    history: List<PushMessageHistoryItem>,
    onSelect: (PushMessageHistoryItem) -> Unit,
    onDelete: (PushMessageHistoryItem) -> Unit,
    onClearAll: () -> Unit
) {
    if (history.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Son Mesajlar (Hızlı Öneri)",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onClearAll,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                modifier = Modifier.height(26.dp)
            ) {
                Text("Temizle", fontSize = 11.sp)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            history.forEach { item ->
                val labelText = if (item.imageUrl.isNotBlank()) "🖼️ ${item.title}" else item.title
                InputChip(
                    selected = false,
                    onClick = { onSelect(item) },
                    label = {
                        Text(
                            text = labelText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Geçmişten Kaldır",
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { onDelete(item) }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun PushImagePickerSection(
    imageUrl: String,
    isUploading: Boolean,
    onImageUrlChange: (String) -> Unit,
    onPickImageBase64: (base64: String, contentType: String) -> Unit,
    onClearImage: () -> Unit,
    recentImageUrls: List<String> = emptyList(),
    onDeleteRecentImageUrl: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlWarning by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(imageUrl) {
        val trimmed = imageUrl.trim()
        if (trimmed.isBlank()) {
            urlWarning = null
            return@LaunchedEffect
        }
        if (trimmed.startsWith("blob:", ignoreCase = true)) {
            urlWarning = "blob: adresleri başka cihazlardan açılamaz. Görseli indirip 'Galeriden Seç' kullanın veya geçerli bir https:// resim linki yapıştırın."
            return@LaunchedEffect
        }
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            urlWarning = "Görsel URL'si http:// veya https:// ile başlamalıdır."
            return@LaunchedEffect
        }
        delay(400)
        urlWarning = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (java.net.URL(trimmed).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 4000
                    readTimeout = 4000
                    instanceFollowRedirects = true
                }
                try {
                    val contentType = conn.contentType?.lowercase().orEmpty()
                    val contentLength = conn.contentLengthLong
                    when {
                        contentType.isNotBlank() && !contentType.startsWith("image/") ->
                            "Bu link doğrudan resim dosyası değil (web sayfası olabilir). Direkt .jpg/.png linki yapıştırın."
                        contentLength > 1_048_576L -> {
                            val mb = String.format(java.util.Locale.US, "%.2f", contentLength / (1024.0 * 1024.0))
                            "Görsel $mb MB — Android FCM 1 MB üzeri görselleri göstermez! Küçültün veya 'Galeriden Seç' kullanın."
                        }
                        else -> null
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val base64 = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }?.let { original ->
                        val maxDim = 1024
                        val ratio = minOf(
                            maxDim.toFloat() / original.width.coerceAtLeast(1),
                            maxDim.toFloat() / original.height.coerceAtLeast(1),
                            1f
                        )
                        val targetW = (original.width * ratio).toInt().coerceAtLeast(1)
                        val targetH = (original.height * ratio).toInt().coerceAtLeast(1)
                        val scaled = if (ratio < 1f) {
                            Bitmap.createScaledBitmap(original, targetW, targetH, true)
                        } else {
                            original
                        }
                        ByteArrayOutputStream().use { out ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                            out.toByteArray()
                        }
                    } ?: return@runCatching null
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                }.getOrNull()
            }
            if (!base64.isNullOrBlank()) {
                onPickImageBase64(base64, "image/jpeg")
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Görsel Ekle (Opsiyonel)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isUploading,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    if (isUploading) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Yükleniyor...", fontSize = 11.sp)
                    } else {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeriden Seç", fontSize = 11.sp)
                    }
                }
            }

            OutlinedTextField(
                value = imageUrl,
                onValueChange = onImageUrlChange,
                label = { Text("veya Görsel URL'si Yapıştır", fontSize = 12.sp) },
                placeholder = { Text("https://...", fontSize = 12.sp) },
                singleLine = true,
                trailingIcon = {
                    if (imageUrl.isNotEmpty()) {
                        IconButton(onClick = onClearImage) {
                            Icon(Icons.Default.Clear, contentDescription = "Görseli Kaldır", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .keepVisibleAboveIme(),
                shape = RoundedCornerShape(10.dp)
            )

            if (recentImageUrls.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Son Görsel URL'leri (Hızlı Öneri)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentImageUrls.forEach { url ->
                            val shortLabel = remember(url) {
                                runCatching {
                                    val parsed = java.net.URI(url)
                                    val lastSeg = parsed.path?.trimEnd('/')?.substringAfterLast('/').orEmpty()
                                    if (lastSeg.isNotBlank()) lastSeg else (parsed.host ?: url)
                                }.getOrDefault(url)
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (imageUrl.trim() == url) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier.clickable { onImageUrlChange(url) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                    Text(
                                        text = shortLabel,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 120.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "URL Geçmişinden Kaldır",
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onDeleteRecentImageUrl(url) },
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (urlWarning != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = urlWarning!!,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (imageUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    AsyncImage(
                        model = imageUrl.trim(),
                        contentDescription = "Seçili görsel",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    FilledTonalIconButton(
                        onClick = onClearImage,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Görseli Kaldır", modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BroadcastTabContent(viewModel: AdminViewModel, uiState: AdminUiState) {
    var showConfirmDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val stats = uiState.stats
    val selectedApp = uiState.broadcastTargetApp
    val targetAppLabel = targetAppDisplayLabel(selectedApp)
    val fcmDevicesCount = when (selectedApp.uppercase()) {
        "HEALTHTRACK" -> stats?.healthTrackFcmDevices
        "BOTH" -> stats?.totalFcmDevices
        else -> stats?.planoraFcmDevices ?: stats?.totalFcmDevices
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Buradan göndereceğiniz bildirim, $targetAppLabel için aktif FCM cihazı kayıtlı olan TÜM kullanıcılara anında ulaştırılır.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        TargetAppSelector(
            selectedTargetApp = selectedApp,
            onSelectTargetApp = viewModel::onBroadcastTargetAppChanged,
            planoraCount = stats?.planoraFcmDevices,
            healthTrackCount = stats?.healthTrackFcmDevices
        )

        // Canlı Bildirim Önizlemesi
        MobileNotificationPreviewCard(
            title = uiState.broadcastTitle,
            body = uiState.broadcastBody,
            targetApp = selectedApp,
            imageUrl = uiState.broadcastImageUrl,
            recipientBadgeText = if (fcmDevicesCount != null) "$fcmDevicesCount Aktif Cihaz" else targetAppLabel
        )

        // Hazır Şablonlar
        QuickTemplatesBar(
            onSelectTemplate = { t, b ->
                viewModel.onBroadcastTitleChanged(t)
                viewModel.onBroadcastBodyChanged(b)
            }
        )

        PushMessageHistoryBar(
            history = uiState.pushMessageHistory,
            onSelect = { item ->
                viewModel.onBroadcastTitleChanged(item.title)
                viewModel.onBroadcastBodyChanged(item.body)
                if (item.imageUrl.isNotBlank()) {
                    viewModel.onBroadcastImageUrlChanged(item.imageUrl)
                }
            },
            onDelete = viewModel::deleteMessageHistoryItem,
            onClearAll = viewModel::clearMessageHistory
        )

        PushImagePickerSection(
            imageUrl = uiState.broadcastImageUrl,
            isUploading = uiState.isUploadingBroadcastImage,
            onImageUrlChange = viewModel::onBroadcastImageUrlChanged,
            onPickImageBase64 = { base64, contentType ->
                viewModel.uploadPushImage(base64, contentType, forBroadcast = true)
            },
            onClearImage = { viewModel.onBroadcastImageUrlChanged("") },
            recentImageUrls = uiState.pushImageUrlHistory,
            onDeleteRecentImageUrl = viewModel::deleteImageUrlHistoryItem
        )

        OutlinedTextField(
            value = uiState.broadcastTitle,
            onValueChange = viewModel::onBroadcastTitleChanged,
            label = { Text("Duyuru Başlığı") },
            supportingText = {
                Text("${uiState.broadcastTitle.length}/65 karakter (Önerilen: ≤ 48)")
            },
            trailingIcon = {
                if (uiState.broadcastTitle.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onBroadcastTitleChanged("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Temizle", modifier = Modifier.size(18.dp))
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .keepVisibleAboveIme(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .keepVisibleAboveIme(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = uiState.broadcastBody,
                onValueChange = viewModel::onBroadcastBodyChanged,
                label = {
                    Text(if (uiState.broadcastImageUrl.isNotBlank()) "Duyuru Metni (Opsiyonel)" else "Duyuru Metni")
                },
                supportingText = {
                    Text("${uiState.broadcastBody.length}/240 karakter (Önerilen: ≤ 140)")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp),
                maxLines = 6,
                shape = RoundedCornerShape(10.dp)
            )

            Button(
                onClick = {
                    if (uiState.broadcastTitle.isBlank() || (uiState.broadcastBody.isBlank() && uiState.broadcastImageUrl.isBlank())) {
                        viewModel.sendBroadcast()
                    } else {
                        showConfirmDialog = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !uiState.isSendingBroadcast,
                shape = RoundedCornerShape(10.dp)
            ) {
                if (uiState.isSendingBroadcast) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Gönderiliyor...")
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Önizle ve $targetAppLabel Kullanıcılarına Gönder")
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Toplu Bildirimi Onayla ($targetAppLabel)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Bu bildirimi $targetAppLabel için aktif FCM cihazı olan tüm kullanıcılara göndermek üzeresiniz:",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MobileNotificationPreviewCard(
                        title = uiState.broadcastTitle,
                        body = uiState.broadcastBody,
                        targetApp = selectedApp,
                        imageUrl = uiState.broadcastImageUrl,
                        recipientBadgeText = if (fcmDevicesCount != null) "$fcmDevicesCount Cihaz" else targetAppLabel
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        viewModel.sendBroadcast()
                    }
                ) {
                    Text("Onayla ve Gönder")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("Vazgeç")
                }
            }
        )
    }
}

@Composable
private fun UserTasksDialog(
    user: AdminUserSummaryDto,
    tasks: List<TaskDto>,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        },
        title = {
            Text("${user.name} (@${user.username}) Görevleri (${tasks.size})")
        },
        text = {
            Box(modifier = Modifier.sizeIn(maxHeight = 400.dp, minWidth = 280.dp)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else if (tasks.isEmpty()) {
                    Text("Bu kullanıcıya ait sunucuda kayıtlı görev bulunmuyor.", modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tasks, key = { it.id }) { task ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(task.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    if (!task.description.isNullOrBlank()) {
                                        Text(task.description!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Durum: ${task.status}", fontSize = 11.sp)
                                        Text("Tür: ${task.type}", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun SendPushDialog(
    users: List<AdminUserSummaryDto>,
    targetApp: String,
    title: String,
    body: String,
    imageUrl: String,
    isUploadingImage: Boolean,
    isSending: Boolean,
    messageHistory: List<PushMessageHistoryItem>,
    recentImageUrls: List<String>,
    onTargetAppChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onImageUrlChange: (String) -> Unit,
    onUploadImageBase64: (base64: String, contentType: String) -> Unit,
    onRemoveRecipient: (Int) -> Unit,
    onDeleteMessageHistory: (PushMessageHistoryItem) -> Unit,
    onClearMessageHistory: () -> Unit,
    onDeleteRecentImageUrl: (String) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit
) {
    val targetLabel = targetAppDisplayLabel(targetApp)
    val isSingle = users.size == 1
    val singleUser = users.firstOrNull()
    val totalPlanora = users.sumOf { it.planoraFcmDeviceCount }
    val totalHealthTrack = users.sumOf { it.healthTrackFcmDeviceCount }
    val totalDevices = users.sumOf { it.fcmDeviceCount }

    val deviceSummary = if (totalPlanora > 0 || totalHealthTrack > 0) {
        "$totalDevices Aktif Cihaz (P:$totalPlanora • H:$totalHealthTrack)"
    } else {
        "$totalDevices Aktif Cihaz"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .imePadding()
            .clearFocusOnTap(),
        confirmButton = {
            Button(onClick = onSend, enabled = !isSending) {
                if (isSending) CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (isSingle) "$targetLabel Gönder" else "$targetLabel (${users.size} Kişi)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSending) { Text("İptal") }
        },
        title = {
            Column {
                Text(
                    text = if (isSingle && singleUser != null) {
                        "Bildirim Gönder: @${singleUser.username}"
                    } else {
                        "Toplu Bildirim: ${users.size} Kişi"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = if (isSingle && singleUser != null) {
                        "${singleUser.name} • $deviceSummary"
                    } else {
                        "Toplam $deviceSummary"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isSingle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        users.forEach { u ->
                            InputChip(
                                selected = true,
                                onClick = {},
                                label = { Text("@${u.username}", fontSize = 12.sp) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Alıcıyı Çıkar",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable { onRemoveRecipient(u.id) }
                                    )
                                }
                            )
                        }
                    }
                }

                TargetAppSelector(
                    selectedTargetApp = targetApp,
                    onSelectTargetApp = onTargetAppChange,
                    planoraCount = totalPlanora,
                    healthTrackCount = totalHealthTrack
                )

                MobileNotificationPreviewCard(
                    title = title,
                    body = body,
                    targetApp = targetApp,
                    imageUrl = imageUrl,
                    recipientBadgeText = if (isSingle && singleUser != null) {
                        "@${singleUser.username}"
                    } else {
                        "${users.size} Seçili Kişi"
                    }
                )

                QuickTemplatesBar(
                    onSelectTemplate = { t, b ->
                        onTitleChange(t)
                        onBodyChange(b)
                    }
                )

                PushMessageHistoryBar(
                    history = messageHistory,
                    onSelect = { item ->
                        onTitleChange(item.title)
                        onBodyChange(item.body)
                        if (item.imageUrl.isNotBlank()) {
                            onImageUrlChange(item.imageUrl)
                        }
                    },
                    onDelete = onDeleteMessageHistory,
                    onClearAll = onClearMessageHistory
                )

                PushImagePickerSection(
                    imageUrl = imageUrl,
                    isUploading = isUploadingImage,
                    onImageUrlChange = onImageUrlChange,
                    onPickImageBase64 = onUploadImageBase64,
                    onClearImage = { onImageUrlChange("") },
                    recentImageUrls = recentImageUrls,
                    onDeleteRecentImageUrl = onDeleteRecentImageUrl
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text("Başlık") },
                    supportingText = { Text("${title.length}/65") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .keepVisibleAboveIme()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = onBodyChange,
                    label = {
                        Text(if (imageUrl.isNotBlank()) "Mesaj (Opsiyonel)" else "Mesaj")
                    },
                    supportingText = { Text("${body.length}/240") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .keepVisibleAboveIme(),
                    maxLines = 4
                )
            }
        }
    )
}

@Composable
private fun ConfirmDeleteUserDialog(
    user: AdminUserSummaryDto,
    isDeleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isDeleting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onError)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Kalıcı Olarak Sil")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isDeleting) { Text("İptal") }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kullanıcıyı Sil: @${user.username}", fontSize = 18.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${user.name} kullanıcısını kalıcı olarak silmek istediğinize emin misiniz?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "• Kullanıcının tüm görevleri, etkinlikleri ve kişisel notları silinecek.\n" +
                            "• Dahil olduğu grup odalarından ve ortak task/eventlerden çıkarılacak.\n" +
                            "• Sosyal postları, yorumları ve profil verileri tamamen temizlenecek.\n\n" +
                            "⚠️ Bu işlem geri alınamaz!",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

/**
 * Odaklanan input alanını (ve varsa içindeki aksiyon butonunu) klavye açıldığında
 * kaydırılabilir üst kapsayıcının görünür alanına getirir.
 */
private fun Modifier.keepVisibleAboveIme(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime

    LaunchedEffect(requester) {
        snapshotFlow { hasFocus to imeInsets.getBottom(density) }
            .collectLatest { (focused, imeBottom) ->
                if (focused && imeBottom > 0) {
                    delay(90)
                    requester.bringIntoView()
                }
            }
    }

    this
        .bringIntoViewRequester(requester)
        .onFocusChanged { hasFocus = it.hasFocus }
}

