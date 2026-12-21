package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.yusufteker.planora.core.theme.PlanoraColors
import com.yusufteker.planora.core.theme.getTaskTypeColor
import com.yusufteker.planora.core.ui.components.AvatarImage
import com.yusufteker.planora.core.ui.components.getOptimizedCloudinaryUrl
import com.yusufteker.planora.core.utils.formatShortDate
import com.yusufteker.planora.core.utils.formatTime
import com.yusufteker.planora.shared.api.ItemDetails
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskStatus
import com.yusufteker.planora.shared.api.TaskType
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.task_all_day
import planora.core.generated.resources.task_status_completed_upper
import planora.core.generated.resources.timeline_type_event
import planora.core.generated.resources.timeline_type_note
import planora.core.generated.resources.timeline_type_task

/**
 * Timeline card component with structurally distinct visual anatomy for Events vs Tasks:
 * - **Events** display a vertical Indigo accent bar, time-range column, localized "Event/Etkinlik"
 *   badge, optional photo indicator, and location.
 * - **Tasks** display an interactive circular completion checkbox, localized "Task/Görev" badge,
 *   and due time.
 *
 * @param modifier External layout modifier.
 * @param task The [TaskDto] item to render.
 * @param showDate Whether to show a compact date chip inside the card metadata row.
 * @param roomImageUrl Optional Plan Room avatar URL.
 * @param roomName Optional Plan Room display name.
 * @param sharedUserAvatar Optional shared user avatar ID.
 * @param sharedUserColor Optional shared user border color.
 * @param sharedUserProfileImageUrl Optional shared user profile image URL.
 * @param onClick Card click callback.
 * @param onToggleStatus Optional callback invoked when the user taps a Task's completion checkbox.
 */
@Composable
fun TimelineTaskCard(
    modifier: Modifier = Modifier,
    task: TaskDto,
    showDate: Boolean = false,
    roomImageUrl: String? = null,
    roomName: String? = null,
    sharedUserAvatar: String? = null,
    sharedUserColor: Color? = null,
    sharedUserProfileImageUrl: String? = null,
    onClick: () -> Unit = {},
    onToggleStatus: (() -> Unit)? = null
) {
    val isCompleted = task.status == TaskStatus.COMPLETED
    val typeColor = getTaskTypeColor(task.type)
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isCompleted) 0.72f else 1f,
        label = "timeline_card_alpha"
    )

    val borderColor = if (isCompleted) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    val startDateStr = formatShortDate(task.startTime)
    val endDateStr = task.endTime?.let { formatShortDate(it) }
    val isMultiDay = task.endTime != null && startDateStr != endDateStr
    val primaryTime = (task.specificDetails as? ItemDetails.Task)?.deadline ?: task.startTime
    val eventDetails = task.specificDetails as? ItemDetails.Event

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = animatedAlpha }
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (isCompleted) 0.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Structural Indicator: Event (Accent Bar + Time Range) vs Task (Checkbox) vs Note
            when (task.type) {
                TaskType.EVENT -> {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(PlanoraColors.EventColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.width(56.dp),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (task.isAllDay) {
                            Text(
                                text = stringResource(Res.string.task_all_day),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PlanoraColors.EventColor,
                                maxLines = 2
                            )
                        } else {
                            Text(
                                text = formatTime(task.startTime),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (task.endTime != null && !isMultiDay) {
                                Text(
                                    text = formatTime(task.endTime!!),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }

                TaskType.TASK -> {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleStatus ?: onClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isCompleted) PlanoraColors.TaskColor
                                    else PlanoraColors.TaskColor.copy(alpha = 0.08f)
                                )
                                .then(
                                    if (isCompleted) Modifier
                                    else Modifier.border(2.dp, PlanoraColors.TaskColor.copy(alpha = 0.85f), CircleShape)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                TaskType.NOTE, TaskType.FOLDER -> {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(typeColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (task.type == TaskType.NOTE) Icons.Default.Edit else Icons.Default.Group,
                            contentDescription = null,
                            tint = typeColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }
            }

            // Right: Content Column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Metadata row: Localized Type Badge + Due Time (for Tasks) + Multi-day / Date / Room / Photo + Inline Tags + Sync
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val typeLabel = when (task.type) {
                        TaskType.EVENT -> stringResource(Res.string.timeline_type_event)
                        TaskType.TASK -> stringResource(Res.string.timeline_type_task)
                        TaskType.NOTE, TaskType.FOLDER -> stringResource(Res.string.timeline_type_note)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = typeColor.copy(alpha = if (isCompleted) 0.08f else 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (task.type == TaskType.EVENT) {
                                Icon(
                                    imageVector = Icons.Default.Event,
                                    contentDescription = null,
                                    tint = typeColor,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCompleted) typeColor.copy(alpha = 0.7f) else typeColor
                            )
                        }
                    }

                    if (task.type == TaskType.TASK && !task.isAllDay) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = formatTime(primaryTime),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isMultiDay && endDateStr != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = typeColor.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = "$startDateStr - $endDateStr",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = typeColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (isCompleted) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PlanoraColors.TaskColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = stringResource(Res.string.task_status_completed_upper),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PlanoraColors.TaskColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (showDate) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = formatShortDate(primaryTime),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (task.sharedRoomIds.isNotEmpty()) {
                        if (!roomImageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = getOptimizedCloudinaryUrl(roomImageUrl),
                                contentDescription = roomName,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!roomName.isNullOrBlank()) {
                                    Text(
                                        text = roomName.take(1).uppercase(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Group,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!eventDetails?.photoUrl.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = PlanoraColors.EventColor.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    if (task.tags.isNotEmpty()) {
                        SingleLineFittingTagsRow(
                            tags = task.tags,
                            typeColor = typeColor,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    if (!task.isSynced) {
                        Icon(
                            imageVector = Icons.Default.SyncProblem,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                // Title
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        textDecoration = if (isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Location (for Events) or Description
                val locationText = eventDetails?.location?.takeIf { it.isNotBlank() }
                if (task.type == TaskType.EVENT && locationText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = locationText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (!task.description.isNullOrBlank()) {
                    Text(
                        text = task.description ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Participant Avatars
                val participantsList = task.participants
                val isShared = task.participants.size > 1 || task.sharedRoomIds.isNotEmpty()
                if (isShared || sharedUserAvatar != null || sharedUserProfileImageUrl != null) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((-6).dp)
                    ) {
                        if (sharedUserAvatar != null || sharedUserProfileImageUrl != null) {
                            AvatarImage(
                                avatarId = sharedUserAvatar,
                                profileImageUrl = sharedUserProfileImageUrl,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, sharedUserColor ?: MaterialTheme.colorScheme.surface, CircleShape)
                                    .zIndex(1f)
                            )
                        } else if (participantsList.isNotEmpty()) {
                            participantsList.take(3).forEachIndexed { index, participant ->
                                AvatarImage(
                                    avatarId = participant.avatarId,
                                    profileImageUrl = participant.profileImageUrl,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                        .zIndex(3f - index)
                                )
                            }
                            if (participantsList.size > 3) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                        .zIndex(0f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+${participantsList.size - 3}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renders tag chips horizontally on a single line, placing only as many tags as completely fit
 * within the available width without wrapping or clipping partial chips.
 *
 * @param tags Ordered list of tag names (without leading `#`).
 * @param typeColor Accent color used for tag text and subtle chip background.
 * @param modifier External layout modifier (typically `Modifier.weight(1f)` inside a metadata `Row`).
 */
@Composable
private fun SingleLineFittingTagsRow(
    tags: List<String>,
    typeColor: Color,
    modifier: Modifier = Modifier
) {
    Layout(
        modifier = modifier,
        content = {
            tags.forEach { tag ->
                Text(
                    text = "#$tag",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = typeColor.copy(alpha = 0.9f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(typeColor.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    ) { measurables, constraints ->
        val maxWidth = constraints.maxWidth
        val minTagWidthPx = 24.dp.roundToPx()
        if (maxWidth < minTagWidthPx || measurables.isEmpty()) {
            return@Layout layout(0, 0) {}
        }

        val spacingPx = 4.dp.roundToPx()
        val childConstraints = Constraints(
            minWidth = 0,
            maxWidth = maxWidth,
            minHeight = 0,
            maxHeight = constraints.maxHeight
        )

        val placed = mutableListOf<Placeable>()
        var usedWidth = 0
        var maxHeight = 0

        for (measurable in measurables) {
            val placeable = measurable.measure(childConstraints)
            val neededWidth = if (placed.isEmpty()) placeable.width else spacingPx + placeable.width
            if (usedWidth + neededWidth <= maxWidth) {
                placed.add(placeable)
                usedWidth += neededWidth
                if (placeable.height > maxHeight) {
                    maxHeight = placeable.height
                }
            } else {
                break
            }
        }

        layout(width = usedWidth.coerceAtMost(maxWidth), height = maxHeight) {
            var x = 0
            placed.forEach { placeable ->
                val y = (maxHeight - placeable.height) / 2
                placeable.placeRelative(x = x, y = y)
                x += placeable.width + spacingPx
            }
        }
    }
}
