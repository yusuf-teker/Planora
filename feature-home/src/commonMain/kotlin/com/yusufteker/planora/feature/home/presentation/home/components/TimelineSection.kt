package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.ui.components.SwipeToDeleteWrapper
import com.yusufteker.planora.core.utils.formatShortDate
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.presentation.components.CollapsibleTimelineSectionHeader
import com.yusufteker.planora.feature.home.presentation.components.EmptyStateComponent
import com.yusufteker.planora.feature.home.presentation.components.TimelineStatusBanner
import com.yusufteker.planora.feature.home.presentation.components.effectiveTimelineTimeMs
import com.yusufteker.planora.feature.home.presentation.components.formatDayGroupTitle
import com.yusufteker.planora.feature.home.presentation.components.formatRelativeDayBadge
import com.yusufteker.planora.feature.home.presentation.components.partitionTimelineTasks
import com.yusufteker.planora.feature.home.presentation.home.HomeState
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.isUnscheduled
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.load_more_future_tasks
import planora.core.generated.resources.no_tasks
import planora.core.generated.resources.timeline_near_clear_subtitle
import planora.core.generated.resources.timeline_near_clear_title
import planora.core.generated.resources.timeline_next_item_hint
import planora.core.generated.resources.timeline_section_later
import planora.core.generated.resources.timeline_section_overdue
import planora.core.generated.resources.timeline_section_past
import planora.core.generated.resources.timeline_today_clear_subtitle
import planora.core.generated.resources.timeline_today_clear_title

/**
 * Chronological Home Timeline ("Akış") anchored around Today:
 * 1. Collapsible Overdue incomplete tasks header (collapsed by default so Today is immediately visible).
 * 2. Calm status banner if Today or the next 30 days have no scheduled items.
 * 3. Near upcoming days (0..30 days) sorted nearest-first with relative countdown badges.
 * 4. Collapsible Far Future section (30+ days, collapsed by default) showing the nearest item date.
 * 5. Collapsible Past section (collapsed by default, newest past first).
 */
@Composable
fun TimelineSection(
    state: HomeState,
    onTaskClick: (TaskDto) -> Unit,
    onTaskDelete: (String) -> Unit = {},
    onTaskToggleStatus: ((TaskDto) -> Unit)? = null,
    onTaskQuickDuplicate: ((TaskDto) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!state.hasLoadedTasks && state.upcomingTasks.isEmpty()) {
        return
    }

    val scheduledTasks = remember(state.upcomingTasks) {
        state.upcomingTasks.filter { !it.isUnscheduled() }
    }

    if (scheduledTasks.isEmpty()) {
        EmptyStateComponent(
            icon = Icons.Default.CalendarToday,
            title = stringResource(Res.string.no_tasks),
            modifier = modifier.fillMaxSize()
        )
        return
    }

    val timeZone = TimeZone.currentSystemDefault()
    val todayDate = Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(timeZone).date

    val partitioned = remember(scheduledTasks, todayDate, timeZone) {
        partitionTimelineTasks(
            tasks = scheduledTasks,
            todayDate = todayDate,
            timeZone = timeZone
        )
    }

    val myTaskIds = remember(state.allFetchedTasks) { state.allFetchedTasks.map { it.id }.toHashSet() }
    val listState = rememberLazyListState()

    var isOverdueExpanded by rememberSaveable { mutableStateOf(false) }
    var isFarFutureExpanded by rememberSaveable { mutableStateOf(false) }
    var isPastExpanded by rememberSaveable { mutableStateOf(false) }

    val hasTodayItems = remember(partitioned.nearUpcomingDays) {
        partitioned.nearUpcomingDays.any { it.dayOffset == 0 }
    }

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp)
        ) {
            // 1. Overdue incomplete tasks
            if (partitioned.overdueTasks.isNotEmpty()) {
                item(key = "section_overdue_header") {
                    CollapsibleTimelineSectionHeader(
                        title = stringResource(Res.string.timeline_section_overdue),
                        count = partitioned.overdueTasks.size,
                        isExpanded = isOverdueExpanded,
                        accentColor = MaterialTheme.colorScheme.error,
                        onToggle = { isOverdueExpanded = !isOverdueExpanded }
                    )
                }
                if (isOverdueExpanded) {
                    items(
                        items = partitioned.overdueTasks,
                        key = { "overdue_${it.id}" }
                    ) { task ->
                        TimelineTaskRow(
                            task = task,
                            isMine = myTaskIds.contains(task.id),
                            state = state,
                            showDate = true,
                            onTaskClick = onTaskClick,
                            onTaskDelete = onTaskDelete,
                            onTaskToggleStatus = onTaskToggleStatus,
                            onTaskQuickDuplicate = onTaskQuickDuplicate
                        )
                    }
                }
            }

            // 2. Today / Near-Term Status Banner
            if (partitioned.nearUpcomingDays.isEmpty()) {
                item(key = "near_clear_banner") {
                    val firstFar = partitioned.farFutureDays.firstOrNull()
                    val subtitle = firstFar?.let { group ->
                        val nextHint = "${formatShortDate(group.firstTaskTimeMs)} (${formatRelativeDayBadge(group.dayOffset)})"
                        stringResource(Res.string.timeline_near_clear_subtitle, nextHint)
                    }
                    TimelineStatusBanner(
                        title = stringResource(Res.string.timeline_near_clear_title),
                        subtitle = subtitle
                    )
                }
            } else if (!hasTodayItems) {
                item(key = "today_clear_banner") {
                    val firstNear = partitioned.nearUpcomingDays.first()
                    val nextHint = "${formatShortDate(firstNear.firstTaskTimeMs)} (${formatRelativeDayBadge(firstNear.dayOffset)})"
                    TimelineStatusBanner(
                        title = stringResource(Res.string.timeline_today_clear_title),
                        subtitle = stringResource(Res.string.timeline_today_clear_subtitle, nextHint)
                    )
                }
            }

            // 3. Near Upcoming Days (0..30 days, ascending)
            partitioned.nearUpcomingDays.forEach { group ->
                item(key = "near_header_${group.date}") {
                    DayHeader(
                        dayLabel = formatDayGroupTitle(group),
                        relativeBadge = if (group.dayOffset == 0) null else formatRelativeDayBadge(group.dayOffset),
                        isToday = group.dayOffset == 0
                    )
                }
                items(
                    items = group.tasks,
                    key = { "near_${it.id}" }
                ) { task ->
                    TimelineTaskRow(
                        task = task,
                        isMine = myTaskIds.contains(task.id),
                        state = state,
                        showDate = false,
                        onTaskClick = onTaskClick,
                        onTaskDelete = onTaskDelete,
                        onTaskToggleStatus = onTaskToggleStatus,
                        onTaskQuickDuplicate = onTaskQuickDuplicate
                    )
                }
            }

            // 4. Far Future (30+ days, collapsed by default)
            if (partitioned.farFutureDays.isNotEmpty()) {
                val farTotalCount = partitioned.farFutureDays.sumOf { it.tasks.size }
                item(key = "section_far_header") {
                    val firstFar = partitioned.farFutureDays.first()
                    val nearestHint = "${formatShortDate(firstFar.firstTaskTimeMs)} • ${formatRelativeDayBadge(firstFar.dayOffset)}"
                    CollapsibleTimelineSectionHeader(
                        title = stringResource(Res.string.timeline_section_later),
                        count = farTotalCount,
                        subtitle = stringResource(Res.string.timeline_next_item_hint, nearestHint),
                        isExpanded = isFarFutureExpanded,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onToggle = { isFarFutureExpanded = !isFarFutureExpanded }
                    )
                }
                if (isFarFutureExpanded) {
                    partitioned.farFutureDays.forEach { group ->
                        item(key = "far_header_${group.date}") {
                            DayHeader(
                                dayLabel = formatDayGroupTitle(group),
                                relativeBadge = formatRelativeDayBadge(group.dayOffset),
                                isToday = false
                            )
                        }
                        items(
                            items = group.tasks,
                            key = { "far_${it.id}" }
                        ) { task ->
                            TimelineTaskRow(
                                task = task,
                                isMine = myTaskIds.contains(task.id),
                                state = state,
                                showDate = false,
                                onTaskClick = onTaskClick,
                                onTaskDelete = onTaskDelete,
                                onTaskToggleStatus = onTaskToggleStatus,
                                onTaskQuickDuplicate = onTaskQuickDuplicate
                            )
                        }
                    }
                }
            }

            // 5. Past (< today, collapsed by default)
            if (partitioned.pastDays.isNotEmpty()) {
                val pastTotalCount = partitioned.pastDays.sumOf { it.tasks.size }
                item(key = "section_past_header") {
                    CollapsibleTimelineSectionHeader(
                        title = stringResource(Res.string.timeline_section_past),
                        count = pastTotalCount,
                        isExpanded = isPastExpanded,
                        accentColor = MaterialTheme.colorScheme.outline,
                        onToggle = { isPastExpanded = !isPastExpanded }
                    )
                }
                if (isPastExpanded) {
                    partitioned.pastDays.forEach { group ->
                        item(key = "past_header_${group.date}") {
                            DayHeader(
                                dayLabel = formatDayGroupTitle(group),
                                relativeBadge = formatRelativeDayBadge(group.dayOffset),
                                isToday = false,
                                isPast = true
                            )
                        }
                        items(
                            items = group.tasks,
                            key = { "past_${it.id}" }
                        ) { task ->
                            TimelineTaskRow(
                                task = task,
                                isMine = myTaskIds.contains(task.id),
                                state = state,
                                showDate = false,
                                onTaskClick = onTaskClick,
                                onTaskDelete = onTaskDelete,
                                onTaskToggleStatus = onTaskToggleStatus,
                                onTaskQuickDuplicate = onTaskQuickDuplicate
                            )
                        }
                    }
                }
            }

            // 6. Load More Future Tasks
            if (onLoadMore != null) {
                item(key = "load_more_future") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !state.isLoadingMoreFutureTasks,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            if (state.isLoadingMoreFutureTasks) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(Res.string.load_more_future_tasks),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineTaskRow(
    task: TaskDto,
    isMine: Boolean,
    state: HomeState,
    showDate: Boolean,
    onTaskClick: (TaskDto) -> Unit,
    onTaskDelete: (String) -> Unit,
    onTaskToggleStatus: ((TaskDto) -> Unit)?,
    onTaskQuickDuplicate: ((TaskDto) -> Unit)?
) {
    val creatorUser = if (!isMine) state.accessibleUsers.find { it.userId == task.creatorId } else null
    val creatorColor = creatorUser?.color?.let {
        try { Color(it.removePrefix("#").toLong(16) or 0x00000000FF000000) } catch (_: Exception) { null }
    }
    val firstRoomId = task.sharedRoomIds.firstOrNull()
    val planRoom = firstRoomId?.let { state.planRooms[it] }
    val toggleAction: (() -> Unit)? = if (isMine && onTaskToggleStatus != null) {
        { onTaskToggleStatus(task) }
    } else {
        null
    }

    if (isMine) {
        SwipeToDeleteWrapper(
            shape = RoundedCornerShape(16.dp),
            onDelete = { onTaskDelete(task.id) },
            onToggleStatus = toggleAction,
            onQuickDuplicate = if (onTaskQuickDuplicate != null) { { onTaskQuickDuplicate(task) } } else null
        ) {
            TimelineTaskCard(
                task = task,
                showDate = showDate,
                roomImageUrl = planRoom?.imageUrl,
                roomName = planRoom?.name,
                sharedUserAvatar = creatorUser?.avatarId,
                sharedUserColor = creatorColor,
                sharedUserProfileImageUrl = creatorUser?.profileImageUrl,
                onClick = { onTaskClick(task) },
                onToggleStatus = toggleAction
            )
        }
    } else {
        TimelineTaskCard(
            task = task,
            showDate = showDate,
            roomImageUrl = planRoom?.imageUrl,
            roomName = planRoom?.name,
            sharedUserAvatar = creatorUser?.avatarId,
            sharedUserColor = creatorColor,
            sharedUserProfileImageUrl = creatorUser?.profileImageUrl,
            onClick = { onTaskClick(task) },
            onToggleStatus = null
        )
    }
}
