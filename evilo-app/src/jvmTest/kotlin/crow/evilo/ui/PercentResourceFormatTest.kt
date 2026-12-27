package crow.evilo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.appearance_percent
import crow.evilo.app.resources.image_transfer_percent
import crow.evilo.app.resources.reader_experience_value_percent
import crow.evilo.app.resources.reader_novel_position
import crow.evilo.app.resources.tts_paused
import crow.evilo.app.resources.tts_speaking
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PercentResourceFormatTest {
    @Test
    fun percentResourcesFormatAsSinglePercentSign() = runTest {
        for ((locale, expected) in listOf(
            Locale.US to listOf(
                "50%", "42%", "Reading aloud · 75%", "Paused · 25%", "Page 4 / 12 · 33%", "60%",
            ),
            Locale.SIMPLIFIED_CHINESE to listOf(
                "50%", "42%", "正在朗读 · 75%", "已暂停 · 25%", "第 4 / 12 页 · 33%", "60%",
            ),
        )) {
            val previous = Locale.getDefault()
            Locale.setDefault(locale)
            val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            Text(stringResource(Res.string.appearance_percent, 50))
                            Text(stringResource(Res.string.image_transfer_percent, 42))
                            Text(stringResource(Res.string.tts_speaking, 75))
                            Text(stringResource(Res.string.tts_paused, 25))
                            Text(stringResource(Res.string.reader_novel_position, 4, 12, 33))
                            Text(stringResource(Res.string.reader_experience_value_percent, 60))
                        }
                    }
                }
            }
            try {
                settle(scene)
                assertEquals(expected, texts(scene))
            } finally {
                scene.close()
                Locale.setDefault(previous)
            }
        }
    }

    private fun texts(scene: ImageComposeScene): List<String> = buildList {
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(12) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
