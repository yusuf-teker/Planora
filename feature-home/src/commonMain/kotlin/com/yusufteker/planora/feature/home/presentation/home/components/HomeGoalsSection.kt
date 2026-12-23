package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.yusufteker.planora.core.ui.components.getOptimizedCloudinaryUrl
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.ColoredBarSegment
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.CompactPurposeSummaryCard
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.FinanceGoalDialog
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.FinanceItemDetailBottomSheet
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.PurposeDetailView
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.PurposeSection
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.RoomFinancePremiumGate
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.StackedColoredProgressBar
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.SupportedCurrencies
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.formatCurrencyAmount
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.resolveAssetColor
import com.yusufteker.planora.shared.api.PERSONAL_FINANCE_ROOM_ID
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.isPersonalFinanceRoom
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.action_close
import planora.core.generated.resources.goals_empty_desc
import planora.core.generated.resources.goals_empty_title
import planora.core.generated.resources.goals_filter_all
import planora.core.generated.resources.goals_filter_personal
import planora.core.generated.resources.goals_filter_rooms
import planora.core.generated.resources.room_finance_add_item
import planora.core.generated.resources.room_finance_disclaimer
import planora.core.generated.resources.room_finance_estimate_values_cta
import planora.core.generated.resources.room_finance_estimated_total
import planora.core.generated.resources.room_finance_estimating_values
import planora.core.generated.resources.room_finance_summary_counts

private enum class HomeGoalsScopeFilter {
    ALL,
    PERSONAL,
    ROOMS
}

/**
 * Unified Home screen Goals tab displaying both the user's private personal goals
 * and shared Plan Room goals in one overview.
 *
 * Shared room goals display a subtle room icon and room name badge to distinguish them
 * from personal goals. Supports inline goal detail inspection, editing, photo updates,
 * asset management, and on-demand AI valuation.
 *
 * @param isPremium Whether the current user has an active Planora Premium subscription.
 * @param isLoading Whether finance data is currently being refreshed.
 * @param isEstimating Whether on-demand AI market valuation is currently running.
 * @param uploadingGoalKeys Set of `"roomId::goalNameLower"` keys currently uploading photos.
 * @param goals All personal and shared room finance goals.
 * @param items All personal and shared room finance assets/items.
 * @param planRooms Map of `roomId -> PlanRoomDto` for rendering room names on shared goals.
 * @param onUpgradeClick Invoked when a free user taps the Premium upgrade CTA.
 * @param onEstimateValuesClick Invoked when the user triggers on-demand AI market valuation.
 * @param onOpenAddSheet Invoked when the user taps the Add CTA from the summary card.
 * @param onCreateGoal Invoked to create a goal in the given `roomId` (`personal` or room UUID).
 * @param onUpdateGoal Invoked to update an existing goal.
 * @param onDeleteGoal Invoked to delete a goal and its items.
 * @param onCreateItem Invoked to add a new asset/saving item to a goal.
 * @param onUpdateItem Invoked to edit an existing asset/saving item.
 * @param onAddToItem Invoked to increment an existing asset/saving item.
 * @param onDeleteItem Invoked to delete an asset/saving item.
 * @param modifier External layout modifier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGoalsSection(
    isPremium: Boolean,
    isLoading: Boolean,
    isEstimating: Boolean,
    uploadingGoalKeys: Set<String>,
    goals: List<RoomFinanceGoalDto>,
    items: List<RoomFinanceItemDto>,
    planRooms: Map<String, PlanRoomDto>,
    onUpgradeClick: () -> Unit,
    onEstimateValuesClick: () -> Unit,
    onOpenAddSheet: () -> Unit,
    onCreateGoal: (roomId: String, name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?) -> Unit,
    onUpdateGoal: (roomId: String, goalId: String, name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?, removeImage: Boolean) -> Unit,
    onDeleteGoal: (roomId: String, goalId: String) -> Unit,
    onCreateItem: (
        roomId: String,
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?,
        colorHex: String?
    ) -> Unit,
    onUpdateItem: (
        roomId: String,
        itemId: String,
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?,
        colorHex: String?
    ) -> Unit,
    onAddToItem: (
        item: RoomFinanceItemDto,
        addedQuantity: Double,
        newEstimatedValue: Double,
        note: String?
    ) -> Unit,
    onDeleteItem: (roomId: String, itemId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isPremium) {
        Box(modifier = modifier.fillMaxSize()) {
            RoomFinancePremiumGate(onUpgradeClick = onUpgradeClick)
        }
        return
    }

    var scopeFilter by remember { mutableStateOf(HomeGoalsScopeFilter.ALL) }
    var openedSectionKey by remember { mutableStateOf<String?>(null) }
    var selectedItemForSheet by remember { mutableStateOf<RoomFinanceItemDto?>(null) }
    var goalToEdit by remember { mutableStateOf<RoomFinanceGoalDto?>(null) }
    var createGoalForSection by remember { mutableStateOf<PurposeSection?>(null) }
    var quickAddToSection by remember { mutableStateOf<PurposeSection?>(null) }
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }

    // Build all PurposeSections keyed by (roomId, name.lowercase()) so Personal and Room goals never collide
    val allSections = remember(goals, items, planRooms) {
        val goalsByKey = goals.associateBy { "${it.roomId}::${it.name.trim().lowercase()}" }
        val itemsByKey = items.groupBy { "${it.roomId}::${it.category.trim().lowercase()}" }

        val keysOrdered = buildList {
            goals.forEach { g ->
                if (g.name.isNotBlank()) add("${g.roomId}::${g.name.trim().lowercase()}" to (g.roomId to g.name.trim()))
            }
            items.forEach { it ->
                if (it.category.isNotBlank()) add("${it.roomId}::${it.category.trim().lowercase()}" to (it.roomId to it.category.trim()))
            }
        }.distinctBy { it.first }

        keysOrdered.map { (key, scopeAndName) ->
            val (rid, displayName) = scopeAndName
            val roomName = if (rid.isPersonalFinanceRoom()) null else planRooms[rid]?.name
            PurposeSection(
                name = displayName,
                goal = goalsByKey[key],
                items = itemsByKey[key].orEmpty().sortedByDescending { it.estimatedValue },
                roomId = rid,
                roomName = roomName
            )
        }.sortedWith(
            // Personal goals first, then shared room goals grouped by room name
            compareBy<PurposeSection>({ !it.roomId.isPersonalFinanceRoom() }, { it.roomName ?: "" })
        )
    }

    val hasPersonal = remember(allSections) { allSections.any { it.roomId.isPersonalFinanceRoom() } }
    val hasRooms = remember(allSections) { allSections.any { !it.roomId.isPersonalFinanceRoom() } }

    val filteredSections = remember(allSections, scopeFilter) {
        when (scopeFilter) {
            HomeGoalsScopeFilter.ALL -> allSections
            HomeGoalsScopeFilter.PERSONAL -> allSections.filter { it.roomId.isPersonalFinanceRoom() }
            HomeGoalsScopeFilter.ROOMS -> allSections.filter { !it.roomId.isPersonalFinanceRoom() }
        }
    }

    val filteredItems = remember(filteredSections) {
        filteredSections.flatMap { it.items }
    }

    val totalsByCurrency = remember(filteredItems) {
        filteredItems.groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
            .entries
            .sortedBy { SupportedCurrencies.indexOf(it.key).let { idx -> if (idx == -1) 99 else idx } }
    }

    val overallPortfolioSegments = remember(filteredItems) {
        val sorted = filteredItems.filter { it.estimatedValue > 0.0 }.sortedByDescending { it.estimatedValue }
        val sum = sorted.sumOf { it.estimatedValue }
        if (sum <= 0.0) emptyList()
        else sorted.mapIndexed { idx, item ->
            ColoredBarSegment(
                fraction = (item.estimatedValue / sum).toFloat().coerceIn(0f, 1f),
                color = resolveAssetColor(item.colorHex, item.title, idx)
            )
        }
    }

    val activeOpenedSection = remember(allSections, openedSectionKey) {
        openedSectionKey?.let { key -> allSections.firstOrNull { it.sectionKey == key } }
    }

    LaunchedEffect(openedSectionKey, activeOpenedSection) {
        if (openedSectionKey != null && activeOpenedSection == null) {
            openedSectionKey = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = activeOpenedSection,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "home_goals_overview_detail_transition"
        ) { detailSection ->
            if (detailSection != null) {
                PurposeDetailView(
                    section = detailSection,
                    isUploadingPhoto = detailSection.sectionKey in uploadingGoalKeys,
                    memberProfiles = emptyMap(),
                    onBackClick = { openedSectionKey = null },
                    onEditGoalClick = {
                        if (detailSection.goal != null) {
                            goalToEdit = detailSection.goal
                        } else {
                            createGoalForSection = detailSection
                        }
                    },
                    onGoalPhotoSelected = { croppedBytes ->
                        if (detailSection.goal != null) {
                            onUpdateGoal(
                                detailSection.roomId,
                                detailSection.goal.id,
                                detailSection.goal.name,
                                detailSection.goal.targetAmount,
                                detailSection.goal.currency,
                                croppedBytes,
                                false
                            )
                        } else {
                            onCreateGoal(
                                detailSection.roomId,
                                detailSection.name,
                                null,
                                "TRY",
                                croppedBytes
                            )
                        }
                    },
                    onQuickAddItemClick = {
                        quickAddToSection = detailSection
                    },
                    onDeletePurposeClick = {
                        openedSectionKey = null
                        if (detailSection.goal != null) {
                            onDeleteGoal(detailSection.roomId, detailSection.goal.id)
                        } else {
                            detailSection.items.forEach { item ->
                                onDeleteItem(detailSection.roomId, item.id)
                            }
                        }
                    },
                    onPhotoClick = { url -> previewPhotoUrl = url },
                    onItemClick = { item -> selectedItemForSheet = item }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Scope filter chips (only shown when both Personal and Room goals exist)
                    if (hasPersonal && hasRooms) {
                        item(key = "home_goals_scope_chips") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item {
                                    FilterChip(
                                        selected = scopeFilter == HomeGoalsScopeFilter.ALL,
                                        onClick = { scopeFilter = HomeGoalsScopeFilter.ALL },
                                        label = { Text(stringResource(Res.string.goals_filter_all)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = scopeFilter == HomeGoalsScopeFilter.PERSONAL,
                                        onClick = { scopeFilter = HomeGoalsScopeFilter.PERSONAL },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(stringResource(Res.string.goals_filter_personal)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = scopeFilter == HomeGoalsScopeFilter.ROOMS,
                                        onClick = { scopeFilter = HomeGoalsScopeFilter.ROOMS },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Groups,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(stringResource(Res.string.goals_filter_rooms)) }
                                    )
                                }
                            }
                        }
                    }

                    // 1. Portfolio Summary Header Card
                    item(key = "home_goals_summary_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(Res.string.room_finance_estimated_total),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        if (totalsByCurrency.isEmpty()) {
                                            Text(
                                                text = formatCurrencyAmount(0.0, "TRY"),
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        } else {
                                            totalsByCurrency.forEachIndexed { index, (currency, total) ->
                                                Text(
                                                    text = formatCurrencyAmount(total, currency),
                                                    style = if (index == 0) {
                                                        MaterialTheme.typography.headlineSmall
                                                    } else {
                                                        MaterialTheme.typography.titleMedium
                                                    },
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                        if (filteredItems.isNotEmpty() || filteredSections.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(
                                                    Res.string.room_finance_summary_counts,
                                                    filteredSections.size,
                                                    filteredItems.size
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = onOpenAddSheet,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(Res.string.room_finance_add_item),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (overallPortfolioSegments.isNotEmpty()) {
                                    StackedColoredProgressBar(
                                        segments = overallPortfolioSegments,
                                        height = 8.dp
                                    )
                                }

                                if (filteredItems.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = onEstimateValuesClick,
                                        enabled = !isEstimating,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (isEstimating) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(Res.string.room_finance_estimating_values),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(Res.string.room_finance_estimate_values_cta),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(Res.string.room_finance_disclaimer),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (isLoading && filteredSections.isEmpty()) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }

                    // 2. Empty State or Goal Cards
                    if (filteredSections.isEmpty() && !isLoading) {
                        item(key = "home_goals_empty_state") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Text(
                                        text = stringResource(Res.string.goals_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = stringResource(Res.string.goals_empty_desc),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        filteredSections.forEach { section ->
                            item(key = "home_goal_card_${section.sectionKey}") {
                                CompactPurposeSummaryCard(
                                    section = section,
                                    isUploadingPhoto = section.sectionKey in uploadingGoalKeys,
                                    onClick = { openedSectionKey = section.sectionKey }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Quick add item directly to an opened goal detail
    quickAddToSection?.let { targetSection ->
        HomeGoalActionSheet(
            goals = goals,
            items = items,
            planRooms = planRooms,
            lockedTargetRoomId = targetSection.roomId,
            lockedTargetGoalName = targetSection.name,
            onDismiss = { quickAddToSection = null },
            onCreateGoal = { rid, name, targetAmount, currency, imageBytes ->
                quickAddToSection = null
                onCreateGoal(rid, name, targetAmount, currency, imageBytes)
            },
            onCreateItem = { rid, category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                quickAddToSection = null
                onCreateItem(rid, category, title, quantity, unit, estimatedValue, currency, note, colorHex)
            }
        )
    }

    // Edit or add more to an existing item
    selectedItemForSheet?.let { activeItem ->
        val sameScopePurposes = remember(goals, items, activeItem.roomId) {
            val gNames = goals.filter { it.roomId == activeItem.roomId }.map { it.name.trim() }
            val iCats = items.filter { it.roomId == activeItem.roomId }.map { it.category.trim() }
            (gNames + iCats).filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        }
        FinanceItemDetailBottomSheet(
            item = activeItem,
            selectablePurposes = sameScopePurposes,
            onDismiss = { selectedItemForSheet = null },
            onRequestNewGoal = {
                selectedItemForSheet = null
                onOpenAddSheet()
            },
            onAddToItem = { addedQty, newEstValue, note ->
                selectedItemForSheet = null
                onAddToItem(activeItem, addedQty, newEstValue, note)
            },
            onUpdateItem = { category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                selectedItemForSheet = null
                onUpdateItem(activeItem.roomId, activeItem.id, category, title, quantity, unit, estimatedValue, currency, note, colorHex)
            },
            onDeleteItem = {
                selectedItemForSheet = null
                onDeleteItem(activeItem.roomId, activeItem.id)
            }
        )
    }

    // Create goal for an item-only section
    createGoalForSection?.let { sec ->
        FinanceGoalDialog(
            existingGoal = null,
            initialName = sec.name,
            onDismiss = { createGoalForSection = null },
            onSave = { name, targetAmount, currency, imageBytes, _ ->
                createGoalForSection = null
                onCreateGoal(sec.roomId, name, targetAmount, currency, imageBytes)
            },
            onDelete = null
        )
    }

    // Edit existing goal
    goalToEdit?.let { editingGoal ->
        FinanceGoalDialog(
            existingGoal = editingGoal,
            initialName = null,
            onDismiss = { goalToEdit = null },
            onSave = { name, targetAmount, currency, imageBytes, removeImage ->
                val oldKey = "${editingGoal.roomId}::${editingGoal.name.trim().lowercase()}"
                val wasOpened = openedSectionKey == oldKey
                goalToEdit = null
                if (wasOpened) {
                    openedSectionKey = "${editingGoal.roomId}::${name.trim().lowercase()}"
                }
                onUpdateGoal(editingGoal.roomId, editingGoal.id, name, targetAmount, currency, imageBytes, removeImage)
            },
            onDelete = {
                val oldKey = "${editingGoal.roomId}::${editingGoal.name.trim().lowercase()}"
                val wasOpened = openedSectionKey == oldKey
                goalToEdit = null
                if (wasOpened) {
                    openedSectionKey = null
                }
                onDeleteGoal(editingGoal.roomId, editingGoal.id)
            }
        )
    }

    // Full-screen photo preview
    previewPhotoUrl?.let { url ->
        Dialog(onDismissRequest = { previewPhotoUrl = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = getOptimizedCloudinaryUrl(url),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    IconButton(
                        onClick = { previewPhotoUrl = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.action_close),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
