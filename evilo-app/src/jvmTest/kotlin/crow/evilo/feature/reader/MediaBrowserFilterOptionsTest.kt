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
