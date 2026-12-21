package com.yusufteker.planora.feature.home.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.utils.formatDayName
import com.yusufteker.planora.core.utils.formatShortDate
import com.yusufteker.planora.shared.api.ItemDetails
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.relative_days_ago
import planora.core.generated.resources.relative_in_days
import planora.core.generated.resources.relative_in_months
import planora.core.generated.resources.relative_in_weeks
import planora.core.generated.resources.relative_in_years
import planora.core.generated.resources.relative_months_ago
import planora.core.generated.resources.relative_weeks_ago
import planora.core.generated.resources.relative_yesterday
import planora.core.generated.resources.timeline_items_count
import planora.core.generated.resources.today
import planora.core.generated.resources.tomorrow
import kotlin.math.abs

/**
 * Represents a single calendar day in a timeline with its relative offset from today.
 *
 * @property date The calendar [LocalDate] for this group.
 * @property dayOffset Signed number of days from today (`0` = today, `1` = tomorrow, `-1` = yesterday).
 * @property firstTaskTimeMs Effective epoch milliseconds of the first item in this day group (used for formatting).
 * @property tasks Tasks/events occurring on [date], ordered chronologically.
 */
data class TimelineDayGroup(
    val date: LocalDate,
    val dayOffset: Int,
    val firstTaskTimeMs: Long,
    val tasks: List<TaskDto>
)

/**
 * Result of partitioning timeline items into clear temporal buckets anchored around today.
 *
 * @property overdueTasks Incomplete tasks whose scheduled date is strictly before today.
 * @property nearUpcomingDays Items from today through [nearWindowDays] (inclusive), sorted ascending.
 * @property farFutureDays Items strictly beyond [nearWindowDays], sorted ascending.
 * @property pastDays Past items (excluding [overdueTasks]), sorted descending (most recent past first).
 */
data class PartitionedTimeline(
    val overdueTasks: List<TaskDto>,
    val nearUpcomingDays: List<TimelineDayGroup>,
    val farFutureDays: List<TimelineDayGroup>,
    val pastDays: List<TimelineDayGroup>
)

/**
 * Computes the effective timestamp (deadline for tasks if present, otherwise [TaskDto.startTime]).
 */
fun TaskDto.effectiveTimelineTimeMs(): Long {
    return (specificDetails as? ItemDetails.Task)?.deadline ?: startTime
}

/**
 * Partitions a flat list of tasks/events into Overdue, Near Upcoming (`0..nearWindowDays`),
 * Far Future (`> nearWindowDays`), and Past (`< 0`) buckets anchored to [todayDate].
 *
 * @param tasks Input list of tasks/events.
 * @param todayDate Current calendar date in [timeZone].
 * @param timeZone Time zone used for date boundary calculations.
 * @param nearWindowDays Number of days ahead considered "near upcoming" (default `30`).
 * @return A [PartitionedTimeline] with sorted day groups.
 */
fun partitionTimelineTasks(
    tasks: List<TaskDto>,
    todayDate: LocalDate,
    timeZone: TimeZone,
    nearWindowDays: Int = 30
): PartitionedTimeline {
    val overdue = mutableListOf<Pair<Long, TaskDto>>()
    val nearList = mutableListOf<Triple<LocalDate, Long, TaskDto>>()
    val farList = mutableListOf<Triple<LocalDate, Long, TaskDto>>()
    val pastList = mutableListOf<Triple<LocalDate, Long, TaskDto>>()

    for (task in tasks) {
        val effectiveMs = task.effectiveTimelineTimeMs()
        val taskDate = Instant.fromEpochMilliseconds(effectiveMs).toLocalDateTime(timeZone).date
        val dayOffset = todayDate.daysUntil(taskDate)

        when {
            dayOffset < 0 && task.type == TaskType.TASK && task.status != TaskStatus.COMPLETED -> {
                overdue.add(effectiveMs to task)
            }
            dayOffset < 0 -> {
                pastList.add(Triple(taskDate, effectiveMs, task))
            }
            dayOffset <= nearWindowDays -> {
                nearList.add(Triple(taskDate, effectiveMs, task))
            }
            else -> {
                farList.add(Triple(taskDate, effectiveMs, task))
            }
        }
    }

    val overdueTasks = overdue.sortedBy { it.first }.map { it.second }

    val nearUpcomingDays = nearList
        .sortedBy { it.second }
        .groupBy { it.first }
        .map { (date, entries) ->
            TimelineDayGroup(
                date = date,
                dayOffset = todayDate.daysUntil(date),
                firstTaskTimeMs = entries.first().second,
                tasks = entries.map { it.third }
            )
        }

    val farFutureDays = farList
        .sortedBy { it.second }
        .groupBy { it.first }
        .map { (date, entries) ->
            TimelineDayGroup(
                date = date,
                dayOffset = todayDate.daysUntil(date),
                firstTaskTimeMs = entries.first().second,
                tasks = entries.map { it.third }
            )
        }

    val pastDays = pastList
        .sortedByDescending { it.second }
        .groupBy { it.first }
        .map { (date, entries) ->
            TimelineDayGroup(
                date = date,
                dayOffset = todayDate.daysUntil(date),
                firstTaskTimeMs = entries.first().second,
                tasks = entries.map { it.third }
            )
        }

    return PartitionedTimeline(
        overdueTasks = overdueTasks,
        nearUpcomingDays = nearUpcomingDays,
        farFutureDays = farFutureDays,
        pastDays = pastDays
    )
}

/**
 * Formats a localized relative time badge (e.g., "Today", "In 3 days", "In 5 months", "2 days ago").
 *
 * @param dayOffset Signed day difference from today.
 * @return Localized human-readable relative distance string.
 */
@Composable
fun formatRelativeDayBadge(dayOffset: Int): String {
    return when {
        dayOffset == 0 -> stringResource(Res.string.today)
        dayOffset == 1 -> stringResource(Res.string.tomorrow)
        dayOffset == -1 -> stringResource(Res.string.relative_yesterday)
        dayOffset in 2..13 -> stringResource(Res.string.relative_in_days, dayOffset)
        dayOffset in 14..29 -> stringResource(Res.string.relative_in_weeks, ((dayOffset + 3) / 7).coerceAtLeast(2))
        dayOffset in 30..364 -> stringResource(Res.string.relative_in_months, ((dayOffset + 15) / 30).coerceAtLeast(1))
        dayOffset >= 365 -> stringResource(Res.string.relative_in_years, ((dayOffset + 182) / 365).coerceAtLeast(1))
        else -> {
            val absDiff = abs(dayOffset)
            when {
                absDiff in 2..13 -> stringResource(Res.string.relative_days_ago, absDiff)
                absDiff in 14..29 -> stringResource(Res.string.relative_weeks_ago, ((absDiff + 3) / 7).coerceAtLeast(2))
                else -> stringResource(Res.string.relative_months_ago, ((absDiff + 15) / 30).coerceAtLeast(1))
            }
        }
    }
}

/**
 * Formats a clear day-group header title (e.g., "Today • 21 Dec", "Monday, 28 Dec").
 *
 * @param group The [TimelineDayGroup] to format.
 * @return Localized day header label.
 */
@Composable
fun formatDayGroupTitle(group: TimelineDayGroup): String {
    val shortDate = formatShortDate(group.firstTaskTimeMs)
    return when (group.dayOffset) {
        0 -> "${stringResource(Res.string.today)} • $shortDate"
        1 -> "${stringResource(Res.string.tomorrow)} • $shortDate"
        -1 -> "${stringResource(Res.string.relative_yesterday)} • $shortDate"
        else -> "${formatDayName(group.firstTaskTimeMs)}, $shortDate"
    }
}

/**
 * Collapsible section header used for Overdue, Later (30+ days), and Past timeline sections.
 *
 * @param title Section title.
 * @param count Number of items contained in this section.
 * @param subtitle Optional hint such as the nearest upcoming date/countdown.
 * @param isExpanded Whether the section is currently expanded.
 * @param accentColor Accent color used for the border and count pill.
 * @param onToggle Click handler to expand/collapse the section.
 */
@Composable
fun CollapsibleTimelineSectionHeader(
    title: String,
    count: Int,
    subtitle: String? = null,
    isExpanded: Boolean,
    accentColor: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accentColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = stringResource(Res.string.timeline_items_count, count),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Calm status banner shown at the top of the timeline when Today or the next 30 days have no items,
 * orienting the user and showing when the next scheduled item occurs.
 *
 * @param title Primary status message (e.g., "Nothing scheduled today").
 * @param subtitle Optional secondary hint pointing to the next upcoming item.
 * @param modifier Optional modifier.
 */
@Composable
fun TimelineStatusBanner(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.EventAvailable,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
