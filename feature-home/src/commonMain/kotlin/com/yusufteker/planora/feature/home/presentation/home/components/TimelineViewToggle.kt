package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yusufteker.planora.core.utils.TimelineViewOption
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.timeline_option_calendar
import planora.core.generated.resources.timeline_option_date
import planora.core.generated.resources.timeline_option_goals
import planora.core.generated.resources.timeline_option_tasks

/**
 * Animated 4-way segmented control for switching Home screen modes:
 * Timeline ([TimelineViewOption.DATE]), Calendar ([TimelineViewOption.CALENDAR]),
 * Tasks ([TimelineViewOption.TASKS]), and Goals ([TimelineViewOption.GOALS]).
 *
 * Uses compact icons for unselected tabs and expands the active tab to show icon + label
 * when horizontal space permits, falling back smoothly to icon-only on narrow widths.
 *
 * @param selected Currently active [TimelineViewOption].
 * @param onSelected Invoked when the user taps a mode segment.
 * @param modifier External layout modifier.
 */
@Composable
fun TimelineViewToggle(
    selected: TimelineViewOption,
    onSelected: (TimelineViewOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = TimelineViewOption.entries
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp)
    ) {
        val showActiveLabel = maxWidth >= 188.dp
        val inactiveWidth = if (showActiveLabel) {
            maxWidth / 5.1f
        } else {
            maxWidth / options.size
        }
        val activeWidth = if (showActiveLabel) {
            maxWidth - (inactiveWidth * (options.size - 1))
        } else {
            inactiveWidth
        }

        val indicatorOffset by animateDpAsState(
            targetValue = inactiveWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "timelineToggleOffset"
        )

        val indicatorWidth by animateDpAsState(
            targetValue = activeWidth,
            animationSpec = spring(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "timelineToggleWidth"
        )

        // Smoothly moving indicator background
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(indicatorWidth)
                .height(32.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary
                        )
                    )
                )
        )

        // Options Row
        Row(
            modifier = Modifier.width(maxWidth),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val isSelected = selected == option
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 220),
                    label = "timelineToggleContentColor"
                )
                val segmentWidth by animateDpAsState(
                    targetValue = if (isSelected) activeWidth else inactiveWidth,
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "timelineToggleSegmentWidth"
                )

                val icon = when (option) {
                    TimelineViewOption.DATE -> Icons.AutoMirrored.Filled.ViewList
                    TimelineViewOption.CALENDAR -> Icons.Default.CalendarMonth
                    TimelineViewOption.TASKS -> Icons.Default.TaskAlt
                    TimelineViewOption.GOALS -> Icons.Default.Flag
                }
                val label = when (option) {
                    TimelineViewOption.DATE -> stringResource(Res.string.timeline_option_date)
                    TimelineViewOption.CALENDAR -> stringResource(Res.string.timeline_option_calendar)
                    TimelineViewOption.TASKS -> stringResource(Res.string.timeline_option_tasks)
                    TimelineViewOption.GOALS -> stringResource(Res.string.timeline_option_goals)
                }

                Box(
                    modifier = Modifier
                        .width(segmentWidth)
                        .height(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelected(option) }
                        )
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        AnimatedVisibility(
                            visible = isSelected && showActiveLabel,
                            enter = fadeIn(tween(180)) + expandHorizontally(),
                            exit = fadeOut(tween(120)) + shrinkHorizontally()
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
}
