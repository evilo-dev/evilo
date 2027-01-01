@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.feature.reader

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class CatalogLayout { GRID, LIST }

@Serializable
enum class DetailHeaderMode { FULL_WIDTH, COMPACT }

@Serializable
enum class DetailScrollMode { PAGE, PIN_COVER, PIN_TAGS, PIN_DESCRIPTION }

/** App-owned display preferences; these never change a provider's search contract. */
@Serializable
enum class CatalogCardTitleLayout { OVERLAY, BELOW }

@Serializable
enum class CatalogCoverPlaceholder { SHIMMER, PEAKS, ORBIT, PLAIN }

/** Display-only snapshot; the serialized settings keep their original field numbers. */
data class CatalogCoverArt(
    val style: CatalogCoverPlaceholder = CatalogCoverPlaceholder.SHIMMER,
    val colorRgb: Int = CatalogDisplaySettings.FollowTheme,
    val animated: Boolean = true,
)

@Serializable
data class CatalogDisplaySettings(
    @ProtoNumber(1) val layout: CatalogLayout = CatalogLayout.GRID,
    @ProtoNumber(2) val columns: Int = 2,
    @ProtoNumber(3) val preloadCovers: Int = 0,
    @ProtoNumber(4) val detailHeaderMode: DetailHeaderMode = DetailHeaderMode.FULL_WIDTH,
    @ProtoNumber(5) val cardTitleLayout: CatalogCardTitleLayout = CatalogCardTitleLayout.OVERLAY,
    @ProtoNumber(6) val coverRadiusDp: Int = DefaultCoverRadiusDp,
    @ProtoNumber(7) val detailScrollMode: DetailScrollMode = DetailScrollMode.PAGE,
    @ProtoNumber(8) val titleWithCover: Boolean = false,
    @ProtoNumber(9) val coverPlaceholder: CatalogCoverPlaceholder = CatalogCoverPlaceholder.SHIMMER,
    @ProtoNumber(10) val coverColorRgb: Int = FollowTheme,
    @ProtoNumber(11) val animateCover: Boolean = true,
) {
    companion object {
        /** All 24-bit RGB values, including black, are usable custom colors. */
        const val FollowTheme = -1
        const val DefaultCoverRadiusDp = 16
        const val MaxCoverRadiusDp = 28
    }

    val coverArt: CatalogCoverArt get() = CatalogCoverArt(coverPlaceholder, coverColorRgb, animateCover)

    fun validationError(): String? = when {
        columns !in 2..3 -> "Catalog display columns must be 2 or 3."
        preloadCovers !in setOf(0, 2, 4) -> "Catalog cover lookahead must be 0, 2, or 4."
        coverRadiusDp !in 0..MaxCoverRadiusDp -> "Cover radius must be between 0 and $MaxCoverRadiusDp dp."
        coverColorRgb !in FollowTheme..0xFFFFFF -> "Cover color must follow the theme or be a 24-bit RGB value."
        else -> null
    }

    fun isValid(): Boolean = validationError() == null
}

private val CATALOG_SOURCE_KEY = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
private val CATALOG_PLUGIN_KEY = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")

/** Source-qualified installation keys match the preference store's permitted format. */
internal fun validCatalogDisplayInstallationKey(key: String): Boolean {
    val separator = key.indexOf(':')
    if (separator <= 0 || separator != key.lastIndexOf(':')) return false
    val sourceId = key.substring(0, separator)
    val pluginId = key.substring(separator + 1)
    return key.length <= 257 && sourceId.length in 1..128 && pluginId.length in 1..128 &&
        CATALOG_SOURCE_KEY.matches(sourceId) && CATALOG_PLUGIN_KEY.matches(pluginId)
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
