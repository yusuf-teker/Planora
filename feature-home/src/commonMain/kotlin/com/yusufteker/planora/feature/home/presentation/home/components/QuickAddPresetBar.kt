package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.core.ui.components.bounceClick
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import org.jetbrains.compose.resources.stringResource
import planora.core.generated.resources.Res
import planora.core.generated.resources.quick_add_bar_title
import planora.core.generated.resources.quick_add_daily_limit_badge
import planora.core.generated.resources.quick_add_manage_action
import planora.core.generated.resources.quick_add_suggested_badge

/**
 * Compact single-row horizontal bar displayed on the Home screen for 1-tap launching
 * of recurring-style Quick Event Add cards (e.g. Tennis, Pilates, Fitness).
 *
 * Shows saved user templates first; falls back to offline 90-day auto-detected
 * suggestions when the user has not saved any templates yet.
 */
@Composable
fun QuickAddPresetBar(
    savedPresets: List<QuickEventPreset>,
    suggestedPresets: List<QuickEventPreset>,
    isPremium: Boolean,
    usedTodayCount: Int,
    onPresetClick: (QuickEventPreset) -> Unit,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayedPresets = savedPresets.ifEmpty { suggestedPresets }
    val isQuotaLocked = !isPremium && usedTodayCount >= SessionPreferences.DEFAULT_QUICK_ADD_DAILY_LIMIT_FREE
    val remainingFree = (SessionPreferences.DEFAULT_QUICK_ADD_DAILY_LIMIT_FREE - usedTodayCount).coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(Res.string.quick_add_bar_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isPremium) {
                    Surface(
                        color = if (isQuotaLocked) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.quick_add_daily_limit_badge, remainingFree),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isQuotaLocked) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onManageClick)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(Res.string.quick_add_manage_action),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(displayedPresets, key = { it.id }) { preset ->
                val accent = QuickPresetVisuals.accentColorOrDefault(preset.color)
                val icon = QuickPresetVisuals.iconForKey(preset.iconKey)
                val firstSlot = preset.timeSlots.firstOrNull()?.toCompactString()

                Surface(
                    modifier = Modifier
                        .height(34.dp)
                        .bounceClick()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPresetClick(preset) },
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.12f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = accent.copy(alpha = if (preset.isSuggested) 0.25f else 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isQuotaLocked) Icons.Default.Lock else icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = preset.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (preset.isSuggested) {
                            Text(
                                text = "• ${stringResource(Res.string.quick_add_suggested_badge)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = accent
                            )
                        } else if (firstSlot != null) {
                            Text(
                                text = firstSlot,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "quick_add_manage_chip") {
                Surface(
                    modifier = Modifier
                        .height(34.dp)
                        .bounceClick()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onManageClick),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        if (displayedPresets.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.quick_add_manage_action),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
