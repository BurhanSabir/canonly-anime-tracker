package com.canonly.app.ui.theme

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R

// ============================================================================
// COLOR TOKENS — Light (Paper) & Night (Inked Charcoal)
// ============================================================================

/** The black of the printed page. Same in both themes, for text on light or bright areas. */
val PrintInk = Color(0xFF1A1714)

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
    /** Outline of ordinary cards. Softer than [border] at night, so lists do not glare. */
    val cardBorder: Color,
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
    background = Color(0xFFF6F2EA),
    surface = Color(0xFFFFFDF8),
    surfaceMuted = Color(0xFFEAE3D6),
    text = PrintInk,
    mutedText = Color(0xFF5E574E),
    red = Color(0xFFD9302A),
    onRed = Color(0xFFFFFFFF),
    lines = Color(0xFFE0D8C9),
    border = PrintInk,
    cardBorder = PrintInk,
    shadow = PrintInk,
    invertedSurface = PrintInk,
    onInvertedSurface = Color(0xFFFFFDF8),
    canonBadgeBg = PrintInk,
    canonBadgeFg = Color(0xFFFFFDF8),
    fillerBadgeBg = Color(0xFFF6F2EA),
    fillerBadgeFg = PrintInk,
    isNight = false
)

val NightCanonlyColors = CanonlyColors(
    background = Color(0xFF16130F),
    surface = Color(0xFF221E19),
    surfaceMuted = Color(0xFF312B24),
    text = Color(0xFFF1EBE0),
    mutedText = Color(0xFFBDB4A8),
    red = Color(0xFFFF5B4D),
    onRed = Color(0xFF16130F),
    lines = Color(0xFF3B342C),
    border = Color(0xFFF1EBE0),
    cardBorder = Color(0xFF6B6156),
    shadow = Color(0xFF060504),
    invertedSurface = Color(0xFFF1EBE0),
    onInvertedSurface = Color(0xFF16130F),
    canonBadgeBg = Color(0xFFF1EBE0),
    canonBadgeFg = Color(0xFF16130F),
    fillerBadgeBg = Color(0xFF221E19),
    fillerBadgeFg = Color(0xFFF1EBE0),
    isNight = true
)

/** Black or white text, whichever is easier to read on an anime's own colour. */
fun Color.readableInk(): Color = if (luminance() > READABLE_INK_LUMINANCE) PrintInk else Color.White

private const val READABLE_INK_LUMINANCE = 0.22f

// Per-anime editorial block accent colors
object AnimeAccentColors {
    val HunterXHunter = Color(0xFF1F7A45)
    val Naruto = Color(0xFFF47A20)
    val AttackOnTitan = Color(0xFF8E3426)
    val OnePiece = Color(0xFF1E5FA8)
    val FullmetalAlchemist = Color(0xFFC89224)
    val JujutsuKaisen = Color(0xFF4B3D8F)
    val SteinsGate = Color(0xFF6B4298)
    val VinlandSaga = Color(0xFF2F6B9E)
    val Frieren = Color(0xFF3E7B6E)
    val Haikyuu = Color(0xFFD95326)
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
    val borderThin: Dp = 2.dp,
    val borderThick: Dp = 2.dp,
    val shadowOffset: Dp = 4.dp,
    val shadowOffsetSmall: Dp = 4.dp,
    val cornerSm: Dp = 10.dp,
    val cornerMd: Dp = 16.dp,
    val cornerLg: Dp = 20.dp,
    val minTouchTarget: Dp = 48.dp
)

val CanonlySpacing = CanonlySpacingTokens()

// ============================================================================
// FONTS & TYPOGRAPHY
// ============================================================================

/** Heavy poster lettering: screen titles, episode numbers and monograms only. */
val DisplayFontFamily = FontFamily(
    Font(R.font.canonly_display, FontWeight.Normal),
    Font(R.font.canonly_display, FontWeight.Bold),
    Font(R.font.canonly_display, FontWeight.ExtraBold)
)

/** Everything else. One real file per weight, so bold text is truly bold. */
val TextFontFamily = FontFamily(
    Font(R.font.canonly_text_regular, FontWeight.Normal),
    Font(R.font.canonly_text_medium, FontWeight.Medium),
    Font(R.font.canonly_text_semibold, FontWeight.SemiBold),
    Font(R.font.canonly_text_bold, FontWeight.Bold)
)

val CanonlyTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 25.sp
    ),
    titleLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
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
        // Follow the app's own theme, not the phone's, or the system bars get a grey tint.
        DisposableEffect(isNightMode) {
            val clear = Color.Transparent.toArgb()
            val style = if (isNightMode) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
            (view.context as? ComponentActivity)?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            onDispose { }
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
