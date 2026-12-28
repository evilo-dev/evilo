package crow.evilo.feature.search

import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GlobalSearchSourceFilterTest {
    private fun group(
        key: String,
        pluginName: String,
        sourceName: String = "Search source",
        pluginId: String = pluginName.lowercase(),
        sourceId: String = "src",
        status: AggregatedPluginSearchStatus = AggregatedPluginSearchStatus.READY,
        items: Int = 0,
    ) = AggregatedPluginGroup(
        installationKey = key,
        sourceId = sourceId,
        pluginId = pluginId,
        pluginName = pluginName,
        sourceName = sourceName,
        kind = MediaKind.MANGA,
        status = status,
        items = List(items) { index ->
            MediaItem(MediaId(pluginId, MediaKind.MANGA, "$key-$index"), "Result $index", "https://example.invalid/$index")
        },
    )

    @Test
    fun choicesIncludeAllAndDisambiguateDuplicatePluginOrSourceNames() {
        val choices = aggregatedSourceChoices(listOf(
            group("a", "Alpha"),
            group("b", "Beta"),
        ), "All sources")
        assertEquals(listOf(
            AggregatedSourceChoice(null, "All sources"),
            AggregatedSourceChoice("a", "Alpha"),
            AggregatedSourceChoice("b", "Beta"),
        ), choices)

        val duplicateNames = aggregatedSourceChoices(listOf(
            group("a", "Same", sourceName = "Source One"),
            group("b", "Same", sourceName = "Source Two"),
        ), "All sources")
        assertEquals(listOf("All sources", "Same · Source One", "Same · Source Two"), duplicateNames.map { it.label })

        val duplicateSources = aggregatedSourceChoices(listOf(
            group("a", "Same", sourceName = "Shared", sourceId = "src-a"),
            group("b", "Same", sourceName = "Shared", sourceId = "src-b"),
        ), "All sources")
        assertEquals(listOf("All sources", "Same · Shared · src-a", "Same · Shared · src-b"),
            duplicateSources.map { it.label })

        val unnamed = aggregatedSourceChoices(listOf(
            group("key-only", "", sourceName = ""),
        ), "All")
        assertEquals("key-only", unnamed.last().label)
    }

    @Test
    fun effectiveKeyFallsBackWhenSourceIsMissing() {
        val groups = listOf(group("a", "Alpha"), group("b", "Beta"))
        assertEquals("b", effectiveSourceKey("b", groups))
        assertNull(effectiveSourceKey("removed", groups))
        assertNull(effectiveSourceKey(null, groups))
    }

    @Test
    fun visibleGroupsCombineSourceAndMatchesOnlyWithoutMutatingInput() {
        val groups = listOf(
            group("alpha", "Alpha", items = 1),
            group("beta", "Beta", status = AggregatedPluginSearchStatus.LOADING),
            group("gamma", "Gamma"),
            group("delta", "Delta", status = AggregatedPluginSearchStatus.ERROR),
        )
        assertEquals(listOf("alpha", "beta", "gamma", "delta"),
            visibleAggregatedGroups(groups, null, onlyWithResults = false).map { it.installationKey })
        assertEquals(listOf("alpha", "beta"),
            visibleAggregatedGroups(groups, null, onlyWithResults = true).map { it.installationKey })
        assertEquals(listOf("alpha"),
            visibleAggregatedGroups(groups, "alpha", onlyWithResults = false).map { it.installationKey })
        assertEquals(emptyList(),
            visibleAggregatedGroups(groups, "gamma", onlyWithResults = true).map { it.installationKey })
        assertEquals(emptyList(),
            visibleAggregatedGroups(groups, "delta", onlyWithResults = true).map { it.installationKey })
        assertEquals(listOf("alpha", "beta", "gamma", "delta"),
            visibleAggregatedGroups(groups, "removed", onlyWithResults = false).map { it.installationKey })
        val before = groups.map { it.installationKey to it.items.size }
        visibleAggregatedGroups(groups, "alpha", onlyWithResults = true)
        assertEquals(before, groups.map { it.installationKey to it.items.size },
            "Local filtering must leave stored groups untouched.")
    }
}
