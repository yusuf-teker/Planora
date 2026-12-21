package com.yusufteker.planora.feature.home.presentation.plan_room_detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.yusufteker.planora.core.ui.components.getOptimizedCloudinaryUrl
import com.yusufteker.planora.core.ui.components.getOptimizedEventPhotoUrl
import com.yusufteker.planora.core.utils.formatTime
import com.yusufteker.planora.feature.home.presentation.components.EmptyStateComponent
import com.yusufteker.planora.shared.api.ItemDetails
import com.yusufteker.planora.shared.api.TaskDto
import com.yusufteker.planora.shared.api.TaskParticipantDto
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.UserProfileResponse
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.*

/**
 * Chronological photo-only timeline feed for shared events in a Plan Room.
 *
 * Filters the room's tasks to only [TaskType.EVENT] items that have an uploaded moment photo,
 * groups them by date (newest first), and displays each event's title, participants, and moment photo.
 *
 * @param tasks All tasks/events currently belonging to the room (after search & member filters).
 * @param memberProfiles Lookup map of room member profiles by user ID.
 * @param onEventClick Callback invoked when the user taps an event header to open Event Detail.
 */
@Composable
fun RoomPhotoTimelineComponent(
    tasks: List<TaskDto>,
    memberProfiles: Map<Int, UserProfileResponse>,
    onEventClick: (TaskDto) -> Unit
) {
    val listState = rememberLazyListState()
    val timeZone = remember { TimeZone.currentSystemDefault() }
    val today = remember {
        val nowMs = com.yusufteker.planora.core.utils.getCurrentTimeMs()
        Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(timeZone).date
    }

    var fullScreenPhotoEvent by remember { mutableStateOf<TaskDto?>(null) }

    val photoEvents = remember(tasks) {
        tasks
            .filter { task ->
                task.type == TaskType.EVENT &&
                    !(task.specificDetails as? ItemDetails.Event)?.photoUrl.isNullOrBlank()
            }
            .sortedByDescending { it.startTime }
    }

    if (photoEvents.isEmpty()) {
        EmptyStateComponent(
            icon = Icons.Default.PhotoLibrary,
            title = stringResource(Res.string.room_photos_empty_title),
            description = stringResource(Res.string.room_photos_empty_desc),
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val groupedEvents = remember(photoEvents) {
        photoEvents.groupBy { event ->
            Instant.fromEpochMilliseconds(event.startTime).toLocalDateTime(timeZone).date
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        groupedEvents.forEach { (date, eventsForDate) ->
            item(key = "photo_header_$date") {
                PhotoTimelineDateHeader(date = date, isToday = date == today)
            }
            items(eventsForDate, key = { "photo_${it.id}" }) { event ->
                RoomPhotoTimelineCard(
                    event = event,
                    memberProfiles = memberProfiles,
                    onEventClick = { onEventClick(event) },
                    onPhotoClick = { fullScreenPhotoEvent = event }
                )
            }
        }
    }

    fullScreenPhotoEvent?.let { selectedEvent ->
        val photoUrl = (selectedEvent.specificDetails as? ItemDetails.Event)?.photoUrl
        if (!photoUrl.isNullOrBlank()) {
            Dialog(
                onDismissRequest = { fullScreenPhotoEvent = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.94f))
                        .clickable { fullScreenPhotoEvent = null },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = getOptimizedEventPhotoUrl(photoUrl, maxWidth = 1080),
                        contentDescription = selectedEvent.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        contentScale = ContentScale.Fit
                    )
                    IconButton(
                        onClick = { fullScreenPhotoEvent = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.cancel),
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = selectedEvent.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val uploaderName = (selectedEvent.specificDetails as? ItemDetails.Event)?.photoUploadedByName
                        if (!uploaderName.isNullOrBlank()) {
                            Text(
                                text = stringResource(Res.string.event_photo_uploaded_by, uploaderName),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomPhotoTimelineCard(
    event: TaskDto,
    memberProfiles: Map<Int, UserProfileResponse>,
    onEventClick: () -> Unit,
    onPhotoClick: () -> Unit
) {
    val eventDetails = event.specificDetails as? ItemDetails.Event ?: return
    val photoUrl = eventDetails.photoUrl ?: return

    val displayParticipants: List<TaskParticipantDto> = remember(event.participants, event.creatorId, memberProfiles) {
        if (event.participants.isNotEmpty()) {
            event.participants
        } else {
            val creator = memberProfiles[event.creatorId]
            if (creator != null) {
                listOf(
                    TaskParticipantDto(
                        userId = creator.id,
                        name = creator.name,
                        avatarId = creator.avatarId,
                        profileImageUrl = creator.profileImageUrl
                    )
                )
            } else {
                emptyList()
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Event Header (Event Name, Time, Location)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onEventClick)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = formatTime(event.startTime),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!eventDetails.location.isNullOrBlank()) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = eventDetails.location!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = stringResource(Res.string.event_photo_view_event),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Participants Row (Katılanlar)
            if (displayParticipants.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                        displayParticipants.take(4).forEach { participant ->
                            val resolvedImageUrl = participant.profileImageUrl
                                ?: memberProfiles[participant.userId]?.profileImageUrl
                            if (!resolvedImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = getOptimizedCloudinaryUrl(resolvedImageUrl),
                                    contentDescription = participant.name,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = participant.name.take(1).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                    val namesSummary = remember(displayParticipants) {
                        val visible = displayParticipants.take(3).joinToString(", ") { it.name }
                        val extra = displayParticipants.size - 3
                        if (extra > 0) "$visible +$extra" else visible
                    }
                    Text(
                        text = namesSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Event Moment Photo (O Anın Fotosu)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .clickable(onClick = onPhotoClick)
            ) {
                AsyncImage(
                    model = getOptimizedEventPhotoUrl(photoUrl, maxWidth = 800),
                    contentDescription = event.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            // Subtle Uploader Footer
            if (!eventDetails.photoUploadedByName.isNullOrBlank()) {
                Text(
                    text = stringResource(Res.string.event_photo_uploaded_by, eventDetails.photoUploadedByName!!),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PhotoTimelineDateHeader(date: LocalDate, isToday: Boolean) {
    val dateText = if (isToday) {
        stringResource(Res.string.today)
    } else {
        "${date.dayOfMonth} ${photoTimelineMonthName(date.monthNumber)} ${date.year}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        )
        Text(
            text = dateText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun photoTimelineMonthName(month: Int): String {
    return when (month) {
        1 -> stringResource(Res.string.month_jan)
        2 -> stringResource(Res.string.month_feb)
        3 -> stringResource(Res.string.month_mar)
        4 -> stringResource(Res.string.month_apr)
        5 -> stringResource(Res.string.month_may)
        6 -> stringResource(Res.string.month_jun)
        7 -> stringResource(Res.string.month_jul)
        8 -> stringResource(Res.string.month_aug)
        9 -> stringResource(Res.string.month_sep)
        10 -> stringResource(Res.string.month_oct)
        11 -> stringResource(Res.string.month_nov)
        12 -> stringResource(Res.string.month_dec)
        else -> ""
    }
}
