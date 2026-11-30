package com.periscang20.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.periscang20.app.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import com.periscang20.app.data.settings.ThemeMode
import com.periscang20.app.domain.model.ExpiryStatus

/**
 * Couleurs de l'enseigne G20 : rouge (#ED1C24) et vert (#00A651), avec du blanc
 * et du gris clair. Le rouge foncé sert aux barres pour garantir la lisibilité du texte blanc.
 */
object BrandColors {
    val G20Red = Color(0xFFED1C24)
    val Primary = Color(0xFFC8101A)
    val PrimaryLight = Color(0xFFFDE4E5)
    val Green = Color(0xFF00A651)
    val GreenDark = Color(0xFF007A3D)
    val GreenLight = Color(0xFFCDEFDC)
    val GreenPale = Color(0xFFE9F7EF)
    val LightGrey = Color(0xFFF3F4F5)
    val Grey = Color(0xFF6B7280)
    val Red = Color(0xFF8E0D14)
    val Orange = Color(0xFFEF6C00)
    val Yellow = Color(0xFFF9A825)
    val StatusGreen = Color(0xFF00843F)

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
    primary = BrandColors.Primary,
    onPrimary = Color.White,
    primaryContainer = BrandColors.PrimaryLight,
    onPrimaryContainer = Color(0xFF5C0509),
    secondary = BrandColors.GreenDark,
    onSecondary = Color.White,
    secondaryContainer = BrandColors.GreenPale,
    onSecondaryContainer = Color(0xFF00391C),
    tertiary = BrandColors.Orange,
    error = Color(0xFFB3261E),
    background = Color.White,
    surface = Color.White,
    surfaceVariant = BrandColors.LightGrey,
    surfaceContainer = BrandColors.LightGrey,
    surfaceContainerLow = Color(0xFFF9FAFA),
    surfaceContainerHigh = Color(0xFFECEEF0),
    outline = Color(0xFF9AA0A6),
)

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF8A80),
    onPrimary = Color(0xFF5C0509),
    primaryContainer = Color(0xFF8E0D14),
    onPrimaryContainer = Color(0xFFFFDAD7),
    secondary = Color(0xFF6FD99A),
    onSecondary = Color(0xFF00391C),
    secondaryContainer = Color(0xFF00522A),
    onSecondaryContainer = Color(0xFFC9F2D8),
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

/** Vrai si l'application est affichée en thème sombre (choix de l'utilisateur ou du système). */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/** Police du titre « PeriScan » (Montserrat ExtraBold Italic, licence OFL). */
val BrandTitleFont = FontFamily(Font(R.font.montserrat_extrabold_italic, FontWeight.ExtraBold, FontStyle.Italic))

@Composable
fun PeriScanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    largeText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalIsDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = typography(largeText),
            content = content,
        )
    }
}
