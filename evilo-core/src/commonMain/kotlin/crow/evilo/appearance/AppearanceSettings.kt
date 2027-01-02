@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.appearance

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

// Append enum entries instead of reordering them: Protobuf stores their numeric indices.
@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class ThemePreset {
    TEAL, GREEN_APPLE, LAVENDER, MIDNIGHT_DUSK, MONOCHROME, DYNAMIC, CUSTOM,
    BLACK, WHITE, OCEAN, ROSE, SUNSET, FOREST, AMBER, ARCTIC, PLUM, SAND,
}

@Serializable
enum class PageTransitionStyle { SLIDE, FADE, SLIDE_FADE, NONE, RISE, ZOOM, CLASSIC, OFFSET, BLUR, FLIP, WIPE }

@Serializable
enum class GlassStyle { SATIN, GLOW, FROSTED, LIQUID, REFLECTIVE, BLURRED, MICA, ACRYLIC, PRISM, CRYSTAL }

@Serializable
enum class MotionPace { OFF, QUICK, STANDARD, GENTLE, CUSTOM }

val MotionPace.durationScale: Float
    get() = when (this) {
        MotionPace.OFF -> 0f
        MotionPace.QUICK -> 0.65f
        MotionPace.STANDARD, MotionPace.CUSTOM -> 1f
        MotionPace.GENTLE -> 1.35f
    }

@Serializable
data class CustomThemeColors(
    @ProtoNumber(1) val primary: Int = 0x006A6B,
    @ProtoNumber(2) val secondary: Int = 0x4B6462,
    @ProtoNumber(3) val tertiary: Int = 0x795A30,
) {
    fun isValid(): Boolean = primary in 0..0xFFFFFF && secondary in 0..0xFFFFFF && tertiary in 0..0xFFFFFF
}

data class AppearanceSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val preset: ThemePreset = ThemePreset.MONOCHROME,
    val customColors: CustomThemeColors = CustomThemeColors(),
    val pageTransition: PageTransitionStyle = PageTransitionStyle.SLIDE_FADE,
    val motionPace: MotionPace = MotionPace.STANDARD,
    val themeReveal: Boolean = true,
    val motion: MotionSettings = MotionSettings(),
    val glass: GlassStyle = GlassStyle.SATIN,
    val chineseScript: crow.evilo.feature.reader.ChineseScript = crow.evilo.feature.reader.ChineseScript.ORIGINAL,
) {
    fun usesDarkTheme(systemDark: Boolean): Boolean = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    fun validationError(): String? = when {
        !customColors.isValid() -> "Custom theme colors must be RGB values between 0 and 16777215."
        else -> motion.validationError()
    }

    fun isValid(): Boolean = validationError() == null
}

interface AppearanceSettingsRepository {
    val appearanceSettings: Flow<AppearanceSettings>
    suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings
}

/** Retain historical enum indices, but present one Default cobalt-slate palette. */
fun ThemePreset.currentPreset(): ThemePreset = when (this) {
    ThemePreset.BLACK, ThemePreset.WHITE -> ThemePreset.MONOCHROME
    else -> this
}

fun parseThemeColor(value: String): Int? = value.trim().removePrefix("#")
    .takeIf { it.length == 6 && it.all { character -> character in '0'..'9' || character.lowercaseChar() in 'a'..'f' } }
    ?.toIntOrNull(16)

fun themeColorHex(value: Int): String = "#" + value.toString(16).padStart(6, '0').uppercase()
