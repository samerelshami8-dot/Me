package com.jack.youtuberadio.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF5A5F),
    onPrimary = Color(0xFF2B0003),
    primaryContainer = Color(0xFF5C1418),
    onPrimaryContainer = Color(0xFFFFDAD9),
    secondary = Color(0xFFFFB86B),
    onSecondary = Color(0xFF2E1500),
    tertiary = Color(0xFF8AB4FF),
    background = Color(0xFF0E0F13),
    onBackground = Color(0xFFE8E8EE),
    surface = Color(0xFF0E0F13),
    onSurface = Color(0xFFE8E8EE),
    surfaceVariant = Color(0xFF22252E),
    onSurfaceVariant = Color(0xFFB4B7C2),
    surfaceContainer = Color(0xFF17191F),
    surfaceContainerHigh = Color(0xFF1D2027),
    surfaceContainerHighest = Color(0xFF252830),
    surfaceContainerLow = Color(0xFF13151A),
    outline = Color(0xFF3A3D47),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFD32F3A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD9),
    onPrimaryContainer = Color(0xFF40000A),
    secondary = Color(0xFFB85C00),
    tertiary = Color(0xFF3A5BA8),
    background = Color(0xFFFBF8F8),
    surface = Color(0xFFFBF8F8),
    surfaceContainer = Color(0xFFF2EEEE),
    surfaceContainerHigh = Color(0xFFECE8E8),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
    )
}

/** themeMode: 0 = system, 1 = light, 2 = dark */
@Composable
fun YouTubeRadioTheme(
    themeMode: Int = 0,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content,
    )
}
