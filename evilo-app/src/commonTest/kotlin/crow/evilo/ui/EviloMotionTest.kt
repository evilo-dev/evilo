package crow.evilo.ui

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
    fun pageStackUsesItsOwnTimingWithoutChangingSharedCoverMotion() {
        // Page stack timings: fade 300, slide 400, scale 500.
        assertEquals(300, EviloMotion.pageFadeSpec<Float>().durationMillis)
        assertEquals(400, EviloMotion.pageSlideSpec<Float>().durationMillis)
        assertEquals(500, EviloMotion.pageScaleSpec<Float>().durationMillis)
        assertEquals(EviloMotion.PageFadeEasing, EviloMotion.pageFadeSpec<Float>().easing)
        assertEquals(EviloMotion.PageEasing, EviloMotion.pageSlideSpec<Float>().easing)
        assertEquals(EviloMotion.PageScaleEasing, EviloMotion.pageScaleSpec<Float>().easing)
        assertEquals(40f, EviloMotion.PageSlideDistance.value)
        assertEquals(56f, EviloMotion.NavigationSlideDistance.value)
        assertEquals(380, EviloMotion.navigationSpec<Float>().durationMillis)
        assertEquals(EviloMotion.NavigationEasing, EviloMotion.navigationSpec<Float>().easing)
        assertEquals(460, EviloMotion.spatialSpec<Float>().durationMillis)
        assertEquals(EviloMotion.Easing, EviloMotion.spatialSpec<Float>().easing)
    }

    @Test
    fun successiveBackDestinationsDoNotShareTheOutgoingPagesZIndex() {
        val fonts = eviloOrdinaryPageTransform(1, 3, 1)
        val appearance = eviloOrdinaryPageTransform(-1, 2, 1)
        val root = eviloOrdinaryPageTransform(-1, 1, 1)
        assertTrue(fonts.targetContentZIndex > appearance.targetContentZIndex)
        assertTrue(appearance.targetContentZIndex > root.targetContentZIndex)
        assertNull(root.sizeTransform)
    }

    @Test
    fun directDetailsReturnsStayBelowTheInitialSceneForEveryPageStyle() {
        for (style in crow.evilo.appearance.PageTransitionStyle.entries) {
            val toSearch = eviloOrdinaryPageTransform(-1, 1, -1, style = style, density = 2f)
            val toCatalog = eviloOrdinaryPageTransform(-1, 0, -1, style = style, density = 2f)
            assertTrue(toSearch.targetContentZIndex < 0f, "$style must reveal search underneath details")
            assertTrue(toCatalog.targetContentZIndex < toSearch.targetContentZIndex)
            assertNull(toSearch.sizeTransform)
            if (style != crow.evilo.appearance.PageTransitionStyle.NONE) {
                assertTrue(toSearch.initialContentExit != androidx.compose.animation.ExitTransition.None, "$style needs a pop exit")
            }
        }
    }

    @Test
    fun motionPaceScalesSharedSpecsAndSnapsWhenDisabled() {
        try {
            EviloMotion.durationScale = 0.5f
            assertEquals(110, EviloMotion.componentSpec<Float>().durationMillis)
            assertEquals(230, EviloMotion.spatialSpec<Float>().durationMillis)
            assertEquals(200, EviloMotion.pageSlideSpec<Float>().durationMillis)
            assertEquals(200, EviloMotion.sheetSpec<Float>().durationMillis)
            assertTrue(EviloMotion.CapsuleLead !is SnapSpec<*>)
            EviloMotion.durationScale = 1.35f
            assertEquals(297, EviloMotion.componentSpec<Float>().durationMillis)
            EviloMotion.durationScale = 0f
            assertEquals(0, EviloMotion.componentSpec<Float>().durationMillis)
            assertEquals(0, EviloMotion.navigationSpec<Float>().durationMillis)
            assertTrue(EviloMotion.CapsuleLead is SnapSpec<*>)
            assertTrue(EviloMotion.CapsulePress is SnapSpec<*>)
        } finally {
            EviloMotion.durationScale = 1f
        }
        assertEquals(220, EviloMotion.componentSpec<Float>().durationMillis)
        assertTrue(EviloMotion.CapsuleLead !is SnapSpec<*>)
    }

    @Test
    fun independentlyDisabledChannelsDoNotDisableOtherEffects() {
        try {
            EviloMotion.settings = crow.evilo.appearance.MotionSettings(
                panel = crow.evilo.appearance.PanelTransitionStyle.NONE,
                layout = crow.evilo.appearance.LayoutTransitionStyle.NONE)
            assertEquals(0, EviloMotion.componentSpec<Float>().durationMillis)
            assertEquals(0, EviloMotion.sheetSpec<Float>().durationMillis)
            assertEquals(0, EviloMotion.spatialSpec<Float>().durationMillis)
            assertEquals(240, EviloMotion.iconSpec<Float>().durationMillis)
            assertEquals(320, EviloMotion.replacementSpec<Float>().durationMillis)
            assertEquals(400, EviloMotion.pageSlideSpec<Float>().durationMillis)
            assertEquals(androidx.compose.animation.EnterTransition.None,
                eviloTextTransform(crow.evilo.appearance.TextTransitionStyle.NONE, 4).targetContentEnter)
            assertEquals(androidx.compose.animation.EnterTransition.None,
                eviloIconTransform(crow.evilo.appearance.IconTransitionStyle.NONE, 6).targetContentEnter)
        } finally { EviloMotion.settings = crow.evilo.appearance.MotionSettings() }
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
