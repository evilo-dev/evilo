package crow.evilo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.durationScale
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E7471),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCF2EF),
    onPrimaryContainer = Color(0xFF155452),
    secondary = Color(0xFF4B6462),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFECE9),
    onSecondaryContainer = Color(0xFF2A433F),
    tertiary = Color(0xFF795A30),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7DEB2),
    onTertiaryContainer = Color(0xFF48330F),
    background = Color(0xFFE7F0EE),
    onBackground = Color(0xFF192522),
    surface = Color.White,
    onSurface = Color(0xFF192522),
    surfaceVariant = Color(0xFFDCE7E4),
    onSurfaceVariant = Color(0xFF51625C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F6F5),
    surfaceContainer = Color(0xFFE9F0EE),
    surfaceContainerHigh = Color(0xFFE0E9E6),
    surfaceContainerHighest = Color(0xFFD5E1DD),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD5E1DD),
    surfaceTint = Color(0xFF0E7471),
    outline = Color(0xFF74847D),
    outlineVariant = Color(0xFFAABCB5),
    inverseSurface = Color(0xFF293632),
    inverseOnSurface = Color(0xFFF0F5F3),
    inversePrimary = Color(0xFF7FD1CA),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color.Black,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD1CA),
    onPrimary = Color(0xFF0B3A38),
    primaryContainer = Color(0xFF1B4341),
    onPrimaryContainer = Color(0xFFC5EFEA),
    secondary = Color(0xFFB4CDC4),
    onSecondary = Color(0xFF20352E),
    secondaryContainer = Color(0xFF374B43),
    onSecondaryContainer = Color(0xFFD6E7E3),
    tertiary = Color(0xFFE8C188),
    onTertiary = Color(0xFF432C0B),
    tertiaryContainer = Color(0xFF5D431F),
    onTertiaryContainer = Color(0xFFF7DEB2),
    background = Color(0xFF0F1615),
    onBackground = Color(0xFFE1ECE7),
    surface = Color(0xFF151E1C),
    onSurface = Color(0xFFE1ECE7),
    surfaceVariant = Color(0xFF2A3C36),
    onSurfaceVariant = Color(0xFFB6C8BF),
    surfaceContainerLowest = Color(0xFF0B110F),
    surfaceContainerLow = Color(0xFF19231F),
    surfaceContainer = Color(0xFF1E2924),
    surfaceContainerHigh = Color(0xFF28342E),
    surfaceContainerHighest = Color(0xFF334039),
    surfaceBright = Color(0xFF334039),
    surfaceDim = Color(0xFF0F1615),
    surfaceTint = Color(0xFF7FD1CA),
    outline = Color(0xFF7F9288),
    outlineVariant = Color(0xFF344A40),
    inverseSurface = Color(0xFFE1ECE7),
    inverseOnSurface = Color(0xFF293632),
    inversePrimary = Color(0xFF0E7471),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color.Black,
)

val LocalEviloDarkTheme = staticCompositionLocalOf { false }

/** True while the status bar sits over a dark surface, so its icons stay light. */
internal val LocalEviloStatusBarDark = staticCompositionLocalOf { false }
internal val LocalEviloPageTransitionStyle = staticCompositionLocalOf { PageTransitionStyle.SLIDE_FADE }
internal val LocalEviloMotionScale = staticCompositionLocalOf { 1f }

internal fun eviloBaseColorScheme(dark: Boolean): ColorScheme = if (dark) DarkColors else LightColors

/** Preset surfaces stay near white/black; app bars take a visible share of the accent instead. */
internal fun eviloAppBarColor(colors: ColorScheme): Color =
    androidx.compose.ui.graphics.lerp(colors.surface, colors.primary, 0.08f)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EviloTheme(darkTheme: Boolean = isSystemInDarkTheme(), fontFamily: FontFamily = FontFamily.Default,
    fontWeight: FontWeight = FontWeight.Normal, appearance: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit) {
    val dark = appearance.usesDarkTheme(darkTheme)
    val dynamic = if (appearance.preset == ThemePreset.DYNAMIC) platformDynamicColorScheme(dark) else null
    val colors = remember(dark, appearance, dynamic) { dynamic ?: eviloColorScheme(dark, appearance) }
    val typography = remember(fontFamily, fontWeight) { eviloTypography(fontFamily, fontWeight) }
    val motionScale = appearance.durationScale
    SideEffect { EviloMotion.durationScale = motionScale; EviloMotion.settings = appearance.motion }
    DisposableEffect(Unit) { onDispose { EviloMotion.durationScale = 1f; EviloMotion.settings = crow.evilo.appearance.MotionSettings() } }
    MaterialTheme(
        colorScheme = colors,
        motionScheme = EviloMotion.Scheme,
        typography = typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(EviloRadius.ExtraSmall),
            small = RoundedCornerShape(EviloRadius.Small),
            medium = RoundedCornerShape(EviloRadius.Medium),
            large = RoundedCornerShape(EviloRadius.Large),
            extraLarge = RoundedCornerShape(EviloRadius.ExtraLarge),
        ),
        content = { CompositionLocalProvider(LocalEviloDarkTheme provides dark,
            LocalEviloPageTransitionStyle provides appearance.pageTransition,
            LocalEviloMotionScale provides motionScale,
            LocalEviloGlassStyle provides appearance.glass,
            LocalChineseScript provides appearance.chineseScript,
            LocalEviloMotionSettings provides appearance.motion, content = content) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun eviloTypography(family: FontFamily, weight: FontWeight): Typography {
    // Downloaded fonts have one face; retain hierarchy without synthesizing extra weights.
    fun style(size: Int, height: Int) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSynthesis = FontSynthesis.None,
        fontSize = size.sp,
        lineHeight = height.sp,
        letterSpacing = 0.sp,
        // ChillRoundM's g extends below its declared typo descent. Retain both sides of
        // our existing leading instead of trimming the last line to that font metric.
        lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None, mode = LineHeightStyle.Mode.Minimum),
    )
    return Typography(
        displayLarge = style(40, 48),
        displayMedium = style(34, 42),
        displaySmall = style(30, 38),
        headlineLarge = style(28, 36),
        headlineMedium = style(24, 32),
        headlineSmall = style(22, 30),
        titleLarge = style(20, 28),
        titleMedium = style(16, 24),
        titleSmall = style(14, 20),
        bodyLarge = style(16, 26),
        bodyMedium = style(14, 22),
        bodySmall = style(12, 18),
        labelLarge = style(14, 20),
        labelMedium = style(12, 16),
        labelSmall = style(11, 16),
        displayLargeEmphasized = style(40, 48),
        displayMediumEmphasized = style(34, 42),
        displaySmallEmphasized = style(30, 38),
        headlineLargeEmphasized = style(28, 36),
        headlineMediumEmphasized = style(24, 32),
        headlineSmallEmphasized = style(22, 30),
        titleLargeEmphasized = style(20, 28),
        titleMediumEmphasized = style(16, 24),
        titleSmallEmphasized = style(14, 20),
        bodyLargeEmphasized = style(16, 26),
        bodyMediumEmphasized = style(14, 22),
        bodySmallEmphasized = style(12, 18),
        labelLargeEmphasized = style(14, 20),
        labelMediumEmphasized = style(12, 16),
        labelSmallEmphasized = style(11, 16),
    )
}
