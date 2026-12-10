package com.yusufteker.planora.admin.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yusufteker.planora.shared.api.AdminAppConfigDto
import com.yusufteker.planora.shared.api.AdminSubscriptionPlanDto
import com.yusufteker.planora.shared.api.UpdateAppConfigRequest
import com.yusufteker.planora.shared.api.UpsertSubscriptionPlanRequest

private enum class AppsSubTab {
    FORCE_UPDATE,
    PRICING
}

@Composable
fun AppsManagementTabContent(
    viewModel: AdminViewModel,
    uiState: AdminUiState
) {
    var subTab by remember { mutableStateOf(AppsSubTab.FORCE_UPDATE) }

    val availableApps = remember(uiState.appConfigs, uiState.subscriptionPlans) {
        (uiState.appConfigs.map { it.appId } + uiState.subscriptionPlans.map { it.appId })
            .ifEmpty { listOf("planora", "healthtrack") }
            .distinct()
    }

    val selectedConfig = uiState.appConfigs.find { it.appId == uiState.selectedAppId }
    val selectedPlans = remember(uiState.subscriptionPlans, uiState.selectedAppId) {
        uiState.subscriptionPlans
            .filter { it.appId == uiState.selectedAppId }
            .sortedBy { it.sortOrder }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Uygulama Seçici Şerit
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Uygulama Yönetimi",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = { viewModel.openAddAppDialog() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Yeni App", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableApps.forEach { appId ->
                        val isSelected = appId == uiState.selectedAppId
                        val label = when (appId) {
                            "planora" -> "Planora"
                            "healthtrack" -> "HealthTrack"
                            else -> appId.replaceFirstChar { it.uppercase() }
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.selectApp(appId) },
                            label = { Text(label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (appId == "healthtrack") Icons.Default.Favorite else Icons.Default.Apps,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }
        }

        // 2. Alt Sekme Seçici (Force Update | Fiyat Planları)
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = subTab == AppsSubTab.FORCE_UPDATE,
                    onClick = { subTab = AppsSubTab.FORCE_UPDATE },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("Force Update", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                SegmentedButton(
                    selected = subTab == AppsSubTab.PRICING,
                    onClick = { subTab = AppsSubTab.PRICING },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("Fiyat Planları (${selectedPlans.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (uiState.isLoadingAppsData && selectedConfig == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else {
            when (subTab) {
                AppsSubTab.FORCE_UPDATE -> {
                    item(key = "force_update_${uiState.selectedAppId}") {
                        ForceUpdateConfigCard(
                            appId = uiState.selectedAppId,
                            config = selectedConfig,
                            isSaving = uiState.isSavingAppConfig,
                            onSave = { req -> viewModel.saveAppConfig(uiState.selectedAppId, req) }
                        )
                    }
                }

                AppsSubTab.PRICING -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Abonelik & Fiyat Planları",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "/api/subscriptions/plans?app=${uiState.selectedAppId}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { viewModel.openCreatePlanDialog(uiState.selectedAppId) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Plan Ekle", fontSize = 12.sp)
                            }
                        }
                    }

                    if (selectedPlans.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CreditCardOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(32.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${uiState.selectedAppId} için kayıtlı fiyat planı yok.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(selectedPlans, key = { it.id }) { plan ->
                            SubscriptionPlanCard(
                                plan = plan,
                                onEdit = { viewModel.openEditPlanDialog(plan) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Plan Düzenleme / Oluşturma Diyalogu
    uiState.editingPlan?.let { plan ->
        SubscriptionPlanDialog(
            plan = plan,
            isNew = uiState.isCreatingNewPlan,
            isSaving = uiState.isSavingPlan,
            onSave = { planId, req -> viewModel.saveSubscriptionPlan(planId, req) },
            onDelete = { viewModel.deleteSubscriptionPlan(plan.id) },
            onDismiss = viewModel::closePlanDialog
        )
    }

    // Yeni Uygulama Ekleme Diyalogu
    if (uiState.showAddAppDialog) {
        AddNewAppDialog(
            isSaving = uiState.isSavingAppConfig,
            onCreate = { appId, req -> viewModel.saveAppConfig(appId, req, closeDialog = true) },
            onDismiss = viewModel::closeAddAppDialog
        )
    }
}

@Composable
private fun ForceUpdateConfigCard(
    appId: String,
    config: AdminAppConfigDto?,
    isSaving: Boolean,
    onSave: (UpdateAppConfigRequest) -> Unit
) {
    var minSupported by remember(appId, config) { mutableStateOf(config?.minSupportedVersion ?: "1.0.0") }
    var latestVersion by remember(appId, config) { mutableStateOf(config?.latestVersion ?: "1.0.0") }
    var storeAndroid by remember(appId, config) { mutableStateOf(config?.storeUrlAndroid ?: "") }
    var storeIos by remember(appId, config) { mutableStateOf(config?.storeUrlIos ?: "") }
    var titleTr by remember(appId, config) { mutableStateOf(config?.forceUpdateTitleTr ?: "Zorunlu Güncelleme") }
    var titleEn by remember(appId, config) { mutableStateOf(config?.forceUpdateTitleEn ?: "Update Required") }
    var msgTr by remember(appId, config) { mutableStateOf(config?.forceUpdateMessageTr ?: "") }
    var msgEn by remember(appId, config) { mutableStateOf(config?.forceUpdateMessageEn ?: "") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Sürüm & Force Update",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "/api/app-config?app=$appId",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                config?.updatedAt?.let { updated ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = updated.take(10),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = minSupported,
                    onValueChange = { minSupported = it },
                    label = { Text("Min Desteklenen") },
                    placeholder = { Text("1.0.0") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = latestVersion,
                    onValueChange = { latestVersion = it },
                    label = { Text("Son Sürüm") },
                    placeholder = { Text("1.0.0") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Uygulama sürümü 'Min Desteklenen' altındaysa kapatılamayan Zorunlu Güncelleme, sadece 'Son Sürüm' altındaysa isteğe bağlı güncelleme çıkar.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )

            OutlinedTextField(
                value = storeAndroid,
                onValueChange = { storeAndroid = it },
                label = { Text("Google Play Store URL") },
                placeholder = { Text("https://play.google.com/store/apps/details?id=...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = storeIos,
                onValueChange = { storeIos = it },
                label = { Text("Apple App Store URL") },
                placeholder = { Text("https://apps.apple.com/app/...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = titleTr,
                    onValueChange = { titleTr = it },
                    label = { Text("Başlık (TR)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = titleEn,
                    onValueChange = { titleEn = it },
                    label = { Text("Başlık (EN)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = msgTr,
                onValueChange = { msgTr = it },
                label = { Text("Güncelleme Mesajı (TR)") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = msgEn,
                onValueChange = { msgEn = it },
                label = { Text("Güncelleme Mesajı (EN)") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSave(
                        UpdateAppConfigRequest(
                            minSupportedVersion = minSupported,
                            latestVersion = latestVersion,
                            forceUpdateTitleTr = titleTr,
                            forceUpdateTitleEn = titleEn,
                            forceUpdateMessageTr = msgTr,
                            forceUpdateMessageEn = msgEn,
                            storeUrlAndroid = storeAndroid,
                            storeUrlIos = storeIos
                        )
                    )
                },
                enabled = !isSaving && minSupported.isNotBlank() && latestVersion.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Ayarları Kaydet", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SubscriptionPlanCard(
    plan: AdminSubscriptionPlanDto,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (plan.isActive) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (plan.isPopular) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plan.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (plan.isActive) AdminColors.EmeraldSuccess.copy(alpha = 0.18f) else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = if (plan.isActive) "AKTİF" else "PASİF",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (plan.isActive) AdminColors.EmeraldSuccess else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Text(
                        text = "ID: ${plan.id}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalIconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Düzenle", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val origPrice = plan.originalPriceText
                if (!origPrice.isNullOrBlank()) {
                    Text(
                        text = origPrice,
                        fontSize = 13.sp,
                        textDecoration = TextDecoration.LineThrough,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = plan.priceText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (plan.description.isNotBlank()) {
                Text(
                    text = plan.description,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PlanBadge(text = if (plan.period == "ANNUAL") "YILLIK" else "AYLIK")
                if (plan.discountPercentage > 0) {
                    PlanBadge(text = "%${plan.discountPercentage} İndirim", isAccent = true)
                }
                if (plan.isPopular) {
                    PlanBadge(text = "Popüler", isPrimary = true)
                }
                if (plan.isLimitedTimeOffer) {
                    PlanBadge(text = plan.offerBadgeText ?: "Sınırlı Teklif", isAccent = true)
                }
                PlanBadge(text = "Sıra: ${plan.sortOrder}")
            }
        }
    }
}

@Composable
private fun PlanBadge(
    text: String,
    isPrimary: Boolean = false,
    isAccent: Boolean = false
) {
    val bg = when {
        isPrimary -> MaterialTheme.colorScheme.primaryContainer
        isAccent -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        isPrimary -> MaterialTheme.colorScheme.onPrimaryContainer
        isAccent -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
        )
    }
}

@Composable
private fun SubscriptionPlanDialog(
    plan: AdminSubscriptionPlanDto,
    isNew: Boolean,
    isSaving: Boolean,
    onSave: (String, UpsertSubscriptionPlanRequest) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var planId by remember(plan) { mutableStateOf(plan.id) }
    var name by remember(plan) { mutableStateOf(plan.name) }
    var priceText by remember(plan) { mutableStateOf(plan.priceText) }
    var priceAmountText by remember(plan) { mutableStateOf(if (plan.priceAmount > 0) plan.priceAmount.toString() else "") }
    var currency by remember(plan) { mutableStateOf(plan.currency) }
    var period by remember(plan) { mutableStateOf(plan.period) }
    var discountText by remember(plan) { mutableStateOf(plan.discountPercentage.toString()) }
    var originalPriceText by remember(plan) { mutableStateOf(plan.originalPriceText ?: "") }
    var description by remember(plan) { mutableStateOf(plan.description) }
    var offerBadgeText by remember(plan) { mutableStateOf(plan.offerBadgeText ?: "") }
    var storeOfferId by remember(plan) { mutableStateOf(plan.storeOfferId ?: "") }
    var sortOrderText by remember(plan) { mutableStateOf(plan.sortOrder.toString()) }
    var isPopular by remember(plan) { mutableStateOf(plan.isPopular) }
    var isLimitedTimeOffer by remember(plan) { mutableStateOf(plan.isLimitedTimeOffer) }
    var isActive by remember(plan) { mutableStateOf(plan.isActive) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.imePadding(),
        title = {
            Text(
                text = if (isNew) "Yeni Fiyat Planı (${plan.appId})" else "Planı Düzenle",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = planId,
                    onValueChange = { if (isNew) planId = it },
                    enabled = isNew,
                    label = { Text("Plan / Ürün ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Plan Adı (örn: Yıllık)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Fiyat Metni") },
                        placeholder = { Text("249.99 ₺ / Yıl") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = priceAmountText,
                        onValueChange = { priceAmountText = it },
                        label = { Text("Tutar") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = originalPriceText,
                        onValueChange = { originalPriceText = it },
                        label = { Text("Eski Fiyat (opsiyonel)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it },
                        label = { Text("İndirim %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = period == "MONTHLY",
                        onClick = { period = "MONTHLY" },
                        label = { Text("Aylık") }
                    )
                    FilterChip(
                        selected = period == "ANNUAL",
                        onClick = { period = "ANNUAL" },
                        label = { Text("Yıllık") }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { currency = it },
                        label = { Text("Birim") },
                        singleLine = true,
                        modifier = Modifier.width(72.dp)
                    )
                    OutlinedTextField(
                        value = sortOrderText,
                        onValueChange = { sortOrderText = it },
                        label = { Text("Sıra") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.width(72.dp)
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Açıklama") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = offerBadgeText,
                    onValueChange = { offerBadgeText = it },
                    label = { Text("Teklif Rozeti (opsiyonel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = storeOfferId,
                    onValueChange = { storeOfferId = it },
                    label = { Text("Store Offer ID (opsiyonel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Aktif (Paywall'da göster)", fontSize = 13.sp)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Popüler Etiketi", fontSize = 13.sp)
                    Switch(checked = isPopular, onCheckedChange = { isPopular = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sınırlı Süreli Teklif (Offer)", fontSize = 13.sp)
                    Switch(checked = isLimitedTimeOffer, onCheckedChange = { isLimitedTimeOffer = it })
                }

                if (!isNew) {
                    HorizontalDivider()
                    if (!confirmDelete) {
                        TextButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bu Planı Sil")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Silinsin mi?", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") }
                                Button(
                                    onClick = onDelete,
                                    enabled = !isSaving,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Sil") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = priceAmountText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val discount = discountText.toIntOrNull() ?: 0
                    val sortOrder = sortOrderText.toIntOrNull() ?: 0
                    onSave(
                        planId,
                        UpsertSubscriptionPlanRequest(
                            appId = plan.appId,
                            name = name,
                            priceText = priceText,
                            priceAmount = amount,
                            currency = currency,
                            period = period,
                            discountPercentage = discount,
                            isPopular = isPopular,
                            description = description,
                            originalPriceText = originalPriceText.ifBlank { null },
                            isLimitedTimeOffer = isLimitedTimeOffer,
                            offerBadgeText = offerBadgeText.ifBlank { null },
                            storeOfferId = storeOfferId.ifBlank { null },
                            isActive = isActive,
                            sortOrder = sortOrder
                        )
                    )
                },
                enabled = !isSaving && planId.isNotBlank() && name.isNotBlank() && priceText.isNotBlank()
            ) {
                Text(if (isSaving) "Kaydediliyor..." else "Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("İptal")
            }
        }
    )
}

@Composable
private fun AddNewAppDialog(
    isSaving: Boolean,
    onCreate: (String, UpdateAppConfigRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var appId by remember { mutableStateOf("") }
    var minSupported by remember { mutableStateOf("1.0.0") }
    var latestVersion by remember { mutableStateOf("1.0.0") }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.imePadding(),
        title = { Text("Yeni Uygulama Ekle", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Yeni bir uygulama ID'si ekleyerek Force Update ve fiyat planlarını buradan yönetebilirsiniz.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' } },
                    label = { Text("Uygulama ID (örn: booktopia)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minSupported,
                        onValueChange = { minSupported = it },
                        label = { Text("Min Sürüm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = latestVersion,
                        onValueChange = { latestVersion = it },
                        label = { Text("Son Sürüm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        appId,
                        UpdateAppConfigRequest(
                            minSupportedVersion = minSupported,
                            latestVersion = latestVersion
                        )
                    )
                },
                enabled = !isSaving && appId.length >= 2
            ) {
                Text(if (isSaving) "Ekleniyor..." else "Ekle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("İptal")
            }
        }
    )
}
