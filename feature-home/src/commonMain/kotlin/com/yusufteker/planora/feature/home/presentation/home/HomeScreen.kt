package com.yusufteker.planora.feature.home.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yusufteker.planora.core.base.CollectEffect
import com.yusufteker.planora.core.navigation.LocalMainNavigator
import com.yusufteker.planora.core.navigation.Screen
import com.yusufteker.planora.core.navigation.Screen.MainDestination
import com.yusufteker.planora.core.ui.components.ShimmerLoadingItem
import com.yusufteker.planora.core.utils.TimelineViewOption
import com.yusufteker.planora.core.utils.getTodayWithOriginalTime
import com.yusufteker.planora.feature.home.presentation.components.DateTimePickerSheet
import com.yusufteker.planora.feature.home.presentation.home.components.calendar.CalendarSection
import com.yusufteker.planora.feature.home.presentation.home.components.FilterBottomSheetComponent
import com.yusufteker.planora.feature.home.presentation.home.components.HomeFabMenu
import com.yusufteker.planora.feature.home.presentation.home.components.HomeGoalActionSheet
import com.yusufteker.planora.feature.home.presentation.home.components.HomeGoalsSection
import com.yusufteker.planora.feature.home.presentation.home.components.HomeTopBar
import com.yusufteker.planora.feature.home.presentation.home.components.ManageQuickPresetsSheet
import com.yusufteker.planora.feature.home.presentation.home.components.QuickAddEventSheet
import com.yusufteker.planora.feature.home.presentation.home.components.QuickAddPresetBar
import com.yusufteker.planora.feature.home.presentation.home.components.SharedTaskDetailDialog
import com.yusufteker.planora.feature.home.presentation.home.components.SharedUserChipRow
import com.yusufteker.planora.feature.home.presentation.home.components.TasksHubSection
import com.yusufteker.planora.feature.home.presentation.home.components.TimelineSection
import com.yusufteker.planora.core.snackbar.SnackbarManager
import com.yusufteker.planora.core.snackbar.SnackbarType
import com.yusufteker.planora.shared.api.ItemDetails
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import planora.core.generated.resources.Res
import planora.core.generated.resources.quick_add_added_snackbar
import planora.core.generated.resources.quick_add_premium_cta
import planora.core.generated.resources.quick_add_premium_desc
import planora.core.generated.resources.quick_add_premium_later
import planora.core.generated.resources.quick_add_premium_title

/**
 * Home screen composable.
 *
 * Displays the main feed with top app bar for navigation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel
) {
    val mainNavigator = LocalMainNavigator.current
    val rootNavigator = com.yusufteker.planora.core.navigation.LocalNavigator.current
    val snackbarManager = koinInject<SnackbarManager>()
    val coroutineScope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()

    viewModel.effect.CollectEffect { effect ->
        when (effect) {
            is HomeEffect.NavigateToProfile -> {
                mainNavigator.setRoot(MainDestination.Home)
                mainNavigator.navigate(MainDestination.Profile)
            }

            is HomeEffect.NavigateToSettings -> {
                mainNavigator.setRoot(MainDestination.Home)
                mainNavigator.navigate(MainDestination.Settings)
            }

            is HomeEffect.NavigateToCreateTask -> {
                rootNavigator.navigate(Screen.TaskEditor(taskId = null, sharedDate = effect.initialDateMs))
            }

            is HomeEffect.NavigateToCreateEvent -> {
                rootNavigator.navigate(Screen.EventEditor(eventId = null, sharedDate = effect.initialDateMs))
            }

            is HomeEffect.NavigateToTaskDetail -> {
                rootNavigator.navigate(Screen.TaskDetail(taskId = effect.taskId))
            }

            is HomeEffect.NavigateToTaskEditor -> {
                rootNavigator.navigate(Screen.TaskEditor(taskId = effect.taskId))
            }

            is HomeEffect.NavigateToEventDetail -> {
                rootNavigator.navigate(Screen.EventDetail(eventId = effect.eventId))
            }

            is HomeEffect.NavigateToEventEditor -> {
                rootNavigator.navigate(Screen.EventEditor(eventId = effect.eventId))
            }

            is HomeEffect.NavigateToNoteEditor -> {
                rootNavigator.navigate(Screen.NoteEditor(noteId = effect.noteId))
            }

            is HomeEffect.NavigateToPremium -> {
                rootNavigator.navigate(Screen.Premium)
            }

            is HomeEffect.ShowQuickAddConfirmation -> {
                coroutineScope.launch {
                    val msg = getString(Res.string.quick_add_added_snackbar, effect.title, effect.timeLabel)
                    snackbarManager.showMessage(msg, SnackbarType.SUCCESS)
                }
            }
        }
    }

    var isFabExpanded by remember { mutableStateOf(false) }
    var quickDuplicateTask by remember { mutableStateOf<com.yusufteker.planora.shared.api.TaskDto?>(null) }

    if (state.isPreferencesLoading || !state.hasLoadedTasks) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            ShimmerLoadingItem(height = 48.dp)
            Spacer(modifier = Modifier.height(20.dp))
            ShimmerLoadingItem(height = 100.dp)
            Spacer(modifier = Modifier.height(16.dp))
            repeat(4) {
                ShimmerLoadingItem(height = 84.dp)
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            HomeFabMenu(
                isExpanded = isFabExpanded,
                onExpandedChange = { isFabExpanded = it },
                onCreateTask = { viewModel.onEvent(HomeEvent.CreateTaskClicked) },
                onCreateEvent = { viewModel.onEvent(HomeEvent.CreateEventClicked) },
                onQuickAddTemplates = { viewModel.onEvent(HomeEvent.OpenManageQuickPresets) },
                onGoalAction = { viewModel.onEvent(HomeEvent.OpenGoalActionSheet) },
                modifier = Modifier.padding(bottom = 84.dp)
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                // Header (Planora Top Bar)
                HomeTopBar(
                    state = state,
                    onEvent = viewModel::onEvent,
                    onSearchClick = { rootNavigator.navigate(Screen.GlobalSearch) }
                )

                // Shared Users row (hidden in Goals mode since goals are private + shared rooms)
                if (state.viewOption != TimelineViewOption.GOALS) {
                    SharedUserChipRow(
                        accessibleUsers = state.accessibleUsers,
                        selectedUserIds = state.selectedSharedUserIds,
                        isMyTasksSelected = state.isMyTasksSelected,
                        currentUserAvatarId = state.currentUserAvatarId,
                        currentUserProfileImageUrl = state.currentUserProfileImageUrl,
                        onToggleMyUser = { viewModel.onEvent(HomeEvent.ToggleMyUser) },
                        onToggleUser = { viewModel.onEvent(HomeEvent.ToggleSharedUser(it)) }
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Hızlı Etkinlik Ekleme Kartları - Akış ve Takvim modlarında aktif
                if (state.viewOption == TimelineViewOption.DATE || state.viewOption == TimelineViewOption.CALENDAR) {
                    QuickAddPresetBar(
                        savedPresets = state.quickPresets,
                        suggestedPresets = state.suggestedQuickPresets,
                        isPremium = state.isPremium,
                        usedTodayCount = state.quickAddUsedToday,
                        onPresetClick = { preset -> viewModel.onEvent(HomeEvent.QuickPresetClicked(preset)) },
                        onManageClick = { viewModel.onEvent(HomeEvent.OpenManageQuickPresets) }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // View Option Switch
                when (state.viewOption) {
                    TimelineViewOption.CALENDAR -> {
                        CalendarSection(
                            state = state, 
                            onEvent = viewModel::onEvent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TimelineViewOption.TASKS -> {
                        TasksHubSection(
                            state = state,
                            onTaskClick = { viewModel.onEvent(HomeEvent.TimelineItemClicked(it)) },
                            onTaskToggleStatus = { viewModel.onEvent(HomeEvent.ToggleTaskCompletion(it)) },
                            onTaskDelete = { viewModel.onEvent(HomeEvent.OnDeleteTask(it)) },
                            onQuickCreateTask = { viewModel.onEvent(HomeEvent.QuickCreateTask(it)) },
                            onTaskTogglePin = { taskId, isPinned -> viewModel.onEvent(HomeEvent.ToggleTaskPin(taskId, isPinned)) },
                            onTaskChangePriority = { task, newPriority -> viewModel.onEvent(HomeEvent.ChangeTaskPriority(task, newPriority)) },
                            onMoveTaskOrder = { task, isUp -> viewModel.onEvent(HomeEvent.MoveTaskOrder(task, isUp)) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                    TimelineViewOption.GOALS -> {
                        HomeGoalsSection(
                            isPremium = state.isPremium,
                            isLoading = state.isFinanceLoading,
                            isEstimating = state.isFinanceEstimating,
                            uploadingGoalKeys = state.uploadingFinanceGoalKeys,
                            goals = state.financeGoals,
                            items = state.financeItems,
                            planRooms = state.planRooms,
                            onUpgradeClick = { viewModel.onEvent(HomeEvent.UpgradeToPremiumFromGoals) },
                            onEstimateValuesClick = { viewModel.onEvent(HomeEvent.EstimateAllFinanceValues) },
                            onOpenAddSheet = { viewModel.onEvent(HomeEvent.OpenGoalActionSheet) },
                            onCreateGoal = { roomId, name, targetAmount, currency, imageBytes ->
                                viewModel.onEvent(HomeEvent.CreateFinanceGoal(roomId, name, targetAmount, currency, imageBytes))
                            },
                            onUpdateGoal = { roomId, goalId, name, targetAmount, currency, imageBytes, removeImage ->
                                viewModel.onEvent(HomeEvent.UpdateFinanceGoal(roomId, goalId, name, targetAmount, currency, imageBytes, removeImage))
                            },
                            onDeleteGoal = { roomId, goalId ->
                                viewModel.onEvent(HomeEvent.DeleteFinanceGoal(roomId, goalId))
                            },
                            onCreateItem = { roomId, category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                                viewModel.onEvent(HomeEvent.CreateFinanceItem(roomId, category, title, quantity, unit, estimatedValue, currency, note, colorHex))
                            },
                            onUpdateItem = { roomId, itemId, category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                                viewModel.onEvent(HomeEvent.UpdateFinanceItem(roomId, itemId, category, title, quantity, unit, estimatedValue, currency, note, colorHex))
                            },
                            onAddToItem = { item, addedQty, newEstValue, note ->
                                viewModel.onEvent(HomeEvent.AddToFinanceItem(item, addedQty, newEstValue, note))
                            },
                            onDeleteItem = { roomId, itemId ->
                                viewModel.onEvent(HomeEvent.DeleteFinanceItem(roomId, itemId))
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                    TimelineViewOption.DATE -> {
                        TimelineSection(
                            state = state, 
                            onTaskClick = {
                                viewModel.onEvent(HomeEvent.TimelineItemClicked(it))
                            },
                            onTaskDelete = { taskId ->
                                viewModel.onEvent(HomeEvent.OnDeleteTask(taskId))
                            },
                            onTaskToggleStatus = { task ->
                                viewModel.onEvent(HomeEvent.ToggleTaskCompletion(task))
                            },
                            onTaskQuickDuplicate = { task ->
                                quickDuplicateTask = task
                            },
                            onLoadMore = {
                                viewModel.onEvent(HomeEvent.LoadMoreFutureTasks)
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (state.isFilterSheetVisible) {
        FilterBottomSheetComponent(
            filterOptions = state.filterOptions,
            typeFilter = state.typeFilter,
            showTypeFilter = state.viewOption != TimelineViewOption.TASKS,
            onDismiss = { viewModel.onEvent(HomeEvent.ToggleFilterSheet(false)) },
            onFilterOptionsChanged = { viewModel.onEvent(HomeEvent.FilterOptionChanged(it)) },
            onTypeFilterChanged = { viewModel.onEvent(HomeEvent.TypeFilterChanged(it)) }
        )
    }

    state.selectedSharedTask?.let { task ->
        SharedTaskDetailDialog(
            task = task,
            onDismiss = { viewModel.onEvent(HomeEvent.DismissSharedTaskDetail) }
        )
    }

    quickDuplicateTask?.let { task ->
        val rawTimeMs = (task.specificDetails as? ItemDetails.Task)?.deadline ?: task.endTime ?: task.startTime
        val initialMs = remember(task.id) {
            getTodayWithOriginalTime(rawTimeMs)
        }
        DateTimePickerSheet(
            initialTimeMs = initialMs,
            sheetState = rememberModalBottomSheetState(),
            onDismissRequest = { quickDuplicateTask = null },
            onDateTimeSelected = { selectedMs ->
                quickDuplicateTask = null
                viewModel.onEvent(HomeEvent.QuickDuplicateTask(task, selectedMs))
            }
        )
    }

    state.activeQuickAddPreset?.let { preset ->
        QuickAddEventSheet(
            preset = preset,
            initialDate = state.selectedCalendarDate,
            existingTasks = state.allFetchedTasks,
            planRooms = state.planRooms.values.toList(),
            roomMembers = state.activeQuickAddRoomMembers,
            isRoomMembersLoading = state.isQuickAddRoomMembersLoading,
            onSelectRoom = { roomId -> viewModel.onEvent(HomeEvent.SelectQuickAddRoom(roomId)) },
            onEditPreset = { target ->
                viewModel.onEvent(HomeEvent.DismissQuickAddSheet)
                viewModel.onEvent(HomeEvent.StartEditQuickPreset(target))
            },
            onPinSuggested = { suggested ->
                viewModel.onEvent(HomeEvent.PinSuggestedPreset(suggested))
            },
            onDismiss = { viewModel.onEvent(HomeEvent.DismissQuickAddSheet) },
            onConfirm = { date, slot, roomId, participants, saveNewSlot ->
                viewModel.onEvent(
                    HomeEvent.ConfirmQuickAdd(
                        preset = preset,
                        date = date,
                        timeSlot = slot,
                        roomId = roomId,
                        participants = participants,
                        saveNewSlotToPreset = saveNewSlot
                    )
                )
            }
        )
    }

    if (state.isManageQuickPresetsVisible) {
        ManageQuickPresetsSheet(
            savedPresets = state.quickPresets,
            suggestedPresets = state.suggestedQuickPresets,
            initialEditingPreset = state.editingQuickPreset,
            planRooms = state.planRooms.values.toList(),
            onSavePreset = { saved -> viewModel.onEvent(HomeEvent.SaveQuickPreset(saved)) },
            onDeletePreset = { id -> viewModel.onEvent(HomeEvent.DeleteQuickPreset(id)) },
            onPinSuggested = { suggested -> viewModel.onEvent(HomeEvent.PinSuggestedPreset(suggested)) },
            onDismiss = { viewModel.onEvent(HomeEvent.DismissManageQuickPresets) }
        )
    }

    if (state.isGoalActionSheetVisible) {
        HomeGoalActionSheet(
            goals = state.financeGoals,
            items = state.financeItems,
            planRooms = state.planRooms,
            onDismiss = { viewModel.onEvent(HomeEvent.DismissGoalActionSheet) },
            onCreateGoal = { roomId, name, targetAmount, currency, imageBytes ->
                viewModel.onEvent(HomeEvent.DismissGoalActionSheet)
                viewModel.onEvent(HomeEvent.CreateFinanceGoal(roomId, name, targetAmount, currency, imageBytes))
            },
            onCreateItem = { roomId, category, title, quantity, unit, estimatedValue, currency, note, colorHex ->
                viewModel.onEvent(HomeEvent.DismissGoalActionSheet)
                viewModel.onEvent(HomeEvent.CreateFinanceItem(roomId, category, title, quantity, unit, estimatedValue, currency, note, colorHex))
            }
        )
    }

    if (state.showQuickAddPremiumDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.onEvent(HomeEvent.DismissQuickAddPremiumDialog) },
            icon = {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(text = stringResource(Res.string.quick_add_premium_title))
            },
            text = {
                Text(text = stringResource(Res.string.quick_add_premium_desc))
            },
            confirmButton = {
                Button(onClick = { viewModel.onEvent(HomeEvent.UpgradeToPremiumFromQuickAdd) }) {
                    Text(text = stringResource(Res.string.quick_add_premium_cta))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onEvent(HomeEvent.DismissQuickAddPremiumDialog) }) {
                    Text(text = stringResource(Res.string.quick_add_premium_later))
                }
            }
        )
    }
}

