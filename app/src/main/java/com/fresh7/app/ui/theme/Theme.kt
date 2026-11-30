package com.fresh7.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import com.fresh7.app.data.settings.ThemeMode
import com.fresh7.app.domain.model.ExpiryStatus

object Fresh7Colors {
    val DarkGreen = Color(0xFF1B5E20)
    val Green = Color(0xFF2E7D32)
    val FreshGreen = Color(0xFF43A047)
    val LightGreen = Color(0xFFC8E6C9)
    val PaleGreen = Color(0xFFE8F5E9)
    val LightGrey = Color(0xFFF3F5F3)
    val Grey = Color(0xFF6B7280)
    val Red = Color(0xFFD32F2F)
    val Orange = Color(0xFFEF6C00)
    val Yellow = Color(0xFFF9A825)
    val StatusGreen = Color(0xFF2E7D32)

    fun status(s: ExpiryStatus): Color = when (s) {
        ExpiryStatus.EXPIRED -> Red
        ExpiryStatus.TODAY -> Yellow
        ExpiryStatus.SOON -> Orange
        ExpiryStatus.LATER -> StatusGreen
    }

    /** Couleur de texte lisible sur la couleur d'état. */
    fun onStatus(s: ExpiryStatus): Color = if (s == ExpiryStatus.TODAY) Color(0xFF3E2C00) else Color.White
}

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Fresh7Colors.DarkGreen,
    onPrimary = Color.White,
    primaryContainer = Fresh7Colors.LightGreen,
    onPrimaryContainer = Color(0xFF0B2E0F),
    secondary = Fresh7Colors.FreshGreen,
    onSecondary = Color.White,
    secondaryContainer = Fresh7Colors.PaleGreen,
    onSecondaryContainer = Color(0xFF12361A),
    tertiary = Fresh7Colors.Orange,
    error = Fresh7Colors.Red,
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Fresh7Colors.LightGrey,
    surfaceContainer = Fresh7Colors.LightGrey,
    surfaceContainerLow = Color(0xFFF8FAF8),
    surfaceContainerHigh = Color(0xFFEDF1ED),
    outline = Color(0xFF9AA59A),
)

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF0B2E0F),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFA5D6A7),
    onSecondary = Color(0xFF0B2E0F),
    secondaryContainer = Color(0xFF254D2A),
    onSecondaryContainer = Color(0xFFDCEFDC),
    tertiary = Color(0xFFFFB74D),
    error = Color(0xFFEF9A9A),
    background = Color(0xFF101410),
    surface = Color(0xFF101410),
    surfaceVariant = Color(0xFF1D241D),
    surfaceContainer = Color(0xFF1A201A),
    surfaceContainerLow = Color(0xFF151A15),
    surfaceContainerHigh = Color(0xFF232B23),
)

private fun TextStyle.scaled(f: Float): TextStyle = copy(
    fontSize = if (fontSize.isSpecified) fontSize * f else fontSize,
    lineHeight = if (lineHeight.isSpecified) lineHeight * f else lineHeight,
)

private fun typography(large: Boolean): Typography {
    val base = Typography()
    if (!large) return base
    val f = 1.15f
    return Typography(
        displayLarge = base.displayLarge.scaled(f), displayMedium = base.displayMedium.scaled(f),
        displaySmall = base.displaySmall.scaled(f), headlineLarge = base.headlineLarge.scaled(f),
        headlineMedium = base.headlineMedium.scaled(f), headlineSmall = base.headlineSmall.scaled(f),
        titleLarge = base.titleLarge.scaled(f), titleMedium = base.titleMedium.scaled(f),
        titleSmall = base.titleSmall.scaled(f), bodyLarge = base.bodyLarge.scaled(f),
        bodyMedium = base.bodyMedium.scaled(f), bodySmall = base.bodySmall.scaled(f),
        labelLarge = base.labelLarge.scaled(f), labelMedium = base.labelMedium.scaled(f),
        labelSmall = base.labelSmall.scaled(f),
    )
}

@Composable
fun Fresh7Theme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    largeText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = typography(largeText),
        content = content,
    )
}
