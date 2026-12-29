package crow.evilo.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EviloThemeRevealTest {
    @Test
    fun radiusCoversEveryCornerFromAnOffCenterControl() {
        val size = Size(1080f, 2400f)
        val origin = Offset(900f, 320f)
        val radius = themeRevealRadius(origin, size)
        listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height),
            Offset(size.width, size.height)).forEach { corner ->
            assertTrue((corner - origin).getDistance() <= radius + 0.01f)
        }
    }

    @Test
    fun coverRadiusExtendsPastFarthestCornerSoSoftEdgeClearsViewport() {
        val size = Size(1080f, 2400f)
        val origin = Offset(900f, 320f)
        val radius = themeRevealRadius(origin, size)
        val cover = themeRevealCoverRadius(origin, size)
        assertEquals(radius / ThemeRevealHardStop, cover, 0.01f)
        assertEquals(radius, cover * ThemeRevealHardStop, 0.01f)
    }

    @Test
    fun missingInvalidOrOutsideOriginsStayInsideTheViewport() {
        val size = Size(100f, 200f)
        assertEquals(Offset(50f, 100f), themeRevealOrigin(null, size))
        assertEquals(Offset(50f, 100f), themeRevealOrigin(Offset(Float.NaN, 0f), size))
        assertEquals(Offset(0f, 200f), themeRevealOrigin(Offset(-20f, 400f), size))
    }

    @Test
    fun anUnmountedControllerAppliesWithoutRequiringGraphics() {
        var calls = 0
        val state = EviloThemeRevealState()
        state.change { calls++ }
        assertEquals(1, calls)
        state.running = true
        state.change { calls++ }
        assertEquals(1, calls)
    }

    @Test
    fun directionExpandsOnDarkOrPaletteChangeAndContractsOnDarkToLight() {
        assertEquals(450, ThemeRevealDurationMillis)
        val light = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.TEAL)
        val dark = AppearanceSettings(mode = ThemeMode.DARK, preset = ThemePreset.TEAL)
        val oceanLight = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.OCEAN)
        val customA = AppearanceSettings(mode = ThemeMode.DARK, preset = ThemePreset.CUSTOM,
            customColors = CustomThemeColors(0x112233, 0x445566, 0x778899))
        val customB = customA.copy(customColors = CustomThemeColors(0x334455, 0x445566, 0x778899))

        assertEquals(ThemeRevealDirection.EXPAND, themeRevealDirection(light, dark, beforeDark = false, afterDark = true))
        assertEquals(ThemeRevealDirection.CONTRACT, themeRevealDirection(dark, light, beforeDark = true, afterDark = false))
        assertEquals(ThemeRevealDirection.EXPAND, themeRevealDirection(light, oceanLight, beforeDark = false, afterDark = false))
        assertEquals(ThemeRevealDirection.EXPAND, themeRevealDirection(dark, oceanLight, beforeDark = true, afterDark = false))
        assertEquals(ThemeRevealDirection.EXPAND, themeRevealDirection(customA, customB, beforeDark = true, afterDark = true))
    }

    @Test
    fun visualChangeDetectionSkipsNoOpModeSwitchWithSameResolvedTone() {
        val system = AppearanceSettings(mode = ThemeMode.SYSTEM, preset = ThemePreset.MONOCHROME)
        val light = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.MONOCHROME)
        assertFalse(themeRevealHasVisualChange(system, light, beforeDark = false, afterDark = false))
        assertTrue(themeRevealHasVisualChange(system, light, beforeDark = true, afterDark = false))
    }

    @Test
    fun wipeFeatherStartsAndEndsOutsideTheViewportInBothDirections() {
        for (direction in ThemeRevealDirection.entries) {
            val start = themeWipeBoundary(0f, direction)
            val end = themeWipeBoundary(1f, direction)
            assertEquals(if (direction == ThemeRevealDirection.EXPAND) -0.06f else 1.06f, start, 0.0001f)
            assertEquals(if (direction == ThemeRevealDirection.EXPAND) 1.06f else -0.06f, end, 0.0001f)
            val values = (0..100).map { themeWipeBoundary(it / 100f, direction) }
            assertTrue(values.zipWithNext().all { (a, b) -> if (direction == ThemeRevealDirection.EXPAND) b >= a else b <= a })
        }
    }

    @Test
    fun animatedRadiusExpandsAndContractsBetweenZeroAndCoverRadius() {
        val size = Size(1080f, 2400f)
        val origin = Offset(900f, 320f)
        val cover = themeRevealCoverRadius(origin, size)
        assertEquals(0f, themeRevealAnimatedRadius(origin, size, ThemeRevealDirection.EXPAND, 0f), 0.01f)
        assertEquals(cover, themeRevealAnimatedRadius(origin, size, ThemeRevealDirection.EXPAND, 1f), 0.01f)
        assertEquals(cover, themeRevealAnimatedRadius(origin, size, ThemeRevealDirection.CONTRACT, 0f), 0.01f)
        assertEquals(0f, themeRevealAnimatedRadius(origin, size, ThemeRevealDirection.CONTRACT, 1f), 0.01f)
    }
}
