package com.scannervan.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.scannervan.app.data.ThemeMode

val Cobalt = Color(0xFF1F4FD8)
val Navy = Color(0xFF0B1B3A)
val BlueTint = Color(0xFFEEF3FD)
val DividerGrey = Color(0xFFE3E7EF)

val LocalDarkTheme = staticCompositionLocalOf { false }

/** Restrained status colours, adjusted for light and dark surfaces. */
object StatusColors {
    val good: Color
        @androidx.compose.runtime.Composable get() = if (LocalDarkTheme.current) Color(0xFF4CC38A) else Color(0xFF1E8E5A)
    val amber: Color
        @androidx.compose.runtime.Composable get() = if (LocalDarkTheme.current) Color(0xFFE0B04A) else Color(0xFFB7791F)
    val red: Color
        @androidx.compose.runtime.Composable get() = if (LocalDarkTheme.current) Color(0xFFF0837F) else Color(0xFFC53030)
}

private val LightScheme = lightColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Navy,
    secondary = Color(0xFF4A5675),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6FF),
    onSecondaryContainer = Navy,
    tertiary = Color(0xFF0F7C8C),
    onTertiary = Color.White,
    background = Color.White,
    onBackground = Navy,
    surface = Color.White,
    onSurface = Navy,
    surfaceVariant = BlueTint,
    onSurfaceVariant = Color(0xFF4A5675),
    outline = Color(0xFF8A94AD),
    outlineVariant = DividerGrey,
    error = Color(0xFFC53030),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF86A6FF),
    onPrimary = Color(0xFF0A1A4A),
    primaryContainer = Color(0xFF1F3366),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFF9AA6C4),
    onSecondary = Color(0xFF0F1626),
    secondaryContainer = Color(0xFF243256),
    onSecondaryContainer = Color(0xFFE6EBF7),
    tertiary = Color(0xFF5CC8D6),
    onTertiary = Color(0xFF00363D),
    background = Color(0xFF0F1626),
    onBackground = Color(0xFFE6EBF7),
    surface = Color(0xFF0F1626),
    onSurface = Color(0xFFE6EBF7),
    surfaceVariant = Color(0xFF1A2440),
    onSurfaceVariant = Color(0xFF9AA6C4),
    outline = Color(0xFF6C7899),
    outlineVariant = Color(0xFF2A3350),
    error = Color(0xFFF0837F),
)

private val BaseTypography = Typography()
private val AppTypography = BaseTypography.copy(
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun ScannerVanTheme(themeMode: ThemeMode = ThemeMode.Light, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller?.isAppearanceLightStatusBars = !dark
                controller?.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
