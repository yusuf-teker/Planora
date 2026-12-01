package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.utils.QuickPresetAnalyzer
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.presentation.components.WheelTimePicker
import com.yusufteker.planora.shared.api.PlanRoomDto
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.cancel
import planora.core.generated.resources.quick_add_apply_time
import planora.core.generated.resources.quick_add_custom_time
import planora.core.generated.resources.quick_add_delete_preset
import planora.core.generated.resources.quick_add_empty_desc
import planora.core.generated.resources.quick_add_empty_title
import planora.core.generated.resources.quick_add_end_time
import planora.core.generated.resources.quick_add_just_me
import planora.core.generated.resources.quick_add_manage_title
import planora.core.generated.resources.quick_add_new_preset
import planora.core.generated.resources.quick_add_pin_action
import planora.core.generated.resources.quick_add_preset_color_label
import planora.core.generated.resources.quick_add_preset_default_room_label
import planora.core.generated.resources.quick_add_preset_icon_label
import planora.core.generated.resources.quick_add_preset_slots_label
import planora.core.generated.resources.quick_add_preset_title_hint
import planora.core.generated.resources.quick_add_preset_title_label
import planora.core.generated.resources.quick_add_save_preset
import planora.core.generated.resources.quick_add_start_time
import planora.core.generated.resources.quick_add_starter_fitness
import planora.core.generated.resources.quick_add_starter_meeting
import planora.core.generated.resources.quick_add_starter_pilates
import planora.core.generated.resources.quick_add_starter_tennis
import planora.core.generated.resources.quick_add_starter_title
import planora.core.generated.resources.quick_add_suggestions_desc
import planora.core.generated.resources.quick_add_suggestions_title

/**
 * Modal Bottom Sheet for managing Quick Event Presets, pinning 90-day automatic suggestions,
 * and creating/editing templates with custom favorite time ranges (no duration picker).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManageQuickPresetsSheet(
    savedPresets: List<QuickEventPreset>,
    suggestedPresets: List<QuickEventPreset>,
    initialEditingPreset: QuickEventPreset?,
    planRooms: List<PlanRoomDto>,
    onSavePreset: (QuickEventPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onPinSuggested: (QuickEventPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isEditingMode by remember(initialEditingPreset) {
        mutableStateOf(initialEditingPreset != null)
    }
    var editingPreset by remember(initialEditingPreset) {
        mutableStateOf(initialEditingPreset)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isEditingMode) {
                PresetEditorContent(
                    preset = editingPreset,
                    planRooms = planRooms,
                    onCancel = {
                        isEditingMode = false
                        editingPreset = null
                    },
                    onSave = { saved ->
                        onSavePreset(saved)
                        isEditingMode = false
                        editingPreset = null
                    },
                    onDelete = editingPreset?.takeIf { it.id.isNotBlank() && !it.isSuggested }?.let { target ->
                        {
                            onDeletePreset(target.id)
                            isEditingMode = false
                            editingPreset = null
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.quick_add_manage_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            editingPreset = QuickEventPreset(
                                id = "",
                                title = "",
                                iconKey = "event",
                                color = QuickPresetVisuals.colorHexOptions.first(),
                                timeSlots = TimeSlotRange.DEFAULT_SLOTS
                            )
                            isEditingMode = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.quick_add_new_preset),
                            maxLines = 1
                        )
                    }
                }

                // Saved templates
                if (savedPresets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedPresets.forEach { preset ->
                            val accent = QuickPresetVisuals.accentColorOrDefault(preset.color)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            editingPreset = preset
                                            isEditingMode = true
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = accent.copy(alpha = 0.15f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = QuickPresetVisuals.iconForKey(preset.iconKey),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = preset.timeSlots.joinToString("  •  ") { it.toCompactString() },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        editingPreset = preset
                                        isEditingMode = true
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onDeletePreset(preset.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(Res.string.quick_add_delete_preset),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (suggestedPresets.isEmpty()) {
                    // Rule 4.3 Empty state + starter suggestions
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(Res.string.quick_add_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(Res.string.quick_add_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(Res.string.quick_add_starter_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val starters = listOf(
                                Triple(stringResource(Res.string.quick_add_starter_tennis), "sports_tennis", "#10B981"),
                                Triple(stringResource(Res.string.quick_add_starter_pilates), "self_improvement", "#EC4899"),
                                Triple(stringResource(Res.string.quick_add_starter_fitness), "fitness_center", "#4F46E5"),
                                Triple(stringResource(Res.string.quick_add_starter_meeting), "groups", "#F59E0B")
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                starters.forEach { (title, iconKey, color) ->
                                    OutlinedButton(
                                        onClick = {
                                            onSavePreset(
                                                QuickEventPreset(
                                                    id = "",
                                                    title = title,
                                                    iconKey = iconKey,
                                                    color = color,
                                                    timeSlots = TimeSlotRange.DEFAULT_SLOTS
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = QuickPresetVisuals.iconForKey(iconKey),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(title)
                                    }
                                }
                            }
                        }
                    }
                }

                // 90-day offline auto-suggestions
                if (suggestedPresets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(Res.string.quick_add_suggestions_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = stringResource(Res.string.quick_add_suggestions_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        suggestedPresets.forEach { suggestion ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = QuickPresetVisuals.iconForKey(suggestion.iconKey),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = suggestion.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = suggestion.timeSlots.joinToString("  •  ") { it.toCompactString() },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { onPinSuggested(suggestion) }) {
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(Res.string.quick_add_pin_action))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetEditorContent(
    preset: QuickEventPreset?,
    planRooms: List<PlanRoomDto>,
    onCancel: () -> Unit,
    onSave: (QuickEventPreset) -> Unit,
    onDelete: (() -> Unit)?
) {
    var title by remember(preset) { mutableStateOf(preset?.title.orEmpty()) }
    var iconKey by remember(preset) { mutableStateOf(preset?.iconKey ?: "event") }
    var selectedColor by remember(preset) {
        mutableStateOf(preset?.color ?: QuickPresetVisuals.colorHexOptions.first())
    }
    var slots by remember(preset) {
        mutableStateOf(preset?.timeSlots?.ifEmpty { TimeSlotRange.DEFAULT_SLOTS } ?: TimeSlotRange.DEFAULT_SLOTS)
    }
    var defaultRoomId by remember(preset) { mutableStateOf(preset?.defaultRoomId) }

    var showSlotAdder by remember { mutableStateOf(false) }
    var newStartHour by remember { mutableStateOf(19) }
    var newStartMinute by remember { mutableStateOf(0) }
    var newEndHour by remember { mutableStateOf(20) }
    var newEndMinute by remember { mutableStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = stringResource(Res.string.quick_add_manage_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                if (preset == null || preset.id.isBlank()) {
                    iconKey = QuickPresetAnalyzer.inferIconKey(it)
                }
            },
            label = { Text(stringResource(Res.string.quick_add_preset_title_label)) },
            placeholder = { Text(stringResource(Res.string.quick_add_preset_title_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )

        // Icon Picker
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(Res.string.quick_add_preset_icon_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickPresetVisuals.iconOptions.forEach { (key, icon) ->
                    val isSelected = iconKey == key
                    val accent = QuickPresetVisuals.accentColorOrDefault(selectedColor)
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { iconKey = key },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(9.dp)
                        )
                    }
                }
            }
        }

        // Color Picker
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(Res.string.quick_add_preset_color_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickPresetVisuals.colorHexOptions.forEach { hex ->
                    val c = QuickPresetVisuals.accentColorOrDefault(hex)
                    val isSelected = selectedColor.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(c)
                            .then(
                                if (isSelected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                else Modifier
                            )
                            .clickable { selectedColor = hex }
                    )
                }
            }
        }

        // Favorite Time Ranges
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(Res.string.quick_add_preset_slots_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                slots.forEach { slot ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = slot.toDisplayString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (slots.size > 1) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { slots = slots - slot },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showSlotAdder = !showSlotAdder },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(Res.string.quick_add_custom_time),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (showSlotAdder) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(Res.string.quick_add_start_time),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                WheelTimePicker(
                                    initialHour = newStartHour,
                                    initialMinute = newStartMinute,
                                    onTimeSelected = { h, m ->
                                        newStartHour = h
                                        newStartMinute = m
                                    }
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(Res.string.quick_add_end_time),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                WheelTimePicker(
                                    initialHour = newEndHour,
                                    initialMinute = newEndMinute,
                                    onTimeSelected = { h, m ->
                                        newEndHour = h
                                        newEndMinute = m
                                    }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { showSlotAdder = false }) {
                                Text(stringResource(Res.string.cancel))
                            }
                            Button(
                                onClick = {
                                    val candidate = TimeSlotRange(newStartHour, newStartMinute, newEndHour, newEndMinute)
                                    if (candidate !in slots) {
                                        slots = slots + candidate
                                    }
                                    showSlotAdder = false
                                }
                            ) {
                                Text(stringResource(Res.string.quick_add_apply_time))
                            }
                        }
                    }
                }
            }
        }

        // Default Room
        if (planRooms.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(Res.string.quick_add_preset_default_room_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val accent = QuickPresetVisuals.accentColorOrDefault(selectedColor)
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { defaultRoomId = null },
                        shape = RoundedCornerShape(12.dp),
                        color = if (defaultRoomId == null) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = if (defaultRoomId == null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(Res.string.quick_add_just_me),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (defaultRoomId == null) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    planRooms.forEach { room ->
                        val selected = defaultRoomId == room.id
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { defaultRoomId = room.id },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Groups,
                                    contentDescription = null,
                                    tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = room.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text(
                        text = stringResource(Res.string.quick_add_delete_preset),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) {
                Text(stringResource(Res.string.cancel))
            }
            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isNotBlank()) {
                        onSave(
                            QuickEventPreset(
                                id = preset?.id?.takeIf { !preset.isSuggested } ?: "",
                                title = trimmed,
                                iconKey = iconKey,
                                color = selectedColor,
                                timeSlots = slots.ifEmpty { TimeSlotRange.DEFAULT_SLOTS },
                                defaultRoomId = defaultRoomId,
                                defaultParticipants = preset?.defaultParticipants ?: emptyMap(),
                                usageCount = preset?.usageCount ?: 0,
                                lastUsedAt = preset?.lastUsedAt,
                                sortOrder = preset?.sortOrder ?: 0,
                                isSuggested = false
                            )
                        )
                    }
                },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(Res.string.quick_add_save_preset))
            }
        }
    }
}
