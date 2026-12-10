package com.yusufteker.planora.admin.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AdminColors {
    val TealPrimary = Color(0xFF14B8A6)
    val TealLight = Color(0xFF2DD4BF)
    val IndigoSecondary = Color(0xFF6366F1)
    val AmberAccent = Color(0xFFF59E0B)
    val RoseError = Color(0xFFF43F5E)
    val EmeraldSuccess = Color(0xFF10B981)

    val DarkBg = Color(0xFF0B0F19)
    val DarkSurface = Color(0xFF121826)
    val DarkSurfaceVariant = Color(0xFF1A2234)
    val DarkOutline = Color(0xFF2B354B)

    val LightBg = Color(0xFFF4F7FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE9EFF7)
    val LightOutline = Color(0xFFD0D9E6)
}

private val AdminDarkColorScheme = darkColorScheme(
    primary = AdminColors.TealLight,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = AdminColors.IndigoSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF312E81),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = AdminColors.AmberAccent,
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = AdminColors.DarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = AdminColors.DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = AdminColors.DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = AdminColors.DarkOutline,
    error = AdminColors.RoseError,
    onError = Color.White
)

private val AdminLightColorScheme = lightColorScheme(
    primary = Color(0xFF0D9488),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF134E4A),
    secondary = AdminColors.IndigoSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = AdminColors.LightBg,
    onBackground = Color(0xFF0F172A),
    surface = AdminColors.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = AdminColors.LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF475569),
    outline = AdminColors.LightOutline,
    error = Color(0xFFE11D48),
    onError = Color.White
)

@Composable
fun PlanoraAdminTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AdminDarkColorScheme else AdminLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
