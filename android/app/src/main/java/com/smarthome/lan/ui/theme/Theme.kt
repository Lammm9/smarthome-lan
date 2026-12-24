package com.smarthome.lan.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Local-first smart home palette inspired by Xiaomi Home & Smart Life:
// clean soft surfaces, calm teal-blue primary, crisp LAN status accents.
val BrandPrimary = Color(0xFF0A84FF)
val BrandPrimaryDark = Color(0xFF3A9EFF)
val BrandTeal = Color(0xFF00BFA5)
val LanGreen = Color(0xFF00C853)
val LanAmber = Color(0xFFFFAB00)
val LanRed = Color(0xFFE53935)
val HumidityBlue = Color(0xFF0288D1)
val TempOrange = Color(0xFFF57C00)

// Backward-compatible alias used by older components
val AccentBlue = BrandPrimary

enum class ThemeMode(val prefValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPref(value: String?): ThemeMode = entries.firstOrNull { it.prefValue == value } ?: SYSTEM
    }
}

private val DarkColors = darkColorScheme(
    primary = BrandPrimaryDark,
    onPrimary = Color(0xFF001C36),
    primaryContainer = Color(0xFF0B3A63),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = BrandTeal,
    onSecondary = Color(0xFF00251F),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EBF2),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFE6EBF2),
    surfaceVariant = Color(0xFF212833),
    onSurfaceVariant = Color(0xFF9AA5B4),
    outlineVariant = Color(0xFF2C3440),
    error = LanRed,
)

private val LightColors = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F2FF),
    onPrimaryContainer = Color(0xFF00315C),
    secondary = BrandTeal,
    onSecondary = Color.White,
    background = Color(0xFFF3F5F8),
    onBackground = Color(0xFF161B22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161B22),
    surfaceVariant = Color(0xFFEAEEF4),
    onSurfaceVariant = Color(0xFF5D6878),
    outlineVariant = Color(0xFFDDE3EB),
    error = LanRed,
)

private val LocalHomeTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun SmartHomeTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    darkTheme: Boolean = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    },
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = LocalHomeTypography,
        content = content,
    )
}
