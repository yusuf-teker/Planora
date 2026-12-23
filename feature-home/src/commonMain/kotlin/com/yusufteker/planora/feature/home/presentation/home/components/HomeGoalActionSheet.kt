package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.ui.components.ImageCropDialog
import com.yusufteker.planora.core.ui.components.clearFocusOnTap
import com.yusufteker.planora.core.ui.components.rememberAppImagePickerLauncher
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.AssetColorPalette
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.FinanceFormFields
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.SupportedCurrencies
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.components.parseDecimalInput
import com.yusufteker.planora.shared.api.PERSONAL_FINANCE_ROOM_ID
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.RoomFinanceGoalDto
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import com.yusufteker.planora.shared.api.isPersonalFinanceRoom
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.action_close
import planora.core.generated.resources.goals_action_add_to_goal
import planora.core.generated.resources.goals_action_create_goal_cta
import planora.core.generated.resources.goals_action_new_goal
import planora.core.generated.resources.goals_action_scope_label
import planora.core.generated.resources.goals_action_select_goal_label
import planora.core.generated.resources.goals_action_sheet_title
import planora.core.generated.resources.goals_filter_personal
import planora.core.generated.resources.room_finance_category_label
import planora.core.generated.resources.room_finance_category_placeholder
import planora.core.generated.resources.room_finance_goal_photo_add
import planora.core.generated.resources.room_finance_goal_photo_change
import planora.core.generated.resources.room_finance_goal_target_label
import planora.core.generated.resources.room_finance_goal_target_placeholder
import planora.core.generated.resources.room_finance_unit_pcs

private enum class GoalActionMode {
    ADD_TO_GOAL,
    NEW_GOAL
}

private data class SelectableGoalOption(
    val roomId: String,
    val name: String,
    val roomName: String?,
    val currency: String
) {
    val key: String get() = "${roomId}::${name.trim().lowercase()}"
}

/**
 * Unified Home screen Goal Action Bottom Sheet triggered from the 4th Home FAB option
 * or from within [HomeGoalsSection].
 *
 * Offers a clean 2-tab segmented switch at the top:
 * - **Add to Goal**: Pick any existing Personal or Shared Room goal (with room icon badge
 *   for room goals) and add an asset/contribution directly to it.
 * - **New Goal**: Choose scope (`Personal` or any joined Plan Room), enter goal name,
 *   optional target amount, currency, and optional cover photo.
 *
 * When [lockedTargetRoomId] and [lockedTargetGoalName] are provided, opens directly in
 * Add-to-Goal mode locked to that specific goal.
 *
 * @param goals All existing personal and shared room goals.
 * @param items All existing personal and shared room finance items.
 * @param planRooms Joined Plan Rooms for scope selection and room badges.
 * @param lockedTargetRoomId Optional locked roomId when adding directly from a goal's detail view.
 * @param lockedTargetGoalName Optional locked goal name when adding directly from a goal's detail view.
 * @param onDismiss Dismiss callback.
 * @param onCreateGoal Callback when creating a new goal.
 * @param onCreateItem Callback when adding an asset/saving to a goal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGoalActionSheet(
    goals: List<RoomFinanceGoalDto>,
    items: List<RoomFinanceItemDto>,
    planRooms: Map<String, PlanRoomDto>,
    lockedTargetRoomId: String? = null,
    lockedTargetGoalName: String? = null,
    onDismiss: () -> Unit,
    onCreateGoal: (roomId: String, name: String, targetAmount: Double?, currency: String, imageBytes: ByteArray?) -> Unit,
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
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLockedTarget = !lockedTargetRoomId.isNullOrBlank() && !lockedTargetGoalName.isNullOrBlank()

    // Collect all existing selectable goals (personal + rooms)
    val selectableGoals = remember(goals, items, planRooms) {
        val fromGoals = goals.filter { it.name.isNotBlank() }.map { g ->
            SelectableGoalOption(
                roomId = g.roomId,
                name = g.name.trim(),
                roomName = if (g.roomId.isPersonalFinanceRoom()) null else planRooms[g.roomId]?.name,
                currency = g.currency
            )
        }
        val fromItems = items.filter { it.category.isNotBlank() }.map { it ->
            SelectableGoalOption(
                roomId = it.roomId,
                name = it.category.trim(),
                roomName = if (it.roomId.isPersonalFinanceRoom()) null else planRooms[it.roomId]?.name,
                currency = it.currency
            )
        }
        (fromGoals + fromItems).distinctBy { it.key }
    }

    var mode by remember {
        mutableStateOf(
            if (isLockedTarget || selectableGoals.isNotEmpty()) GoalActionMode.ADD_TO_GOAL
            else GoalActionMode.NEW_GOAL
        )
    }

    // --- Add-to-Goal state ---
    var selectedGoalKey by remember(selectableGoals, lockedTargetRoomId, lockedTargetGoalName) {
        mutableStateOf(
            if (isLockedTarget) {
                "${lockedTargetRoomId}::${lockedTargetGoalName!!.trim().lowercase()}"
            } else {
                selectableGoals.firstOrNull()?.key ?: ""
            }
        )
    }
    val selectedGoalOption = remember(selectableGoals, selectedGoalKey, lockedTargetRoomId, lockedTargetGoalName) {
        selectableGoals.firstOrNull { it.key == selectedGoalKey }
            ?: if (isLockedTarget) {
                SelectableGoalOption(
                    roomId = lockedTargetRoomId!!,
                    name = lockedTargetGoalName!!.trim(),
                    roomName = if (lockedTargetRoomId.isPersonalFinanceRoom()) null else planRooms[lockedTargetRoomId]?.name,
                    currency = "TRY"
                )
            } else null
    }

    val defaultUnit = stringResource(Res.string.room_finance_unit_pcs)
    var title by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(defaultUnit) }
    var estimatedValueText by remember { mutableStateOf("") }
    var itemCurrency by remember(selectedGoalOption) { mutableStateOf(selectedGoalOption?.currency ?: "TRY") }
    var note by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(AssetColorPalette[items.size % AssetColorPalette.size].first) }
    val suggestedUnits = remember(defaultUnit) { listOf(defaultUnit, "gram", "lot", "USD", "EUR", "TRY") }

    // --- New-Goal state ---
    var selectedScopeRoomId by remember { mutableStateOf(PERSONAL_FINANCE_ROOM_ID) }
    var newGoalName by remember { mutableStateOf("") }
    var newGoalTargetText by remember { mutableStateOf("") }
    var newGoalCurrency by remember { mutableStateOf("TRY") }
    var newGoalPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingCropBytes by remember { mutableStateOf<ByteArray?>(null) }

    val photoPicker = rememberAppImagePickerLauncher(
        onResult = { bytes ->
            if (bytes != null) pendingCropBytes = bytes
        }
    )

    val sortedRooms = remember(planRooms) {
        planRooms.values.sortedBy { it.name.lowercase() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (isLockedTarget) {
                            lockedTargetGoalName!!
                        } else {
                            stringResource(Res.string.goals_action_sheet_title)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(Res.string.action_close)
                    )
                }
            }

            // 2-Tab Mode Toggle (hidden when locked to a specific goal)
            if (!isLockedTarget) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        GoalModeSegmentButton(
                            text = stringResource(Res.string.goals_action_add_to_goal),
                            selected = mode == GoalActionMode.ADD_TO_GOAL,
                            enabled = selectableGoals.isNotEmpty(),
                            onClick = { mode = GoalActionMode.ADD_TO_GOAL },
                            modifier = Modifier.weight(1f)
                        )
                        GoalModeSegmentButton(
                            text = stringResource(Res.string.goals_action_new_goal),
                            selected = mode == GoalActionMode.NEW_GOAL,
                            enabled = true,
                            onClick = { mode = GoalActionMode.NEW_GOAL },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            when (mode) {
                GoalActionMode.ADD_TO_GOAL -> {
                    // Goal selector chips (Personal + Room goals with room icon)
                    if (!isLockedTarget) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(Res.string.goals_action_select_goal_label),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(selectableGoals, key = { it.key }) { option ->
                                    val isSelected = option.key == selectedGoalKey
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedGoalKey = option.key
                                            itemCurrency = option.currency
                                        },
                                        leadingIcon = if (!option.roomName.isNullOrBlank()) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Default.Groups,
                                                    contentDescription = option.roomName,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        label = {
                                            val labelText = if (!option.roomName.isNullOrBlank()) {
                                                "${option.name} · ${option.roomName}"
                                            } else {
                                                option.name
                                            }
                                            Text(
                                                text = labelText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    FinanceFormFields(
                        selectedCategory = selectedGoalOption?.name ?: "",
                        onCategorySelect = {},
                        selectablePurposes = emptyList(),
                        onRequestNewGoal = { mode = GoalActionMode.NEW_GOAL },
                        showPurposeSelector = false,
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
                        currency = itemCurrency,
                        onCurrencyChange = { itemCurrency = it },
                        note = note,
                        onNoteChange = { note = it }
                    )

                    val parsedQty = parseDecimalInput(quantityText) ?: 1.0
                    val parsedValue = parseDecimalInput(estimatedValueText)
                    val canSaveItem = selectedGoalOption != null &&
                        title.trim().isNotBlank() &&
                        parsedQty >= 0.0 &&
                        parsedValue != null &&
                        parsedValue >= 0.0

                    Button(
                        onClick = {
                            val target = selectedGoalOption ?: return@Button
                            onCreateItem(
                                target.roomId,
                                target.name,
                                title.trim(),
                                parsedQty,
                                unit.trim().ifBlank { defaultUnit },
                                parsedValue!!,
                                itemCurrency,
                                note.trim().takeIf { it.isNotBlank() },
                                selectedColorHex
                            )
                        },
                        enabled = canSaveItem,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.goals_action_add_to_goal),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                GoalActionMode.NEW_GOAL -> {
                    // Scope selector: Personal vs Joined Plan Rooms
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.goals_action_scope_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "scope_personal") {
                                FilterChip(
                                    selected = selectedScopeRoomId == PERSONAL_FINANCE_ROOM_ID,
                                    onClick = { selectedScopeRoomId = PERSONAL_FINANCE_ROOM_ID },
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
                            items(sortedRooms, key = { it.id }) { room ->
                                FilterChip(
                                    selected = selectedScopeRoomId == room.id,
                                    onClick = { selectedScopeRoomId = room.id },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Groups,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = room.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Goal Name
                    OutlinedTextField(
                        value = newGoalName,
                        onValueChange = { newGoalName = it },
                        label = { Text(stringResource(Res.string.room_finance_category_label)) },
                        placeholder = { Text(stringResource(Res.string.room_finance_category_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Optional Target Amount
                    OutlinedTextField(
                        value = newGoalTargetText,
                        onValueChange = { newGoalTargetText = it },
                        label = { Text(stringResource(Res.string.room_finance_goal_target_label)) },
                        placeholder = { Text(stringResource(Res.string.room_finance_goal_target_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Currency chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SupportedCurrencies.forEach { cur ->
                            FilterChip(
                                selected = newGoalCurrency == cur,
                                onClick = { newGoalCurrency = cur },
                                label = { Text(cur) }
                            )
                        }
                    }

                    // Optional Cover Photo Picker
                    OutlinedButton(
                        onClick = { photoPicker.launch() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (newGoalPhotoBytes != null) Icons.Default.Check else Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (newGoalPhotoBytes != null) {
                                stringResource(Res.string.room_finance_goal_photo_change)
                            } else {
                                stringResource(Res.string.room_finance_goal_photo_add)
                            }
                        )
                    }

                    val parsedTarget = newGoalTargetText.trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { parseDecimalInput(it) }
                    val isTargetValid = newGoalTargetText.isBlank() || (parsedTarget != null && parsedTarget > 0.0)
                    val canSaveGoal = newGoalName.trim().isNotBlank() && isTargetValid

                    Button(
                        onClick = {
                            onCreateGoal(
                                selectedScopeRoomId,
                                newGoalName.trim(),
                                parsedTarget,
                                newGoalCurrency,
                                newGoalPhotoBytes
                            )
                        },
                        enabled = canSaveGoal,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Flag,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.goals_action_create_goal_cta),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    pendingCropBytes?.let { rawBytes ->
        ImageCropDialog(
            imageBytes = rawBytes,
            onDismiss = { pendingCropBytes = null },
            onImageCropped = { croppedBytes ->
                pendingCropBytes = null
                newGoalPhotoBytes = croppedBytes
            }
        )
    }
}

@Composable
private fun GoalModeSegmentButton(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        border = if (selected) null else BorderStroke(0.dp, MaterialTheme.colorScheme.surface.copy(alpha = 0f)),
        modifier = modifier.height(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
