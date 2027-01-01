package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.plugin.api.PluginAccessAction
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessKind
import crow.evilo.plugin.api.PluginAccessRequirement
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginCredentialGrant
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterOption
import crow.evilo.plugin.api.PluginFilterOptions
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginFormAction
import crow.evilo.plugin.api.PluginFormControl
import crow.evilo.plugin.api.PluginFormField
import crow.evilo.plugin.api.PluginFormValue
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginInteractionPage
import crow.evilo.plugin.api.PluginLabel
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
class PluginFilterInteractionTouchSceneTest {
    @Test
    fun providerOnlySheetShowsProviderDynamicFieldsAndAppliesOptions() = runTest {
        var applied: Pair<MediaCatalogSort, Map<String, PluginFilterValue>>? = null
        val queries = mutableListOf<String>()
        val loader = PluginFilterOptionLoader { query, _ ->
            queries += query.fieldId
            when (query.fieldId) {
                "region" -> PluginFilterOptions(query.fieldId, listOf(
                    PluginFilterOption("jp", PluginLabel("Japan")),
                    PluginFilterOption("us", PluginLabel("United States")),
                ))
                else -> PluginFilterOptions(query.fieldId, listOf(
                    PluginFilterOption("popular", PluginLabel("Popular")),
                    PluginFilterOption("latest", PluginLabel("Latest")),
                ))
            }
        }
        val configuration = PluginConfiguration(
            groups = listOf(
                PluginFilterGroup(
                    "provider", PluginLabel("Provider filters"),
                    listOf(
                        PluginFilterField(
                            "region", PluginLabel("Region"),
                            control = PluginFilterControl.CHOICE,
                            dynamicOptions = true,
                        ),
                        PluginFilterField(
                            "order", PluginLabel("Order"),
                            control = PluginFilterControl.CHOICE,
                            dynamicOptions = true,
                        ),
                        PluginFilterField(
                            "local-note", PluginLabel("Local note"),
                            scope = crow.evilo.plugin.api.PluginFilterScope.LOCAL,
                            control = PluginFilterControl.TOGGLE,
                        ),
                    ),
                ),
                PluginFilterGroup(
                    "local-group", PluginLabel("Local group"),
                    listOf(
                        PluginFilterField(
                            "local-only", PluginLabel("Local only"),
                            scope = crow.evilo.plugin.api.PluginFilterScope.LOCAL,
                            control = PluginFilterControl.CHOICE,
                            options = listOf(PluginFilterOption("hidden", PluginLabel("Hidden choice"))),
                        ),
                    ),
                ),
            ),
        )
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(
                    configuration = configuration,
                    committed = emptyMap(),
                    sort = MediaCatalogSort.TITLE_ASCENDING,
                    author = "Ignored author",
                    keyword = "Ignored keyword",
                    onApply = { sort, _, _, values -> applied = sort to values },
                    onDismiss = {},
                    providerOnly = true,
                    onQueryOptions = loader,
                )
            }
        }
        try {
            settle(scene, frames = 60)
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Filter works" } == true
            }, "The sheet must describe filtering works, not choosing a source.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Region" } == true
            }, "Dynamic provider fields must be rendered.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Order" } == true
            }, "Every provider field must be rendered.")
            listOf("Provider query", "Not set; the provider default applies", "Leave this value unset",
                "Loaded works only", "Local group", "Local note", "Local only",
                "Hidden choice", "Author", "Title or description", "Source order").forEach { hidden ->
                assertTrue(nodes(scene).none { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == hidden } == true
                }, "Provider-only source filters must not render local content: $hidden")
            }
            assertTrue(textFields(scene).isEmpty(), "Do not put a search box in front of every choice list.")
            assertEquals(2, nodes(scene).count { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Any" } == true
            }, "Each optional choice must offer a way to remove that condition.")
            assertEquals(setOf("region", "order"), queries.toSet(),
                "Independent provider dynamic fields must auto-load their options.")
            assertEquals(1, queries.count { it == "region" }, "Region options must load once on open.")
            assertEquals(1, queries.count { it == "order" }, "Order options must load once on open.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Japan" } == true
            }, "Loaded region options must be visible on open.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Popular" } == true
            }, "Loaded order options must be visible on open.")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Show options" } == true
            }, "Auto-expanded provider dynamic fields must not ask for an extra tap.")
            capture(scene, "source-filter-provider-dynamic-360")

            tap(scene, scene.nodeWithText("Japan").boundsInRoot.center)
            settle(scene, frames = 12)
            tap(scene, scene.nodeWithText("Popular").boundsInRoot.center)
            settle(scene, frames = 12)
            capture(scene, "source-filter-provider-selected-360")

            tap(scene, sheetSceneTextButton(scene, "Show results").boundsInRoot.center)
            settle(scene, frames = 40)
            val result = applied ?: error("Show results must submit the work filters.")
            assertEquals(MediaCatalogSort.TITLE_ASCENDING, result.first,
                "Provider-only filters must not overwrite the local sort.")
            assertEquals(listOf("jp"), result.second["region"]?.choiceIds,
                "The selected region must be submitted.")
            assertEquals(listOf("popular"), result.second["order"]?.choiceIds,
                "The selected order must be submitted.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun prefetchedChoicesOpenWithoutLoadingAndWrappedPillsKeepBothGutters() = runTest {
        val field = PluginFilterField("genres", PluginLabel("Category"), control = PluginFilterControl.CHOICE,
            dynamicOptions = true)
        val config = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(field))))
        val options = listOf("Adventure", "School", "Mystery", "Fantasy", "History", "Romance", "Travel", "Short stories",
            "Comedy", "Sports", "Slice of life", "Drama").mapIndexed { i, label -> PluginFilterOption("g$i", PluginLabel(label)) }
        var calls = 0
        val loader = object : PluginFilterOptionLoader {
            override fun cached(query: crow.evilo.plugin.api.PluginFilterOptionQuery, draft: Map<String, PluginFilterValue>) =
                PluginFilterOptions(query.fieldId, options)
            override suspend fun load(query: crow.evilo.plugin.api.PluginFilterOptionQuery, draft: Map<String, PluginFilterValue>): PluginFilterOptions {
                calls++
                error("A warmed field need not reload.")
            }
        }
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(config, emptyMap(), MediaCatalogSort.SOURCE, "", "", onApply = { _, _, _, _ -> },
                    onDismiss = {}, providerOnly = true, onQueryOptions = loader)
            }
        }
        try {
            settle(scene, 40)
            val bounds = options.map { scene.nodeWithText(it.label.fallback).boundsInRoot }
            val rows = bounds.groupBy { it.top }.toSortedMap().values.toList()
            assertTrue(rows.size > 1)
            assertTrue(bounds.all { kotlin.math.abs(it.width - bounds.first().width) <= 1f },
                "Category options must keep equal widths, even on a partial last row: $bounds")
            for (row in rows) {
                assertTrue(row.zipWithNext().all { (a, b) -> a.right + 7.5f <= b.left })
                assertTrue(row.all { it.height >= 47.5f })
            }
            assertTrue(rows.zipWithNext().all { (a, b) -> a.maxOf { it.bottom } + 7.5f <= b.first().top })
            assertEquals(0, calls)
            capture(scene, "filter-cached-360")
        } finally { scene.close() }
    }

    @Test
    fun providerFilterListStopsAtItsEdgesWithoutDraggingTheSheet() = runTest {
        val options = (1..44).map { PluginFilterOption("g$it", PluginLabel("Genre $it")) }
        val field = PluginFilterField("genres", PluginLabel("Category"), control = PluginFilterControl.CHOICE, options = options)
        val config = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(field))))
        var dismissed = 0
        val scene = ImageComposeScene(360, 580, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(config, emptyMap(), MediaCatalogSort.SOURCE, "", "", onApply = { _, _, _, _ -> },
                    onDismiss = { dismissed++ }, providerOnly = true)
            }
        }
        try {
            settle(scene, 40)
            fun top() = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any {
                it.text == "Filter works"
            } == true }.boundsInWindow.top
            val anchor = top()
            val footer = sheetSceneTextButton(scene, "Show results").boundsInWindow
            val axis = nodes(scene).firstNotNullOf { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }
            assertTrue(axis.maxValue() > 100f)
            fun drag(dy: Float, pointer: PointerType) {
                val start = Offset(180f, 285f)
                fun touch(type: PointerEventType, point: Offset) = scene.sendPointerEvent(type, point,
                    timeMillis = testScheduler.currentTime, type = pointer)
                touch(PointerEventType.Press, start)
                repeat(8) { i ->
                    settle(scene, 1)
                    touch(PointerEventType.Move, start + Offset(0f, dy * (i + 1) / 8f))
                }
                settle(scene, 1)
                assertEquals(anchor, top(), 1f, "Leftover list drag must not move the header")
                touch(PointerEventType.Release, start + Offset(0f, dy))
                repeat(30) {
                    settle(scene, 1)
                    assertEquals(anchor, top(), 1f)
                    assertEquals(footer.top, sheetSceneTextButton(scene, "Show results").boundsInWindow.top, 1f)
                }
            }
            val pointers = listOf(PointerType.Touch, PointerType.Mouse)
            for (pointer in pointers) {
                drag(96f, pointer)
                assertEquals(0f, axis.value(), 1f)
            }
            val scroll = nodes(scene).first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, axis.maxValue()))
            settle(scene, 45)
            for (pointer in pointers) {
                drag(-108f, pointer)
                assertEquals(axis.maxValue(), axis.value(), 1f)
            }
            drag(108f, PointerType.Mouse)
            assertTrue(axis.value() < axis.maxValue(), "An inward drag moves the list, not the sheet")
            capture(scene, "filter-edges-360")
            assertEquals(0, dismissed)
        } finally { scene.close() }
    }

    @Test
    fun simplifiedSearchMatchesTraditionalCategoriesAndAppliesTheProviderId() = runTest {
        val field = PluginFilterField("genres", PluginLabel("Category"), control = PluginFilterControl.CHOICE, dynamicOptions = true)
        val config = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(field))))
        val options = listOf(PluginFilterOption("romance", PluginLabel("愛情"))) +
            List(11) { PluginFilterOption("g$it", PluginLabel("Genre $it")) }
        val loader = PluginFilterOptionLoader { query, draft ->
            PluginFilterOptions(query.fieldId, options.filter {
                it.label.fallback.contains(query.term) || it.id in draft[field.id]?.choiceIds.orEmpty()
            })
        }
        var applied: List<String>? = null
        val scene = ImageComposeScene(360, 920, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = true) {
                PluginFilterSheet(config, emptyMap(), MediaCatalogSort.SOURCE, "", "",
                    onApply = { _, _, _, values -> applied = values[field.id]?.choiceIds },
                    onDismiss = {}, providerOnly = true, onQueryOptions = loader)
            }
        }
        try {
            settle(scene, 40)
            textFields(scene).single().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("爱情"))
            settle(scene, 40)
            assertTrue(nodes(scene).none { node -> node.config.getOrNull(SemanticsProperties.Text)
                ?.any { it.text.startsWith("Genre ") } == true }, "Only matching categories should stay visible")
            tap(scene, scene.nodeWithText("愛情").boundsInRoot.center)
            settle(scene, 40)
            assertEquals(true, scene.nodeWithText("愛情").config.getOrNull(SemanticsProperties.Selected))
            tap(scene, sheetSceneTextButton(scene, "Show results").boundsInRoot.center)
            settle(scene, 40)
            assertEquals(listOf("romance"), applied)
        } finally { scene.close() }
    }

    @Test
    fun aSearchWithNoMatchesDoesNotHideTheCatalogFilter() = runTest {
        val field = PluginFilterField("genres", PluginLabel("Genres"), control = PluginFilterControl.CHOICE,
            dynamicOptions = true)
        val config = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(field))))
        val options = List(12) { PluginFilterOption("g$it", PluginLabel("Genre $it")) }
        val loader = PluginFilterOptionLoader { query, _ ->
            PluginFilterOptions(query.fieldId, options.filter { it.label.fallback.contains(query.term) })
        }
        var markedEmpty = false
        var dismissed = false
        val scene = ImageComposeScene(360, 920, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(config, emptyMap(), MediaCatalogSort.SOURCE, "", "",
                    onApply = { _, _, _, _ -> error("Closing must discard the draft.") }, onDismiss = { dismissed = true },
                    providerOnly = true, onQueryOptions = loader, onNoChoices = { markedEmpty = true })
            }
        }
        try {
            settle(scene, frames = 40)
            textFields(scene).single().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("no match"))
            settle(scene, frames = 40)
            assertTrue(nodes(scene).any { node -> node.config.getOrNull(SemanticsProperties.Text)
                ?.any { it.text == "No matching options" } == true })
            assertEquals(1, textFields(scene).size)
            tap(scene, control(scene, "Cancel").boundsInRoot.center)
            settle(scene, frames = 40)
            assertTrue(dismissed && !markedEmpty, "An empty search result is not an unsupported field.")
        } finally { scene.close() }
    }

    @Test
    fun workSheetHidesUnsupportedFieldsAndResetsChoicesBeforeSubmission() = runTest {
        val descending = PluginFilterValue(choiceIds = listOf("desc"))
        val fields = listOf(
            PluginFilterField("status", PluginLabel("Serialization status"), control = PluginFilterControl.CHOICE,
                dynamicOptions = true),
            PluginFilterField("order", PluginLabel("Order"), control = PluginFilterControl.CHOICE,
                defaultValue = descending, options = listOf(
                    PluginFilterOption("desc", PluginLabel("Descending")), PluginFilterOption("asc", PluginLabel("Ascending")))),
        )
        val config = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), fields)))
        var submitted: Map<String, PluginFilterValue>? = null
        val loader = PluginFilterOptionLoader { query, _ -> PluginFilterOptions(query.fieldId) }
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = true) {
                PluginFilterSheet(config, emptyMap(), MediaCatalogSort.SOURCE, "", "",
                    onApply = { _, _, _, values -> submitted = values }, onDismiss = {},
                    providerOnly = true, onQueryOptions = loader)
            }
        }
        try {
            settle(scene, frames = 40)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Serialization status" } == true
            })
            tap(scene, scene.nodeWithText("Ascending").boundsInRoot.center)
            settle(scene)
            assertEquals(true, scene.nodeWithText("Ascending").config.getOrNull(SemanticsProperties.Selected))
            tap(scene, scene.nodeWithText("Reset").boundsInRoot.center)
            settle(scene)
            assertEquals(null, submitted)
            assertEquals(true, scene.nodeWithText("Descending").config.getOrNull(SemanticsProperties.Selected))
            tap(scene, scene.nodeWithText("Show results").boundsInRoot.center)
            settle(scene, frames = 40)
            assertEquals(mapOf("order" to descending), submitted)
        } finally { scene.close() }
    }

    @Test
    fun providerOnlyAutoExpandedFieldRecoversAfterInitialLoadFailure() = runTest {
        var calls = 0
        val loader = PluginFilterOptionLoader { query, _ ->
            calls++
            if (calls == 1) error("Offline provider options.")
            PluginFilterOptions(query.fieldId, listOf(PluginFilterOption("jp", PluginLabel("Japan"))))
        }
        val configuration = PluginConfiguration(
            groups = listOf(
                PluginFilterGroup(
                    "provider", PluginLabel("Provider filters"),
                    listOf(
                        PluginFilterField(
                            "region", PluginLabel("Region"),
                            control = PluginFilterControl.CHOICE,
                            dynamicOptions = true,
                        ),
                    ),
                ),
            ),
        )
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(
                    configuration = configuration,
                    committed = emptyMap(),
                    sort = MediaCatalogSort.SOURCE,
                    author = "",
                    keyword = "",
                    onApply = { _, _, _, _ -> },
                    onDismiss = {},
                    providerOnly = true,
                    onQueryOptions = loader,
                )
            }
        }
        try {
            settle(scene, frames = 60)
            assertEquals(1, calls, "The auto-expanded provider field must attempt one initial load.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Could not load options" } == true
            }, "An initial auto-load failure must stay visible instead of collapsing.")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Show options" } == true
            }, "A failed auto-expanded field must not regress to Show options.")
            val retry = scene.nodeWithText("Retry")
            capture(scene, "source-filter-provider-load-failure-360")
            tap(scene, retry.boundsInRoot.center)
            settle(scene, frames = 60)
            assertEquals(2, calls, "Retry must reload the provider options once.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Japan" } == true
            }, "Successful retry must display loaded provider options.")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Could not load options" } == true
            }, "The retry failure text must clear after recovery.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun pluginFilterSheetClearButtonsMeet48dpAndClearEachField() = runTest {
        var applied = 0
        var dismissed = 0
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(
                    configuration = PluginConfiguration(),
                    committed = emptyMap(),
                    sort = MediaCatalogSort.SOURCE,
                    author = "Alice",
                    keyword = "Comic",
                    onApply = { _, _, _, _ -> applied++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        try {
            settle(scene, frames = 40)
            val clears = controls(scene, "Clear search").sortedBy { it.boundsInRoot.top }
            assertEquals(2, clears.size, "Author and keyword fields should expose clear buttons.")
            clears.forEach { assertTouchTarget(it, "Clear search") }
            assertDisjoint(clears[0], clears[1], "Author clear / Keyword clear")
            val fields = textFields(scene).sortedBy { it.boundsInRoot.top }
            assertEquals(listOf("Alice", "Comic"), fields.map { it.config.getOrNull(SemanticsProperties.EditableText)?.text })
            capture(scene, "plugin-filter-sheet-clear-360")

            tap(scene, clears[0].boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(listOf("", "Comic"), textFields(scene).sortedBy { it.boundsInRoot.top }
                .map { it.config.getOrNull(SemanticsProperties.EditableText)?.text })
            assertEquals(1, controls(scene, "Clear search").size)

            val remaining = controls(scene, "Clear search").single()
            assertTouchTarget(remaining, "Clear search")
            tap(scene, remaining.boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(listOf("", ""), textFields(scene).sortedBy { it.boundsInRoot.top }
                .map { it.config.getOrNull(SemanticsProperties.EditableText)?.text })
            assertTrue(controls(scene, "Clear search").isEmpty())

            val reset = sheetSceneTextButton(scene, "Reset")
            val cancel = sheetSceneTextButton(scene, "Cancel")
            val apply = sheetSceneTextButton(scene, "Apply")
            assertTouchTarget(reset, "Reset")
            assertTouchTarget(cancel, "Cancel")
            assertDisjoint(reset, cancel, "Reset / Cancel")
            assertDisjoint(cancel, apply, "Cancel / Apply")
            capture(scene, "plugin-filter-sheet-footer-360")

            tap(scene, reset.boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(2, textFields(scene).count { field ->
                field.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty().isEmpty()
            }, "Reset must clear author and keyword fields.")
            assertTrue(applied == 0, "Reset must not apply filters.")
            tap(scene, sheetSceneTextButton(scene, "Cancel").boundsInRoot.center)
            settle(scene, frames = 40)
            assertEquals(1, dismissed, "Cancel must dismiss once.")
            assertEquals(0, applied, "Cancel must not apply filters.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun filterSheetFieldClearAndDynamicOptionActionsMeet48dp() = runTest {
        var loadCalls = 0
        val loader = PluginFilterOptionLoader { query, _ ->
            loadCalls++
            if (loadCalls == 1) error("Offline option fixture.")
            PluginFilterOptions(query.fieldId, listOf(PluginFilterOption("history", PluginLabel("History"))))
        }
        val configuration = PluginConfiguration(
            groups = listOf(
                PluginFilterGroup(
                    "catalog", PluginLabel("Catalog"),
                    listOf(
                        PluginFilterField(
                            "genre", PluginLabel("Genre"),
                            control = PluginFilterControl.CHOICE,
                            options = listOf(PluginFilterOption("action", PluginLabel("Action"))),
                        ),
                        PluginFilterField(
                            "topic", PluginLabel("Topic"),
                            control = PluginFilterControl.CHOICE,
                            dynamicOptions = true,
                        ),
                    ),
                ),
            ),
        )
        val scene = ImageComposeScene(360, 1100, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(
                    configuration = configuration,
                    committed = mapOf("genre" to PluginFilterValue(choiceIds = listOf("action"))),
                    sort = MediaCatalogSort.SOURCE,
                    author = "",
                    keyword = "",
                    onApply = { _, _, _, _ -> },
                    onDismiss = {},
                    onQueryOptions = loader,
                )
            }
        }
        try {
            settle(scene, frames = 40)
            val clear = scene.nodeWithText("Any")
            val show = scene.nodeWithText("Show options")
            assertTouchTarget(clear, "Any")
            assertTouchTarget(show, "Show options")
            capture(scene, "plugin-filter-sheet-options-360")

            tap(scene, clear.boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(true, scene.nodeWithText("Any").config.getOrNull(SemanticsProperties.Selected),
                "Any must clear the selection without leaving the editor.")

            tap(scene, scene.nodeWithText("Show options").boundsInRoot.center)
            settle(scene, frames = 60)
            val retry = scene.nodeWithText("Retry")
            assertTouchTarget(retry, "Retry")
            capture(scene, "plugin-filter-sheet-options-retry-360")

            tap(scene, retry.boundsInRoot.center)
            settle(scene, frames = 30)
            assertEquals(2, loadCalls, "Retry must trigger exactly one option reload.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "History" } == true
            }, "Successful retry must display loaded options.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun accessCredentialActionsMeet48dpAndActOnce() = runTest {
        var revokes = 0
        var retries = 0
        var saves = 0
        val configuration = PluginConfiguration(
            access = listOf(
                PluginAccessRequirement("account", PluginLabel("Account"), PluginAccessKind.TOKEN,
                    actionId = "token-account"),
            ),
            actions = listOf(
                PluginAccessAction("token-account", PluginLabel("Save token"), "account",
                    PluginAccessActionKind.SESSION_TOKEN,
                    grants = listOf(PluginCredentialGrant("https://api.example.invalid", pathPrefix = "/api/"))),
            ),
        )
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginFilterSheet(
                    configuration = configuration,
                    committed = emptyMap(),
                    sort = MediaCatalogSort.SOURCE,
                    author = "",
                    keyword = "",
                    onApply = { _, _, _, _ -> },
                    onCredential = { _, _, _ -> saves++ },
                    onDismiss = {},
                    authorizedRequirements = setOf("account"),
                    onRevoke = { revokes++ },
                    onRetryAccess = { retries++ },
                    accessOnly = true,
                )
            }
        }
        try {
            settle(scene, frames = 40)
            val revoke = sheetSceneTextButton(scene, "Clear this session token")
            val retry = sheetSceneTextButton(scene, "Retry")
            val save = sheetSceneTextButton(scene, "Save token")
            listOf("Clear this session token" to revoke, "Retry" to retry, "Save token" to save).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            for (first in listOf(revoke, retry, save).indices) for (second in first + 1 until 3) {
                val a = listOf(revoke, retry, save)[first].boundsInRoot
                val b = listOf(revoke, retry, save)[second].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Access actions must not overlap: $a / $b",
                )
            }
            capture(scene, "plugin-filter-access-actions-360")

            tap(scene, revoke.boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(1, revokes, "Revoke must fire once.")

            val fields = textFields(scene)
            assertEquals(2, fields.size, "The access credential panel must expose account and token fields.")
            fields.forEachIndexed { index, field ->
                assertTrue(field.config.getOrNull(SemanticsActions.SetText)?.action
                    ?.invoke(AnnotatedString(if (index == 0) "alice" else "token-value")) == true,
                    "Credential field $index must accept input.")
            }
            settle(scene, frames = 12)
            tap(scene, sheetSceneTextButton(scene, "Save token").boundsInRoot.center)
            settle(scene, frames = 12)
            assertEquals(1, saves, "Save token must fire once.")
            assertTrue(textFields(scene).all {
                it.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty().isEmpty()
            }, "Saving credentials must clear the local fields.")

            tap(scene, sheetSceneTextButton(scene, "Retry").boundsInRoot.center)
            settle(scene, frames = 60)
            assertEquals(1, retries, "Retry access must fire once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun pluginInteractionMenuAndSheetClearButtonMeet48dp() = runTest {
        val opened = mutableListOf<String>()
        val menuScene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                        PluginInteractionMenu(
                            entries = listOf(PluginInteractionEntry(
                                "options", PluginLabel("Options"), setOf(PluginInteractionLocation.CATALOG),
                            )),
                            enabled = true,
                            onOpen = { opened += it },
                        )
                    }
                }
            }
        }
        try {
            settle(menuScene)
            val menuButton = control(menuScene, "Plugin actions")
            assertTouchTarget(menuButton, "Plugin actions")
            capture(menuScene, "plugin-interaction-menu-360")
            tap(menuScene, menuButton.boundsInRoot.center)
            settle(menuScene)
            val item = menuScene.nodeWithText("Options")
            assertTrue(item.boundsInRoot.width > 0f)
            tap(menuScene, item.boundsInRoot.center)
            settle(menuScene)
            assertEquals(listOf("options"), opened)
        } finally {
            menuScene.close()
        }

        val submitted = mutableListOf<Triple<Long, String, Map<String, PluginFormValue>>>()
        var dismissed = 0
        val page = PluginInteractionPage(
            "page",
            PluginLabel("Preview"),
            fields = listOf(PluginFormField(
                "token",
                PluginLabel("Token"),
                PluginFormControl.TEXT,
                initialValue = PluginFormValue(text = "Alice"),
            )),
            actions = listOf(PluginFormAction("confirm", PluginLabel("Confirm"), true)),
        )
        val state = PluginInteractionScreenState(
            entry = PluginInteractionEntry("unlock", PluginLabel("Unlock"), setOf(PluginInteractionLocation.CATALOG)),
            page = page,
            pageRevision = 1,
            busy = false,
        )
        val sheetScene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginInteractionSheet(
                    state = state,
                    ownerLabel = "Demo Plugin",
                    onDismiss = { dismissed++ },
                    onRetryOpen = {},
                    onSubmit = { revision, action, values -> submitted += Triple(revision, action, values) },
                )
            }
        }
        try {
            settle(sheetScene, frames = 40)
            val clear = control(sheetScene, "Clear search")
            assertTouchTarget(clear, "Clear search")
            capture(sheetScene, "plugin-interaction-sheet-clear-360")
            tap(sheetScene, clear.boundsInRoot.center)
            settle(sheetScene, frames = 12)
            assertTrue(textFields(sheetScene).single().config.getOrNull(SemanticsProperties.EditableText)?.text.isNullOrEmpty(),
                "Interaction sheet clear button must empty the text field.")
            assertTrue(controls(sheetScene, "Clear search").isEmpty())
            assertTrue(submitted.isEmpty(), "Clearing the field must not submit the form.")
            val cancel = sheetSceneTextButton(sheetScene, "Cancel")
            val confirm = sheetSceneTextButton(sheetScene, "Confirm")
            assertTouchTarget(cancel, "Cancel")
            assertDisjoint(cancel, confirm, "Cancel / Confirm")
            capture(sheetScene, "plugin-interaction-sheet-cancel-360")
            tap(sheetScene, cancel.boundsInRoot.center)
            settle(sheetScene, frames = 12)
            assertEquals(1, dismissed, "Cancel must dismiss once.")
            assertTrue(submitted.isEmpty(), "Cancel must not submit the form.")
        } finally {
            sheetScene.close()
        }
    }

    private fun sheetSceneTextButton(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun assertTouchTarget(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
            "$label needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
            "$label must stay inside 360dp: $bounds")
    }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode, labels: String) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "$labels must not overlap: $a / $b",
        )
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        controls(scene, description).single()

    private fun controls(scene: ImageComposeScene, description: String): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun textFields(scene: ImageComposeScene): List<SemanticsNode> =
        nodes(scene).filter { it.config.getOrNull(SemanticsActions.SetText) != null }

    private fun ImageComposeScene.nodeWithText(text: String): SemanticsNode =
        nodes(this).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 24) {
        repeat(frames) {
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
