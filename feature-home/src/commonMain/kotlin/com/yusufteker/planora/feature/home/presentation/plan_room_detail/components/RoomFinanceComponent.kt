package com.yusufteker.planora.feature.home.presentation.plan_room_detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.theme.premiumColor
import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.UserProfileResponse
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val SupportedCurrencies = listOf("TRY", "USD", "EUR")
private val GoalReachedGreen = Color(0xFF2E7D32)

/**
 * Shared Room Finance / Savings tab content inside [PlanRoomDetailScreen].
 *
 * Displays a Premium paywall gate for free users. For Premium users, presents a calm,
 * grouped overview of shared purposes/goals (with optional target amounts and progress bars)
 * and their assets/savings items, plus bottom sheets/dialogs for creating purposes,
 * adding items, topping up existing items, editing, and deleting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomFinanceComponent(
    isPremium: Boolean,
    isLoading: Boolean,
    goals: List<RoomFinanceGoalDto>,
    items: List<RoomFinanceItemDto>,
    memberProfiles: Map<Int, UserProfileResponse>,
    onUpgradeClick: () -> Unit,
    onCreateGoal: (name: String, targetAmount: Double?, currency: String) -> Unit,
    onUpdateGoal: (goalId: String, name: String, targetAmount: Double?, currency: String) -> Unit,
    onDeleteGoal: (goalId: String) -> Unit,
    onCreateItem: (
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?
    ) -> Unit,
    onUpdateItem: (
        itemId: String,
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?
    ) -> Unit,
    onAddToItem: (
        item: RoomFinanceItemDto,
        addedQuantity: Double,
        newEstimatedValue: Double,
        note: String?
    ) -> Unit,
    onDeleteItem: (itemId: String) -> Unit
) {
    if (!isPremium) {
        RoomFinancePremiumGate(onUpgradeClick = onUpgradeClick)
        return
    }

    var isAddItemSheetOpen by remember { mutableStateOf(false) }
    var preselectedCategoryForAdd by remember { mutableStateOf<String?>(null) }
    var selectedItemForSheet by remember { mutableStateOf<RoomFinanceItemDto?>(null) }
    var isCreateGoalDialogOpen by remember { mutableStateOf(false) }
    var prefillGoalNameForCreate by remember { mutableStateOf<String?>(null) }
    var goalToEdit by remember { mutableStateOf<RoomFinanceGoalDto?>(null) }

    val defaultInvestment = stringResource(Res.string.room_finance_category_investment)
    val defaultVacation = stringResource(Res.string.room_finance_category_vacation)
    val defaultSavings = stringResource(Res.string.room_finance_category_savings)

    // Purposes shown in the list: room's saved goals + any categories from existing items
    val activePurposes = remember(goals, items) {
        val goalNames = goals.map { it.name.trim() }.filter { it.isNotBlank() }
        val itemCats = items.map { it.category.trim() }.filter { it.isNotBlank() }
        (goalNames + itemCats).distinctBy { it.lowercase() }
    }

    // Selectable chips inside Add/Edit Asset sheet: default presets + room's saved goals + item categories
    val selectablePurposes = remember(goals, items, defaultInvestment, defaultVacation, defaultSavings) {
        val goalNames = goals.map { it.name.trim() }.filter { it.isNotBlank() }
        val itemCats = items.map { it.category.trim() }.filter { it.isNotBlank() }
        (listOf(defaultInvestment, defaultVacation, defaultSavings) + goalNames + itemCats)
            .distinctBy { it.lowercase() }
    }

    val goalsByLowerName = remember(goals) {
        goals.associateBy { it.name.trim().lowercase() }
    }

    val itemsByLowerCategory = remember(items) {
        items.groupBy { it.category.trim().lowercase() }
    }

    // Build ordered sections for the main list
    val sections = remember(goals, items, activePurposes) {
        activePurposes.map { purposeName ->
            val key = purposeName.lowercase()
            PurposeSection(
                name = purposeName,
                goal = goalsByLowerName[key],
                items = itemsByLowerCategory[key].orEmpty()
            )
        }
    }

    val totalsByCurrency = remember(items) {
        items.groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
            .entries
            .sortedBy { SupportedCurrencies.indexOf(it.key).let { idx -> if (idx == -1) 99 else idx } }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Summary Header Card
            item(key = "finance_summary_card") {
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
                                            text = "~${formatCurrencyAmount(total, currency)}",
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
                            }

                            Button(
                                onClick = {
                                    preselectedCategoryForAdd = selectablePurposes.firstOrNull()
                                    isAddItemSheetOpen = true
                                },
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

                        if (isLoading && sections.isEmpty()) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
            }

            // 2. Empty State or Purpose Sections
            if (sections.isEmpty() && !isLoading) {
                item(key = "finance_empty_state") {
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
                                text = stringResource(Res.string.room_finance_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(Res.string.room_finance_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                sections.forEach { section ->
                    item(key = "purpose_section_${section.name.lowercase()}") {
                        PurposeGroupCard(
                            section = section,
                            memberProfiles = memberProfiles,
                            onEditGoalClick = {
                                if (section.goal != null) {
                                    goalToEdit = section.goal
                                } else {
                                    prefillGoalNameForCreate = section.name
                                    isCreateGoalDialogOpen = true
                                }
                            },
                            onQuickAddItemClick = {
                                preselectedCategoryForAdd = section.name
                                isAddItemSheetOpen = true
                            },
                            onItemClick = { item -> selectedItemForSheet = item }
                        )
                    }
                }
            }
        }
    }

    if (isAddItemSheetOpen) {
        AddFinanceItemBottomSheet(
            selectablePurposes = selectablePurposes,
            goalsByLowerName = goalsByLowerName,
            initialCategory = preselectedCategoryForAdd,
            onDismiss = { isAddItemSheetOpen = false },
            onRequestNewGoal = {
                prefillGoalNameForCreate = null
                isCreateGoalDialogOpen = true
            },
            onSave = { category, title, quantity, unit, estimatedValue, currency, note, goalTargetAmount ->
                isAddItemSheetOpen = false
                val existingGoal = goalsByLowerName[category.trim().lowercase()]
                if (goalTargetAmount != null && goalTargetAmount > 0.0) {
                    if (existingGoal != null) {
                        if (existingGoal.targetAmount != goalTargetAmount || existingGoal.currency != currency) {
                            onUpdateGoal(existingGoal.id, existingGoal.name, goalTargetAmount, currency)
                        }
                    } else {
                        onCreateGoal(category, goalTargetAmount, currency)
                    }
                }
                onCreateItem(category, title, quantity, unit, estimatedValue, currency, note)
            }
        )
    }

    selectedItemForSheet?.let { activeItem ->
        FinanceItemDetailBottomSheet(
            item = activeItem,
            selectablePurposes = selectablePurposes,
            onDismiss = { selectedItemForSheet = null },
            onRequestNewGoal = {
                prefillGoalNameForCreate = null
                isCreateGoalDialogOpen = true
            },
            onAddToItem = { addedQty, newEstValue, note ->
                selectedItemForSheet = null
                onAddToItem(activeItem, addedQty, newEstValue, note)
            },
            onUpdateItem = { category, title, quantity, unit, estimatedValue, currency, note ->
                selectedItemForSheet = null
                onUpdateItem(activeItem.id, category, title, quantity, unit, estimatedValue, currency, note)
            },
            onDeleteItem = {
                selectedItemForSheet = null
                onDeleteItem(activeItem.id)
            }
        )
    }

    if (isCreateGoalDialogOpen) {
        FinanceGoalDialog(
            existingGoal = null,
            initialName = prefillGoalNameForCreate,
            onDismiss = {
                isCreateGoalDialogOpen = false
                prefillGoalNameForCreate = null
            },
            onSave = { name, targetAmount, currency ->
                isCreateGoalDialogOpen = false
                prefillGoalNameForCreate = null
                preselectedCategoryForAdd = name
                onCreateGoal(name, targetAmount, currency)
            },
            onDelete = null
        )
    }

    goalToEdit?.let { editingGoal ->
        FinanceGoalDialog(
            existingGoal = editingGoal,
            initialName = null,
            onDismiss = { goalToEdit = null },
            onSave = { name, targetAmount, currency ->
                goalToEdit = null
                onUpdateGoal(editingGoal.id, name, targetAmount, currency)
            },
            onDelete = {
                goalToEdit = null
                onDeleteGoal(editingGoal.id)
            }
        )
    }
}

private data class PurposeSection(
    val name: String,
    val goal: RoomFinanceGoalDto?,
    val items: List<RoomFinanceItemDto>
)

@Composable
private fun PurposeGroupCard(
    section: PurposeSection,
    memberProfiles: Map<Int, UserProfileResponse>,
    onEditGoalClick: () -> Unit,
    onQuickAddItemClick: () -> Unit,
    onItemClick: (RoomFinanceItemDto) -> Unit
) {
    val goal = section.goal
    val targetAmount = goal?.targetAmount?.takeIf { it > 0.0 }
    val targetCurrency = goal?.currency?.uppercase() ?: "TRY"

    val categoryTotals = remember(section.items) {
        section.items
            .groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
    }

    // Progress is calculated against items matching the goal's currency (or total if all items share one currency)
    val progressCurrent = remember(section.items, targetCurrency) {
        val matchingCurrencySum = section.items
            .filter { it.currency.uppercase() == targetCurrency }
            .sumOf { it.estimatedValue }
        if (matchingCurrencySum > 0.0 || section.items.isEmpty()) {
            matchingCurrencySum
        } else {
            section.items.sumOf { it.estimatedValue }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Purpose Header + Optional Goal Progress
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = section.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = onEditGoalClick,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = if (goal != null) Icons.Default.Edit else Icons.Default.Flag,
                                contentDescription = stringResource(Res.string.room_finance_edit_goal_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (targetAmount == null && categoryTotals.isNotEmpty()) {
                            Text(
                                text = categoryTotals.entries.joinToString(" · ") { (cur, sum) ->
                                    "~${formatCurrencyAmount(sum, cur)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            onClick = onQuickAddItemClick,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(26.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(Res.string.room_finance_add_item),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (targetAmount != null) {
                    val rawRatio = (progressCurrent / targetAmount).toFloat()
                    val clampedProgress = rawRatio.coerceIn(0f, 1f)
                    val percentInt = (rawRatio * 100f).roundToInt().coerceAtLeast(0)
                    val isReached = rawRatio >= 1f
                    val barColor = if (isReached) GoalReachedGreen else MaterialTheme.colorScheme.primary

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Flag,
                                contentDescription = null,
                                tint = barColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "~${formatCurrencyAmount(progressCurrent, targetCurrency)} / ${formatCurrencyAmount(targetAmount, targetCurrency)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "%$percentInt",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = barColor
                        )
                    }

                    LinearProgressIndicator(
                        progress = { clampedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
            }

            // Items list inside this purpose
            if (section.items.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onQuickAddItemClick)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(Res.string.room_finance_goal_empty_items_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                section.items.forEachIndexed { index, item ->
                    val updaterName = memberProfiles[item.updatedBy]?.name
                    FinanceItemRow(
                        item = item,
                        updaterName = updaterName,
                        onClick = { onItemClick(item) }
                    )
                    if (index < section.items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceItemRow(
    item: RoomFinanceItemDto,
    updaterName: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatQuantity(item.quantity)} ${item.unit}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val metaLine = listOfNotNull(
                item.note?.takeIf { it.isNotBlank() },
                updaterName
            ).joinToString(" · ")
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Text(
            text = "~${formatCurrencyAmount(item.estimatedValue, item.currency)}",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun RoomFinancePremiumGate(
    onUpgradeClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, premiumColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = premiumColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = premiumColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(Res.string.room_finance_pro_badge),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = premiumColor
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(premiumColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = premiumColor,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Text(
                    text = stringResource(Res.string.room_finance_premium_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(Res.string.room_finance_premium_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onUpgradeClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = premiumColor,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.room_finance_upgrade_cta),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun FinanceGoalDialog(
    existingGoal: RoomFinanceGoalDto?,
    initialName: String? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, targetAmount: Double?, currency: String) -> Unit,
    onDelete: (() -> Unit)?
) {
    val defaultInvestment = stringResource(Res.string.room_finance_category_investment)
    val defaultVacation = stringResource(Res.string.room_finance_category_vacation)
    val defaultSavings = stringResource(Res.string.room_finance_category_savings)
    val quickSuggestions = remember(defaultInvestment, defaultVacation, defaultSavings) {
        listOf(defaultInvestment, defaultVacation, defaultSavings)
    }

    var name by remember(existingGoal, initialName) { mutableStateOf(existingGoal?.name ?: initialName.orEmpty()) }
    var targetText by remember(existingGoal) {
        mutableStateOf(existingGoal?.targetAmount?.let { formatInputNumber(it) }.orEmpty())
    }
    var currency by remember(existingGoal) { mutableStateOf(existingGoal?.currency ?: "TRY") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val parsedTarget = if (targetText.isBlank()) null else parseDecimalInput(targetText)
    val targetIsValid = targetText.isBlank() || (parsedTarget != null && parsedTarget > 0.0)
    val isValid = name.isNotBlank() && targetIsValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (existingGoal == null) Res.string.room_finance_new_goal_title
                        else Res.string.room_finance_edit_goal_title
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (existingGoal != null && onDelete != null) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(Res.string.action_delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.room_finance_category_label)) },
                    placeholder = { Text(stringResource(Res.string.room_finance_category_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (existingGoal == null) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickSuggestions) { suggestion ->
                            FilterChip(
                                selected = name.equals(suggestion, ignoreCase = true),
                                onClick = { name = suggestion },
                                label = { Text(suggestion, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text(stringResource(Res.string.room_finance_goal_target_label)) },
                    placeholder = { Text(stringResource(Res.string.room_finance_goal_target_placeholder)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SupportedCurrencies.forEach { cur ->
                        FilterChip(
                            selected = currency == cur,
                            onClick = { currency = cur },
                            label = { Text("${currencySymbol(cur)} $cur", style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid) {
                        onSave(name.trim(), parsedTarget, currency)
                    }
                },
                enabled = isValid
            ) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        }
    )

    if (showDeleteConfirm && existingGoal != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(Res.string.room_finance_delete_goal_confirm_title)) },
            text = { Text(stringResource(Res.string.room_finance_delete_goal_confirm_desc, existingGoal.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFinanceItemBottomSheet(
    selectablePurposes: List<String>,
    goalsByLowerName: Map<String, RoomFinanceGoalDto>,
    initialCategory: String?,
    onDismiss: () -> Unit,
    onRequestNewGoal: () -> Unit,
    onSave: (
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?,
        goalTargetAmount: Double?
    ) -> Unit
) {
    val defaultUnit = stringResource(Res.string.room_finance_unit_pcs)
    val suggestedUnits = remember(defaultUnit) {
        listOf(defaultUnit, "$", "€", "gr", "TL").distinct()
    }

    var selectedCategory by remember(initialCategory, selectablePurposes) {
        mutableStateOf(
            initialCategory?.takeIf { it.isNotBlank() }
                ?: selectablePurposes.firstOrNull().orEmpty()
        )
    }

    // Auto-select newly created purpose if none was selected yet
    LaunchedEffect(selectablePurposes) {
        if (selectedCategory.isBlank() && selectablePurposes.isNotEmpty()) {
            selectedCategory = selectablePurposes.last()
        } else if (selectablePurposes.isNotEmpty() && selectablePurposes.none { it.equals(selectedCategory, ignoreCase = true) }) {
            selectedCategory = selectablePurposes.last()
        }
    }

    var goalTargetText by remember { mutableStateOf("") }
    LaunchedEffect(selectedCategory, goalsByLowerName) {
        val existing = goalsByLowerName[selectedCategory.trim().lowercase()]
        goalTargetText = existing?.targetAmount?.takeIf { it > 0.0 }?.let { formatInputNumber(it) }.orEmpty()
    }

    var title by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(defaultUnit) }
    var estimatedValueText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("TRY") }
    var note by remember { mutableStateOf("") }

    val parsedQty = parseDecimalInput(quantityText)
    val parsedEst = parseDecimalInput(estimatedValueText)
    val parsedGoalTarget = if (goalTargetText.isBlank()) null else parseDecimalInput(goalTargetText)
    val isGoalTargetValid = goalTargetText.isBlank() || (parsedGoalTarget != null && parsedGoalTarget > 0.0)
    val isValid = selectedCategory.isNotBlank() && title.isNotBlank() &&
        parsedQty != null && parsedQty >= 0.0 &&
        parsedEst != null && parsedEst >= 0.0 &&
        isGoalTargetValid

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(Res.string.room_finance_add_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close))
                }
            }

            FinanceFormFields(
                selectedCategory = selectedCategory,
                onCategorySelect = { selectedCategory = it },
                selectablePurposes = selectablePurposes,
                onRequestNewGoal = onRequestNewGoal,
                goalTargetText = goalTargetText,
                onGoalTargetChange = { goalTargetText = it },
                showGoalTargetField = true,
                title = title,
                onTitleChange = { title = it },
                quantityText = quantityText,
                onQuantityChange = { quantityText = it },
                unit = unit,
                onUnitChange = { unit = it },
                suggestedUnits = suggestedUnits,
                estimatedValueText = estimatedValueText,
                onEstimatedValueChange = { estimatedValueText = it },
                currency = currency,
                onCurrencyChange = { currency = it },
                note = note,
                onNoteChange = { note = it }
            )

            Button(
                onClick = {
                    if (isValid) {
                        onSave(
                            selectedCategory.trim(),
                            title.trim(),
                            parsedQty!!,
                            unit.trim().ifBlank { defaultUnit },
                            parsedEst!!,
                            currency,
                            note.trim().takeIf { it.isNotBlank() },
                            parsedGoalTarget
                        )
                    }
                },
                enabled = isValid,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text(
                    text = stringResource(Res.string.save),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceItemDetailBottomSheet(
    item: RoomFinanceItemDto,
    selectablePurposes: List<String>,
    onDismiss: () -> Unit,
    onRequestNewGoal: () -> Unit,
    onAddToItem: (addedQuantity: Double, newEstimatedValue: Double, note: String?) -> Unit,
    onUpdateItem: (
        category: String,
        title: String,
        quantity: Double,
        unit: String,
        estimatedValue: Double,
        currency: String,
        note: String?
    ) -> Unit,
    onDeleteItem: () -> Unit
) {
    val defaultUnit = stringResource(Res.string.room_finance_unit_pcs)
    val suggestedUnits = remember(defaultUnit) {
        listOf(defaultUnit, "$", "€", "gr", "TL").distinct()
    }

    // 0 = Add More (+), 1 = Edit
    var modeIndex by remember { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Mode 0 state (Add More)
    var addedQuantityText by remember { mutableStateOf("") }
    var updatedEstimatedText by remember { mutableStateOf(formatInputNumber(item.estimatedValue)) }
    var addNote by remember { mutableStateOf(item.note.orEmpty()) }

    // Mode 1 state (Edit)
    var selectedCategory by remember { mutableStateOf(item.category) }
    var title by remember { mutableStateOf(item.title) }
    var quantityText by remember { mutableStateOf(formatInputNumber(item.quantity)) }
    var unit by remember { mutableStateOf(item.unit) }
    var estimatedValueText by remember { mutableStateOf(formatInputNumber(item.estimatedValue)) }
    var currency by remember { mutableStateOf(item.currency) }
    var editNote by remember { mutableStateOf(item.note.orEmpty()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.category} · ${formatQuantity(item.quantity)} ${item.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Segmented Mode Toggle: Add More vs Edit
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = modeIndex == 0,
                    onClick = { modeIndex = 0 },
                    label = { Text(stringResource(Res.string.room_finance_mode_add_more)) },
                    leadingIcon = {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = modeIndex == 1,
                    onClick = { modeIndex = 1 },
                    label = { Text(stringResource(Res.string.room_finance_mode_edit)) },
                    leadingIcon = {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (modeIndex == 0) {
                val parsedAdded = parseDecimalInput(addedQuantityText) ?: 0.0
                val parsedNewEst = parseDecimalInput(updatedEstimatedText)
                val previewQty = (item.quantity + parsedAdded).coerceAtLeast(0.0)
                val canSubmitAdd = parsedNewEst != null && parsedNewEst >= 0.0 && (parsedAdded > 0.0 || parsedNewEst != item.estimatedValue)

                OutlinedTextField(
                    value = addedQuantityText,
                    onValueChange = { addedQuantityText = it },
                    label = { Text(stringResource(Res.string.room_finance_added_quantity_label, item.unit)) },
                    placeholder = { Text("0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (parsedAdded > 0.0) {
                    Text(
                        text = "${formatQuantity(item.quantity)} ${item.unit} → ${formatQuantity(previewQty)} ${item.unit}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = updatedEstimatedText,
                    onValueChange = { updatedEstimatedText = it },
                    label = { Text(stringResource(Res.string.room_finance_new_estimated_label, currencySymbol(item.currency))) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = addNote,
                    onValueChange = { addNote = it },
                    label = { Text(stringResource(Res.string.room_finance_note_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (canSubmitAdd) {
                            onAddToItem(
                                parsedAdded,
                                parsedNewEst!!,
                                addNote.trim().takeIf { it.isNotBlank() }
                            )
                        }
                    },
                    enabled = canSubmitAdd,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.room_finance_add_and_update_cta),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                val parsedQty = parseDecimalInput(quantityText)
                val parsedEst = parseDecimalInput(estimatedValueText)
                val isValid = selectedCategory.isNotBlank() && title.isNotBlank() &&
                    parsedQty != null && parsedQty >= 0.0 &&
                    parsedEst != null && parsedEst >= 0.0

                FinanceFormFields(
                    selectedCategory = selectedCategory,
                    onCategorySelect = { selectedCategory = it },
                    selectablePurposes = selectablePurposes,
                    onRequestNewGoal = onRequestNewGoal,
                    title = title,
                    onTitleChange = { title = it },
                    quantityText = quantityText,
                    onQuantityChange = { quantityText = it },
                    unit = unit,
                    onUnitChange = { unit = it },
                    suggestedUnits = suggestedUnits,
                    estimatedValueText = estimatedValueText,
                    onEstimatedValueChange = { estimatedValueText = it },
                    currency = currency,
                    onCurrencyChange = { currency = it },
                    note = editNote,
                    onNoteChange = { editNote = it }
                )

                Button(
                    onClick = {
                        if (isValid) {
                            onUpdateItem(
                                selectedCategory.trim(),
                                title.trim(),
                                parsedQty!!,
                                unit.trim().ifBlank { defaultUnit },
                                parsedEst!!,
                                currency,
                                editNote.trim().takeIf { it.isNotBlank() }
                            )
                        }
                    },
                    enabled = isValid,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.save),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(Res.string.room_finance_delete_confirm_title)) },
            text = { Text(stringResource(Res.string.room_finance_delete_confirm_desc, item.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteItem()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun FinanceFormFields(
    selectedCategory: String,
    onCategorySelect: (String) -> Unit,
    selectablePurposes: List<String>,
    onRequestNewGoal: () -> Unit,
    goalTargetText: String = "",
    onGoalTargetChange: (String) -> Unit = {},
    showGoalTargetField: Boolean = false,
    title: String,
    onTitleChange: (String) -> Unit,
    quantityText: String,
    onQuantityChange: (String) -> Unit,
    unit: String,
    onUnitChange: (String) -> Unit,
    suggestedUnits: List<String>,
    estimatedValueText: String,
    onEstimatedValueChange: (String) -> Unit,
    currency: String,
    onCurrencyChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Purpose selector (non-editable chips + "+" button to create a new purpose)
        Text(
            text = stringResource(Res.string.room_finance_category_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(selectablePurposes) { chip ->
                FilterChip(
                    selected = selectedCategory.equals(chip, ignoreCase = true),
                    onClick = { onCategorySelect(chip) },
                    label = { Text(chip, style = MaterialTheme.typography.labelMedium) }
                )
            }
            item(key = "add_new_purpose_chip") {
                FilterChip(
                    selected = false,
                    onClick = onRequestNewGoal,
                    label = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(Res.string.room_finance_add_goal),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }

        if (selectablePurposes.isEmpty()) {
            Text(
                text = stringResource(Res.string.room_finance_select_or_create_goal_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showGoalTargetField) {
            OutlinedTextField(
                value = goalTargetText,
                onValueChange = onGoalTargetChange,
                label = { Text(stringResource(Res.string.room_finance_goal_target_label)) },
                placeholder = { Text(stringResource(Res.string.room_finance_goal_target_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(Res.string.room_finance_title_label)) },
            placeholder = { Text(stringResource(Res.string.room_finance_title_placeholder)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = quantityText,
                onValueChange = onQuantityChange,
                label = { Text(stringResource(Res.string.room_finance_quantity_label)) },
                placeholder = { Text("36") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.2f)
            )
            OutlinedTextField(
                value = unit,
                onValueChange = onUnitChange,
                label = { Text(stringResource(Res.string.room_finance_unit_label)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(suggestedUnits) { chip ->
                FilterChip(
                    selected = unit == chip,
                    onClick = { onUnitChange(chip) },
                    label = { Text(chip, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        OutlinedTextField(
            value = estimatedValueText,
            onValueChange = onEstimatedValueChange,
            label = { Text(stringResource(Res.string.room_finance_estimated_value_label)) },
            placeholder = { Text("18500") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SupportedCurrencies.forEach { cur ->
                FilterChip(
                    selected = currency == cur,
                    onClick = { onCurrencyChange(cur) },
                    label = { Text("${currencySymbol(cur)} $cur", style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text(stringResource(Res.string.room_finance_note_label)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun parseDecimalInput(raw: String): Double? {
    val cleaned = raw.trim().replace(",", ".")
    if (cleaned.isEmpty()) return null
    return cleaned.toDoubleOrNull()
}

private fun formatInputNumber(value: Double): String {
    val rounded = value.roundToLong()
    return if (abs(value - rounded.toDouble()) < 0.0001) {
        rounded.toString()
    } else {
        value.toString()
    }
}

private fun formatQuantity(value: Double): String {
    val rounded = value.roundToLong()
    return if (abs(value - rounded.toDouble()) < 0.0001) {
        formatThousands(rounded)
    } else {
        val intPart = value.toLong()
        val fracPart = ((abs(value - intPart) * 100.0).roundToLong()).toString().padStart(2, '0').trimEnd('0')
        if (fracPart.isEmpty()) formatThousands(intPart) else "${formatThousands(intPart)},$fracPart"
    }
}

private fun formatCurrencyAmount(value: Double, currency: String): String {
    val symbol = currencySymbol(currency)
    val rounded = value.roundToLong()
    val formatted = if (abs(value - rounded.toDouble()) < 0.005) {
        formatThousands(rounded)
    } else {
        val intPart = value.toLong()
        val cents = ((abs(value - intPart) * 100.0).roundToLong()).toString().padStart(2, '0')
        "${formatThousands(intPart)},$cents"
    }
    return "$symbol $formatted"
}

private fun formatThousands(number: Long): String {
    val isNegative = number < 0
    val digits = abs(number).toString()
    val sb = StringBuilder()
    for (i in digits.indices) {
        if (i > 0 && (digits.length - i) % 3 == 0) {
            sb.append('.')
        }
        sb.append(digits[i])
    }
    return if (isNegative) "-$sb" else sb.toString()
}

private fun currencySymbol(currency: String): String = when (currency.uppercase()) {
    "TRY" -> "₺"
    "USD" -> "$"
    "EUR" -> "€"
    else -> currency.uppercase()
}
