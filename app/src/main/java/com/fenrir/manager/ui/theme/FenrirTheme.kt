package com.fenrir.manager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.fenrir.manager.data.model.CardDensity
import com.fenrir.manager.data.model.FontStyle
import com.fenrir.manager.data.model.ThemeSettings

@Immutable
data class FenrirPalette(
    val background: Color,
    val surface: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentDim: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val showRunes: Boolean,
    val compactCards: Boolean
)

val LocalFenrirPalette = staticCompositionLocalOf {
    FenrirPalette(
        background = Color(0xFF080A0E),
        surface = Color(0xFF0F131A),
        card = Color(0xFF151B24),
        cardElevated = Color(0xFF1B2330),
        border = Color(0xFF252F3D),
        textPrimary = Color(0xFFE3EAF2),
        textMuted = Color(0xFF8391A2),
        accent = Color(0xFFCBD5E1),
        accentDim = Color(0x33CBD5E1),
        success = Color(0xFF66A684),
        warning = Color(0xFFD1A963),
        danger = Color(0xFFC96A6A),
        showRunes = true,
        compactCards = false
    )
}

object FenrirThemeDefaults {
    val palette: FenrirPalette
        @Composable get() = LocalFenrirPalette.current
}

@Composable
fun FenrirTheme(
    settings: ThemeSettings,
    content: @Composable () -> Unit
) {
    val preset = settings.preset
    val accentColor = Color(settings.accent.colorHex)
    val bgColor = Color(preset.bgHex)
    val surfaceColor = Color(preset.surfaceHex)
    val cardColor = Color(preset.cardHex)
    val borderColor = Color(preset.borderHex)
    val textPrimary = Color(preset.textPrimaryHex)
    val textMuted = Color(preset.textMutedHex)

    val palette = FenrirPalette(
        background = bgColor,
        surface = surfaceColor,
        card = cardColor,
        cardElevated = cardColor.copy(
            red = (cardColor.red + 0.04f).coerceAtMost(1f),
            green = (cardColor.green + 0.04f).coerceAtMost(1f),
            blue = (cardColor.blue + 0.05f).coerceAtMost(1f)
        ),
        border = borderColor,
        textPrimary = textPrimary,
        textMuted = textMuted,
        accent = accentColor,
        accentDim = accentColor.copy(alpha = 0.16f),
        success = Color(0xFF63A886),
        warning = Color(0xFFD1A963),
        danger = Color(0xFFC96A6A),
        showRunes = settings.showRuneDecorations,
        compactCards = settings.cardDensity == CardDensity.COMPACT
    )

    val fontFamily = when (settings.fontStyle) {
        FontStyle.NORDIC_CLEAN -> FontFamily.SansSerif
        FontStyle.CLASSIC_SERIF -> FontFamily.Serif
        FontStyle.MONO_FORGE -> FontFamily.Monospace
    }
    val s = settings.textScale.multiplier

    val typography = Typography(
        headlineLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (28 * s).sp,
            lineHeight = (34 * s).sp,
            letterSpacing = 2.2.sp,
            color = textPrimary
        ),
        headlineMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (21 * s).sp,
            lineHeight = (27 * s).sp,
            letterSpacing = 1.0.sp,
            color = textPrimary
        ),
        titleLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (18 * s).sp,
            lineHeight = (24 * s).sp,
            letterSpacing = 0.4.sp,
            color = textPrimary
        ),
        titleMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (15 * s).sp,
            lineHeight = (21 * s).sp,
            letterSpacing = 0.2.sp,
            color = textPrimary
        ),
        bodyLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (14.5 * s).sp,
            lineHeight = (21 * s).sp,
            color = textPrimary
        ),
        bodyMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (13 * s).sp,
            lineHeight = (19 * s).sp,
            color = textMuted
        ),
        labelLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (13 * s).sp,
            lineHeight = (16 * s).sp,
            letterSpacing = 0.6.sp,
            color = textPrimary
        ),
        labelMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (11.5 * s).sp,
            lineHeight = (14 * s).sp,
            letterSpacing = 0.8.sp,
            color = textMuted
        ),
        labelSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (10 * s).sp,
            lineHeight = (12 * s).sp,
            letterSpacing = 1.0.sp,
            color = textMuted
        )
    )

    val colorScheme = darkColorScheme(
        primary = accentColor,
        onPrimary = Color(0xFF0A0D12),
        secondary = textMuted,
        background = bgColor,
        onBackground = textPrimary,
        surface = surfaceColor,
        onSurface = textPrimary,
        surfaceVariant = cardColor,
        onSurfaceVariant = textMuted,
        outline = borderColor,
        error = palette.danger,
        onError = Color.White
    )

    CompositionLocalProvider(LocalFenrirPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
