package crow.evilo.feature.browse

import androidx.compose.material3.MaterialTheme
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
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.PluginLoadPhase
import crow.evilo.app.PluginLoadTiming
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginLoadDiagnosticsSceneTest {
    @Test
    fun formatPluginLoadDiagnosticsJoinsNonBlankSections() {
        assertEquals(
            "Timings\nPrecheck: 12 ms\nVerify: 30 ms\nTotal: 42 ms",
            formatPluginLoadDiagnostics(
                title = "Timings",
                lines = listOf("Precheck: 12 ms", "Verify: 30 ms"),
                totalLine = "Total: 42 ms",
            ),
        )
        assertEquals(
            "Timings\nPrecheck: 12 ms",
            formatPluginLoadDiagnostics(
                title = "Timings",
                lines = listOf("Precheck: 12 ms"),
                totalLine = null,
            ),
        )
    }

    @Test
    fun dialogCopyActionCopiesTimingReportAndShowsToast() = runTest {
        val toasts = EviloToastState()
        var copied: String? = null
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }

            override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
        }
        val timings = listOf(
            PluginLoadTiming(PluginLoadPhase.PRECHECK, startedAtMs = 0L, finishedAtMs = 15L),
            PluginLoadTiming(PluginLoadPhase.VERIFYING_PACKAGE, startedAtMs = 15L, finishedAtMs = 60L),
        )
        val scene = ImageComposeScene(600, 500, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalAppDiagnostics provides true,
                LocalEviloToastState provides toasts,
                LocalClipboardManager provides clipboard,
            ) {
                MaterialTheme {
                    PluginLoadDiagnosticsDialog(timings = timings, onDismiss = {})
                }
            }
        }
        try {
            repeat(6) { frame(scene) }
            val copyButton = findCopyButton(scene)
            assertNotNull(copyButton, "PluginLoadDiagnosticsDialog should expose a Copy timings button.")
            copyButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            frame(scene)
            val copiedText = copied
            assertNotNull(copiedText, "Clicking Copy timings should write the report to clipboard.")
            assertTrue(copiedText.contains("15 ms"), "Copied report should include first phase duration: $copiedText")
            assertTrue(copiedText.contains("45 ms"), "Copied report should include second phase duration: $copiedText")
            assertTrue(copiedText.contains("60 ms"), "Copied report should include total duration: $copiedText")
            assertNotNull(toasts.current, "Clicking Copy timings should display a confirmation toast.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun emptyTimingsHidesCopyButton() = runTest {
        val toasts = EviloToastState()
        val scene = ImageComposeScene(600, 500, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalAppDiagnostics provides true,
                LocalEviloToastState provides toasts,
            ) {
                MaterialTheme {
                    PluginLoadDiagnosticsDialog(timings = emptyList(), onDismiss = {})
                }
            }
        }
        try {
            repeat(6) { frame(scene) }
            assertNull(findCopyButton(scene), "Empty timings list should not expose a Copy button.")
        } finally {
            scene.close()
        }
    }

    private fun findCopyButton(scene: ImageComposeScene): SemanticsNode? =
        allNodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any {
                    it.text.contains("Copy", ignoreCase = true) || it.text.contains("复制")
                } == true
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
