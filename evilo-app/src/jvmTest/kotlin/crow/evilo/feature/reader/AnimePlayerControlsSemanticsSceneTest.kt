package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimePlayerControlsSemanticsSceneTest {
    @Test
    fun bufferingButtonPausesAndResumesBeforeNativePlaybackStarts() = runTest {
        val commands = mutableListOf<String>()
        val controller = AnimeVideoController().apply {
            onPause = { commands += "pause" }
            onPlay = { commands += "play" }
        }
        val scene = overlayScene(controller, dark = true)
        try {
            settle(scene)
            capture(scene, "anime-buffering-pause-360")
            tap(scene, clickableControl(scene, "Pause").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf("pause"), commands)
            capture(scene, "anime-buffering-resume-360")
            tap(scene, clickableControl(scene, "Play").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf("pause", "play"), commands)
            assertTrue(controller.isBuffering)
            clickableControl(scene, "Pause")
        } finally {
            scene.close()
        }
    }

    @Test
    fun scrubberExposesProgressRangeAndSeeksThroughSemantics() = runTest {
        for (dark in listOf(false, true)) {
            val controller = AnimeVideoController(startPositionMs = 50_000L).apply {
                durationMs = 200_000L
                bufferedMs = 100_000L
                isPlaying = true
                isBuffering = false
            }
            val scene = overlayScene(controller, dark)
            try {
                settle(scene)
                val scrubber = scrubber(scene)
                val info = scrubber.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
                assertNotNull(info, "Scrubber must expose a progress range.")
                assertEquals(0f, info.range.start)
                assertEquals(1f, info.range.endInclusive)
                assertNear(0.25f, info.current)
                assertTrue(scrubber.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it == "Playback progress" } == true)
                val setProgress = scrubber.config.getOrNull(SemanticsActions.SetProgress)
                assertNotNull(setProgress, "Scrubber must expose a SetProgress accessibility action.")

                assertEquals(true, setProgress.action?.invoke(0.5f))
                settle(scene)
                assertEquals(100_000L, controller.positionMs)
                assertNear(0.5f, scrubber(scene).config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current ?: -1f)

                assertEquals(true, scrubber(scene).config.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(2f))
                settle(scene)
                assertEquals(200_000L, controller.positionMs)

                capture(scene, "anime-scrubber-${if (dark) "dark" else "light"}-360")
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun scrubberWithoutDurationStaysDisabledAndHasNoSeekAction() = runTest {
        val controller = AnimeVideoController(startPositionMs = 5_000L).apply {
            durationMs = 0L
            isBuffering = false
        }
        val scene = overlayScene(controller, dark = true)
        try {
            settle(scene)
            val scrubber = scrubber(scene)
            val info = scrubber.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            assertNotNull(info)
            assertEquals(0f, info.current)
            assertEquals(0f, info.range.start)
            assertEquals(1f, info.range.endInclusive)
            assertNotNull(scrubber.config.getOrNull(SemanticsProperties.Disabled))
            assertTrue(scrubber.config.getOrNull(SemanticsActions.SetProgress)?.action == null,
                "An unknown-duration scrubber must not expose a seek action.")
            assertEquals(5_000L, controller.positionMs)
            capture(scene, "anime-scrubber-unknown-360")
        } finally {
            scene.close()
        }
    }

    @Test
    fun playbackControlsMeetMinimumTouchTargets() = runTest {
        for ((fontScale, dark) in listOf(1f to false, 1.6f to true)) {
            val controller = AnimeVideoController(startPositionMs = 50_000L).apply {
                durationMs = 200_000L
                bufferedMs = 100_000L
                isPlaying = true
                isBuffering = false
            }
            val seeks = mutableListOf<Int>()
            var fullscreenToggles = 0
            val scene = overlayScene(
                controller = controller,
                dark = dark,
                fontScale = fontScale,
                onToggleFullscreen = { fullscreenToggles++ },
                onSeekBy = { seeks += it },
            )
            try {
                settle(scene)
                val scrubber = scrubber(scene)
                val rewind = clickableControl(scene, "Rewind 10 seconds")
                val forward = clickableControl(scene, "Forward 10 seconds")
                val mute = clickableControl(scene, "Mute")
                val fullscreen = clickableControl(scene, "Enter fullscreen")
                val play = clickableControl(scene, "Pause")
                for (node in listOf(scrubber, rewind, forward, mute, fullscreen, play)) {
                    assertTrue(node.boundsInRoot.width >= 47.5f && node.boundsInRoot.height >= 47.5f,
                        "fontScale=$fontScale controls need 48dp touch bounds: ${node.boundsInRoot}")
                }
                assertDisjoint(scrubber, mute)
                assertDisjoint(scrubber, fullscreen)
                assertDisjoint(mute, fullscreen)
                assertTrue(listOf(rewind, forward, play).all {
                    it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= 360f
                }, "Center controls must stay inside the 360dp width.")
                capture(scene, "anime-controls-targets-${if (dark) "dark" else "light"}-360")

                tap(scene, clickableControl(scene, "Mute").boundsInRoot.center)
                settle(scene)
                assertTrue(controller.muted)
                tap(scene, clickableControl(scene, "Forward 10 seconds").boundsInRoot.center)
                settle(scene)
                assertEquals(listOf(10), seeks)
                tap(scene, clickableControl(scene, "Enter fullscreen").boundsInRoot.center)
                settle(scene)
                assertEquals(1, fullscreenToggles)
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun streamSwitchControlMeetsTouchTargetAndDescribesCurrentStream() = runTest {
        val streams = listOf(
            MediaStream("Main", "https://media.example/main"),
            MediaStream("Backup", "https://media.example/backup"),
        )
        val selected = mutableListOf<Int>()
        val controller = AnimeVideoController(startPositionMs = 10_000L).apply {
            durationMs = 100_000L
            isPlaying = true
            isBuffering = false
        }
        val scene = overlayScene(
            controller = controller,
            dark = false,
            streams = streams,
            activeStreamIndex = 0,
            onSelectStream = { selected += it },
        )
        try {
            settle(scene)
            val button = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick)?.label == "Switch playback source"
            }
            assertTrue(button.boundsInRoot.width >= 47.5f && button.boundsInRoot.height >= 47.5f,
                "Stream switch needs a 48dp touch target: ${button.boundsInRoot}")
            assertEquals("Current source: Main", button.config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(button.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Main" } == true)
            capture(scene, "anime-stream-switch-light-360")

            tap(scene, button.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(1), selected, "Tapping must advance exactly one stream.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun bottomBarKeepsScrubberTouchableWithLongDurationAtLargeFont() = runTest {
        val controller = AnimeVideoController(startPositionMs = 3_600_000L).apply {
            durationMs = 12L * 3_600_000L
            bufferedMs = 6L * 3_600_000L
            isPlaying = true
            isBuffering = false
        }
        val scene = overlayScene(controller = controller, dark = false, fontScale = 2f)
        try {
            settle(scene)
            val scrubber = scrubber(scene)
            val mute = clickableControl(scene, "Mute")
            val fullscreen = clickableControl(scene, "Enter fullscreen")
            assertTrue(scrubber.boundsInRoot.width >= 47.5f && scrubber.boundsInRoot.height >= 47.5f,
                "Long-duration scrubber must keep a 48dp touch target at 2x font: ${scrubber.boundsInRoot}")
            for (node in listOf(mute, fullscreen)) {
                assertTrue(node.boundsInRoot.width >= 47.5f && node.boundsInRoot.height >= 47.5f,
                    "Bottom bar buttons need 48dp touch bounds: ${node.boundsInRoot}")
                assertTrue(node.boundsInRoot.left >= -0.5f && node.boundsInRoot.right <= 360.5f)
            }
            assertDisjoint(scrubber, mute)
            assertDisjoint(scrubber, fullscreen)
            assertDisjoint(mute, fullscreen)
            val positionText = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "1:00:00" } == true
            }
            val durationText = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "12:00:00" } == true
            }
            for (node in listOf(positionText, durationText)) {
                assertTrue(node.boundsInRoot.left >= -0.5f && node.boundsInRoot.right <= 360.5f,
                    "Time labels must stay inside 360dp: ${node.boundsInRoot}")
            }
            assertDisjoint(positionText, durationText)
            capture(scene, "anime-bottom-bar-long-2x-360")

            assertEquals(true, scrubber.config.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(0.5f))
            settle(scene)
            assertEquals(6L * 3_600_000L, controller.positionMs)
        } finally {
            scene.close()
        }
    }

    @Test
    fun longStreamNameKeepsTopBarControlsAndTitleInsideNarrowWidth() = runTest {
        val longStream = "A very long primary playback source name that must truncate cleanly"
        for (fullscreen in listOf(false, true)) {
            val streams = listOf(
                MediaStream(longStream, "https://media.example/main"),
                MediaStream("Backup", "https://media.example/backup"),
            )
            var active by mutableStateOf(0)
            val selected = mutableListOf<Int>()
            val controller = AnimeVideoController(startPositionMs = 10_000L).apply {
                durationMs = 100_000L
                isPlaying = true
                isBuffering = false
            }
            val episodeTitle = "Episode 1: A long episode title for the narrow top bar"
            val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            AnimePlayerOverlay(
                                visible = true,
                                fullscreen = fullscreen,
                                episodeTitle = episodeTitle,
                                streams = streams,
                                activeStreamIndex = active,
                                controller = controller,
                                onBack = {},
                                onSelectStream = { active = it; selected += it },
                                onOpenSettings = {},
                                onOpenEpisodes = {},
                                onOpenExternal = if (fullscreen) ({}) else null,
                                onToggleFullscreen = {},
                                onSeekBy = {},
                            )
                        }
                    }
                }
            }
            try {
                settle(scene)
                val back = clickableControl(scene, "Back")
                val stream = nodes(scene).single { node ->
                    node.config.getOrNull(SemanticsActions.OnClick)?.label == "Switch playback source"
                }
                val settings = clickableControl(scene, "Player settings")
                val actions = buildList {
                    add(back)
                    add(stream)
                    add(settings)
                    if (fullscreen) {
                        add(clickableControl(scene, "Episodes"))
                        add(clickableControl(scene, "Open in external player"))
                    }
                }
                actions.forEach { node ->
                    val bounds = node.boundsInRoot
                    assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                        "Top bar control must stay inside 360dp: $bounds")
                    assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                        "Top bar control needs a 48dp touch target: $bounds")
                }
                for (first in actions.indices) for (second in first + 1 until actions.size) {
                    assertDisjoint(actions[first], actions[second])
                }
                val title = nodes(scene).first { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == episodeTitle } == true
                }
                assertTrue(title.boundsInRoot.left >= -0.5f && title.boundsInRoot.right <= 360.5f,
                    "Episode title must stay inside the top bar: ${title.boundsInRoot}")
                assertTrue(title.boundsInRoot.width >= 60f,
                    "Episode title should retain readable width: ${title.boundsInRoot}")
                assertDisjoint(back, title)
                assertDisjoint(title, stream)
                assertTrue(stream.boundsInRoot.width <= 120.5f,
                    "Long stream name must not expand the switch beyond its cap: ${stream.boundsInRoot}")
                assertEquals("Current source: $longStream",
                    stream.config.getOrNull(SemanticsProperties.StateDescription))
                val streamText = nodes(scene).firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longStream } == true
                }
                assertNotNull(streamText, "Stream switch should still expose the active source name.")
                assertTrue(streamText.boundsInRoot.width <= stream.boundsInRoot.width + 0.5f)
                capture(scene, "anime-stream-long-topbar-${if (fullscreen) "full" else "standard"}-360")

                tap(scene, stream.boundsInRoot.center)
                settle(scene)
                assertEquals(listOf(1), selected, "Tapping stream switch must advance exactly once.")
                val after = nodes(scene).single { node ->
                    node.config.getOrNull(SemanticsActions.OnClick)?.label == "Switch playback source"
                }
                assertEquals("Current source: Backup", after.config.getOrNull(SemanticsProperties.StateDescription))
                assertTrue(after.boundsInRoot.width <= 120.5f)
            } finally {
                scene.close()
            }
        }
    }

    private fun TestScope.overlayScene(
        controller: AnimeVideoController,
        dark: Boolean,
        fontScale: Float = 1f,
        streams: List<MediaStream> = emptyList(),
        activeStreamIndex: Int = 0,
        onSelectStream: (Int) -> Unit = {},
        onToggleFullscreen: () -> Unit = {},
        onSeekBy: (Int) -> Unit = {},
    ): ImageComposeScene =
        ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            val body: @Composable () -> Unit = {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AnimePlayerOverlay(
                            visible = true,
                            fullscreen = false,
                            episodeTitle = "Episode 1",
                            streams = streams,
                            activeStreamIndex = activeStreamIndex,
                            controller = controller,
                            onBack = {},
                            onSelectStream = onSelectStream,
                            onOpenSettings = {},
                            onOpenEpisodes = {},
                            onOpenExternal = null,
                            onToggleFullscreen = onToggleFullscreen,
                            onSeekBy = onSeekBy,
                        )
                    }
                }
            }
            if (fontScale == 1f) body() else CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) { body() }
        }

    private fun clickableControl(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "Touch targets must not overlap: $a and $b",
        )
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun scrubber(scene: ImageComposeScene): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Playback progress" } == true
    }

    private fun assertNear(expected: Float, actual: Float) {
        assertTrue(abs(expected - actual) < 0.001f, "Expected $expected but was $actual")
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
