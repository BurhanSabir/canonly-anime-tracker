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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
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
import androidx.core.view.WindowCompat
import com.canonly.app.R

// ============================================================================
// COLOR TOKENS
// Soft greys and one accent: the coral of the app icon. On a show's own page the cover's colour
// takes its place. There is no pure black page and no pure white page: both tire the eyes.
// ============================================================================

/** Near black, for text on light or bright areas in both themes. */
val PrintInk = Color(0xFF111113)

@Immutable
data class CanonlyColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val text: Color,
    val mutedText: Color,
    /** Coral: the main action, what is selected, and switches that are on. */
    val primary: Color,
    val onPrimary: Color,
    /** Only for things that delete or go wrong. */
    val danger: Color,
    val onDanger: Color,
    /** Green, only for the small "Watched" tag. */
    val done: Color,
    val lines: Color,
    val border: Color,
    /** Cards are told apart by their fill, so ordinary cards have no outline. */
    val cardBorder: Color,
    val invertedSurface: Color,
    val onInvertedSurface: Color,
    val isNight: Boolean
)

val LightCanonlyColors = CanonlyColors(
    background = Color(0xFFECEEF2),
    surface = Color(0xFFF8F9FB),
    surfaceMuted = Color(0xFFDDE0E7),
    text = Color(0xFF1C1E24),
    mutedText = Color(0xFF555A66),
    primary = Color(0xFFC2401A),
    onPrimary = Color(0xFFFFFFFF),
    danger = Color(0xFFB3261E),
    onDanger = Color(0xFFFFFFFF),
    done = Color(0xFF1F7A4A),
    lines = Color(0xFFD5D9E1),
    border = Color(0xFFB4BAC6),
    cardBorder = Color.Transparent,
    invertedSurface = Color(0xFF262932),
    onInvertedSurface = Color(0xFFF8F9FB),
    isNight = false
)

val NightCanonlyColors = CanonlyColors(
    background = Color(0xFF15171C),
    surface = Color(0xFF20232A),
    surfaceMuted = Color(0xFF2E323C),
    text = Color(0xFFF1F2F5),
    mutedText = Color(0xFFA6ABB7),
    primary = Color(0xFFFF7E57),
    onPrimary = PrintInk,
    danger = Color(0xFFFF8A80),
    onDanger = PrintInk,
    done = Color(0xFF7DD3A0),
    lines = Color(0xFF2A2E37),
    border = Color(0xFF505663),
    cardBorder = Color.Transparent,
    invertedSurface = Color(0xFFE6E8ED),
    onInvertedSurface = PrintInk,
    isNight = true
)

/**
 * The same colours with a hint of an anime's cover colour, for its own page at night.
 * Only the hue is taken. Lightness stays fixed, so text is always easy to read.
 */
fun CanonlyColors.tintedBy(accent: Color): CanonlyColors {
    if (!isNight) return this
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    val hue = hsv[0]
    val strength = (hsv[1] * 1.2f).coerceAtMost(1f)
    fun shade(saturation: Float, value: Float) = Color.hsv(hue, saturation * strength, value)
    return copy(
        background = shade(0.34f, 0.115f),
        surface = shade(0.24f, 0.175f),
        surfaceMuted = shade(0.18f, 0.265f),
        mutedText = shade(0.10f, 0.73f),
        lines = shade(0.28f, 0.225f),
        border = shade(0.15f, 0.38f)
    )
}

/** The same colours, with the main action in the anime's own colour. */
fun CanonlyColors.withAccent(accent: Color): CanonlyColors {
    val vivid = accent.vividOn(isNight)
    return copy(primary = vivid, onPrimary = vivid.readableInk())
}

/**
 * An anime's cover colour, strong enough for big numbers and buttons: bright on dark pages and
 * deep on white ones. Covers with almost no colour give plain white or black.
 */
fun Color.vividOn(isNight: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    val hue = hsv[0]
    if (hsv[1] < 0.15f) return if (isNight) Color.White else PrintInk
    if (isNight) {
        var saturation = hsv[1].coerceIn(0.45f, 0.82f)
        var vivid = Color.hsv(hue, saturation, 1f)
        while (vivid.luminance() < 0.32f && saturation > 0.1f) {
            saturation -= 0.05f
            vivid = Color.hsv(hue, saturation.coerceAtLeast(0f), 1f)
        }
        return vivid
    }
    var value = hsv[2].coerceIn(0.72f, 0.95f)
    val saturation = hsv[1].coerceAtLeast(0.78f)
    var deep = Color.hsv(hue, saturation, value)
    // Between these two limits neither black nor white text is easy to read, so go a little deeper
    while ((deep.luminance() > 0.245f || deep.luminance() in 0.175f..0.21f) && value > 0.1f) {
        value -= 0.02f
        deep = Color.hsv(hue, saturation, value.coerceAtLeast(0f))
    }
    return deep
}

/** Black or white text, whichever is easier to read on an anime's own colour. */
fun Color.readableInk(): Color = if (luminance() > READABLE_INK_LUMINANCE) PrintInk else Color.White

private const val READABLE_INK_LUMINANCE = 0.19f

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
    val screenHorizontal: Dp = 20.dp,
    val sectionGap: Dp = 18.dp,
    val cardPadding: Dp = 14.dp,
    val borderThin: Dp = 1.dp,
    val borderThick: Dp = 1.dp,
    val cornerSm: Dp = 10.dp,
    val cornerMd: Dp = 16.dp,
    val cornerLg: Dp = 20.dp,
    val minTouchTarget: Dp = 48.dp
)

val CanonlySpacing = CanonlySpacingTokens()

// ============================================================================
// FONTS & TYPOGRAPHY
// ============================================================================

/** Inter drawn for large sizes, extra bold: screen titles and big numbers only. */
val DisplayFontFamily = FontFamily(
    Font(R.font.inter_display, FontWeight.ExtraBold)
)

/** Everything else. One real file per weight, so bold text is truly bold. */
val TextFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

val CanonlyTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.6).sp
    ),
    // The title of every page. See ScreenHeader: no page sets its own size.
    headlineLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.6).sp
    ),
    titleLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (0).sp
    ),
    labelLarge = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp
    ),
    labelMedium = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = (0).sp
    ),
    labelSmall = TextStyle(
        fontFamily = TextFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = (0).sp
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
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.invertedSurface,
            onSecondary = palette.onInvertedSurface,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            error = palette.danger,
            onError = palette.onDanger,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.mutedText,
            outline = palette.border,
            outlineVariant = palette.lines
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.invertedSurface,
            onSecondary = palette.onInvertedSurface,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            error = palette.danger,
            onError = palette.onDanger,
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

    val artworkScreens = remember { mutableStateListOf<ArtworkScreen>() }
    StatusBarIcons(isNightMode, artworkScreens)

    CompositionLocalProvider(
        LocalArtworkScreens provides artworkScreens,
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

/**
 * Gives everything inside the anime's own colour for its main action. With [tintPage] the page also
 * gets a soft night tint of it.
 */
@Composable
fun AnimeTint(accent: Color?, tintPage: Boolean = true, content: @Composable () -> Unit) {
    val base = CanonlyTheme.colors
    val tinted = remember(base, accent, tintPage) {
        when {
            accent == null -> base
            tintPage -> base.tintedBy(accent).withAccent(accent)
            else -> base.withAccent(accent)
        }
    }
    CompositionLocalProvider(LocalCanonlyColors provides tinted, content = content)
}

/** One screen that has artwork at its top. */
@Stable
private class ArtworkScreen {
    var isOverArtwork by mutableStateOf(false)
}

private val LocalArtworkScreens = staticCompositionLocalOf<SnapshotStateList<ArtworkScreen>> { mutableStateListOf() }

/** White status bar icons while artwork is behind them, otherwise what the theme wants. */
@Composable
fun StatusBarOverArtwork(isOverArtwork: Boolean) {
    val screens = LocalArtworkScreens.current
    val screen = remember { ArtworkScreen() }
    SideEffect { screen.isOverArtwork = isOverArtwork }
    DisposableEffect(screens, screen) {
        screens.add(screen)
        onDispose { screens.remove(screen) }
    }
}

/**
 * Sets the icons from the newest screen. While one screen replaces another both exist for a
 * moment, so a screen that is leaving must not change the icons of the one that stays.
 */
@Composable
private fun StatusBarIcons(isNightMode: Boolean, screens: List<ArtworkScreen>) {
    val view = LocalView.current
    val activity = view.context as? ComponentActivity ?: return
    val isOverArtwork = screens.lastOrNull()?.isOverArtwork == true
    DisposableEffect(isNightMode, isOverArtwork) {
        WindowCompat.getInsetsController(activity.window, view).isAppearanceLightStatusBars =
            !isNightMode && !isOverArtwork
        onDispose { }
    }
}
