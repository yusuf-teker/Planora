package com.yusufteker.planora.feature.home.presentation.plan_room_detail.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.yusufteker.planora.core.theme.premiumColor
import com.yusufteker.planora.core.ui.components.ImageCropDialog
import com.yusufteker.planora.core.ui.components.clearFocusOnTap
import com.yusufteker.planora.core.ui.components.getOptimizedCloudinaryUrl
import com.yusufteker.planora.core.ui.components.rememberAppImagePickerLauncher
import com.yusufteker.planora.shared.api.PERSONAL_FINANCE_ROOM_ID
import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.UserProfileResponse
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal val SupportedCurrencies = listOf("TRY", "USD", "EUR")
internal val GoalReachedGreen = Color(0xFF16A34A)

/**
 * Curated, high-contrast palette for tagging shared finance assets (e.g., Gold = Yellow, BIM = Red).
 */
internal val AssetColorPalette: List<Pair<String, Color>> = listOf(
    "#EAB308" to Color(0xFFEAB308), // Altın Sarı
    "#E53935" to Color(0xFFE53935), // Kırmızı
    "#2563EB" to Color(0xFF2563EB), // Mavi
    "#16A34A" to Color(0xFF16A34A), // Yeşil
    "#7C3AED" to Color(0xFF7C3AED), // Mor
    "#EA580C" to Color(0xFFEA580C), // Turuncu
    "#0891B2" to Color(0xFF0891B2), // Turkuaz
    "#DB2777" to Color(0xFFDB2777)  // Pembe
)

internal data class PurposeSection(
    val name: String,
    val goal: RoomFinanceGoalDto?,
    val items: List<RoomFinanceItemDto>,
    val roomId: String = PERSONAL_FINANCE_ROOM_ID,
    val roomName: String? = null
) {
    val sectionKey: String get() = "${roomId}::${name.trim().lowercase()}"
}

internal data class ColoredBarSegment(
    val fraction: Float,
    val color: Color
)

/**
 * Shared Room Finance / Savings tab content inside [PlanRoomDetailScreen].
 *
 * Displays a Premium paywall gate for free users. For Premium users, presents an inline
 * portfolio overview grouped by purpose/goal (with no separate detail screen). Each purpose
 * card renders a multi-colored stacked progress bar (relative to optional goal target or 100%
 * composition) and lists all assets sorted largest-first with per-asset color accents,
 * share percentages, and individual proportional progress bars.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomFinanceComponent(
    isPremium: Boolean,
    isLoading: Boolean,
    isEstimating: Boolean = false,
    uploadingGoalNames: Set<String> = emptySet(),
    goals: List<RoomFinanceGoalDto>,
    items: List<RoomFinanceItemDto>,
    memberProfiles: Map<Int, UserProfileResponse>,
    onUpgradeClick: () -> Unit,
    onEstimateValuesClick: () -> Unit = {},
    onCreateGoal: (name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?) -> Unit,
    onUpdateGoal: (goalId: String, name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?, removeImage: Boolean) -> Unit,
    onDeleteGoal: (goalId: String) -> Unit,
    onCreateItem: (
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
    onDeleteItem: (itemId: String) -> Unit
) {
    if (!isPremium) {
        RoomFinancePremiumGate(onUpgradeClick = onUpgradeClick)
        return
    }

    var isAddItemSheetOpen by remember { mutableStateOf(false) }
    var preselectedCategoryForAdd by remember { mutableStateOf<String?>(null) }
    var lockedCategoryForAdd by remember { mutableStateOf<String?>(null) }
    var selectedItemForSheet by remember { mutableStateOf<RoomFinanceItemDto?>(null) }
    var isCreateGoalDialogOpen by remember { mutableStateOf(false) }
    var prefillGoalNameForCreate by remember { mutableStateOf<String?>(null) }
    var goalToEdit by remember { mutableStateOf<RoomFinanceGoalDto?>(null) }
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }
    var openedPurposeKey by remember { mutableStateOf<String?>(null) }

    val defaultInvestment = stringResource(Res.string.room_finance_category_investment)
    val defaultVacation = stringResource(Res.string.room_finance_category_vacation)
    val defaultSavings = stringResource(Res.string.room_finance_category_savings)

    // Purposes shown in the list: room's saved goals + any categories from existing items
    val activePurposes = remember(goals, items) {
        val goalNames = goals.map { it.name.trim() }.filter { it.isNotBlank() }
        val itemCats = items.map { it.category.trim() }.filter { it.isNotBlank() }
        (goalNames + itemCats).distinctBy { it.lowercase() }
    }

    // Selectable chips inside Add/Edit Asset sheet: defaults + room's saved goals + item categories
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

    // Build ordered sections; items within each section are sorted largest-value first
    val sections = remember(goals, items, activePurposes) {
        activePurposes.map { purposeName ->
            val key = purposeName.lowercase()
            PurposeSection(
                name = purposeName,
                goal = goalsByLowerName[key],
                items = itemsByLowerCategory[key].orEmpty()
                    .sortedByDescending { it.estimatedValue }
            )
        }
    }

    val totalsByCurrency = remember(items) {
        items.groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
            .entries
            .sortedBy { SupportedCurrencies.indexOf(it.key).let { idx -> if (idx == -1) 99 else idx } }
    }

    val overallPortfolioSegments = remember(items) {
        val sorted = items.filter { it.estimatedValue > 0.0 }.sortedByDescending { it.estimatedValue }
        val sum = sorted.sumOf { it.estimatedValue }
        if (sum <= 0.0) emptyList()
        else sorted.mapIndexed { idx, item ->
            ColoredBarSegment(
                fraction = (item.estimatedValue / sum).toFloat().coerceIn(0f, 1f),
                color = resolveAssetColor(item.colorHex, item.title, idx)
            )
        }
    }

    val activeOpenedSection = remember(sections, openedPurposeKey) {
        openedPurposeKey?.let { key ->
            sections.firstOrNull { it.name.lowercase() == key }
        }
    }

    // If the opened purpose was deleted, return to overview list
    LaunchedEffect(openedPurposeKey, activeOpenedSection) {
        if (openedPurposeKey != null && activeOpenedSection == null) {
            openedPurposeKey = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = activeOpenedSection,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "finance_overview_detail_transition"
        ) { detailSection ->
            if (detailSection != null) {
                PurposeDetailView(
                    section = detailSection,
                    isUploadingPhoto = detailSection.name.lowercase() in uploadingGoalNames,
                    memberProfiles = memberProfiles,
                    onBackClick = { openedPurposeKey = null },
                    onEditGoalClick = {
                        if (detailSection.goal != null) {
                            goalToEdit = detailSection.goal
                        } else {
                            prefillGoalNameForCreate = detailSection.name
                            isCreateGoalDialogOpen = true
                        }
                    },
                    onGoalPhotoSelected = { croppedBytes ->
                        if (detailSection.goal != null) {
                            onUpdateGoal(
                                detailSection.goal.id,
                                detailSection.goal.name,
                                detailSection.goal.targetAmount,
                                detailSection.goal.currency,
                                croppedBytes,
                                false
                            )
                        } else {
                            onCreateGoal(detailSection.name, null, "TRY", croppedBytes)
                        }
                    },
                    onQuickAddItemClick = {
                        lockedCategoryForAdd = detailSection.name
                        preselectedCategoryForAdd = detailSection.name
                        isAddItemSheetOpen = true
                    },
                    onDeletePurposeClick = {
                        openedPurposeKey = null
                        if (detailSection.goal != null) {
                            onDeleteGoal(detailSection.goal.id)
                        } else {
                            detailSection.items.forEach { item ->
                                onDeleteItem(item.id)
                            }
                        }
                    },
                    onPhotoClick = { url -> previewPhotoUrl = url },
                    onItemClick = { item -> selectedItemForSheet = item }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Portfolio Summary Header Card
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
                                        if (items.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(
                                                    Res.string.room_finance_summary_counts,
                                                    sections.size,
                                                    items.size
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            lockedCategoryForAdd = null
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

                                // Overall multi-colored portfolio breakdown bar
                                if (overallPortfolioSegments.isNotEmpty()) {
                                    StackedColoredProgressBar(
                                        segments = overallPortfolioSegments,
                                        height = 8.dp
                                    )
                                }

                                // On-demand AI live market value calculation button (only runs when clicked)
                                if (items.isNotEmpty()) {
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

                                if (isLoading && sections.isEmpty()) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }

                    // 2. Empty State or Compact Purpose Summary Cards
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
                            item(key = "purpose_summary_${section.name.lowercase()}") {
                                CompactPurposeSummaryCard(
                                    section = section,
                                    isUploadingPhoto = section.name.lowercase() in uploadingGoalNames,
                                    onClick = { openedPurposeKey = section.name.lowercase() }
                                )
                            }
                        }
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
            lockedCategory = lockedCategoryForAdd,
            nextDefaultColorHex = AssetColorPalette[items.size % AssetColorPalette.size].first,
            onDismiss = {
                isAddItemSheetOpen = false
                lockedCategoryForAdd = null
            },
            onRequestNewGoal = {
                prefillGoalNameForCreate = null
                isCreateGoalDialogOpen = true
            },
            onSave = { category, title, quantity, unit, estimatedValue, currency, note, colorHex, goalTargetAmount, goalImageBytes ->
                isAddItemSheetOpen = false
                lockedCategoryForAdd = null
                val existingGoal = goalsByLowerName[category.trim().lowercase()]
                val needsGoalUpsert = (goalTargetAmount != null && goalTargetAmount > 0.0) || goalImageBytes != null
                if (needsGoalUpsert) {
                    if (existingGoal != null) {
                        val effectiveTarget = goalTargetAmount ?: existingGoal.targetAmount
                        if (existingGoal.targetAmount != effectiveTarget || existingGoal.currency != currency || goalImageBytes != null) {
                            onUpdateGoal(existingGoal.id, existingGoal.name, effectiveTarget, currency, goalImageBytes, false)
                        }
                    } else {
                        onCreateGoal(category, goalTargetAmount, currency, goalImageBytes)
                    }
                }
                onCreateItem(category, title, quantity, unit, estimatedValue, currency, note, colorHex)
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
            onUpdateItem = { category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                selectedItemForSheet = null
                onUpdateItem(activeItem.id, category, title, quantity, unit, estimatedValue, currency, note, colorHex)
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
            onSave = { name, targetAmount, currency, imageBytes, _ ->
                isCreateGoalDialogOpen = false
                prefillGoalNameForCreate = null
                preselectedCategoryForAdd = name
                onCreateGoal(name, targetAmount, currency, imageBytes)
            },
            onDelete = null
        )
    }

    goalToEdit?.let { editingGoal ->
        FinanceGoalDialog(
            existingGoal = editingGoal,
            initialName = null,
            onDismiss = { goalToEdit = null },
            onSave = { name, targetAmount, currency, imageBytes, removeImage ->
                val wasOpened = openedPurposeKey == editingGoal.name.lowercase()
                goalToEdit = null
                if (wasOpened) {
                    openedPurposeKey = name.trim().lowercase()
                }
                onUpdateGoal(editingGoal.id, name, targetAmount, currency, imageBytes, removeImage)
            },
            onDelete = {
                val wasOpened = openedPurposeKey == editingGoal.name.lowercase()
                goalToEdit = null
                if (wasOpened) {
                    openedPurposeKey = null
                }
                onDeleteGoal(editingGoal.id)
            }
        )
    }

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

/**
 * Multi-colored horizontal stacked progress bar.
 *
 * Renders each [ColoredBarSegment] sequentially with its exact proportional width against
 * the full track. If the sum of fractions is less than 1f (e.g. partial progress toward a goal),
 * the remainder shows the subtle background track.
 */
@Composable
internal fun StackedColoredProgressBar(
    segments: List<ColoredBarSegment>,
    height: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val totalFraction = segments.sumOf { it.fraction.toDouble() }.toFloat().coerceAtLeast(0f)
    val scale = if (totalFraction > 1f) 1f / totalFraction else 1f
    val remaining = (1f - (totalFraction * scale)).coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
    ) {
        segments.forEach { seg ->
            val w = (seg.fraction * scale).coerceAtLeast(0f)
            if (w > 0.002f) {
                Box(
                    modifier = Modifier
                        .weight(w)
                        .fillMaxHeight()
                        .background(seg.color)
                )
            }
        }
        if (remaining > 0.002f) {
            Spacer(modifier = Modifier.weight(remaining))
        }
    }
}

/**
 * Compact overview card for a finance purpose/goal in the main Finance list.
 *
 * Displays an optional square photo thumbnail on the left, purpose title & amount/percentage on
 * the top-right, and a multi-colored stacked progress bar underneath. Tapping opens [PurposeDetailView].
 */
@Composable
internal fun CompactPurposeSummaryCard(
    section: PurposeSection,
    isUploadingPhoto: Boolean = false,
    onClick: () -> Unit
) {
    val goal = section.goal
    val goalImg = goal?.imageUrl?.takeIf { it.isNotBlank() }
    val targetAmount = goal?.targetAmount?.takeIf { it > 0.0 }
    val targetCurrency = goal?.currency?.uppercase() ?: "TRY"

    val totalValueInSection = remember(section.items) {
        section.items.sumOf { it.estimatedValue }
    }

    val categoryTotals = remember(section.items) {
        section.items
            .groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
    }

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

    val stackedSegments = remember(section.items, targetAmount, totalValueInSection) {
        val denominator = when {
            targetAmount != null && targetAmount > 0.0 -> maxOf(targetAmount, totalValueInSection)
            totalValueInSection > 0.0 -> totalValueInSection
            else -> 0.0
        }
        if (denominator <= 0.0) {
            emptyList()
        } else {
            section.items.mapIndexedNotNull { idx, item ->
                if (item.estimatedValue <= 0.0) null
                else ColoredBarSegment(
                    fraction = (item.estimatedValue / denominator).toFloat().coerceIn(0f, 1f),
                    color = resolveAssetColor(item.colorHex, item.title, idx)
                )
            }
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Left square photo (if set or currently uploading)
            if (goalImg != null || isUploadingPhoto) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (goalImg != null) {
                        AsyncImage(
                            model = getOptimizedCloudinaryUrl(goalImg),
                            contentDescription = section.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isUploadingPhoto) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (goalImg != null) 0.45f else 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = if (goalImg != null) Color.White else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Right side: Title on top, progress bar & meta below
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = section.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!section.roomName.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Groups,
                                    contentDescription = section.roomName,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = section.roomName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (targetAmount != null) {
                        val rawRatio = (progressCurrent / targetAmount).toFloat()
                        val percentInt = (rawRatio * 100f).roundToInt().coerceAtLeast(0)
                        val accentColor = if (rawRatio >= 1f) GoalReachedGreen else MaterialTheme.colorScheme.primary
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accentColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "%$percentInt",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else if (categoryTotals.isNotEmpty()) {
                        Text(
                            text = categoryTotals.entries.joinToString(" · ") { (cur, sum) ->
                                formatCurrencyAmount(sum, cur)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                StackedColoredProgressBar(
                    segments = stackedSegments,
                    height = 8.dp
                )

                if (targetAmount != null) {
                    Text(
                        text = "${formatCurrencyAmount(progressCurrent, targetCurrency)} / ${formatCurrencyAmount(targetAmount, targetCurrency)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Detailed view for a single finance purpose/goal, opened when tapping a [CompactPurposeSummaryCard].
 *
 * Displays a back header, optional cover photo, stacked goal progress bar, the full sorted list of
 * assets with per-asset colored progress bars, and a clean bottom button to add another asset.
 */
@Composable
internal fun PurposeDetailView(
    section: PurposeSection,
    isUploadingPhoto: Boolean = false,
    memberProfiles: Map<Int, UserProfileResponse>,
    onBackClick: () -> Unit,
    onEditGoalClick: () -> Unit,
    onGoalPhotoSelected: (ByteArray) -> Unit,
    onQuickAddItemClick: () -> Unit,
    onDeletePurposeClick: () -> Unit,
    onPhotoClick: (String) -> Unit,
    onItemClick: (RoomFinanceItemDto) -> Unit
) {
    val goal = section.goal
    val goalImg = goal?.imageUrl?.takeIf { it.isNotBlank() }
    val targetAmount = goal?.targetAmount?.takeIf { it > 0.0 }
    val targetCurrency = goal?.currency?.uppercase() ?: "TRY"
    var showDeletePurposeConfirm by remember { mutableStateOf(false) }
    var pendingRawPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }

    val detailPhotoPicker = rememberAppImagePickerLauncher(
        onResult = { bytes ->
            if (bytes != null) pendingRawPhotoBytes = bytes
        }
    )

    val categoryTotals = remember(section.items) {
        section.items
            .groupBy { it.currency.uppercase() }
            .mapValues { (_, list) -> list.sumOf { it.estimatedValue } }
    }

    val totalValueInSection = remember(section.items) {
        section.items.sumOf { it.estimatedValue }
    }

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

    val stackedSegments = remember(section.items, targetAmount, totalValueInSection) {
        val denominator = when {
            targetAmount != null && targetAmount > 0.0 -> maxOf(targetAmount, totalValueInSection)
            totalValueInSection > 0.0 -> totalValueInSection
            else -> 0.0
        }
        if (denominator <= 0.0) {
            emptyList()
        } else {
            section.items.mapIndexedNotNull { idx, item ->
                if (item.estimatedValue <= 0.0) null
                else ColoredBarSegment(
                    fraction = (item.estimatedValue / denominator).toFloat().coerceIn(0f, 1f),
                    color = resolveAssetColor(item.colorHex, item.title, idx)
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Detail Header Row (Back + Title + Edit Goal)
        item(key = "purpose_detail_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.back)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = section.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!section.roomName.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Groups,
                                    contentDescription = section.roomName,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = section.roomName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEditGoalClick) {
                        Icon(
                            imageVector = if (goal != null) Icons.Default.Edit else Icons.Default.Flag,
                            contentDescription = stringResource(Res.string.room_finance_edit_goal_title),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showDeletePurposeConfirm = true }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(Res.string.action_delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // 2. Goal Summary Card (Photo + Target Progress + Multi-Color Stacked Bar)
        item(key = "purpose_detail_summary") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (goalImg != null || isUploadingPhoto) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(148.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (goalImg != null) {
                                AsyncImage(
                                    model = getOptimizedCloudinaryUrl(goalImg),
                                    contentDescription = section.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable(enabled = !isUploadingPhoto) { onPhotoClick(goalImg) }
                                )
                            }
                            if (isUploadingPhoto) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = if (goalImg != null) 0.45f else 0.08f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(30.dp),
                                        strokeWidth = 3.dp,
                                        color = if (goalImg != null) Color.White else MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                Surface(
                                    onClick = { detailPhotoPicker.launch() },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.CameraAlt,
                                            contentDescription = stringResource(Res.string.room_finance_goal_photo_change),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            onClick = { detailPhotoPicker.launch() },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(Res.string.room_finance_goal_photo_add),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (targetAmount != null) {
                        val rawRatio = (progressCurrent / targetAmount).toFloat()
                        val percentInt = (rawRatio * 100f).roundToInt().coerceAtLeast(0)
                        val isReached = rawRatio >= 1f
                        val accentColor = if (isReached) GoalReachedGreen else MaterialTheme.colorScheme.primary

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Flag,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${formatCurrencyAmount(progressCurrent, targetCurrency)} / ${formatCurrencyAmount(targetAmount, targetCurrency)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accentColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "%$percentInt",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    } else if (categoryTotals.isNotEmpty()) {
                        Text(
                            text = categoryTotals.entries.joinToString(" · ") { (cur, sum) ->
                                formatCurrencyAmount(sum, cur)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    StackedColoredProgressBar(
                        segments = stackedSegments,
                        height = 9.dp
                    )
                }
            }
        }

        // 3. Sorted Assets List with Per-Asset Colored Progress Bars
        item(key = "purpose_detail_assets") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (section.items.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onQuickAddItemClick)
                                .padding(horizontal = 14.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(Res.string.room_finance_goal_empty_items_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        section.items.forEachIndexed { index, item ->
                            val updaterName = memberProfiles[item.updatedBy]?.name
                            val assetColor = resolveAssetColor(item.colorHex, item.title, index)
                            val shareFraction = if (totalValueInSection > 0.0) {
                                (item.estimatedValue / totalValueInSection).toFloat().coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            val sharePercent = (shareFraction * 100f).roundToInt()

                            FinanceAssetProgressRow(
                                item = item,
                                assetColor = assetColor,
                                shareFraction = shareFraction,
                                sharePercent = sharePercent,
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

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onQuickAddItemClick)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(Res.string.room_finance_add_another_to_goal),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    pendingRawPhotoBytes?.let { rawBytes ->
        ImageCropDialog(
            imageBytes = rawBytes,
            isCircular = false,
            onImageCropped = { croppedBytes ->
                pendingRawPhotoBytes = null
                onGoalPhotoSelected(croppedBytes)
            },
            onDismiss = { pendingRawPhotoBytes = null }
        )
    }

    if (showDeletePurposeConfirm) {
        AlertDialog(
            onDismissRequest = { showDeletePurposeConfirm = false },
            title = { Text(stringResource(Res.string.room_finance_delete_goal_confirm_title)) },
            text = { Text(stringResource(Res.string.room_finance_delete_goal_confirm_desc, section.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeletePurposeConfirm = false
                        onDeletePurposeClick()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeletePurposeConfirm = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

/**
 * Single asset row inside a purpose card, displaying its chosen color dot, title, quantity,
 * estimated value, share percentage badge, and an individual proportional progress bar.
 */
@Composable
private fun FinanceAssetProgressRow(
    item: RoomFinanceItemDto,
    assetColor: Color,
    shareFraction: Float,
    sharePercent: Int,
    updaterName: String?,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(assetColor)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleParts = buildList {
                        add("${formatQuantity(item.quantity)} ${item.unit}")
                        item.note?.takeIf { it.isNotBlank() }?.let { add(it) }
                        updaterName?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                    Text(
                        text = subtitleParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = formatCurrencyAmount(item.estimatedValue, item.currency),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = assetColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "%$sharePercent",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = assetColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }
        }

        // Individual proportional progress bar reflecting this asset's share within its purpose
        LinearProgressIndicator(
            progress = { shareFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = assetColor,
            trackColor = assetColor.copy(alpha = 0.14f)
        )
    }
}

@Composable
internal fun RoomFinancePremiumGate(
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
internal fun FinanceGoalDialog(
    existingGoal: RoomFinanceGoalDto?,
    initialName: String? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?, removeImage: Boolean) -> Unit,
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

    var pendingRawImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var selectedCroppedImageBytes by remember(existingGoal) { mutableStateOf<ByteArray?>(null) }
    var removeExistingImage by remember(existingGoal) { mutableStateOf(false) }

    val imagePickerLauncher = rememberAppImagePickerLauncher(
        onResult = { bytes ->
            if (bytes != null) {
                pendingRawImageBytes = bytes
            }
        }
    )

    val hasVisibleImage = selectedCroppedImageBytes != null ||
        (!removeExistingImage && !existingGoal?.imageUrl.isNullOrBlank())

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
            Column(
                modifier = Modifier
                    .clearFocusOnTap()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Optional Goal Cover Photo Picker
                Surface(
                    onClick = { imagePickerLauncher.launch() },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (hasVisibleImage) 128.dp else 64.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        when {
                            selectedCroppedImageBytes != null -> {
                                AsyncImage(
                                    model = selectedCroppedImageBytes,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            !removeExistingImage && !existingGoal?.imageUrl.isNullOrBlank() -> {
                                AsyncImage(
                                    model = getOptimizedCloudinaryUrl(existingGoal!!.imageUrl!!),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CameraAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(Res.string.room_finance_goal_photo_add),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (hasVisibleImage) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = { imagePickerLauncher.launch() },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.CameraAlt,
                                            contentDescription = stringResource(Res.string.room_finance_goal_photo_change),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        selectedCroppedImageBytes = null
                                        removeExistingImage = true
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(Res.string.room_finance_goal_photo_remove),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.room_finance_category_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(Res.string.room_finance_category_placeholder),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (existingGoal == null && initialName.isNullOrBlank()) {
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
                    placeholder = {
                        Text(
                            text = stringResource(Res.string.room_finance_goal_target_placeholder),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    },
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
                        onSave(
                            name.trim(),
                            parsedTarget,
                            currency,
                            selectedCroppedImageBytes,
                            removeExistingImage
                        )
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

    pendingRawImageBytes?.let { rawBytes ->
        ImageCropDialog(
            imageBytes = rawBytes,
            isCircular = false,
            onImageCropped = { croppedBytes ->
                pendingRawImageBytes = null
                selectedCroppedImageBytes = croppedBytes
                removeExistingImage = false
            },
            onDismiss = { pendingRawImageBytes = null }
        )
    }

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
    lockedCategory: String? = null,
    nextDefaultColorHex: String,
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
        colorHex: String?,
        goalTargetAmount: Double?,
        goalImageBytes: ByteArray?
    ) -> Unit
) {
    val defaultUnit = stringResource(Res.string.room_finance_unit_pcs)
    val suggestedUnits = remember(defaultUnit) {
        listOf(defaultUnit, "gr", "$", "€", "TL").distinct()
    }

    var selectedCategory by remember(lockedCategory, initialCategory, selectablePurposes) {
        mutableStateOf(
            lockedCategory?.takeIf { it.isNotBlank() }
                ?: initialCategory?.takeIf { it.isNotBlank() }
                ?: selectablePurposes.firstOrNull().orEmpty()
        )
    }

    LaunchedEffect(selectablePurposes, lockedCategory) {
        if (lockedCategory != null) {
            selectedCategory = lockedCategory
        } else if (selectedCategory.isBlank() && selectablePurposes.isNotEmpty()) {
            selectedCategory = selectablePurposes.last()
        } else if (selectablePurposes.isNotEmpty() && selectablePurposes.none { it.equals(selectedCategory, ignoreCase = true) }) {
            selectedCategory = selectablePurposes.last()
        }
    }

    val existingGoalForSelected = goalsByLowerName[selectedCategory.trim().lowercase()]
    val shouldShowGoalTargetField = lockedCategory == null && existingGoalForSelected?.targetAmount == null
    val shouldShowGoalPhotoPicker = lockedCategory == null && existingGoalForSelected?.imageUrl.isNullOrBlank()

    var goalTargetText by remember(selectedCategory) { mutableStateOf("") }
    var pendingRawGoalPhoto by remember { mutableStateOf<ByteArray?>(null) }
    var selectedGoalPhotoBytes by remember(selectedCategory) { mutableStateOf<ByteArray?>(null) }

    val addSheetPhotoPicker = rememberAppImagePickerLauncher(
        onResult = { bytes ->
            if (bytes != null) pendingRawGoalPhoto = bytes
        }
    )

    var title by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(defaultUnit) }
    var estimatedValueText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("TRY") }
    var note by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(nextDefaultColorHex) }

    val parsedQty = parseDecimalInput(quantityText)
    val parsedEst = parseDecimalInput(estimatedValueText)
    val parsedGoalTarget = if (!shouldShowGoalTargetField || goalTargetText.isBlank()) null else parseDecimalInput(goalTargetText)
    val isGoalTargetValid = !shouldShowGoalTargetField || goalTargetText.isBlank() || (parsedGoalTarget != null && parsedGoalTarget > 0.0)
    val isValid = selectedCategory.isNotBlank() && title.isNotBlank() &&
        parsedQty != null && parsedQty >= 0.0 &&
        parsedEst != null && parsedEst >= 0.0 &&
        isGoalTargetValid

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.room_finance_add_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (!lockedCategory.isNullOrBlank()) {
                        Text(
                            text = lockedCategory,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FinanceFormFields(
                    selectedCategory = selectedCategory,
                    onCategorySelect = { selectedCategory = it },
                    selectablePurposes = selectablePurposes,
                    onRequestNewGoal = onRequestNewGoal,
                    showPurposeSelector = lockedCategory == null,
                    goalTargetText = goalTargetText,
                    onGoalTargetChange = { goalTargetText = it },
                    showGoalTargetField = shouldShowGoalTargetField,
                    selectedGoalPhotoBytes = selectedGoalPhotoBytes,
                    showGoalPhotoPicker = shouldShowGoalPhotoPicker,
                    onPickGoalPhotoClick = { addSheetPhotoPicker.launch() },
                    onClearGoalPhotoClick = { selectedGoalPhotoBytes = null },
                    selectedColorHex = selectedColorHex,
                    onColorSelect = { selectedColorHex = it },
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
            }

            Spacer(modifier = Modifier.height(14.dp))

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
                            selectedColorHex,
                            parsedGoalTarget,
                            selectedGoalPhotoBytes
                        )
                    }
                },
                enabled = isValid,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .height(50.dp)
            ) {
                Text(
                    text = stringResource(Res.string.save),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    pendingRawGoalPhoto?.let { rawBytes ->
        ImageCropDialog(
            imageBytes = rawBytes,
            isCircular = false,
            onImageCropped = { croppedBytes ->
                pendingRawGoalPhoto = null
                selectedGoalPhotoBytes = croppedBytes
            },
            onDismiss = { pendingRawGoalPhoto = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceItemDetailBottomSheet(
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
        note: String?,
        colorHex: String?
    ) -> Unit,
    onDeleteItem: () -> Unit
) {
    val defaultUnit = stringResource(Res.string.room_finance_unit_pcs)
    val suggestedUnits = remember(defaultUnit) {
        listOf(defaultUnit, "gr", "$", "€", "TL").distinct()
    }

    // 0 = Add More (+), 1 = Edit
    var modeIndex by remember { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Mode 0 state (Add More)
    var addedQuantityText by remember(item.id) { mutableStateOf("") }
    var updatedEstimatedText by remember(item.id) { mutableStateOf(formatInputNumber(item.estimatedValue)) }
    var addNote by remember(item.id) { mutableStateOf(item.note.orEmpty()) }

    // Mode 1 state (Edit)
    var selectedCategory by remember(item.id) { mutableStateOf(item.category) }
    var title by remember(item.id) { mutableStateOf(item.title) }
    var quantityText by remember(item.id) { mutableStateOf(formatInputNumber(item.quantity)) }
    var unit by remember(item.id) { mutableStateOf(item.unit) }
    var estimatedValueText by remember(item.id) { mutableStateOf(formatInputNumber(item.estimatedValue)) }
    var currency by remember(item.id) { mutableStateOf(item.currency) }
    var editNote by remember(item.id) { mutableStateOf(item.note.orEmpty()) }
    var selectedColorHex by remember(item.id) {
        mutableStateOf(item.colorHex ?: resolveAssetColorHex(item.title))
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(resolveAssetColor(selectedColorHex, item.title, 0))
                    )
                    Column {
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
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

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

            Spacer(modifier = Modifier.height(12.dp))

            if (modeIndex == 0) {
                val parsedAdded = parseDecimalInput(addedQuantityText) ?: 0.0
                val parsedNewEst = parseDecimalInput(updatedEstimatedText)
                val previewQty = (item.quantity + parsedAdded).coerceAtLeast(0.0)
                val canSubmitAdd = parsedNewEst != null && parsedNewEst >= 0.0 &&
                    (parsedAdded > 0.0 || parsedNewEst != item.estimatedValue)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = addedQuantityText,
                        onValueChange = { addedQuantityText = it },
                        label = { Text(stringResource(Res.string.room_finance_added_quantity_label, item.unit)) },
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
                }

                Spacer(modifier = Modifier.height(14.dp))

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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .height(50.dp)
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FinanceFormFields(
                        selectedCategory = selectedCategory,
                        onCategorySelect = { selectedCategory = it },
                        selectablePurposes = selectablePurposes,
                        onRequestNewGoal = onRequestNewGoal,
                        selectedColorHex = selectedColorHex,
                        onColorSelect = { selectedColorHex = it },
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
                }

                Spacer(modifier = Modifier.height(14.dp))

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
                                editNote.trim().takeIf { it.isNotBlank() },
                                selectedColorHex
                            )
                        }
                    },
                    enabled = isValid,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .height(50.dp)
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
internal fun FinanceFormFields(
    selectedCategory: String,
    onCategorySelect: (String) -> Unit,
    selectablePurposes: List<String>,
    onRequestNewGoal: () -> Unit,
    showPurposeSelector: Boolean = true,
    goalTargetText: String = "",
    onGoalTargetChange: (String) -> Unit = {},
    showGoalTargetField: Boolean = false,
    selectedGoalPhotoBytes: ByteArray? = null,
    showGoalPhotoPicker: Boolean = false,
    onPickGoalPhotoClick: () -> Unit = {},
    onClearGoalPhotoClick: () -> Unit = {},
    selectedColorHex: String,
    onColorSelect: (String) -> Unit,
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
        // Purpose selector (non-editable chips + "+" chip)
        if (showPurposeSelector) {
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
        }

        if (showGoalTargetField) {
            OutlinedTextField(
                value = goalTargetText,
                onValueChange = onGoalTargetChange,
                label = { Text(stringResource(Res.string.room_finance_goal_target_label)) },
                placeholder = {
                    Text(
                        text = stringResource(Res.string.room_finance_goal_target_placeholder),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
                },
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

        if (showGoalPhotoPicker) {
            Surface(
                onClick = onPickGoalPhotoClick,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (selectedGoalPhotoBytes != null) 112.dp else 52.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (selectedGoalPhotoBytes != null) {
                        AsyncImage(
                            model = selectedGoalPhotoBytes,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            onClick = onClearGoalPhotoClick,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(Res.string.room_finance_goal_photo_remove),
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(Res.string.room_finance_goal_photo_add),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Asset Color Picker Swatches
        Text(
            text = stringResource(Res.string.room_finance_color_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(AssetColorPalette) { (hex, color) ->
                val isSelected = selectedColorHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .then(
                            if (isSelected) {
                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onColorSelect(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(Res.string.room_finance_title_label)) },
            placeholder = {
                Text(
                    text = stringResource(Res.string.room_finance_title_placeholder),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                )
            },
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

internal fun resolveAssetColor(colorHex: String?, title: String, fallbackIndex: Int = 0): Color {
    val parsed = parseHexColorOrNull(colorHex)
    if (parsed != null) return parsed
    val idx = abs(title.hashCode()) % AssetColorPalette.size
    return AssetColorPalette[idx].second
}

private fun resolveAssetColorHex(title: String): String {
    val idx = abs(title.hashCode()) % AssetColorPalette.size
    return AssetColorPalette[idx].first
}

private fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return null
    return when (clean.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> null
    }
}

internal fun parseDecimalInput(raw: String): Double? {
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

internal fun formatCurrencyAmount(value: Double, currency: String): String {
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
