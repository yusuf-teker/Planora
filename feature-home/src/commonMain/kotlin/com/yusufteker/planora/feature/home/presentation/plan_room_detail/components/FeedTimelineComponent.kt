package com.yusufteker.planora.feature.home.presentation.plan_room_detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.utils.formatShortDate
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.presentation.components.CollapsibleTimelineSectionHeader
import com.yusufteker.planora.feature.home.presentation.components.TimelineStatusBanner
import com.yusufteker.planora.feature.home.presentation.components.formatDayGroupTitle
import com.yusufteker.planora.feature.home.presentation.components.formatRelativeDayBadge
import com.yusufteker.planora.feature.home.presentation.components.partitionTimelineTasks
import com.yusufteker.planora.feature.home.presentation.home.components.DayHeader
import com.yusufteker.planora.feature.home.presentation.home.components.TimelineTaskCard
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.UserProfileResponse
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.empty_events_prompt
import planora.core.generated.resources.timeline_near_clear_subtitle
import planora.core.generated.resources.timeline_near_clear_title
import planora.core.generated.resources.timeline_next_item_hint
import planora.core.generated.resources.timeline_section_later
import planora.core.generated.resources.timeline_section_overdue
import planora.core.generated.resources.timeline_section_past
import planora.core.generated.resources.timeline_today_clear_subtitle
import planora.core.generated.resources.timeline_today_clear_title

/**
 * Plan odası akış zaman çizelgesi bileşeni (FeedTimelineComponent).
 *
 * Bugünden başlayarak en yakın tarihleri üstte gösterir; gecikmiş görevleri,
 * 30+ gün sonraki ileri tarihleri ve geçmiş planları açılır/kapanır bölümler
 * halinde düzenli sunar.
 */
@Composable
fun FeedTimelineComponent(
    tasks: List<TaskDto>,
    memberProfiles: Map<Int, UserProfileResponse>,
    roomImageUrl: String? = null,
    roomName: String? = null,
    onTaskClick: (TaskDto) -> Unit = {},
    onToggleTaskStatus: ((TaskDto) -> Unit)? = null
) {
    val listState = rememberLazyListState()
    val timeZone = remember { TimeZone.currentSystemDefault() }
    val todayDate = remember {
        Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(timeZone).date
    }

    val partitioned = remember(tasks, todayDate) {
        partitionTimelineTasks(
            tasks = tasks,
            todayDate = todayDate,
            timeZone = timeZone
        )
    }

    var isOverdueExpanded by rememberSaveable { mutableStateOf(partitioned.overdueTasks.size <= 3) }
    var isFarFutureExpanded by rememberSaveable { mutableStateOf(false) }
    var isPastExpanded by rememberSaveable { mutableStateOf(false) }

    val hasTodayItems = remember(partitioned.nearUpcomingDays) {
        partitioned.nearUpcomingDays.any { it.dayOffset == 0 }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tasks.isEmpty()) {
            item(key = "empty_state") {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(Res.string.empty_events_prompt), style = MaterialTheme.typography.bodyLarge)
                }
            }
            return@LazyColumn
        }

        // 1. Overdue incomplete tasks
        if (partitioned.overdueTasks.isNotEmpty()) {
            item(key = "room_overdue_header") {
                CollapsibleTimelineSectionHeader(
                    title = stringResource(Res.string.timeline_section_overdue),
                    count = partitioned.overdueTasks.size,
                    isExpanded = isOverdueExpanded,
                    accentColor = MaterialTheme.colorScheme.error,
                    onToggle = { isOverdueExpanded = !isOverdueExpanded }
                )
            }
            if (isOverdueExpanded) {
                items(partitioned.overdueTasks, key = { "room_overdue_${it.id}" }) { task ->
                    RoomTimelineTaskItem(
                        task = task,
                        showDate = true,
                        memberProfiles = memberProfiles,
                        roomImageUrl = roomImageUrl,
                        roomName = roomName,
                        onTaskClick = onTaskClick,
                        onToggleTaskStatus = onToggleTaskStatus
                    )
                }
            }
        }

        // 2. Today / Near-Term Status Banner
        if (partitioned.nearUpcomingDays.isEmpty()) {
            item(key = "room_near_clear_banner") {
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
            item(key = "room_today_clear_banner") {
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
            item(key = "room_near_header_${group.date}") {
                DayHeader(
                    dayLabel = formatDayGroupTitle(group),
                    relativeBadge = if (group.dayOffset == 0) null else formatRelativeDayBadge(group.dayOffset),
                    isToday = group.dayOffset == 0
                )
            }
            items(group.tasks, key = { "room_near_${it.id}" }) { task ->
                RoomTimelineTaskItem(
                    task = task,
                    showDate = false,
                    memberProfiles = memberProfiles,
                    roomImageUrl = roomImageUrl,
                    roomName = roomName,
                    onTaskClick = onTaskClick,
                    onToggleTaskStatus = onToggleTaskStatus
                )
            }
        }

        // 4. Far Future (30+ days, collapsed by default)
        if (partitioned.farFutureDays.isNotEmpty()) {
            val farTotalCount = partitioned.farFutureDays.sumOf { it.tasks.size }
            item(key = "room_far_header") {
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
                    item(key = "room_far_header_${group.date}") {
                        DayHeader(
                            dayLabel = formatDayGroupTitle(group),
                            relativeBadge = formatRelativeDayBadge(group.dayOffset),
                            isToday = false
                        )
                    }
                    items(group.tasks, key = { "room_far_${it.id}" }) { task ->
                        RoomTimelineTaskItem(
                            task = task,
                            showDate = false,
                            memberProfiles = memberProfiles,
                            roomImageUrl = roomImageUrl,
                            roomName = roomName,
                            onTaskClick = onTaskClick,
                            onToggleTaskStatus = onToggleTaskStatus
                        )
                    }
                }
            }
        }

        // 5. Past (< today, collapsed by default)
        if (partitioned.pastDays.isNotEmpty()) {
            val pastTotalCount = partitioned.pastDays.sumOf { it.tasks.size }
            item(key = "room_past_header") {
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
                    item(key = "room_past_header_${group.date}") {
                        DayHeader(
                            dayLabel = formatDayGroupTitle(group),
                            relativeBadge = formatRelativeDayBadge(group.dayOffset),
                            isToday = false,
                            isPast = true
                        )
                    }
                    items(group.tasks, key = { "room_past_${it.id}" }) { task ->
                        RoomTimelineTaskItem(
                            task = task,
                            showDate = false,
                            memberProfiles = memberProfiles,
                            roomImageUrl = roomImageUrl,
                            roomName = roomName,
                            onTaskClick = onTaskClick,
                            onToggleTaskStatus = onToggleTaskStatus
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomTimelineTaskItem(
    task: TaskDto,
    showDate: Boolean,
    memberProfiles: Map<Int, UserProfileResponse>,
    roomImageUrl: String?,
    roomName: String?,
    onTaskClick: (TaskDto) -> Unit,
    onToggleTaskStatus: ((TaskDto) -> Unit)?
) {
    val profile = memberProfiles[task.creatorId]
    val hasParticipants = task.participants.isNotEmpty()

    TimelineTaskCard(
        task = task,
        showDate = showDate,
        roomImageUrl = roomImageUrl,
        roomName = roomName,
        sharedUserAvatar = if (hasParticipants) null else profile?.avatarId,
        sharedUserColor = null,
        sharedUserProfileImageUrl = if (hasParticipants) null else profile?.profileImageUrl,
        onClick = { onTaskClick(task) },
        onToggleStatus = onToggleTaskStatus?.let { toggle -> { toggle(task) } }
    )
}
