@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.storage

import androidx.datastore.core.CorruptionException
import crow.evilo.model.MediaKind
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.MotionPace
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryLimits
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.validCatalogDisplayInstallationKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class PluginValues(
    @ProtoNumber(1) val revision: Long = 0,
    @ProtoNumber(2) val entries: Map<String, String> = emptyMap(),
)

@Serializable
data class EviloPreferences(
    @ProtoNumber(1) val schemaVersion: Int = 1,
    @ProtoNumber(2) val selectedKind: MediaKind = MediaKind.MANGA,
    @ProtoNumber(3) val showNsfw: Boolean = false,
    @ProtoNumber(4) val pluginValues: Map<String, PluginValues> = emptyMap(),
    @ProtoNumber(5) val mergeDuplicatePlugins: Boolean = true,
    @ProtoNumber(6) val preferredInstallations: Map<String, String> = emptyMap(),
    @ProtoNumber(7) val selectedFontId: String = "system",
    @ProtoNumber(8) val downloadedFontDigests: Map<String, String> = emptyMap(),
    @ProtoNumber(9) val themeMode: ThemeMode = ThemeMode.SYSTEM,
    @ProtoNumber(10) val themePreset: ThemePreset = ThemePreset.TEAL,
    @ProtoNumber(11) val customThemeColors: CustomThemeColors = CustomThemeColors(),
    @ProtoNumber(12) val readerSettings: ReaderSettings = ReaderSettings(),
    @ProtoNumber(13) val pageTransition: PageTransitionStyle = PageTransitionStyle.SLIDE_FADE,
    @ProtoNumber(14) val searchHistories: List<SearchHistory> = emptyList(),
    @ProtoNumber(15) val fontManifest: String = "",
    @ProtoNumber(18) val fontLock: String = "",
    @ProtoNumber(16) val catalogDisplaySettings: CatalogDisplaySettings = CatalogDisplaySettings(),
    @ProtoNumber(17) val catalogDisplayOverrides: Map<String, CatalogDisplaySettings> = emptyMap(),
    @ProtoNumber(19) val downloadedFontMetadata: Map<String, String> = emptyMap(),
    @ProtoNumber(20) val selectedFontMetadata: String = "",
    @ProtoNumber(21) val fontManifestSignature: String = "",
    @ProtoNumber(22) val fontLockSignature: String = "",
    @ProtoNumber(23) val imageSettings: crow.evilo.feature.reader.ImageSettings = crow.evilo.feature.reader.ImageSettings(),
    @ProtoNumber(24) val readerGuide: crow.evilo.feature.reader.ReaderGuideState = crow.evilo.feature.reader.ReaderGuideState(),
    @ProtoNumber(25) val readerPositions: List<crow.evilo.feature.reader.ReaderReadingProgress> = emptyList(),
    @ProtoNumber(26) val readerWorkOverrides: List<crow.evilo.feature.reader.ReaderWorkOverride> = emptyList(),
    @ProtoNumber(27) val motionPace: MotionPace = MotionPace.STANDARD,
    @ProtoNumber(28) val themeReveal: Boolean = true,
    @ProtoNumber(29) val motion: crow.evilo.appearance.MotionSettings = crow.evilo.appearance.MotionSettings(),
    @ProtoNumber(30) val glass: crow.evilo.appearance.GlassStyle = crow.evilo.appearance.GlassStyle.SATIN,
    @ProtoNumber(31) val chineseScript: crow.evilo.feature.reader.ChineseScript = crow.evilo.feature.reader.ChineseScript.ORIGINAL,
)

data class EviloSettings(
    val selectedKind: MediaKind = MediaKind.MANGA,
    val showNsfw: Boolean = false,
    val mergeDuplicatePlugins: Boolean = true,
    val preferredInstallations: Map<String, String> = emptyMap(),
    val selectedFontId: String = "system",
    val downloadedFontDigests: Map<String, String> = emptyMap(),
)

object EviloPreferencesCodec {
    const val MAX_BYTES = 32 * 1024 * 1024

    /** Raw fonts.json cache. The fetcher enforces the same limit on the wire. */
    const val MAX_FONT_MANIFEST_CHARS = 256 * 1024
    // Keep historical defaults explicit; nullable reader fields individually omit null.
    private val protobuf = ProtoBuf { encodeDefaults = true }

    /** New installs are monochrome; missing historical field 10 still decodes as TEAL. */
    fun fresh(): EviloPreferences = EviloPreferences(themePreset = ThemePreset.MONOCHROME)

    fun encode(value: EviloPreferences): ByteArray {
        require(value.schemaVersion == 1) { "Unsupported preferences schema ${value.schemaVersion}." }
        require(value.pluginValues.values.all { it.revision >= 0 }) { "Invalid plugin storage revision." }
        require(validPreferredInstallations(value.preferredInstallations)) { "Invalid preferred plugin installations." }
        require(validFontPreferences(value.selectedFontId, value.downloadedFontDigests)) { "Invalid font preferences." }
        require(value.customThemeColors.isValid()) { "Invalid custom theme colors." }
        require(value.motion.isValid()) { value.motion.validationError() ?: "Invalid motion settings." }
        require(SearchHistoryLimits.isValid(value.searchHistories)) { "Invalid search histories." }
        require(value.fontManifest.length <= MAX_FONT_MANIFEST_CHARS) { "Font manifest cache exceeds its limit." }
        require(validFontCache(value)) { "Font cache metadata exceeds its limit." }
        require(validReaderImagePreferences(value)) { "Invalid reader/image preferences." }
        require(validCatalogDisplayPreferences(value.catalogDisplaySettings, value.catalogDisplayOverrides)) { "Invalid catalog display preferences." }
        return protobuf.encodeToByteArray(EviloPreferences.serializer(), value).also {
            require(it.size <= MAX_BYTES) { "Application preferences exceed their byte limit." }
        }
    }

    fun decode(bytes: ByteArray): EviloPreferences {
        if (bytes.size > MAX_BYTES) throw CorruptionException("Application preferences exceed their byte limit.")
        try {
            return protobuf.decodeFromByteArray(EviloPreferences.serializer(), bytes).also {
                if (it.schemaVersion != 1 || it.pluginValues.values.any { values -> values.revision < 0 } ||
                    !validPreferredInstallations(it.preferredInstallations) ||
                    !validFontPreferences(it.selectedFontId, it.downloadedFontDigests) ||
                    !it.customThemeColors.isValid() || !it.motion.isValid() || !SearchHistoryLimits.isValid(it.searchHistories) ||
                    !validFontCache(it) || !validReaderImagePreferences(it) ||
                    !validCatalogDisplayPreferences(it.catalogDisplaySettings, it.catalogDisplayOverrides)) {
                    throw CorruptionException("Unsupported or invalid application preferences schema.")
                }
            }
        } catch (failure: SerializationException) {
            throw CorruptionException("Cannot decode application preferences.", failure)
        }
    }
}

internal fun validPreferredInstallations(values: Map<String, String>): Boolean = values.size <= 256 && values.all { (id, key) ->
    val sourceId = key.substringBefore(':')
    id.length <= 128 && PREFERRED_PLUGIN_ID.matches(id) && key.length <= 257 && sourceId.length in 1..128 &&
        PREFERRED_SOURCE_ID.matches(sourceId) &&
        key.substringAfter(':', "") == id
}

internal fun validFontPreferences(selected: String, digests: Map<String, String>): Boolean =
    FONT_ID.matches(selected) && digests.size <= 64 && digests.all { (id, digest) ->
        FONT_ID.matches(id) && Regex("[a-f0-9]{64}").matches(digest)
    }

internal fun validCatalogDisplayPreferences(global: CatalogDisplaySettings, overrides: Map<String, CatalogDisplaySettings>): Boolean =
    global.isValid() && overrides.size <= 256 && overrides.all { (key, settings) ->
        settings.isValid() && validCatalogDisplayInstallationKey(key)
    }

internal fun validFontCache(value: EviloPreferences): Boolean =
    value.fontManifest.length <= EviloPreferencesCodec.MAX_FONT_MANIFEST_CHARS &&
        value.fontLock.length <= EviloPreferencesCodec.MAX_FONT_MANIFEST_CHARS &&
        value.fontManifestSignature.length <= 256 && value.fontLockSignature.length <= 256 &&
        value.selectedFontMetadata.length <= 32 * 1024 && value.downloadedFontMetadata.size <= 64 &&
        value.downloadedFontMetadata.all { (id, metadata) -> FONT_ID.matches(id) && metadata.length <= 32 * 1024 }

internal fun validReaderImagePreferences(value: EviloPreferences): Boolean =
    value.imageSettings.isValid() && value.readerGuide.completedVersion in 0..1000 &&
        value.readerPositions == crow.evilo.feature.reader.ReaderProgressLimits.normalized(value.readerPositions) &&
        value.readerWorkOverrides == crow.evilo.feature.reader.ReaderWorkOverrideLimits.normalized(value.readerWorkOverrides)

private val FONT_ID = Regex("[a-z][a-z0-9-]{0,63}")

private val PREFERRED_PLUGIN_ID = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")
private val PREFERRED_SOURCE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
