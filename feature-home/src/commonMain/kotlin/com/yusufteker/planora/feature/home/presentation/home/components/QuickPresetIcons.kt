package com.yusufteker.planora.feature.home.presentation.home.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.yusufteker.planora.core.theme.PlanoraColors

/**
 * Shared icon and accent color palette for Quick Event Add Cards.
 */
object QuickPresetVisuals {

    val iconOptions: List<Pair<String, ImageVector>> = listOf(
        "sports_tennis" to Icons.Default.SportsTennis,
        "self_improvement" to Icons.Default.SelfImprovement,
        "fitness_center" to Icons.Default.FitnessCenter,
        "directions_run" to Icons.Default.DirectionsRun,
        "pool" to Icons.Default.Pool,
        "local_cafe" to Icons.Default.LocalCafe,
        "groups" to Icons.Default.Groups,
        "school" to Icons.Default.School,
        "event" to Icons.Default.Event
    )

    val colorHexOptions: List<String> = listOf(
        "#4F46E5",
        "#0EA5E9",
        "#10B981",
        "#F59E0B",
        "#EF4444",
        "#EC4899",
        "#8B5CF6"
    )

    /**
     * Resolves an [ImageVector] for the stored [iconKey], falling back to [Icons.Default.Event].
     */
    fun iconForKey(iconKey: String): ImageVector {
        return iconOptions.firstOrNull { it.first == iconKey }?.second ?: Icons.Default.Event
    }

    /**
     * Parses a `#RRGGBB` hex string safely, returning [PlanoraColors.EventColor] when null/invalid.
     */
    fun accentColorOrDefault(colorHex: String?): Color {
        if (colorHex.isNullOrBlank()) return PlanoraColors.EventColor
        val cleaned = colorHex.removePrefix("#")
        return runCatching {
            val rgb = cleaned.toLong(16)
            when (cleaned.length) {
                6 -> Color(0xFF000000L or rgb)
                8 -> Color(rgb)
                else -> PlanoraColors.EventColor
            }
        }.getOrDefault(PlanoraColors.EventColor)
    }
}
