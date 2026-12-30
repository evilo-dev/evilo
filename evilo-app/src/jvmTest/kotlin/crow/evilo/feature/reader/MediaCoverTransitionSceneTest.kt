package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.LocalEviloAnimatedVisibilityScope
import crow.evilo.ui.LocalEviloPageTransitionStyle
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Exercise the production modifier without network requests or decoded artwork. */
@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MediaCoverTransitionSceneTest {
    @Test
    fun catalogToDetailsAndBackKeepSharedBoundsActive() = runTest {
        var page by mutableStateOf(MediaBrowserPage.CATALOG)
        val cover = MediaCoverKey(Any(), "work", "https://images.invalid/cover", "source")
        var sharedRunning = false
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                val sharedScope = this
                sharedRunning = isTransitionActive
                EviloPageTransition(page, { it }, { it.navigationDepth() }) { displayed ->
                    CompositionLocalProvider(LocalMediaCoverTransitionContext provides MediaCoverTransitionContext(
                        LocalEviloAnimatedVisibilityScope.current, "source", MediaBrowserPage.CATALOG)) {
                        Box(Modifier.size(if (displayed == MediaBrowserPage.CATALOG) 100.dp else 320.dp)
                            .then(mediaCoverSharedModifier(cover, sharedScope, true, RectangleShape, false))
                            .background(Color.Gray))
                    }
                }
            }
        }
        try {
            repeat(5) { frame(scene) }
            assertFalse(sharedRunning)
            page = MediaBrowserPage.DETAILS
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
            page = MediaBrowserPage.CATALOG
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
        } finally { scene.close() }
    }

    @Test
    fun pageOffDoesNotAnimateTheCoverIndependentlyOfThePage() = runTest {
        var page by mutableStateOf(MediaBrowserPage.CATALOG)
        val cover = MediaCoverKey(Any(), "work", "https://images.invalid/cover", "source")
        var sharedStarted = false
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloPageTransitionStyle provides PageTransitionStyle.NONE) {
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    val sharedScope = this
                    if (isTransitionActive) sharedStarted = true
                    EviloPageTransition(page, { it }, { it.navigationDepth() }) { displayed ->
                        CompositionLocalProvider(LocalMediaCoverTransitionContext provides MediaCoverTransitionContext(
                            LocalEviloAnimatedVisibilityScope.current, "source", MediaBrowserPage.CATALOG)) {
                            Box(Modifier.size(if (displayed == MediaBrowserPage.CATALOG) 100.dp else 320.dp)
                                .then(mediaCoverSharedModifier(cover, sharedScope, true, RectangleShape, false))
                                .background(Color.Gray))
                        }
                    }
                }
            }
        }
        try {
            repeat(5) { frame(scene) }
            for (target in listOf(MediaBrowserPage.DETAILS, MediaBrowserPage.CATALOG)) {
                page = target
                repeat(12) { frame(scene) }
                assertFalse(sharedStarted, "Off must not leave a shared cover travelling to $target")
            }
        } finally { scene.close() }
    }

    @Test
    fun heroToCompactAndBackRetainStableHeaderRegistrations() = runTest {
        var mode by mutableStateOf(DetailHeaderMode.FULL_WIDTH)
        val cover = MediaCoverKey(Any(), "work", "https://images.invalid/cover", "source")
        var sharedRunning = false
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                val sharedScope = this
                sharedRunning = isTransitionActive
                val transition = updateTransition(mode, label = "test-header")
                val retained = transition.currentState != transition.targetState || transition.isRunning
                transition.AnimatedContent(transitionSpec = {
                    fadeIn(EviloMotion.spatialSpec()) togetherWith
                        (fadeOut(EviloMotion.spatialSpec()) + ExitTransition.KeepUntilTransitionsFinished)
                }) { displayed ->
                    CompositionLocalProvider(LocalMediaCoverHeader provides MediaCoverHeaderContext(
                        displayed, retained, this)) {
                        Box(Modifier.size(if (displayed == DetailHeaderMode.FULL_WIDTH) 320.dp else 104.dp)
                            .then(mediaCoverSharedModifier(cover, sharedScope, true, RectangleShape, false))
                            .background(Color.Gray))
                    }
                }
            }
        }
        try {
            repeat(5) { frame(scene) }
            mode = DetailHeaderMode.COMPACT
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
            mode = DetailHeaderMode.FULL_WIDTH
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
        } finally { scene.close() }
    }

    @Test
    fun previewEnlargementAndDismissalKeepBothCoverEndpoints() = runTest {
        var open by mutableStateOf(false)
        val cover = MediaCoverKey(Any(), "work", "https://images.invalid/cover", "source")
        var sharedRunning = false
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                val sharedScope = this
                sharedRunning = isTransitionActive
                val transition = updateTransition(open, label = "test-preview")
                val retained = mediaCoverPreviewRetained(transition.currentState, transition.targetState, transition.isRunning)
                val header = updateTransition(DetailHeaderMode.FULL_WIDTH, label = "test-preview-header")
                header.AnimatedContent { mode ->
                    CompositionLocalProvider(
                        LocalMediaCoverPreview provides MediaCoverPreviewContext(open, retained),
                        LocalMediaCoverHeader provides MediaCoverHeaderContext(mode, false, this),
                    ) {
                        Box(Modifier.size(400.dp, 300.dp)
                            .then(mediaCoverSharedModifier(cover, sharedScope, true, RectangleShape, true))
                            .background(Color.Gray))
                    }
                }
                transition.AnimatedVisibility(visible = { it }, enter = fadeIn(EviloMotion.spatialSpec()),
                    exit = fadeOut(EviloMotion.spatialSpec())) {
                    val shared = mediaCoverPreviewModifier(sharedScope,
                        MediaCoverPreviewKey(cover, DetailHeaderMode.FULL_WIDTH), open, RectangleShape, 3f)
                    Box(Modifier.size(400.dp, 800.dp).then(shared).background(Color.Gray))
                }
            }
        }
        try {
            repeat(5) { frame(scene) }
            open = true
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
            open = false
            awaitShared(scene) { sharedRunning }
            repeat(40) { frame(scene) }
            assertFalse(sharedRunning)
        } finally { scene.close() }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }

    private fun TestScope.awaitShared(scene: ImageComposeScene, running: () -> Boolean) {
        repeat(20) {
            frame(scene)
            if (running()) return
        }
        assertTrue(running(), "The matching cover endpoints did not start a bounds transition")
    }
}
