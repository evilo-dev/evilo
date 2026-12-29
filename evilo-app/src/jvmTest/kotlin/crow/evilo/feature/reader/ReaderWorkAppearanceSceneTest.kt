@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

class ReaderWorkAppearanceSceneTest {
    @Test
    fun workControlsSaveAppearanceAndClearWithoutChangingGlobalValues() = runTest {
        val work = ReaderWorkKey("source", "plugin", "work")
        val global = ReaderSettings(background = ReaderBackground.LIGHT, textLineHeightPercent = 145, pageGapDp = 4)
        val repository = EviloPreferencesRepository(MemoryDataStore(EviloPreferences(readerSettings = global)))
        val store = ReaderSettingsStore(repository, backgroundScope)
        store.initialize()
        var writes = 0
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                val state by store.state.collectAsState()
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                            ReaderWorkSettingsGroup(state, work, hasImages = true, hasText = true, enabled = !state.saving,
                                onWorkSettings = { writes++; store.setWorkSettings(work, it) }, onClearWorkSettings = { store.clearWorkSettings(work) })
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.SetProgress) != null })
            click(scene, "Use work-specific reading settings")
            settle(scene)
            assertEquals(1, writes)
            val line = slider(scene, "Work line height")
            assertTrue(line.config[SemanticsActions.SetProgress].action!!.invoke(180f))
            settle(scene)
            assertTrue(slider(scene, "Work image page spacing").config[SemanticsActions.SetProgress].action!!.invoke(24f))
            settle(scene)
            click(scene, "Dark")
            settle(scene)
            val local = store.state.value.forWork(work)
            assertEquals(ReaderBackground.DARK, local.background)
            assertEquals(180, local.textLineHeightPercent)
            assertEquals(24, local.pageGapDp)
            assertEquals(global, store.state.value.settings)
            assertEquals(4, writes, "Each accepted control change must save once.")
            capture(scene, "reader-work-appearance-360-large")
            val scroll = nodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
            assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 10000f))
            settle(scene)
            val gapBounds = slider(scene, "Work image page spacing").boundsInRoot
            assertTrue(gapBounds.height > 0f && gapBounds.top >= 0f && gapBounds.bottom <= 1000f,
                "The spacing slider must be visible after scrolling: $gapBounds")
            capture(scene, "reader-work-appearance-bottom-360-large")
            click(scene, "Use global reading settings")
            settle(scene)
            assertTrue(store.state.value.workOverrides.isEmpty())
            assertEquals(global, store.state.value.forWork(work))
            assertFalse(nodes(scene).any { it.config.getOrNull(SemanticsActions.SetProgress) != null })
        } finally { scene.close(); store.close() }
    }

    @Test
    fun savingDisablesEveryNewWorkControlAndNovelHidesImageSpacing() = runTest {
        for (hasImages in listOf(false, true)) {
            val work = ReaderWorkKey("source", "plugin", "work")
            val state = ReaderSettingsState(initialized = true, saving = true,
                workOverrides = listOf(ReaderWorkOverride(work, background = ReaderBackground.DARK, textLineHeightPercent = 175, pageGapDp = 20)))
            val scene = ImageComposeScene(640, 1000, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = true) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                            ReaderWorkSettingsGroup(state, work, hasImages, hasText = true, enabled = false, onWorkSettings = {}, onClearWorkSettings = {})
                        }
                    }
                }
            }
            try {
                settle(scene)
                val sliders = nodes(scene).filter { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
                assertEquals(if (hasImages) 2 else 1, sliders.size)
                assertTrue(sliders.all { it.config.contains(SemanticsProperties.Disabled) })
                assertTrue(nodes(scene).filter { it.config.getOrNull(SemanticsProperties.Selected) != null }.all { it.config.contains(SemanticsProperties.Disabled) })
                capture(scene, "reader-work-saving-640-$hasImages")
            } finally { scene.close() }
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun slider(scene: ImageComposeScene, title: String) = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetProgress) != null &&
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(title) == true }
    private fun click(scene: ImageComposeScene, label: String) {
        val node = nodes(scene).single { it.config.getOrNull(SemanticsActions.OnClick) != null &&
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
        assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
    }
    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
            File(directory, "$name.png").writeBytes(data.bytes) } }
    }
}
