package com.ishar.mangahero.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ishar.mangahero.data.LocalUserFeatures
import com.ishar.mangahero.data.ThemeMode

/**
 * Manga Hero design system (1.9.0, chosen by Ishar: light + night, one design
 * language). Warm paper in the light, neutral ink-black at night, ONE
 * indigo accent (1.9.1, Ishar's pick over vermilion), no gradients, flat
 * surfaces with hairlines that read clearly on paper; covers are
 * the only color. Every screen reads these Material roles — no hardcoded
 * colors outside this file except content that sits on cover art itself.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF3949AB),
    onPrimary = Color(0xFFF7F8FF),
    primaryContainer = Color(0xFFDDE3FA),
    onPrimaryContainer = Color(0xFF1E2A6B),
    secondary = Color(0xFF6B6252),
    onSecondary = Color(0xFFFFFBF3),
    secondaryContainer = Color(0xFFEFE7D8),
    onSecondaryContainer = Color(0xFF3A342A),
    tertiary = Color(0xFF6B6252),
    onTertiary = Color(0xFFFFFBF3),
    tertiaryContainer = Color(0xFFEFE7D8),
    onTertiaryContainer = Color(0xFF3A342A),
    background = Color(0xFFF7F2E9),
    onBackground = Color(0xFF1D1912),
    surface = Color(0xFFFBF6EC),
    onSurface = Color(0xFF1D1912),
    surfaceVariant = Color(0xFFEFE7D8),
    onSurfaceVariant = Color(0xFF6B6252),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFDF8),
    surfaceContainer = Color(0xFFF8F1E2),
    surfaceContainerHigh = Color(0xFFEFE7D8),
    surfaceContainerHighest = Color(0xFFE7DCC6),
    outline = Color(0xFF8A7C66),
    outlineVariant = Color(0xFFB7A686),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFF8F0),
    errorContainer = Color(0xFFF6D9D2),
    onErrorContainer = Color(0xFF5C140E),
    scrim = Color(0xFF1D1912)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93A5F5),
    onPrimary = Color(0xFF131A42),
    primaryContainer = Color(0xFF2A3470),
    onPrimaryContainer = Color(0xFFDDE3FA),
    secondary = Color(0xFFC9BFA9),
    onSecondary = Color(0xFF1C1A17),
    secondaryContainer = Color(0xFF26231F),
    onSecondaryContainer = Color(0xFFF2EDE3),
    tertiary = Color(0xFFC9BFA9),
    onTertiary = Color(0xFF1C1A17),
    tertiaryContainer = Color(0xFF26231F),
    onTertiaryContainer = Color(0xFFF2EDE3),
    background = Color(0xFF100F0E),
    onBackground = Color(0xFFF2EDE3),
    surface = Color(0xFF171512),
    onSurface = Color(0xFFF2EDE3),
    surfaceVariant = Color(0xFF26231F),
    onSurfaceVariant = Color(0xFFD3C9B6),
    surfaceContainerLowest = Color(0xFF0B0A09),
    surfaceContainerLow = Color(0xFF141210),
    surfaceContainer = Color(0xFF1C1A17),
    surfaceContainerHigh = Color(0xFF26231F),
    surfaceContainerHighest = Color(0xFF302C26),
    outline = Color(0xFF6B6355),
    outlineVariant = Color(0xFF524B40),
    error = Color(0xFFF2B8B0),
    onError = Color(0xFF5C140E),
    errorContainer = Color(0xFF5C1A12),
    onErrorContainer = Color(0xFFF6D9D2),
    scrim = Color(0xFF000000)
)

// One type scale: tight titles, roomy body, tabular figures everywhere so
// chapter numbers, counts, progress and the Band chip never jitter.
private fun tabular(style: TextStyle) = style.copy(fontFeatureSettings = "tnum")

private val HeroTypography = Typography(
    headlineSmall = tabular(TextStyle(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)),
    titleLarge = tabular(TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)),
    titleMedium = tabular(TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)),
    titleSmall = tabular(TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)),
    bodyLarge = tabular(TextStyle(fontSize = 16.sp, lineHeight = 23.sp)),
    bodyMedium = tabular(TextStyle(fontSize = 14.sp, lineHeight = 20.sp)),
    bodySmall = tabular(TextStyle(fontSize = 12.sp, lineHeight = 17.sp)),
    labelLarge = tabular(TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)),
    labelMedium = tabular(TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)),
    labelSmall = tabular(TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium))
)

// Printed-book corners: covers and chips stay nearly square, cards and
// dialogs get a small radius, nothing floats with a big soft corner.
private val HeroShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

/** Current theme choice plus its setter, for the settings surface. */
class ThemeModeState(val mode: ThemeMode, val setMode: (ThemeMode) -> Unit)

val LocalThemeMode = compositionLocalOf<ThemeModeState> {
    error("LocalThemeMode not provided")
}

@Composable
fun MangaHeroTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val features = remember(context) { LocalUserFeatures(context) }
    var mode by remember(features) { mutableStateOf(features.themeMode()) }
    val dark = when (mode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val state = remember(mode, features) {
        ThemeModeState(mode) { chosen ->
            features.setThemeMode(chosen)
            mode = chosen
        }
    }
    // Status/navigation bar icons must stay readable on paper and on ink.
    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    CompositionLocalProvider(
        LocalThemeMode provides state
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = HeroTypography,
            shapes = HeroShapes,
            content = content
        )
    }
}
