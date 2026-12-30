package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = OnCobaltPrimary,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = SlateSecondary,
    onSecondary = OnSlateSecondary,
    secondaryContainer = SlateSecondaryContainer,
    onSecondaryContainer = OnSlateSecondaryContainer,
    tertiary = TealTertiary,
    onTertiary = OnTealTertiary,
    tertiaryContainer = TealTertiaryContainer,
    onTertiaryContainer = OnTealTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

private val DarkColorScheme = darkColorScheme(
    primary = CobaltDarkPrimary,
    onPrimary = OnCobaltDarkPrimary,
    primaryContainer = CobaltDarkContainer,
    onPrimaryContainer = OnCobaltDarkContainer,
    secondary = Color(0xFFB4C5E4),
    onSecondary = Color(0xFF1F3047),
    secondaryContainer = Color(0xFF28374E),
    onSecondaryContainer = Color(0xFFD7E3F7),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF003732),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color(0xFFCCFBF1),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

@Immutable
data class CategoryPalette(
    val personalFg: Color,
    val personalBg: Color,
    val txnFg: Color,
    val txnBg: Color,
    val otpFg: Color,
    val otpBg: Color,
    val offerFg: Color,
    val offerBg: Color,
    val updateFg: Color,
    val updateBg: Color,
    val debit: Color,
    val credit: Color
)

private val LightCategoryPalette = CategoryPalette(
    personalFg = CategoryPersonalFgLight,
    personalBg = CategoryPersonalBgLight,
    txnFg = CategoryTxnFgLight,
    txnBg = CategoryTxnBgLight,
    otpFg = CategoryOtpFgLight,
    otpBg = CategoryOtpBgLight,
    offerFg = CategoryOfferFgLight,
    offerBg = CategoryOfferBgLight,
    updateFg = CategoryUpdateFgLight,
    updateBg = CategoryUpdateBgLight,
    debit = DebitColorLight,
    credit = CreditColorLight
)

private val DarkCategoryPalette = CategoryPalette(
    personalFg = CategoryPersonalFgDark,
    personalBg = CategoryPersonalBgDark,
    txnFg = CategoryTxnFgDark,
    txnBg = CategoryTxnBgDark,
    otpFg = CategoryOtpFgDark,
    otpBg = CategoryOtpBgDark,
    offerFg = CategoryOfferFgDark,
    offerBg = CategoryOfferBgDark,
    updateFg = CategoryUpdateFgDark,
    updateBg = CategoryUpdateBgDark,
    debit = DebitColorDark,
    credit = CreditColorDark
)

val LocalCategoryPalette = staticCompositionLocalOf { LightCategoryPalette }

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MessagesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val categoryPalette = if (darkTheme) DarkCategoryPalette else LightCategoryPalette

    CompositionLocalProvider(LocalCategoryPalette provides categoryPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
