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
    ThemePreset.MONOCHROME -> CustomThemeColors(0x2957D2, 0x52607A, 0x805A1E)
    ThemePreset.TEAL -> CustomThemeColors(0x0E7471, 0x4B6462, 0x795A30)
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

// MONOCHROME is the serialized Default slot. The explicit cobalt-slate scheme is complete,
// including its curated semantic error and scrim roles.
private val lightDefault by lazy {
    eviloBaseColorScheme(false).copy(
        primary = Color(0xFF2957D2), onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE6FF), onPrimaryContainer = Color(0xFF123280),
        secondary = Color(0xFF52607A), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE1E7F3), onSecondaryContainer = Color(0xFF23304A),
        tertiary = Color(0xFF805A1E), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF5E7CC), onTertiaryContainer = Color(0xFF4B3308),
        background = Color(0xFFE8EDF5), onBackground = Color(0xFF182030),
        surface = Color.White, onSurface = Color(0xFF182030),
        surfaceVariant = Color(0xFFDCE3F0), onSurfaceVariant = Color(0xFF56627A),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F7FC),
        surfaceContainer = Color(0xFFECF0F8), surfaceContainerHigh = Color(0xFFE2E8F3),
        surfaceContainerHighest = Color(0xFFD7DFEE),
        surfaceBright = Color.White, surfaceDim = Color(0xFFD7DFEE),
        surfaceTint = Color(0xFF2957D2),
        outline = Color(0xFF7B879E), outlineVariant = Color(0xFFA9B4C7),
        inverseSurface = Color(0xFF242D40), inverseOnSurface = Color(0xFFEDF1F9),
        inversePrimary = Color(0xFF6D9BFF),
        error = Color(0xFFB8282C), onError = Color.White,
        errorContainer = Color(0xFFFDE4E4), onErrorContainer = Color(0xFF5C1013),
        scrim = Color.Black,
    )
}

private val darkDefault by lazy {
    eviloBaseColorScheme(true).copy(
        primary = Color(0xFF85ACFF), onPrimary = Color(0xFF081D4D),
        primaryContainer = Color(0xFF1B356B), onPrimaryContainer = Color(0xFFDAE6FF),
        secondary = Color(0xFF9FB1CE), onSecondary = Color(0xFF1B273D),
        secondaryContainer = Color(0xFF242F45), onSecondaryContainer = Color(0xFFDCE5F5),
        tertiary = Color(0xFFE5BE78), onTertiary = Color(0xFF412D08),
        tertiaryContainer = Color(0xFF4B3814), onTertiaryContainer = Color(0xFFFAEBCD),
        background = Color(0xFF0E131E), onBackground = Color(0xFFE8EEF8),
        surface = Color(0xFF171E2E), onSurface = Color(0xFFE8EEF8),
        surfaceVariant = Color(0xFF273248), onSurfaceVariant = Color(0xFF9AA7BF),
        surfaceContainerLowest = Color(0xFF0B0F18), surfaceContainerLow = Color(0xFF1B2335),
        surfaceContainer = Color(0xFF212B40), surfaceContainerHigh = Color(0xFF29354E),
        surfaceContainerHighest = Color(0xFF32405C),
        surfaceBright = Color(0xFF32405C), surfaceDim = Color(0xFF0E131E),
        surfaceTint = Color(0xFF85ACFF),
        outline = Color(0xFF6B7A96), outlineVariant = Color(0xFF364561),
        inverseSurface = Color(0xFFE8EEF8), inverseOnSurface = Color(0xFF182030),
        inversePrimary = Color(0xFF2B5CE6),
        error = Color(0xFFFF8A8E), onError = Color(0xFF540B10),
        errorContainer = Color(0xFF69151B), onErrorContainer = Color(0xFFFFDAD9),
        scrim = Color.Black,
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
