package crow.evilo.feature.library

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryCategoryDialogsSceneTest {
    @Test
    fun workCategoriesDialogSyncsDelayedFavoriteCategoryEmissionsInsteadOfStickingToInitialEmpty() = runTest {
        val base = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Delayed Work", listOf("Author"))
        val cat1 = base.createCategory("Sci-Fi")
        base.createCategory("Fantasy")
        base.setFavorite(work, true)
        base.setFavoriteCategories(key, setOf(cat1.id))

        // Simulate Room's async DB emission arriving after the first Compose frame.
        val delayedStore = object : MediaLibraryStore by base {
            override fun favoriteCategoryIds(key: MediaLibraryWorkKey): Flow<Set<Long>> = flow {
                delay(150)
                emit(setOf(cat1.id))
            }
        }

        val scene = ImageComposeScene(480, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                WorkCategoriesDialog(
                    library = delayedStore,
                    work = work,
                    onDismiss = {},
                )
            }
        }
        try {
            // Frame before async emission arrives (checkboxes & Save waiting for sync).
            val beforeEmission = renderSignature(scene, steps = 2, stepMs = 30)
            assertTrue(beforeEmission != 0L)

            // Advance past 150ms emission: previously synced was already true on emptySet() so the
            // delayed emission was ignored and the checkbox stayed unchecked!
            val afterEmission = renderSignature(scene, steps = 10, stepMs = 30)
            assertNotEquals(
                beforeEmission,
                afterEmission,
                "Delayed favoriteCategoryIds emission must check the pre-assigned category checkbox and enable Save.",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun categoryRowsUseSingleToggleableCheckboxTargetAndSaveSelection() = runTest {
        val base = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "b".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Category Work", listOf("Author"))
        val sciFi = base.createCategory("Sci-Fi")
        val fantasy = base.createCategory("Fantasy")
        base.setFavorite(work, true)
        base.setFavoriteCategories(key, emptySet())
        var dismissed = false
        val scene = roleScene(base, work) { dismissed = true }
        try {
            settle(scene)
            capture(scene, "category-dialog-rows-480")
            val rows = categoryRows(scene)
            assertEquals(2, rows.size, "Each category must expose exactly one toggleable checkbox row.")
            assertTrue(rows.all { it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox })
            assertTrue(rows.all { it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.Off })
            rows.forEach(::assertNoClickableAncestor)

            tap(scene, categoryRow(scene, "Sci-Fi").boundsInRoot.center)
            settle(scene)
            assertEquals(ToggleableState.On, categoryRow(scene, "Sci-Fi").config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(ToggleableState.Off, categoryRow(scene, "Fantasy").config.getOrNull(SemanticsProperties.ToggleableState))

            val fantasyBounds = categoryRow(scene, "Fantasy").boundsInRoot
            tap(scene, Offset(fantasyBounds.left + 24f, fantasyBounds.center.y))
            settle(scene)
            assertEquals(ToggleableState.On, categoryRow(scene, "Fantasy").config.getOrNull(SemanticsProperties.ToggleableState),
                "Tapping the checkbox area must toggle exactly once.")

            val fantasyAgain = categoryRow(scene, "Fantasy").boundsInRoot
            tap(scene, Offset(fantasyAgain.left + 24f, fantasyAgain.center.y))
            settle(scene)
            assertEquals(ToggleableState.Off, categoryRow(scene, "Fantasy").config.getOrNull(SemanticsProperties.ToggleableState),
                "A second checkbox-area tap must clear the selection.")

            tap(scene, button(scene, "Save").boundsInRoot.center)
            settle(scene)
            assertTrue(dismissed)
            assertEquals(setOf(sciFi.id), base.favoriteCategoryIds(key).first(), "Only the selected category must be saved.")
            assertTrue(base.favoriteCategoryIds(key).first().none { it == fantasy.id })
        } finally {
            scene.close()
        }
    }

    @Test
    fun busyCategoryDialogDisablesCategoryRowsAndSave() = runTest {
        val base = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w2"), "c".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Busy Category Work", listOf("Author"))
        base.createCategory("Sci-Fi")
        base.setFavorite(work, true)
        base.setFavoriteCategories(key, emptySet())
        val gate = CompletableDeferred<Unit>()
        val gated = object : MediaLibraryStore by base {
            override suspend fun setFavoriteCategories(key: MediaLibraryWorkKey, ids: Set<Long>) {
                gate.await()
            }
        }
        var dismissed = false
        val scene = roleScene(gated, work) { dismissed = true }
        try {
            settle(scene)
            tap(scene, categoryRow(scene, "Sci-Fi").boundsInRoot.center)
            settle(scene)
            assertEquals(ToggleableState.On, categoryRow(scene, "Sci-Fi").config.getOrNull(SemanticsProperties.ToggleableState))

            tap(scene, button(scene, "Save").boundsInRoot.center)
            settle(scene)
            val busyRow = categoryRow(scene, "Sci-Fi")
            assertNotNull(busyRow.config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(button(scene, "Save").config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, busyRow.boundsInRoot.center)
            settle(scene)
            assertEquals(ToggleableState.On, categoryRow(scene, "Sci-Fi").config.getOrNull(SemanticsProperties.ToggleableState),
                "A busy dialog must ignore category taps.")
            assertEquals(false, dismissed)

            gate.complete(Unit)
            settle(scene)
            assertTrue(dismissed)
        } finally {
            scene.close()
        }
    }

    @Test
    fun categoryManagementRenameButtonMeets48dpAndOpensRenameDialog() = runTest {
        val store = MemoryMediaLibraryStore()
        store.createCategory("Sci-Fi")
        store.createCategory("Fantasy")
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CategoryManagementDialog(library = store, onDismiss = {})
            }
        }
        try {
            settle(scene)
            val renames = nodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Rename category" } == true
            }.sortedBy { it.boundsInRoot.top }
            assertEquals(2, renames.size, "Both categories should expose Rename category.")
            renames.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "Rename category needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Rename outside 360dp: $bounds")
            }
            capture(scene, "library-category-rename-360")
            tap(scene, renames.first().boundsInRoot.center)
            settle(scene)
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Save" } == true
            }, "Tapping Rename category must open the rename dialog once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun manageAndCreateReturnToTheAssignmentDraftWithoutOpeningTheFolderAgain() = runTest {
        val store = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w-categories"), "d".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Category Work", listOf("Author"))
        store.createCategory("Sci-Fi")
        store.setFavorite(work, true)
        var dismissed = false
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                WorkCategoriesDialog(
                    library = store,
                    work = work,
                    onDismiss = { dismissed = true },
                )
            }
        }
        try {
            settle(scene)
            tap(scene, categoryRow(scene, "Sci-Fi").boundsInRoot.center); settle(scene)
            val manage = button(scene, "Categories")
            val bounds = manage.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Categories needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Categories outside 360dp: $bounds")
            capture(scene, "library-categories-manage-360")
            tap(scene, bounds.center)
            settle(scene)
            val field = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("Mystery")))
            settle(scene)
            val create = nodes(scene).single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("New category") == true &&
                    it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            tap(scene, create.boundsInRoot.center); settle(scene)
            assertEquals(2, store.categories().first().size)
            for (name in listOf("Sci-Fi", "Mystery")) {
                assertEquals(ToggleableState.On, categoryRow(scene, name).config[SemanticsProperties.ToggleableState])
            }
            assertTrue(store.favoriteCategoryIds(key).first().isEmpty())
            tap(scene, button(scene, "Categories").boundsInRoot.center); settle(scene)
            val close = nodes(scene).first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Close dialog") == true }
            tap(scene, close.boundsInRoot.center); settle(scene)
            assertTrue(!dismissed)
            capture(scene, "category-return-draft-360")
            tap(scene, button(scene, "Save").boundsInRoot.center); settle(scene)
            assertTrue(dismissed)
            assertEquals(store.categories().first().map { it.id }.toSet(), store.favoriteCategoryIds(key).first())
        } finally {
            scene.close()
        }
    }

    private fun TestScope.roleScene(
        library: MediaLibraryStore,
        work: MediaLibraryWorkSnapshot,
        onDismiss: () -> Unit,
    ): ImageComposeScene = ImageComposeScene(480, 640,
        coroutineContext = backgroundScope.coroutineContext) {
        EviloTheme(darkTheme = false) {
            WorkCategoriesDialog(
                library = library,
                work = work,
                onDismiss = onDismiss,
            )
        }
    }

    private fun categoryRows(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Sci-Fi" || it.text == "Fantasy" } == true
    }

    private fun categoryRow(scene: ImageComposeScene, name: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
        }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun assertNoClickableAncestor(node: SemanticsNode) {
        var parent = node.parent
        while (parent != null) {
            assertTrue(parent.config.getOrNull(SemanticsActions.OnClick) == null,
                "A category checkbox row must not be nested in another clickable node.")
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

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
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

    private fun TestScope.renderSignature(scene: ImageComposeScene, steps: Int, stepMs: Long): Long {
        repeat(steps) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(stepMs)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 12) {
                for (x in 0 until pixels.width step 12) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
