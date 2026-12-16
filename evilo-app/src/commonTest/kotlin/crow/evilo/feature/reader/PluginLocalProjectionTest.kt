package crow.evilo.feature.reader

import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterOption
import crow.evilo.plugin.api.PluginFilterDependency
import crow.evilo.plugin.api.resolvePluginFilters
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginLabel
import kotlin.test.Test
import kotlin.test.assertEquals

class PluginLocalProjectionTest {
    @Test fun unboundLocalControlsDoNotGuessTitleOrTags() {
        val item = work("title", tags = listOf("selected"))
        val config = config(PluginFilterField("edition", PluginLabel("Edition"), scope = PluginFilterScope.LOCAL,
            control = PluginFilterControl.CHOICE, options = listOf(PluginFilterOption("selected", PluginLabel("Selected")))))
        assertEquals(listOf(item), pluginLocalProjection(listOf(item), config,
            mapOf("edition" to PluginFilterValue(choiceIds = listOf("selected")))))
    }

    @Test fun choicesMatchOnlyTheExplicitMetadataBinding() {
        val matches = work("a", metadata = mapOf("provider.edition" to "selected"))
        val tagsOnly = work("b", tags = listOf("selected"))
        val config = config(PluginFilterField("edition", PluginLabel("Edition"), scope = PluginFilterScope.LOCAL,
            control = PluginFilterControl.CHOICE, localMetadataKey = "provider.edition",
            options = listOf(PluginFilterOption("selected", PluginLabel("Selected")))))
        assertEquals(listOf(matches), pluginLocalProjection(listOf(matches, tagsOnly), config,
            mapOf("edition" to PluginFilterValue(choiceIds = listOf("selected")))))
    }

    @Test fun falseToggleIsAnExplicitValueNotAnUnsetFilter() {
        val falseItem = work("a", metadata = mapOf("provider.complete" to "false"))
        val trueItem = work("b", metadata = mapOf("provider.complete" to "true"))
        val config = config(PluginFilterField("complete", PluginLabel("Complete"), scope = PluginFilterScope.LOCAL,
            control = PluginFilterControl.TOGGLE, localMetadataKey = "provider.complete"))
        assertEquals(listOf(falseItem), pluginLocalProjection(listOf(falseItem, trueItem), config,
            mapOf("complete" to PluginFilterValue(toggle = false))))
    }

    @Test fun disabledInvalidDraftDoesNotEnableItsGrandchildOrBlockApply() {
        val configuration = PluginConfiguration(groups = listOf(PluginFilterGroup("query", PluginLabel("Query"), listOf(
            PluginFilterField("parent", PluginLabel("Parent"), control = PluginFilterControl.TOGGLE,
                defaultValue = PluginFilterValue(toggle = false)),
            PluginFilterField("child", PluginLabel("Child"), control = PluginFilterControl.TEXT, required = true,
                defaultValue = PluginFilterValue(text = "valid"),
                dependencies = listOf(PluginFilterDependency("parent", PluginFilterValue(toggle = true)))),
            PluginFilterField("grandchild", PluginLabel("Grandchild"), control = PluginFilterControl.TOGGLE,
                dependencies = listOf(PluginFilterDependency("child", PluginFilterValue(text = "valid"))))
        ))))
        val draft = pluginFilterDraftValues(configuration, mapOf("child" to PluginFilterValue(text = ""),
            "grandchild" to PluginFilterValue(toggle = true)))
        val effective = pluginFilterActiveDraft(configuration, draft)
        assertEquals(mapOf("parent" to PluginFilterValue(toggle = false)), effective)
        assertEquals(effective, resolvePluginFilters(configuration, effective))
    }

    @Test fun sourceOnlyResetKeepsHiddenLocalValuesAndRestoresProviderDefaults() {
        val configuration = config(PluginFilterField("provider", PluginLabel("Provider"),
            control = PluginFilterControl.TEXT, defaultValue = PluginFilterValue(text = "default"))).let { provider ->
            provider.copy(groups = provider.groups + PluginFilterGroup("local", PluginLabel("Local"), listOf(
                PluginFilterField("edition", PluginLabel("Edition"), scope = PluginFilterScope.LOCAL,
                    control = PluginFilterControl.TEXT, localMetadataKey = "provider.edition"))))
        }
        val local = PluginFilterValue(text = "retained edition")
        assertEquals(mapOf("provider" to PluginFilterValue(text = "default"), "edition" to local),
            pluginProviderFilterReset(configuration, mapOf("provider" to PluginFilterValue(text = "changed"), "edition" to local)))
    }

    @Test fun changingAParentClearsDynamicSelectionsThroughAnUnchangedIntermediateChoice() {
        fun choice(id: String) = PluginFilterValue(choiceIds = listOf(id))
        val region = PluginFilterField("region", PluginLabel("Region"), control = PluginFilterControl.CHOICE,
            defaultValue = choice("north"), options = listOf("north", "south", "east").map { PluginFilterOption(it, PluginLabel(it)) })
        val line = PluginFilterField("line", PluginLabel("Line"), control = PluginFilterControl.CHOICE,
            defaultValue = choice("main"), options = listOf(PluginFilterOption("main", PluginLabel("Main"))),
            dependencies = listOf(PluginFilterDependency("region", choice("east"))))
        val topic = PluginFilterField("topic", PluginLabel("Topic"), control = PluginFilterControl.CHOICE,
            dynamicOptions = true, optionDependencies = setOf("line"))
        val configuration = PluginConfiguration(groups = listOf(PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(region, line, topic))))
        val selected = choice("history")
        val draft = pluginFilterDraftValues(configuration, mapOf("topic" to selected))
        assertEquals(selected, pluginFilterDraftAfterChange(configuration, draft, "region", choice("north"))["topic"])
        val next = pluginFilterDraftAfterChange(configuration, draft, "region", choice("south"))
        assertEquals(null, pluginFilterActiveDraft(configuration, draft)["line"])
        assertEquals(null, pluginFilterActiveDraft(configuration, next)["line"])
        assertEquals(null, next["topic"])
    }

    @Test fun pluginLabelMatchesUserLanguageBeforeFallbackLanguages() {
        val bareZh = PluginLabel("Sort", mapOf("en" to "Sort", "zh" to "排序"))
        assertEquals("排序", bareZh.resolveText(language = "zh", region = "CN"))
        assertEquals("Sort", bareZh.resolveText(language = "en", region = "US"))

        val regionZh = PluginLabel("Sort", mapOf("en" to "Sort", "zh-CN" to "排序", "zh-TW" to "排序（繁）"))
        assertEquals("排序", regionZh.resolveText(language = "zh", region = "CN"))
        assertEquals("排序（繁）", regionZh.resolveText(language = "zh", region = "TW"))

        val underscoreZh = PluginLabel("Sort", mapOf("en" to "Sort", "zh_CN" to "排序"))
        assertEquals("排序", underscoreZh.resolveText(language = "zh", region = "CN"))

        val scriptZh = PluginLabel("Sort", mapOf("en" to "Sort", "zh-Hans" to "简体", "zh-Hant" to "繁體"))
        assertEquals("简体", scriptZh.resolveText(language = "zh", region = "CN"))
        assertEquals("繁體", scriptZh.resolveText(language = "zh", region = "HK"))
        assertEquals("Sort", scriptZh.resolveText(language = "ja", region = "JP"))
    }

    private fun config(field: PluginFilterField) = PluginConfiguration(groups = listOf(
        PluginFilterGroup("local", PluginLabel("Local"), listOf(field))))

    private fun work(id: String, tags: List<String> = emptyList(), metadata: Map<String, String> = emptyMap()) =
        MediaItem(MediaId("provider", MediaKind.MANGA, id), id, "https://provider.invalid/work", tags = tags, extensions = metadata)
}
