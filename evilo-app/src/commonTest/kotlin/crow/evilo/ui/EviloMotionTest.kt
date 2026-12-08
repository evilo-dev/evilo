package crow.evilo.ui

import androidx.compose.animation.core.TweenSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import crow.evilo.appearance.PageTransitionStyle
import kotlin.test.assertNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class EviloMotionTest {
    @Test
    fun sheetShowHideAndScrimUseTheSameDurationAndEasing() {
        val show = assertIs<TweenSpec<Float>>(EviloMotion.SheetScheme.defaultSpatialSpec<Float>())
        val hide = assertIs<TweenSpec<Float>>(EviloMotion.SheetScheme.fastEffectsSpec<Float>())
        val scrim = assertIs<TweenSpec<Float>>(EviloMotion.SheetScheme.defaultEffectsSpec<Float>())
        assertEquals(400, show.durationMillis)
        assertEquals(show, hide)
        assertEquals(show, scrim)
        assertEquals(EviloMotion.Easing, show.easing)
        // Scoping the sheet must not lengthen ordinary component exits.
        assertEquals(180, assertIs<TweenSpec<Float>>(EviloMotion.Scheme.fastEffectsSpec<Float>()).durationMillis)
    }

    @Test
    fun pageAndSharedSpatialMotionIsSlowerThanSelectionReplacement() {
        assertEquals(460, EviloMotion.spatialSpec<Float>().durationMillis)
        assertEquals(320, EviloMotion.replacementSpec<Float>().durationMillis)
        assertEquals(220, EviloMotion.componentSpec<Float>().durationMillis)
        assertTrue(EviloMotion.PageDurationMillis > EviloMotion.ReplacementDurationMillis)
    }

    @Test
    fun pageSlideUsesItsOwnTimingWithoutChangingSharedCoverMotion() {
        assertEquals(40f, EviloMotion.PageSlideDistance.value)
        assertEquals(56f, EviloMotion.NavigationSlideDistance.value)
        assertEquals(380, EviloMotion.navigationSpec<Float>().durationMillis)
        assertEquals(EviloMotion.NavigationEasing, EviloMotion.navigationSpec<Float>().easing)
        assertEquals(460, EviloMotion.spatialSpec<Float>().durationMillis)
        assertEquals(EviloMotion.Easing, EviloMotion.spatialSpec<Float>().easing)
    }

    @Test
    fun successiveBackDestinationsDoNotShareTheOutgoingPagesZIndex() {
        for (style in PageTransitionStyle.entries) {
            val fonts = eviloOrdinaryPageTransform(style, 1, 3, 32, 1)
            val appearance = eviloOrdinaryPageTransform(style, -1, 2, 32, 1)
            val root = eviloOrdinaryPageTransform(style, -1, 1, 32, 1)
            assertTrue(fonts.targetContentZIndex > appearance.targetContentZIndex)
            assertTrue(appearance.targetContentZIndex > root.targetContentZIndex)
            assertNull(root.sizeTransform)
        }
    }

    @Test
    fun sharedEasingStaysMonotonicWithoutOvershoot() {
        var previous = 0f
        for (step in 0..100) {
            val value = EviloMotion.Easing.transform(step / 100f)
            assertTrue(value in 0f..1f)
            assertTrue(value >= previous)
            previous = value
        }
        assertEquals(0f, EviloMotion.Easing.transform(0f))
        assertEquals(1f, EviloMotion.Easing.transform(1f))
    }
}
