@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.downloads

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

class DownloadedWorkSortSceneTest {
    @Test
    fun sortingCombinesWithSearchKeepsActionsAndNeverChangesStoredWorks() = runTest {
        for ((width, scale) in listOf(360 to 1f, 360 to 1.6f, 820 to 1f)) {
            val works = listOf(work("Cedar", 2, 30, 5), work("Amber", 3, 10, 1), work("Birch", 1, 90, 3), work("Dogwood", 0, 0, 0))
            val flow = MutableStateFlow(works)
            val store = object : OfflineDownloadStore by MemoryOfflineDownloadStore() { override fun works() = flow }
            val manager = OfflineDownloadManager(store, backgroundScope)
            val actions = mutableListOf<PluginHomeIntent>()
            var enabled by mutableStateOf(true)
            val scene = ImageComposeScene(width, 1400, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale), LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = width > 600) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            DownloadsScreen({ actions += it }, enabled = enabled, manager = manager)
                        }
                    }
                }
            }
            try {
                settle(scene)
                assertEquals(listOf("Amber", "Cedar", "Birch", "Dogwood"), titles(scene))
                val initialBounds = sort(scene).boundsInRoot
                val clearBounds = clearDownloads(scene).boundsInRoot
                assertTrue(!initialBounds.overlaps(clearBounds))
                for ((label, expected) in listOf("Title" to listOf("Amber", "Birch", "Cedar", "Dogwood"),
                    "Largest size" to listOf("Birch", "Cedar", "Amber", "Dogwood"), "Most chapters" to listOf("Cedar", "Birch", "Amber", "Dogwood"))) {
                    val button = sort(scene)
                    val initialLabel = button.config[SemanticsProperties.StateDescription]
                    assertTrue(button.boundsInRoot.height >= 47.5f && button.boundsInRoot.left >= 0f && button.boundsInRoot.right <= width + .5f)
                    assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
                    settle(scene)
                    val choices = nodes(scene).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
                    assertEquals(4, choices.size)
                    val selected = choices.single { it.config[SemanticsProperties.Selected] }
                    assertEquals(listOf(initialLabel), selected.texts())
                    val choice = choices.single { it.texts() == listOf(label) }
                    assertTrue(choice.boundsInRoot.height >= 47.5f)
                    assertTrue(choice.config[SemanticsActions.OnClick].action!!.invoke())
                    settle(scene)
                    assertEquals(expected, titles(scene))
                    assertEquals(initialBounds, sort(scene).boundsInRoot)
                    assertEquals(clearBounds, clearDownloads(scene).boundsInRoot)
                    assertEquals(label, sort(scene).config[SemanticsProperties.StateDescription])
                    assertEquals(works, store.works().first())
                }
                capture(scene, "downloaded-sort-$width-$scale")
                val field = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
                assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("bir")))
                settle(scene)
                assertEquals(listOf("Birch"), titles(scene))
                assertTrue(nodes(scene).any { it.texts() == listOf("1") })
                assertTrue(nodes(scene).any { it.texts() == listOf("Storage 130 B") })
                assertEquals("Most chapters", sort(scene).config[SemanticsProperties.StateDescription])
                val row = rows(scene).single()
                assertTrue(row.config[SemanticsActions.OnClick].action!!.invoke())
                settle(scene)
                assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.OpenOfflineWork(works[2].workKey)), actions)
                nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("missing"))
                settle(scene)
                assertTrue(titles(scene).isEmpty())
                val clear = nodes(scene).single { it.config.getOrNull(SemanticsActions.OnClick) != null && it.texts().contains("Clear search and filters") }
                assertTrue(clear.config[SemanticsActions.OnClick].action!!.invoke())
                settle(scene)
                assertEquals(listOf("Cedar", "Birch", "Amber", "Dogwood"), titles(scene))
                enabled = false
                settle(scene)
                assertTrue(sort(scene).config.contains(SemanticsProperties.Disabled))
                assertEquals(works, store.works().first())
            } finally { scene.close(); manager.close() }
        }
    }

    private fun work(title: String, time: Long, bytes: Long, count: Int): OfflineDownloadedWork {
        val id = MediaId("plugin", MediaKind.MANGA, title)
        return OfflineDownloadedWork(MediaLibraryWorkKey("source", id, "a".repeat(64)), MediaKind.MANGA, "plugin", "Test",
            title, emptyList(), MediaItem(id, title, "https://example.invalid/work"), count, bytes, time)
    }
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(n: SemanticsNode) { add(n); n.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun clearDownloads(scene: ImageComposeScene) = nodes(scene).single {
        it.config.getOrNull(SemanticsActions.OnClick) != null && "Clear all downloads" in it.texts()
    }
    private fun sort(scene: ImageComposeScene) = nodes(scene).single { it.config.getOrNull(SemanticsActions.OnClick) != null &&
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Sort downloaded works") == true }
    private fun rows(scene: ImageComposeScene) = nodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null &&
        it.texts().any { text -> text in setOf("Cedar", "Amber", "Birch", "Dogwood") } }
    private fun titles(scene: ImageComposeScene) = rows(scene).sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left })).map {
        it.texts().single { text -> text in setOf("Cedar", "Amber", "Birch", "Dogwood") } }
    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val dir = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        dir.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(dir, "$name.png").writeBytes(data.bytes) } }
    }
}
