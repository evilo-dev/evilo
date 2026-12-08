package crow.evilo.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class EviloSheetAppearanceTest {
    @Test
    fun oneStyleControlsLightAndDarkSheetRolesWithoutChangingTextOpacity() {
        val style = EviloSheetStyle(containerOpacity = 0.7f, scrimOpacity = 0.15f,
            groupOpacity = 0.3f, highlightOpacity = 0.1f)
        val light = eviloSheetColors(eviloBaseColorScheme(false), style)
        val dark = eviloSheetColors(eviloBaseColorScheme(true), style)
        listOf(light, dark).forEach {
            assertEquals(0.7f, it.container.alpha, 0.005f)
            assertEquals(0.15f, it.scrim.alpha, 0.005f)
            assertEquals(0.3f, it.group.alpha, 0.005f)
            assertEquals(0.1f, it.highlight.alpha, 0.005f)
            assertEquals(1f, it.content.alpha)
        }
        assertNotEquals(light.container, dark.container)
        assertNotEquals(light.content, dark.content)
    }

    @Test
    fun sharedSheetDefaultsAndInvalidOpacityRejection() {
        assertEquals(0.94f, EviloSheetStyle().containerOpacity)
        assertEquals(0.24f, EviloSheetStyle().scrimOpacity)
        assertFailsWith<IllegalArgumentException> { EviloSheetStyle(containerOpacity = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { EviloSheetStyle(scrimOpacity = 1.1f) }
    }
}
