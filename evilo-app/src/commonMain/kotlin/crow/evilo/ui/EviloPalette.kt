package crow.evilo.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemePreset
import kotlin.math.pow

/** Curated, app-owned RGB palettes. */
internal fun presetThemeColors(preset: ThemePreset): CustomThemeColors = when (preset) {
    ThemePreset.GREEN_APPLE -> CustomThemeColors(0x386A20, 0x53643D, 0x166B70)
    ThemePreset.LAVENDER -> CustomThemeColors(0x6750A4, 0x775582, 0x9A405D)
    ThemePreset.MIDNIGHT_DUSK -> CustomThemeColors(0x475D92, 0x5D537B, 0x98516F)
    ThemePreset.MONOCHROME -> CustomThemeColors(0x3E5F8A, 0x546377, 0x6B5C78)
    // Historical enum slots stay decodable, but both now use the single Default palette.
    ThemePreset.BLACK, ThemePreset.WHITE -> presetThemeColors(ThemePreset.MONOCHROME)
    ThemePreset.OCEAN -> CustomThemeColors(0x00639A, 0x006D77, 0x7650A0)
    ThemePreset.ROSE -> CustomThemeColors(0xA33362, 0x80536D, 0x8D571D)
    ThemePreset.SUNSET -> CustomThemeColors(0xA94322, 0x96536D, 0x775B00)
    ThemePreset.FOREST -> CustomThemeColors(0x236847, 0x486B32, 0x90602E)
    ThemePreset.AMBER -> CustomThemeColors(0x895200, 0x6B6428, 0x9A453C)
    ThemePreset.ARCTIC -> CustomThemeColors(0x006A79, 0x44618C, 0x6C569A)
    ThemePreset.PLUM -> CustomThemeColors(0x853D89, 0x9A445A, 0x4F648E)
    ThemePreset.SAND -> CustomThemeColors(0x806044, 0x686438, 0x356D70)
    else -> CustomThemeColors()
}

// MONOCHROME is the serialized Default slot. Explicit schemes retain baseline error and scrim roles.
private val lightDefault by lazy {
    eviloBaseColorScheme(false).copy(
        primary = Color(0xFF3E5F8A), onPrimary = Color.White,
        primaryContainer = Color(0xFFDBE7FB), onPrimaryContainer = Color(0xFF1C3555),
        secondary = Color(0xFF546377), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDFE6F1), onSecondaryContainer = Color(0xFF2A3546),
        tertiary = Color(0xFF6B5C78), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEBDDFA), onTertiaryContainer = Color(0xFF3E2E4B),
        background = Color(0xFFF4F6FA), onBackground = Color(0xFF202833),
        surface = Color(0xFFFBFCFF), onSurface = Color(0xFF202833),
        surfaceVariant = Color(0xFFE2E8F0), onSurfaceVariant = Color(0xFF5B6574),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF2F8),
        surfaceContainer = Color(0xFFE8EDF4), surfaceContainerHigh = Color(0xFFE2E8F0),
        surfaceContainerHighest = Color(0xFFDCE3EC),
        surfaceBright = Color(0xFFFBFCFF), surfaceDim = Color(0xFFD4DDE8),
        surfaceTint = Color(0xFF3E5F8A),
        outline = Color(0xFF768294), outlineVariant = Color(0xFFD0D8E4),
        inverseSurface = Color(0xFF2C3441), inverseOnSurface = Color(0xFFEFF3FA),
        inversePrimary = Color(0xFFB2C7E6),
    )
}

private val darkDefault by lazy {
    eviloBaseColorScheme(true).copy(
        primary = Color(0xFFB2C7E6), onPrimary = Color(0xFF19304C),
        primaryContainer = Color(0xFF2C4565), onPrimaryContainer = Color(0xFFD8E6FF),
        secondary = Color(0xFFBFC8D7), onSecondary = Color(0xFF293343),
        secondaryContainer = Color(0xFF3D4655), onSecondaryContainer = Color(0xFFDFE5F0),
        tertiary = Color(0xFFD1BEDC), onTertiary = Color(0xFF3A2C44),
        tertiaryContainer = Color(0xFF51435B), onTertiaryContainer = Color(0xFFEEDFF6),
        background = Color(0xFF11151C), onBackground = Color(0xFFE2E8F2),
        surface = Color(0xFF171C24), onSurface = Color(0xFFE2E8F2),
        surfaceVariant = Color(0xFF2A3240), onSurfaceVariant = Color(0xFFB2BDCC),
        surfaceContainerLowest = Color(0xFF0D1117), surfaceContainerLow = Color(0xFF1D232E),
        surfaceContainer = Color(0xFF232A36), surfaceContainerHigh = Color(0xFF2A3240),
        surfaceContainerHighest = Color(0xFF333C4B),
        surfaceBright = Color(0xFF333C4B), surfaceDim = Color(0xFF11151C),
        surfaceTint = Color(0xFFB2C7E6),
        outline = Color(0xFF8492A6), outlineVariant = Color(0xFF3A4658),
        inverseSurface = Color(0xFFE2E8F2), inverseOnSurface = Color(0xFF26313F),
        inversePrimary = Color(0xFF3E5F8A),
    )
}

internal fun eviloColorScheme(dark: Boolean, settings: AppearanceSettings = AppearanceSettings()): ColorScheme {
    return when (settings.preset) {
        ThemePreset.MONOCHROME, ThemePreset.BLACK, ThemePreset.WHITE ->
            if (dark) darkDefault else lightDefault
        else -> buildEviloColorScheme(dark, settings)
    }
}

private fun buildEviloColorScheme(dark: Boolean, settings: AppearanceSettings): ColorScheme {
    val default = eviloBaseColorScheme(dark)
    // Retain explicitly saved teal and the dynamic preference's portable teal fallback.
    // New-install AppearanceSettings defaults to MONOCHROME.
    if (settings.preset == ThemePreset.TEAL || settings.preset == ThemePreset.DYNAMIC) return default
    val colors = if (settings.preset == ThemePreset.CUSTOM) settings.customColors else presetThemeColors(settings.preset)
    val base = if (settings.preset == ThemePreset.CUSTOM) default else presetNeutralScheme(default, dark, settings.preset, colors.primary)
    fun rgb(value: Int) = Color(0xFF000000L or value.toLong())
    fun container(value: Int) = lerp(if (dark) Color.Black else Color.White, rgb(value), if (dark) 0.32f else 0.2f)
    val primary = themeAccent(colors.primary, dark, base)
    val secondary = themeAccent(colors.secondary, dark, base)
    val tertiary = themeAccent(colors.tertiary, dark, base)
    val primaryContainer = container(colors.primary)
    val secondaryContainer = container(colors.secondary)
    val tertiaryContainer = container(colors.tertiary)
    return base.copy(
        primary = primary, onPrimary = themeForeground(primary),
        primaryContainer = primaryContainer, onPrimaryContainer = themeForeground(primaryContainer),
        secondary = secondary, onSecondary = themeForeground(secondary),
        secondaryContainer = secondaryContainer, onSecondaryContainer = themeForeground(secondaryContainer),
        tertiary = tertiary, onTertiary = themeForeground(tertiary),
        tertiaryContainer = tertiaryContainer, onTertiaryContainer = themeForeground(tertiaryContainer),
        surfaceTint = primary,
        inversePrimary = themeAccent(colors.primary, !dark, eviloBaseColorScheme(!dark)),
    )
}

/** Subtle neutral tints separate presets without turning every surface into an accent. */
private fun presetNeutralScheme(base: ColorScheme, dark: Boolean, preset: ThemePreset, seed: Int): ColorScheme {
    val achromatic = preset == ThemePreset.BLACK || preset == ThemePreset.WHITE || preset == ThemePreset.MONOCHROME
    val tint = Color(0xFF000000L or seed.toLong())
    fun neutral(tone: Float): Color = lerp(Color(tone, tone, tone), tint, if (achromatic) 0f else 0.035f)
    val background = neutral(if (dark) 0.06f else 0.98f)
    val surface = neutral(if (dark) 0.08f else 1f)
    val lowest = neutral(if (dark) 0.04f else 1f)
    val low = neutral(if (dark) 0.10f else 0.96f)
    val container = neutral(if (dark) 0.13f else 0.93f)
    val high = neutral(if (dark) 0.17f else 0.90f)
    val highest = neutral(if (dark) 0.21f else 0.87f)
    val onSurface = neutral(if (dark) 0.92f else 0.12f)
    val onVariant = neutral(if (dark) 0.77f else 0.34f)
    return base.copy(
        background = background, onBackground = onSurface,
        surface = surface, onSurface = onSurface,
        surfaceVariant = high, onSurfaceVariant = onVariant,
        surfaceContainerLowest = lowest, surfaceContainerLow = low,
        surfaceContainer = container, surfaceContainerHigh = high, surfaceContainerHighest = highest,
        surfaceBright = if (dark) highest else surface,
        surfaceDim = if (dark) background else highest,
        outline = neutral(if (dark) 0.58f else 0.46f),
        outlineVariant = neutral(if (dark) 0.28f else 0.83f),
        inverseSurface = neutral(if (dark) 0.92f else 0.18f),
        inverseOnSurface = neutral(if (dark) 0.18f else 0.96f),
    )
}

private fun themeAccent(value: Int, dark: Boolean, base: ColorScheme): Color {
    val seed = Color(0xFF000000L or value.toLong())
    val foreground = if (dark) Color.Black else Color.White
    val target = if (dark) Color.White else Color.Black
    val surfaces = listOf(base.background, base.surface, base.surfaceContainerLowest,
        base.surfaceContainerLow, base.surfaceContainer, base.surfaceContainerHigh, base.surfaceContainerHighest)
    var result = seed
    for (step in 0..20) {
        result = lerp(seed, target, step / 20f)
        if (themeContrast(result, foreground) >= 4.5 && surfaces.all { themeContrast(result, it) >= 4.5 }) break
    }
    return result
}

internal fun themeForeground(color: Color): Color =
    if (themeContrast(color, Color.White) >= themeContrast(color, Color.Black)) Color.White else Color.Black

internal fun themeContrast(first: Color, second: Color): Double {
    fun luminance(color: Color): Double {
        fun channel(value: Float): Double = if (value <= 0.04045f) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
    val a = luminance(first)
    val b = luminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}
