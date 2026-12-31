package crow.evilo.feature.reader

import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginLabel
import crow.evilo.plugin.api.PluginScopedFilterGroup
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaBrowserFilterOptionsTest {
    @Test
    fun onlyWorkFiltersWithUsableControlsAreOffered() {
        val label = PluginLabel("Option")
        val pageSize = PluginFilterField("page-size", label, control = PluginFilterControl.RANGE, min = 1.0, max = 20.0)
        val region = PluginFilterField("region", label, control = PluginFilterControl.CHOICE, dynamicOptions = true)
        val group = PluginFilterGroup("requests", label, listOf(pageSize, region,
            PluginFilterField("empty", label, control = PluginFilterControl.CHOICE),
            PluginFilterField("unknown", label, control = PluginFilterControl.UNKNOWN)))
        val configuration = PluginConfiguration(groups = listOf(group))
        assertTrue(configuration.workFilterGroups(canLoadOptions = false).isEmpty())
        assertTrue(configuration.workFilterGroups(canLoadOptions = true).single().fields == listOf(region))
        val range = pageSize.copy(id = "year", min = 1950.0, max = 2026.0)
        assertTrue(PluginConfiguration(groups = listOf(group.copy(fields = listOf(range))))
            .workFilterGroups(false).single().fields == listOf(range))
    }

    @Test
    fun scopedDynamicProviderFiltersEnableOptionLoaderForTheirSurface() {
        val configuration = PluginConfiguration(
            scopedGroups = listOf(
                PluginScopedFilterGroup(
                    PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(
                        PluginFilterField("region", PluginLabel("Region"), control = PluginFilterControl.CHOICE,
                            dynamicOptions = true),
                    )),
                    setOf(PluginFilterSurface.CATALOG),
                ),
            ),
        )
        assertTrue(mediaSupportsDynamicFilterOptions(configuration, PluginFilterSurface.CATALOG),
            "Scoped dynamic provider fields must keep the option loader after surface projection.")
        assertFalse(mediaSupportsDynamicFilterOptions(configuration, PluginFilterSurface.SEARCH))
        assertFalse(mediaSupportsDynamicFilterOptions(configuration, null))
    }
}
