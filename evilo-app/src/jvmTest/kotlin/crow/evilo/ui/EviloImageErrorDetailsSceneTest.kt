package crow.evilo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.feature.reader.ImageFailure
import crow.evilo.feature.reader.ImageFailureKind
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloImageErrorDetailsSceneTest {
    @Test
    fun copyActionCopiesFormattedByteLimitAndShowsToast() = runTest {
        val toasts = EviloToastState()
        var copied: String? = null
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }

            override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
        }
        val failure = ImageFailure(
            kind = ImageFailureKind.LIMIT,
            redactedAddress = "https://cdn.example.com/page.webp",
            maxBytes = 16L * 1024L * 1024L,
        )
        val scene = ImageComposeScene(600, 500, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalEviloToastState provides toasts,
                LocalClipboardManager provides clipboard,
            ) {
                MaterialTheme {
                    EviloImageErrorDetails(failure = failure, onDismiss = {})
                }
            }
        }
        try {
            repeat(6) { frame(scene) }
            val buttons = allNodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            val copyButton = buttons.firstOrNull { node ->
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
                text.contains("Copy", ignoreCase = true) || text.contains("复制")
            }
            assertNotNull(copyButton, "EviloImageErrorDetails should expose a Copy button.")
            copyButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            frame(scene)
            val copiedText = copied
            assertNotNull(copiedText, "Clicking Copy must write diagnostic details to the clipboard.")
            assertTrue(
                copiedText.contains("16.0 MB (16777216 B)"),
                "Copied diagnostic text should include formatted byte limit (actual: $copiedText).",
            )
            assertNotNull(toasts.current, "Clicking Copy must display a confirmation toast.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun retryAndPluginDetailsButtonsMeet48dpAndActOnce() = runTest {
        val cases = listOf(
            Triple(ImageFailure(ImageFailureKind.NETWORK, redactedAddress = "https://cdn.example.com/a.webp"), "Retry", 0),
            Triple(ImageFailure(ImageFailureKind.PERMISSION, redactedAddress = "https://cdn.example.com/private.webp"), "Plugin details", 1),
        )
        for ((failure, label, actionKind) in cases) {
            var dismissals = 0
            var retries = 0
            var pluginDetails = 0
            val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            EviloImageErrorDetails(
                                failure = failure,
                                onDismiss = { dismissals++ },
                                onPluginDetails = { pluginDetails++ },
                                onRetry = { retries++ },
                            )
                        }
                    }
                }
            }
            try {
                repeat(10) { frame(scene) }
                val buttons = allNodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                val action = buttons.first { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                }
                assertTrue(action.boundsInRoot.height >= 47.5f,
                    "$label needs a 48dp touch target: ${action.boundsInRoot}")
                assertTrue(action.boundsInRoot.left >= -0.5f && action.boundsInRoot.right <= 360.5f)
                capture(scene, "image-error-details-${if (actionKind == 0) "retry" else "plugin"}-360")
                action.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                frame(scene)
                if (actionKind == 0) assertEquals(1, retries, "Retry must fire once.") else assertEquals(1, pluginDetails, "Plugin details must fire once.")
                assertEquals(1, dismissals, "$label must close details once.")
            } finally {
                scene.close()
            }
        }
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

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            result += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }
}
