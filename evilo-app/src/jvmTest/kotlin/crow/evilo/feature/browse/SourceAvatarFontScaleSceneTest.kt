package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class SourceAvatarFontScaleSceneTest {
    @Test
    fun sourceAvatarGrowsWithFontScaleWithoutClippingInitial() = runTest {
        var previousHeight = 0f
        for (fontScale in listOf(1.0f, 1.6f, 2.0f)) {
            var avatarSize = IntSize.Zero
            val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Column(Modifier.padding(16.dp)) {
                                SourceAvatar("Source Plugins", Modifier.onSizeChanged { avatarSize = it })
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                val initial = nodes(scene).single { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "S" } == true
                }
                val layouts = mutableListOf<TextLayoutResult>()
                initial.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val layout = layouts.single()
                assertTrue(layout.lineCount == 1 && !layout.multiParagraph.didExceedMaxLines)
                if (fontScale == 1.0f) {
                    assertEquals(48, avatarSize.width)
                    assertEquals(48, avatarSize.height)
                } else {
                    assertTrue(avatarSize.height > 48, "fontScale=$fontScale avatar must grow: $avatarSize")
                    assertTrue(avatarSize.width == avatarSize.height, "Avatar must stay square: $avatarSize")
                    assertTrue(avatarSize.height >= layout.size.height + 7,
                        "fontScale=$fontScale avatar $avatarSize must fit text line ${layout.size.height}")
                    assertTrue(avatarSize.height > previousHeight)
                }
                val text = initial.boundsInRoot
                assertTrue(text.top >= 16f && text.bottom <= 16f + avatarSize.height &&
                    text.left >= 16f && text.right <= 16f + avatarSize.width,
                    "fontScale=$fontScale initial must stay inside avatar: $text in $avatarSize")
                capture(scene, "source-avatar-360-$fontScale")
                previousHeight = avatarSize.height.toFloat()
            } finally {
                scene.close()
            }
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(16) {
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
