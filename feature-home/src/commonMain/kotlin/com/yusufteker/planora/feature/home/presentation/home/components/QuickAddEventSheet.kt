package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.presentation.components.WheelDatePicker
import com.yusufteker.planora.feature.home.presentation.components.WheelTimePicker
import com.yusufteker.planora.shared.api.PlanRoomDto
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.UserProfileResponse
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.cancel
import planora.core.generated.resources.quick_add_apply_time
import planora.core.generated.resources.quick_add_busy_badge
import planora.core.generated.resources.quick_add_confirm_button
import planora.core.generated.resources.quick_add_custom_time
import planora.core.generated.resources.quick_add_day_section
import planora.core.generated.resources.quick_add_edit_preset
import planora.core.generated.resources.quick_add_end_time
import planora.core.generated.resources.quick_add_just_me
import planora.core.generated.resources.quick_add_other_day
import planora.core.generated.resources.quick_add_pin_action
import planora.core.generated.resources.quick_add_room_section
import planora.core.generated.resources.quick_add_save_slot_to_preset
import planora.core.generated.resources.quick_add_start_time
import planora.core.generated.resources.quick_add_time_section
import planora.core.generated.resources.quick_add_today
import planora.core.generated.resources.quick_add_tomorrow

/**
 * Three-step (all-in-one) Modal Bottom Sheet for adding an event from a [QuickEventPreset]
 * in just a couple of taps: Day -> Time Range -> Optional Room/People -> Add.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAddEventSheet(
    preset: QuickEventPreset,
    initialDate: LocalDate?,
    existingTasks: List<TaskDto>,
    planRooms: List<PlanRoomDto>,
    roomMembers: List<UserProfileResponse>,
    isRoomMembersLoading: Boolean,
    onSelectRoom: (String?) -> Unit,
    onEditPreset: (QuickEventPreset) -> Unit,
    onPinSuggested: (QuickEventPreset) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (
        date: LocalDate,
        timeSlot: TimeSlotRange,
        roomId: String?,
        participants: Map<Int, String>,
        saveNewSlotToPreset: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tz = remember { TimeZone.currentSystemDefault() }
    val today = remember {
        Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(tz).date
    }

    var selectedDate by remember(preset.id) { mutableStateOf(initialDate ?: today) }
    var showDatePicker by remember { mutableStateOf(false) }

    var customSlots by remember(preset.id) { mutableStateOf<List<TimeSlotRange>>(emptyList()) }
    val allSlots = remember(preset.timeSlots, customSlots) {
        (preset.timeSlots + customSlots).distinct()
    }

    // Check which slots overlap existing events on selectedDate
    val busySlots = remember(selectedDate, allSlots, existingTasks) {
        allSlots.filter { slot ->
            isSlotBusy(selectedDate, slot, existingTasks, tz)
        }.toSet()
    }

    var selectedSlot by remember(preset.id) {
        val firstFree = allSlots.firstOrNull { !isSlotBusy(selectedDate, it, existingTasks, tz) }
        mutableStateOf(firstFree ?: allSlots.firstOrNull() ?: TimeSlotRange.DEFAULT_SLOTS.first())
    }

    // Re-pick first free slot when day changes if user hasn't picked a custom slot
    LaunchedEffect(selectedDate) {
        if (selectedSlot in busySlots) {
            allSlots.firstOrNull { it !in busySlots }?.let { selectedSlot = it }
        }
    }

    var showCustomTimePicker by remember { mutableStateOf(false) }
    var customStartHour by remember { mutableStateOf(selectedSlot.startHour) }
    var customStartMinute by remember { mutableStateOf(selectedSlot.startMinute) }
    var customEndHour by remember { mutableStateOf(selectedSlot.endHour) }
    var customEndMinute by remember { mutableStateOf(selectedSlot.endMinute) }
    var saveCustomSlotToPreset by remember { mutableStateOf(true) }
    var hasAppliedCustomSlot by remember { mutableStateOf(false) }

    var selectedRoomId by remember(preset.id) { mutableStateOf(preset.defaultRoomId) }
    val selectedParticipants = remember(preset.id) {
        mutableStateMapOf<Int, String>().apply {
            putAll(preset.defaultParticipants)
        }
    }

    // When room members load for a newly selected room, pre-populate if map is empty
    LaunchedEffect(selectedRoomId, roomMembers) {
        if (selectedRoomId != null && roomMembers.isNotEmpty() && selectedParticipants.isEmpty()) {
            roomMembers.forEach { member ->
                selectedParticipants[member.id] = member.name
            }
        }
    }

    val accent = QuickPresetVisuals.accentColorOrDefault(preset.color)
    val todayLabel = stringResource(Res.string.quick_add_today)
    val tomorrowLabel = stringResource(Res.string.quick_add_tomorrow)

    val dayChips = remember(today) {
        (0..4).map { offset -> today.plus(offset, DateTimeUnit.DAY) }
    }

    fun formatDayLabel(date: LocalDate): String {
        return when (date) {
            today -> todayLabel
            today.plus(1, DateTimeUnit.DAY) -> tomorrowLabel
            else -> "${date.dayOfMonth}.${date.monthNumber.toString().padStart(2, '0')}"
        }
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = QuickPresetVisuals.iconForKey(preset.iconKey),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.padding(9.dp)
                        )
                    }
                    Text(
                        text = preset.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (preset.isSuggested) {
                    TextButton(onClick = { onPinSuggested(preset) }) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(Res.string.quick_add_pin_action))
                    }
                } else {
                    IconButton(onClick = { onEditPreset(preset) }) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(Res.string.quick_add_edit_preset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Step 1: Day Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.quick_add_day_section),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    dayChips.forEach { day ->
                        val isSelected = selectedDate == day && !showDatePicker
                        SelectableChip(
                            label = formatDayLabel(day),
                            isSelected = isSelected,
                            accent = accent,
                            onClick = {
                                selectedDate = day
                                showDatePicker = false
                            }
                        )
                    }
                    val isCustomDay = selectedDate !in dayChips
                    SelectableChip(
                        label = if (isCustomDay) formatDayLabel(selectedDate) else stringResource(Res.string.quick_add_other_day),
                        icon = Icons.Default.CalendarToday,
                        isSelected = showDatePicker || isCustomDay,
                        accent = accent,
                        onClick = { showDatePicker = !showDatePicker }
                    )
                }

                if (showDatePicker) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            WheelDatePicker(
                                initialDateMillis = selectedDate.atStartOfDayIn(tz).toEpochMilliseconds(),
                                onDateSelected = { ms ->
                                    selectedDate = Instant.fromEpochMilliseconds(ms).toLocalDateTime(tz).date
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Step 2: Time Range Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.quick_add_time_section),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allSlots.forEach { slot ->
                        val isSelected = selectedSlot == slot && !showCustomTimePicker
                        val isBusy = slot in busySlots
                        val label = if (isBusy) {
                            "${slot.toDisplayString()} • ${stringResource(Res.string.quick_add_busy_badge)}"
                        } else {
                            slot.toDisplayString()
                        }
                        SelectableChip(
                            label = label,
                            icon = Icons.Default.Schedule,
                            isSelected = isSelected,
                            accent = if (isBusy && !isSelected) MaterialTheme.colorScheme.error else accent,
                            onClick = {
                                selectedSlot = slot
                                showCustomTimePicker = false
                                hasAppliedCustomSlot = slot in customSlots
                            }
                        )
                    }

                    SelectableChip(
                        label = stringResource(Res.string.quick_add_custom_time),
                        icon = Icons.Default.Add,
                        isSelected = showCustomTimePicker,
                        accent = accent,
                        onClick = { showCustomTimePicker = !showCustomTimePicker }
                    )
                }

                if (showCustomTimePicker) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                                        initialHour = customStartHour,
                                        initialMinute = customStartMinute,
                                        onTimeSelected = { h, m ->
                                            customStartHour = h
                                            customStartMinute = m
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
                                        initialHour = customEndHour,
                                        initialMinute = customEndMinute,
                                        onTimeSelected = { h, m ->
                                            customEndHour = h
                                            customEndMinute = m
                                        }
                                    )
                                }
                            }

                            if (!preset.isSuggested) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { saveCustomSlotToPreset = !saveCustomSlotToPreset }
                                ) {
                                    Checkbox(
                                        checked = saveCustomSlotToPreset,
                                        onCheckedChange = { saveCustomSlotToPreset = it }
                                    )
                                    Text(
                                        text = stringResource(Res.string.quick_add_save_slot_to_preset),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { showCustomTimePicker = false }) {
                                    Text(stringResource(Res.string.cancel))
                                }
                                Button(
                                    onClick = {
                                        val newSlot = TimeSlotRange(
                                            startHour = customStartHour,
                                            startMinute = customStartMinute,
                                            endHour = customEndHour,
                                            endMinute = customEndMinute
                                        )
                                        if (newSlot !in allSlots) {
                                            customSlots = customSlots + newSlot
                                        }
                                        selectedSlot = newSlot
                                        hasAppliedCustomSlot = true
                                        showCustomTimePicker = false
                                    }
                                ) {
                                    Text(stringResource(Res.string.quick_add_apply_time))
                                }
                            }
                        }
                    }
                }
            }

            // Step 3: Optional Room / People Selector
            if (planRooms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.quick_add_room_section),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectableChip(
                            label = stringResource(Res.string.quick_add_just_me),
                            icon = Icons.Default.Person,
                            isSelected = selectedRoomId == null,
                            accent = accent,
                            onClick = {
                                selectedRoomId = null
                                selectedParticipants.clear()
                                onSelectRoom(null)
                            }
                        )

                        planRooms.forEach { room ->
                            SelectableChip(
                                label = room.name,
                                icon = Icons.Default.Groups,
                                isSelected = selectedRoomId == room.id,
                                accent = accent,
                                onClick = {
                                    selectedRoomId = room.id
                                    selectedParticipants.clear()
                                    onSelectRoom(room.id)
                                }
                            )
                        }
                    }

                    if (selectedRoomId != null) {
                        if (isRoomMembersLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else if (roomMembers.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                roomMembers.forEach { member ->
                                    val checked = selectedParticipants.containsKey(member.id)
                                    SelectableChip(
                                        label = member.name,
                                        icon = if (checked) Icons.Default.Check else null,
                                        isSelected = checked,
                                        accent = accent,
                                        onClick = {
                                            if (checked) {
                                                if (selectedParticipants.size > 1) {
                                                    selectedParticipants.remove(member.id)
                                                }
                                            } else {
                                                selectedParticipants[member.id] = member.name
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Primary Action
            Button(
                onClick = {
                    onConfirm(
                        selectedDate,
                        selectedSlot,
                        selectedRoomId,
                        if (selectedRoomId == null) emptyMap() else selectedParticipants.toMap(),
                        hasAppliedCustomSlot && saveCustomSlotToPreset && !preset.isSuggested
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(
                        Res.string.quick_add_confirm_button,
                        formatDayLabel(selectedDate),
                        selectedSlot.toDisplayString()
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    isSelected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun isSlotBusy(
    date: LocalDate,
    slot: TimeSlotRange,
    tasks: List<TaskDto>,
    timeZone: TimeZone
): Boolean {
    val startMs = LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, slot.startHour, slot.startMinute)
        .toInstant(timeZone).toEpochMilliseconds()
    val endDate = if (slot.endHour < slot.startHour || (slot.endHour == slot.startHour && slot.endMinute <= slot.startMinute)) {
        date.plus(1, DateTimeUnit.DAY)
    } else date
    val endMs = LocalDateTime(endDate.year, endDate.monthNumber, endDate.dayOfMonth, slot.endHour, slot.endMinute)
        .toInstant(timeZone).toEpochMilliseconds()

    return tasks.any { task ->
        if (task.type != TaskType.EVENT || task.isAllDay) return@any false
        val taskEnd = task.endTime ?: (task.startTime + 3_600_000L)
        task.startTime < endMs && taskEnd > startMs
    }
}
