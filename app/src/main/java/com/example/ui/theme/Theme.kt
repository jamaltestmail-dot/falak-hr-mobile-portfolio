package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import com.example.ui.LocaleManager

private val DarkColorScheme = darkColorScheme(
    primary = PremiumGoldMain,
    secondary = GoldHighlight,
    tertiary = GoldShadow,
    background = CosmicDarkBackground,
    surface = CosmicDarkSurface,
    onPrimary = CosmicDarkBackground,
    onSecondary = CosmicDarkBackground,
    onTertiary = PureWhiteText,
    onBackground = PureWhiteText,
    onSurface = PureWhiteText,
    onSurfaceVariant = FadedWhiteSecondary,
    outline = CosmicBorder,
    error = FalakError
)

private val CorporateColorScheme = darkColorScheme(
    primary = CorporatePrimary,
    secondary = CorporateSecondary,
    tertiary = CorporatePrimary,
    background = CorporateBackground,
    surface = CorporateSurface,
    onPrimary = PureWhiteText,
    onSecondary = PureWhiteText,
    onTertiary = PureWhiteText,
    onBackground = PureWhiteText,
    onSurface = PureWhiteText,
    onSurfaceVariant = FadedWhiteSecondary,
    outline = CorporateBorder,
    error = FalakError
)

private val ModernColorScheme = darkColorScheme(
    primary = ModernPrimary,
    secondary = ModernSecondary,
    tertiary = ModernSecondary,
    background = ModernBackground,
    surface = ModernSurfaceOpaque,
    onPrimary = PureWhiteText,
    onSecondary = ModernBackground,
    onTertiary = PureWhiteText,
    onBackground = PureWhiteText,
    onSurface = PureWhiteText,
    onSurfaceVariant = FadedWhiteSecondary,
    outline = ModernBorder,
    error = FalakError
)

private val LightColorScheme = lightColorScheme(
    primary = CorporatePrimary, // Use Cobalt Blue instead of Golden in light mode for a clean corporate vibe
    secondary = CharcoalDeepCharcoal,
    tertiary = SlateSecondaryText,
    background = LuxuryLightBackground,
    surface = LuxuryLightSurface,
    onPrimary = LuxuryLightSurface,
    onSecondary = LuxuryLightSurface,
    onTertiary = LuxuryLightSurface,
    onBackground = CharcoalDeepCharcoal,
    onSurface = CharcoalDeepCharcoal,
    onSurfaceVariant = SlateSecondaryText,
    outline = SatinGoldBorder,
    error = FalakError
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeStyle: String = "corporate",
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        when (themeStyle) {
            "corporate" -> CorporateColorScheme
            "modern" -> ModernColorScheme
            else -> DarkColorScheme
        }
    } else {
        LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LocaleManager.layoutDirection) {
            content()
        }
    }
}

