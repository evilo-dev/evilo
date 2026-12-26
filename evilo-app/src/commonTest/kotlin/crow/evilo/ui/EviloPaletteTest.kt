package crow.evilo.ui

import androidx.compose.ui.graphics.Color
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemePreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EviloPaletteTest {
    @Test
    fun dynamicHasDeterministicPortableTealFallback() {
        for (dark in listOf(false, true)) {
            assertEquals(eviloColorScheme(dark, AppearanceSettings(preset = ThemePreset.TEAL)),
                eviloColorScheme(dark, AppearanceSettings(preset = ThemePreset.DYNAMIC)))
        }
    }

    @Test
    fun defaultSchemeUsesExplicitBlueGrayRoles() {
        assertEquals(ThemePreset.MONOCHROME, AppearanceSettings().preset)
        assertEquals(CustomThemeColors(0x3E5F8A, 0x546377, 0x6B5C78), presetThemeColors(ThemePreset.MONOCHROME))
        for (dark in listOf(false, true)) {
            val scheme = eviloColorScheme(dark)
            val expected = if (dark) mapOf(
                "primary" to 0xB2C7E6, "onPrimary" to 0x19304C,
                "primaryContainer" to 0x2C4565, "onPrimaryContainer" to 0xD8E6FF,
                "secondary" to 0xBFC8D7, "onSecondary" to 0x293343,
                "secondaryContainer" to 0x3D4655, "onSecondaryContainer" to 0xDFE5F0,
                "tertiary" to 0xD1BEDC, "onTertiary" to 0x3A2C44,
                "tertiaryContainer" to 0x51435B, "onTertiaryContainer" to 0xEEDFF6,
                "background" to 0x11151C, "onBackground" to 0xE2E8F2,
                "surface" to 0x171C24, "onSurface" to 0xE2E8F2,
                "surfaceVariant" to 0x2A3240, "onSurfaceVariant" to 0xB2BDCC,
                "surfaceContainerLowest" to 0x0D1117, "surfaceContainerLow" to 0x1D232E,
                "surfaceContainer" to 0x232A36, "surfaceContainerHigh" to 0x2A3240,
                "surfaceContainerHighest" to 0x333C4B,
                "surfaceBright" to 0x333C4B, "surfaceDim" to 0x11151C, "surfaceTint" to 0xB2C7E6,
                "outline" to 0x8492A6, "outlineVariant" to 0x3A4658,
                "inverseSurface" to 0xE2E8F2, "inverseOnSurface" to 0x26313F, "inversePrimary" to 0x3E5F8A,
            ) else mapOf(
                "primary" to 0x3E5F8A, "onPrimary" to 0xFFFFFF,
                "primaryContainer" to 0xDBE7FB, "onPrimaryContainer" to 0x1C3555,
                "secondary" to 0x546377, "onSecondary" to 0xFFFFFF,
                "secondaryContainer" to 0xDFE6F1, "onSecondaryContainer" to 0x2A3546,
                "tertiary" to 0x6B5C78, "onTertiary" to 0xFFFFFF,
                "tertiaryContainer" to 0xEBDDFA, "onTertiaryContainer" to 0x3E2E4B,
                "background" to 0xF4F6FA, "onBackground" to 0x202833,
                "surface" to 0xFBFCFF, "onSurface" to 0x202833,
                "surfaceVariant" to 0xE2E8F0, "onSurfaceVariant" to 0x5B6574,
                "surfaceContainerLowest" to 0xFFFFFF, "surfaceContainerLow" to 0xEEF2F8,
                "surfaceContainer" to 0xE8EDF4, "surfaceContainerHigh" to 0xE2E8F0,
                "surfaceContainerHighest" to 0xDCE3EC,
                "surfaceBright" to 0xFBFCFF, "surfaceDim" to 0xD4DDE8, "surfaceTint" to 0x3E5F8A,
                "outline" to 0x768294, "outlineVariant" to 0xD0D8E4,
                "inverseSurface" to 0x2C3441, "inverseOnSurface" to 0xEFF3FA, "inversePrimary" to 0xB2C7E6,
            )
            val actual = mapOf(
                "primary" to scheme.primary, "onPrimary" to scheme.onPrimary,
                "primaryContainer" to scheme.primaryContainer, "onPrimaryContainer" to scheme.onPrimaryContainer,
                "secondary" to scheme.secondary, "onSecondary" to scheme.onSecondary,
                "secondaryContainer" to scheme.secondaryContainer, "onSecondaryContainer" to scheme.onSecondaryContainer,
                "tertiary" to scheme.tertiary, "onTertiary" to scheme.onTertiary,
                "tertiaryContainer" to scheme.tertiaryContainer, "onTertiaryContainer" to scheme.onTertiaryContainer,
                "background" to scheme.background, "onBackground" to scheme.onBackground,
                "surface" to scheme.surface, "onSurface" to scheme.onSurface,
                "surfaceVariant" to scheme.surfaceVariant, "onSurfaceVariant" to scheme.onSurfaceVariant,
                "surfaceContainerLowest" to scheme.surfaceContainerLowest, "surfaceContainerLow" to scheme.surfaceContainerLow,
                "surfaceContainer" to scheme.surfaceContainer, "surfaceContainerHigh" to scheme.surfaceContainerHigh,
                "surfaceContainerHighest" to scheme.surfaceContainerHighest,
                "surfaceBright" to scheme.surfaceBright, "surfaceDim" to scheme.surfaceDim, "surfaceTint" to scheme.surfaceTint,
                "outline" to scheme.outline, "outlineVariant" to scheme.outlineVariant,
                "inverseSurface" to scheme.inverseSurface, "inverseOnSurface" to scheme.inverseOnSurface,
                "inversePrimary" to scheme.inversePrimary,
            )
            for ((role, value) in expected) {
                assertEquals(Color(0xFF000000L or value.toLong()), actual[role], "$dark/$role")
            }
        }
    }

    @Test
    fun defaultSurfaceContainersHaveDistinctOrderedLevels() {
        for (dark in listOf(false, true)) {
            val scheme = eviloColorScheme(dark)
            val levels = listOf(scheme.surfaceContainerLowest, scheme.surfaceContainerLow,
                scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest)
            for ((first, second) in levels.zipWithNext()) {
                for ((a, b) in listOf(first.red to second.red, first.green to second.green, first.blue to second.blue)) {
                    assertTrue(if (dark) a < b else a > b, "$dark: ordered surface containers")
                }
            }
            assertEquals(scheme.surfaceContainerHigh, scheme.surfaceVariant)
            assertEquals(if (dark) scheme.surfaceContainerHighest else scheme.surface, scheme.surfaceBright)
        }
    }

    @Test
    fun historicalBlackAndWhiteUseTheSingleDefaultPalette() {
        assertEquals(4, ThemePreset.MONOCHROME.ordinal)
        assertEquals(7, ThemePreset.BLACK.ordinal)
        assertEquals(8, ThemePreset.WHITE.ordinal)
        for (dark in listOf(false, true)) {
            val default = eviloColorScheme(dark)
            assertSame(default, eviloColorScheme(dark))
            for (preset in listOf(ThemePreset.MONOCHROME, ThemePreset.BLACK, ThemePreset.WHITE)) {
                val settings = AppearanceSettings(preset = preset, customColors = CustomThemeColors(0, 0xFFFFFF, 0xFF00FF))
                val scheme = eviloColorScheme(dark, settings)
                assertEquals(default, scheme)
                assertSame(default, scheme, "$dark/$preset: cached Default")
                assertEquals(presetThemeColors(ThemePreset.MONOCHROME), presetThemeColors(preset))
            }
        }
    }

    @Test
    fun presetsAndExtremeCustomSeedsKeepReadableLabelsAndStableErrorRoles() {
        for (dark in listOf(false, true)) {
            val base = eviloColorScheme(dark, AppearanceSettings(preset = ThemePreset.TEAL))
            val settings = ThemePreset.entries.filter { it != ThemePreset.CUSTOM }.map { AppearanceSettings(preset = it) } +
                listOf(CustomThemeColors(0, 0xFFFFFF, 0xFFFF00), CustomThemeColors(0xFFFFFF, 0, 0x0000FF))
                    .map { AppearanceSettings(preset = ThemePreset.CUSTOM, customColors = it) }
            for (setting in settings) {
                val scheme = eviloColorScheme(dark, setting)
                for ((background, foreground) in listOf(scheme.primary to scheme.onPrimary,
                    scheme.secondary to scheme.onSecondary, scheme.tertiary to scheme.onTertiary,
                    scheme.primaryContainer to scheme.onPrimaryContainer,
                    scheme.secondaryContainer to scheme.onSecondaryContainer,
                    scheme.tertiaryContainer to scheme.onTertiaryContainer)) {
                    assertTrue(themeContrast(background, foreground) >= 4.5, "$dark/${setting.preset}")
                }
                if (setting.preset != ThemePreset.TEAL && setting.preset != ThemePreset.DYNAMIC) {
                    for (accent in listOf(scheme.primary, scheme.secondary, scheme.tertiary)) {
                        for (surface in listOf(scheme.background, scheme.surface, scheme.surfaceContainerLowest,
                            scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest)) {
                            assertTrue(themeContrast(accent, surface) >= 4.5, "$dark/${setting.preset}: accent on surface")
                        }
                    }
                }
                if (setting.preset in setOf(ThemePreset.TEAL, ThemePreset.DYNAMIC, ThemePreset.CUSTOM)) {
                    assertEquals(base.surface, scheme.surface)
                    assertEquals(base.background, scheme.background)
                }
                for (surface in listOf(scheme.background, scheme.surface, scheme.surfaceContainerLowest,
                    scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest)) {
                    assertTrue(themeContrast(surface, scheme.onSurface) >= 4.5, "$dark/${setting.preset}: text on surface")
                }
                assertEquals(base.error, scheme.error)
                assertEquals(base.onError, scheme.onError)
                assertEquals(base.errorContainer, scheme.errorContainer)
                assertEquals(base.onErrorContainer, scheme.onErrorContainer)
                assertEquals(base.scrim, scheme.scrim)
            }
        }
    }
}
