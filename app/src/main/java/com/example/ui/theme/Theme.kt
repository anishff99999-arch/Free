package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.ThemeMode

private val CosmicDarkColorScheme = darkColorScheme(
    primary = NovaViolet,
    onPrimary = Color(0xFF140836),
    primaryContainer = NovaVioletContainer,
    onPrimaryContainer = Color(0xFFECE6FF),
    secondary = NovaBlue,
    onSecondary = Color(0xFF061E42),
    secondaryContainer = NovaBlueContainer,
    onSecondaryContainer = Color(0xFFDCEBFF),
    tertiary = NovaCyan,
    onTertiary = Color(0xFF032630),
    tertiaryContainer = NovaCyanContainer,
    onTertiaryContainer = Color(0xFFCFFAFE),
    background = CosmicBackground,
    onBackground = CosmicTextPrimary,
    surface = CosmicSurface,
    onSurface = CosmicTextPrimary,
    surfaceVariant = CosmicSurfaceVariant,
    onSurfaceVariant = CosmicTextSecondary,
    outline = CosmicOutline,
    error = NovaError,
    onError = Color.White
)

private val AuroraLightColorScheme = lightColorScheme(
    primary = AuroraViolet,
    onPrimary = Color.White,
    primaryContainer = AuroraVioletContainer,
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = AuroraBlue,
    onSecondary = Color.White,
    secondaryContainer = AuroraBlueContainer,
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = AuroraCyan,
    onTertiary = Color.White,
    tertiaryContainer = AuroraCyanContainer,
    onTertiaryContainer = Color(0xFF164E63),
    background = AuroraBackground,
    onBackground = AuroraTextPrimary,
    surface = AuroraSurface,
    onSurface = AuroraTextPrimary,
    surfaceVariant = AuroraSurfaceVariant,
    onSurfaceVariant = AuroraTextSecondary,
    outline = AuroraOutline,
    error = NovaError,
    onError = Color.White
)

private val NovaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun NovaFlowTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (useDark) CosmicDarkColorScheme else AuroraLightColorScheme,
        typography = NovaTypography,
        shapes = NovaShapes,
        content = content
    )
}
