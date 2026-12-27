package crow.evilo.feature.browse

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.plugin.catalog.CatalogSnapshot
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginRepositoryState
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginSourcesScreenActionsSceneTest {
    private val subscription = CatalogSubscription(
        id = "demo-source",
        url = "https://plugins.example.com/catalog.json",
    )

    private fun state(enabled: Boolean = true, changing: Boolean = false) = PluginHomeState(
        catalog = PluginRepositoryState(
            subscriptions = listOf(subscription.copy(enabled = enabled)),
            snapshots = listOf(
                CatalogSnapshot(
                    subscription = subscription.copy(enabled = enabled),
                    catalog = PluginCatalog(
                        schemaVersion = 1,
                        id = "demo-catalog",
                        name = "Shared Plugins",
                        description = "Test catalog",
                        updatedAt = "2026-12-25T00:00:00Z",
                        plugins = emptyList(),
                    ),
                ),
            ),
        ),
        changing = changing,
    )

    @Test
    fun openAreaSwitchAndSettingsAreIndependentActions() = runTest {
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    PluginSourcesScreen(state = state(), dispatch = { dispatched += it })
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "plugin-sources-card-360")

            val openArea = openArea(scene)
            assertEquals("Open source catalog", openArea.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertTrue(openArea.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("Shared Plugins") } == true)

            val toggle = toggle(scene)
            val settings = settingsButton(scene)
            assertTrue(settings.boundsInRoot.width >= 47.5f && settings.boundsInRoot.height >= 47.5f,
                "Source settings needs a 48dp touch target: ${settings.boundsInRoot}")
            assertTrue(settings.boundsInRoot.left >= 0f && settings.boundsInRoot.right <= 360.5f)
            assertNoClickableAncestor(toggle, "Switch")
            assertNoClickableAncestor(settings, "Settings button")

            tap(scene, toggle)
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.EnableSource("demo-source", false)), dispatched)

            tap(scene, settings)
            settle(scene)
            assertEquals(
                listOf(
                    PluginHomeIntent.EnableSource("demo-source", false),
                    PluginHomeIntent.ShowSourceSettings("demo-source"),
                ),
                dispatched,
            )

            tap(scene, openArea)
            settle(scene)
            assertEquals(3, dispatched.size)
            assertEquals(1, dispatched.count { it == PluginHomeIntent.ShowSourceCatalog("demo-source") })

            val addSource = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Add plugin source" } == true
            }
            assertTrue(addSource.boundsInRoot.height >= 47.5f,
                "Add plugin source needs a 48dp touch target: ${addSource.boundsInRoot}")
            tap(scene, addSource)
            settle(scene)
            assertEquals(4, dispatched.size)
            assertEquals(PluginHomeIntent.ShowAddSource, dispatched.last())
        } finally {
            scene.close()
        }
    }

    @Test
    fun busyStateDisablesSwitchWithoutBlockingOpenOrSettings() = runTest {
        var current by mutableStateOf(state(changing = true))
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    PluginSourcesScreen(state = current, dispatch = { dispatched += it })
                }
            }
        }
        try {
            settle(scene)
            val toggle = toggle(scene)
            assertNotNull(toggle.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, toggle)
            settle(scene)
            assertTrue(dispatched.isEmpty(), "A busy source switch must not dispatch a toggle.")

            tap(scene, openArea(scene))
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ShowSourceCatalog("demo-source")), dispatched)

            tap(scene, settingsButton(scene))
            settle(scene)
            assertEquals(
                listOf(
                    PluginHomeIntent.ShowSourceCatalog("demo-source"),
                    PluginHomeIntent.ShowSourceSettings("demo-source"),
                ),
                dispatched,
            )

            current = state(enabled = false)
            settle(scene)
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Disabled" } == true
            }, "A disabled source must keep its status caption.")
            assertEquals(
                androidx.compose.ui.state.ToggleableState.Off,
                toggle(scene).config.getOrNull(SemanticsProperties.ToggleableState),
            )
            assertFalse(dispatched.any { it is PluginHomeIntent.EnableSource }, "No toggle intent is expected while busy.")
        } finally {
            scene.close()
        }
    }

    private fun openArea(scene: ImageComposeScene): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("Shared Plugins") } == true
    }

    private fun toggle(scene: ImageComposeScene): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Enable or disable Shared Plugins" } == true
    }

    private fun settingsButton(scene: ImageComposeScene): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Source settings" } == true
    }

    private fun assertNoClickableAncestor(node: SemanticsNode, label: String) {
        var parent = node.parent
        while (parent != null) {
            assertTrue(
                parent.config.getOrNull(SemanticsActions.OnClick) == null,
                "$label must not be nested inside another clickable node.",
            )
            parent = parent.parent
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f && node.boundsInRoot.width > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
