package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.utils.TimelineTypeFilter
import com.yusufteker.planora.feature.home.presentation.home.TimelineFilterOptions
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.*

/**
 * Bottom sheet for configuring Home timeline and calendar filters, including item type
 * (All / Events / Tasks) and visibility toggles.
 *
 * @param filterOptions Current toggleable timeline filter preferences.
 * @param typeFilter Active item type filter ([TimelineTypeFilter]).
 * @param showTypeFilter Whether to display the item type selector (hidden in Tasks-only hub view).
 * @param onDismiss Callback invoked when the sheet is dismissed.
 * @param onFilterOptionsChanged Callback invoked when a toggle filter option changes.
 * @param onTypeFilterChanged Callback invoked when the item type filter changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterBottomSheetComponent(
    filterOptions: TimelineFilterOptions,
    typeFilter: TimelineTypeFilter = TimelineTypeFilter.ALL,
    showTypeFilter: Boolean = true,
    onDismiss: () -> Unit,
    onFilterOptionsChanged: (TimelineFilterOptions) -> Unit,
    onTypeFilterChanged: (TimelineTypeFilter) -> Unit = {}
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Text(
                text = stringResource(Res.string.filter_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            if (showTypeFilter) {
                Text(
                    text = stringResource(Res.string.filter_item_type_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                TypeFilterChipRow(
                    selectedFilter = typeFilter,
                    onFilterSelected = onTypeFilterChanged
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            }

            // Show Only Next Recurring Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.filter_show_only_next_recurring_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(Res.string.filter_show_only_next_recurring_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Switch(
                    checked = filterOptions.showOnlyNextRecurring,
                    onCheckedChange = {
                        onFilterOptionsChanged(filterOptions.copy(showOnlyNextRecurring = it))
                    },
                    colors = SwitchDefaults.colors(
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Show Completed Tasks Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.filter_show_completed_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(Res.string.filter_show_completed_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Switch(
                    checked = filterOptions.showCompleted,
                    onCheckedChange = {
                        onFilterOptionsChanged(filterOptions.copy(showCompleted = it))
                    },
                    colors = SwitchDefaults.colors(
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Show Shared Room Tasks Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.filter_show_room_tasks_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(Res.string.filter_show_room_tasks_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Switch(
                    checked = filterOptions.showRoomTasks,
                    onCheckedChange = {
                        onFilterOptionsChanged(filterOptions.copy(showRoomTasks = it))
                    },
                    colors = SwitchDefaults.colors(
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
            
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(Res.string.action_apply_and_close))
            }
            
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
