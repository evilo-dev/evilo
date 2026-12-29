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
    fun defaultSchemeUsesExplicitCobaltSlateRoles() {
        assertEquals(ThemePreset.MONOCHROME, AppearanceSettings().preset)
        assertEquals(CustomThemeColors(0x2957D2, 0x52607A, 0x805A1E), presetThemeColors(ThemePreset.MONOCHROME))
        for (dark in listOf(false, true)) {
            val scheme = eviloColorScheme(dark)
            val expected = if (dark) mapOf(
                "primary" to 0x85ACFF, "onPrimary" to 0x081D4D,
                "primaryContainer" to 0x1B356B, "onPrimaryContainer" to 0xDAE6FF,
                "secondary" to 0x9FB1CE, "onSecondary" to 0x1B273D,
                "secondaryContainer" to 0x242F45, "onSecondaryContainer" to 0xDCE5F5,
                "tertiary" to 0xE5BE78, "onTertiary" to 0x412D08,
                "tertiaryContainer" to 0x4B3814, "onTertiaryContainer" to 0xFAEBCD,
                "background" to 0x0E131E, "onBackground" to 0xE8EEF8,
                "surface" to 0x171E2E, "onSurface" to 0xE8EEF8,
                "surfaceVariant" to 0x273248, "onSurfaceVariant" to 0x9AA7BF,
                "surfaceContainerLowest" to 0x0B0F18, "surfaceContainerLow" to 0x1B2335,
                "surfaceContainer" to 0x212B40, "surfaceContainerHigh" to 0x29354E,
                "surfaceContainerHighest" to 0x32405C,
                "surfaceBright" to 0x32405C, "surfaceDim" to 0x0E131E, "surfaceTint" to 0x85ACFF,
                "outline" to 0x6B7A96, "outlineVariant" to 0x364561,
                "inverseSurface" to 0xE8EEF8, "inverseOnSurface" to 0x182030, "inversePrimary" to 0x2B5CE6,
                "error" to 0xFF8A8E, "onError" to 0x540B10,
                "errorContainer" to 0x69151B, "onErrorContainer" to 0xFFDAD9, "scrim" to 0x000000,
            ) else mapOf(
                "primary" to 0x2957D2, "onPrimary" to 0xFFFFFF,
                "primaryContainer" to 0xDCE6FF, "onPrimaryContainer" to 0x123280,
                "secondary" to 0x52607A, "onSecondary" to 0xFFFFFF,
                "secondaryContainer" to 0xE1E7F3, "onSecondaryContainer" to 0x23304A,
                "tertiary" to 0x805A1E, "onTertiary" to 0xFFFFFF,
                "tertiaryContainer" to 0xF5E7CC, "onTertiaryContainer" to 0x4B3308,
                "background" to 0xE8EDF5, "onBackground" to 0x182030,
                "surface" to 0xFFFFFF, "onSurface" to 0x182030,
                "surfaceVariant" to 0xDCE3F0, "onSurfaceVariant" to 0x56627A,
                "surfaceContainerLowest" to 0xFFFFFF, "surfaceContainerLow" to 0xF4F7FC,
                "surfaceContainer" to 0xECF0F8, "surfaceContainerHigh" to 0xE2E8F3,
                "surfaceContainerHighest" to 0xD7DFEE,
                "surfaceBright" to 0xFFFFFF, "surfaceDim" to 0xD7DFEE, "surfaceTint" to 0x2957D2,
                "outline" to 0x7B879E, "outlineVariant" to 0xA9B4C7,
                "inverseSurface" to 0x242D40, "inverseOnSurface" to 0xEDF1F9, "inversePrimary" to 0x6D9BFF,
                "error" to 0xB8282C, "onError" to 0xFFFFFF,
                "errorContainer" to 0xFDE4E4, "onErrorContainer" to 0x5C1013, "scrim" to 0x000000,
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
                "error" to scheme.error, "onError" to scheme.onError,
                "errorContainer" to scheme.errorContainer, "onErrorContainer" to scheme.onErrorContainer,
                "scrim" to scheme.scrim,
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
                val curatedDefault = setting.preset in setOf(ThemePreset.MONOCHROME, ThemePreset.BLACK, ThemePreset.WHITE)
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
                if (curatedDefault) {
                    for (surface in listOf(scheme.background, scheme.surface, scheme.surfaceContainerLowest,
                        scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh,
                        scheme.surfaceContainerHighest)) {
                        assertTrue(themeContrast(scheme.error, surface) >= 4.5, "$dark/${setting.preset}: error on surface")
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
                val expectedError = if (curatedDefault) eviloColorScheme(dark) else base
                assertEquals(expectedError.error, scheme.error, "$dark/${setting.preset}: error")
                assertEquals(expectedError.onError, scheme.onError)
                assertEquals(expectedError.errorContainer, scheme.errorContainer)
                assertEquals(expectedError.onErrorContainer, scheme.onErrorContainer)
                assertEquals(base.scrim, scheme.scrim)
            }
        }
    }
}
