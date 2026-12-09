package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.R

// ============================================================================
// COLOR TOKENS — Light (Paper) & Night (Inked Charcoal)
// ============================================================================

@Immutable
data class CanonlyColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val text: Color,
    val mutedText: Color,
    val red: Color,
    val onRed: Color,
    val lines: Color,
    val border: Color,
    val shadow: Color,
    val invertedSurface: Color,
    val onInvertedSurface: Color,
    val canonBadgeBg: Color,
    val canonBadgeFg: Color,
    val fillerBadgeBg: Color,
    val fillerBadgeFg: Color,
    val isNight: Boolean
)

val LightCanonlyColors = CanonlyColors(
    background = Color(0xFFF3EEE4),
    surface = Color(0xFFFAF7F1),
    surfaceMuted = Color(0xFFE7E0D3),
    text = Color(0xFF15120F),
    mutedText = Color(0xFF5A5249),
    red = Color(0xFFD2231B),
    onRed = Color(0xFFFFFFFF),
    lines = Color(0xFFD3CBBE),
    border = Color(0xFF15120F),
    shadow = Color(0xFF15120F),
    invertedSurface = Color(0xFF15120F),
    onInvertedSurface = Color(0xFFF3EEE4),
    canonBadgeBg = Color(0xFF15120F),
    canonBadgeFg = Color(0xFFF3EEE4),
    fillerBadgeBg = Color(0xFFF3EEE4),
    fillerBadgeFg = Color(0xFF15120F),
    isNight = false
)

val NightCanonlyColors = CanonlyColors(
    background = Color(0xFF15120F),
    surface = Color(0xFF201C18),
    surfaceMuted = Color(0xFF2B2621),
    text = Color(0xFFF1EBE0),
    mutedText = Color(0xFFB9B0A4),
    red = Color(0xFFFF5B4D),
    onRed = Color(0xFF15120F),
    lines = Color(0xFF3E3832),
    border = Color(0xFFF1EBE0),
    shadow = Color(0xFF090807),
    invertedSurface = Color(0xFFF1EBE0),
    onInvertedSurface = Color(0xFF15120F),
    canonBadgeBg = Color(0xFFF1EBE0),
    canonBadgeFg = Color(0xFF15120F),
    fillerBadgeBg = Color(0xFF201C18),
    fillerBadgeFg = Color(0xFFF1EBE0),
    isNight = true
)

// Per-anime editorial block accent colors
object AnimeAccentColors {
    val HunterXHunter = Color(0xFF2A7A49)
    val Naruto = Color(0xFFEB7824)
    val AttackOnTitan = Color(0xFF8B3227)
    val OnePiece = Color(0xFF1E5FA8)
    val FullmetalAlchemist = Color(0xFFC89224)
    val JujutsuKaisen = Color(0xFF4B3D8F)
    val SteinsGate = Color(0xFF6B4298)
    val VinlandSaga = Color(0xFF2F6B9E)
    val Ranma = Color(0xFFE06D94)
    val YozakuraFamily = Color(0xFF35459C)
    val DragonBallSuper = Color(0xFFE3A81B)
}

// ============================================================================
// SPACING & STROKE TOKENS
// ============================================================================

@Immutable
data class CanonlySpacingTokens(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenHorizontal: Dp = 16.dp,
    val sectionGap: Dp = 18.dp,
    val cardPadding: Dp = 14.dp,
    val borderThin: Dp = 1.5.dp,
    val borderThick: Dp = 2.dp,
    val shadowOffset: Dp = 4.dp,
    val shadowOffsetSmall: Dp = 3.dp,
    val cornerSm: Dp = 10.dp,
    val cornerMd: Dp = 16.dp,
    val cornerLg: Dp = 20.dp,
    val minTouchTarget: Dp = 48.dp
)

val CanonlySpacing = CanonlySpacingTokens()

// ============================================================================
// FONTS & TYPOGRAPHY
// ============================================================================

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
    Font(R.font.space_grotesk, FontWeight.ExtraBold)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val CanonlyTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp
    )
)

val CanonlyShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

// ============================================================================
// THEME PROVIDER & ACCESSOR
// ============================================================================

val LocalCanonlyColors = staticCompositionLocalOf { LightCanonlyColors }
val LocalCanonlySpacing = staticCompositionLocalOf { CanonlySpacing }

object CanonlyTheme {
    val colors: CanonlyColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCanonlyColors.current

    val spacing: CanonlySpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalCanonlySpacing.current
}

@Composable
fun CanonlyTheme(
    isNightMode: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (isNightMode) NightCanonlyColors else LightCanonlyColors

    val materialScheme = if (isNightMode) {
        darkColorScheme(
            primary = palette.red,
            onPrimary = palette.onRed,
            secondary = palette.invertedSurface,
            onSecondary = palette.onInvertedSurface,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.mutedText,
            outline = palette.border,
            outlineVariant = palette.lines
        )
    } else {
        lightColorScheme(
            primary = palette.red,
            onPrimary = palette.onRed,
            secondary = palette.invertedSurface,
            onSecondary = palette.onInvertedSurface,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.mutedText,
            outline = palette.border,
            outlineVariant = palette.lines
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isNightMode
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isNightMode
                @Suppress("DEPRECATION")
                window.statusBarColor = Color.Transparent.toArgb()
            }
        }
    }

    CompositionLocalProvider(
        LocalCanonlyColors provides palette,
        LocalCanonlySpacing provides CanonlySpacing
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = CanonlyTypography,
            shapes = CanonlyShapes,
            content = content
        )
    }
}
