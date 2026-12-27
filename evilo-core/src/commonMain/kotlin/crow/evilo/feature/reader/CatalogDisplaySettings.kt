@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.feature.reader

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class CatalogLayout { GRID, LIST }

@Serializable
enum class DetailHeaderMode { FULL_WIDTH, COMPACT }

/** App-owned display preferences; these never change a provider's search contract. */
@Serializable
enum class CatalogCardTitleLayout { OVERLAY, BELOW }

@Serializable
data class CatalogDisplaySettings(
    @ProtoNumber(1) val layout: CatalogLayout = CatalogLayout.GRID,
    @ProtoNumber(2) val columns: Int = 2,
    @ProtoNumber(3) val preloadCovers: Int = 0,
    @ProtoNumber(4) val detailHeaderMode: DetailHeaderMode = DetailHeaderMode.FULL_WIDTH,
    @ProtoNumber(5) val cardTitleLayout: CatalogCardTitleLayout = CatalogCardTitleLayout.OVERLAY,
) {
    fun isValid(): Boolean = columns in 2..3 && preloadCovers in setOf(0, 2, 4)
}

data class CatalogDisplayPreferences(
    val global: CatalogDisplaySettings = CatalogDisplaySettings(),
    val overrides: Map<String, CatalogDisplaySettings> = emptyMap(),
) {
    fun effective(installationKey: String): CatalogDisplaySettings = overrides[installationKey] ?: global
    fun usesGlobal(installationKey: String): Boolean = installationKey !in overrides
}

interface CatalogDisplaySettingsRepository {
    val catalogDisplayPreferences: Flow<CatalogDisplayPreferences>
    suspend fun updateCatalogDisplayPreferences(update: (CatalogDisplayPreferences) -> CatalogDisplayPreferences): CatalogDisplayPreferences
}
