@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.search

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

// Append kinds: Protobuf stores enum indices.
@Serializable
enum class SearchHistoryKind { SETTINGS, BROWSE, INSTALLED_PLUGINS, SOURCE_CATALOG, SOURCE_SETTINGS, MEDIA_SOURCE, GLOBAL_MEDIA }

/** App-owned identifiers only; URLs, source names and credentials are never scope keys. */
@Serializable
data class SearchHistoryScope private constructor(
    @ProtoNumber(1) val kind: SearchHistoryKind,
    @ProtoNumber(2) val sourceId: String = "",
    @ProtoNumber(3) val installationKey: String = "",
) {
    val key: String get() = when (kind) {
        SearchHistoryKind.SETTINGS -> "settings"
        SearchHistoryKind.BROWSE -> "browse"
        SearchHistoryKind.INSTALLED_PLUGINS -> "installed"
        SearchHistoryKind.SOURCE_CATALOG -> "catalog:$sourceId"
        SearchHistoryKind.SOURCE_SETTINGS -> "source-settings:$sourceId"
        SearchHistoryKind.MEDIA_SOURCE -> "media:$installationKey"
        SearchHistoryKind.GLOBAL_MEDIA -> "global-media"
    }

    fun isValid(): Boolean = when (kind) {
        SearchHistoryKind.SETTINGS, SearchHistoryKind.BROWSE, SearchHistoryKind.INSTALLED_PLUGINS, SearchHistoryKind.GLOBAL_MEDIA ->
            sourceId.isEmpty() && installationKey.isEmpty()
        SearchHistoryKind.SOURCE_CATALOG, SearchHistoryKind.SOURCE_SETTINGS ->
            SOURCE_ID.matches(sourceId) && installationKey.isEmpty()
        SearchHistoryKind.MEDIA_SOURCE -> sourceId.isEmpty() && validInstallationKey(installationKey)
    }

    companion object {
        val Settings = SearchHistoryScope(SearchHistoryKind.SETTINGS)
        val Browse = SearchHistoryScope(SearchHistoryKind.BROWSE)
        val InstalledPlugins = SearchHistoryScope(SearchHistoryKind.INSTALLED_PLUGINS)
        val GlobalMedia = SearchHistoryScope(SearchHistoryKind.GLOBAL_MEDIA)

        fun SourceCatalog(sourceId: String) = SearchHistoryScope(SearchHistoryKind.SOURCE_CATALOG, sourceId).approved()
        fun SourceSettings(sourceId: String) = SearchHistoryScope(SearchHistoryKind.SOURCE_SETTINGS, sourceId).approved()
        fun MediaSource(installationKey: String) =
            SearchHistoryScope(SearchHistoryKind.MEDIA_SOURCE, installationKey = installationKey).approved()

        fun fromKey(key: String): SearchHistoryScope? {
            val candidate = when {
                key == "settings" -> Settings
                key == "browse" -> Browse
                key == "installed" -> InstalledPlugins
                key == "global-media" -> GlobalMedia
                key.startsWith("catalog:") -> SearchHistoryScope(SearchHistoryKind.SOURCE_CATALOG, key.removePrefix("catalog:"))
                key.startsWith("source-settings:") -> SearchHistoryScope(SearchHistoryKind.SOURCE_SETTINGS, key.removePrefix("source-settings:"))
                key.startsWith("media:") -> SearchHistoryScope(SearchHistoryKind.MEDIA_SOURCE, installationKey = key.removePrefix("media:"))
                else -> return null
            }
            return candidate.takeIf { it.isValid() }
        }

        private fun SearchHistoryScope.approved() = also { require(it.isValid()) { "Invalid search history scope." } }
        private val SOURCE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
        private val PLUGIN_ID = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")
        private fun validInstallationKey(key: String): Boolean = key.length <= 257 &&
            SOURCE_ID.matches(key.substringBefore(':')) &&
            key.substringAfter(':', "").let { it.length <= 128 && PLUGIN_ID.matches(it) }
    }
}

@Serializable
data class SearchHistory(
    @ProtoNumber(1) val scope: SearchHistoryScope,
    /** Newest first, retaining the user-entered spelling. */
    @ProtoNumber(2) val queries: List<String> = emptyList(),
)

interface SearchHistoryRepository {
    val searchHistories: Flow<List<SearchHistory>>
    suspend fun updateSearchHistories(update: (List<SearchHistory>) -> List<SearchHistory>): List<SearchHistory>
}

object SearchHistoryLimits {
    const val QUERIES_PER_SCOPE = 20
    const val SCOPES = 64
    const val QUERY_LENGTH = 160

    fun query(value: String): String? = value.trim().takeIf {
        it.isNotEmpty() && it.length <= QUERY_LENGTH && it.none { character -> character.isISOControl() }
    }

    fun isValid(histories: List<SearchHistory>): Boolean = histories.size <= SCOPES &&
        histories.map { it.scope }.distinct().size == histories.size && histories.all { history ->
            history.scope.isValid() && history.queries.size in 1..QUERIES_PER_SCOPE &&
                history.queries.all { query(it) == it } &&
                history.queries.map { it.lowercase() }.distinct().size == history.queries.size
        }

    fun normalized(histories: List<SearchHistory>): List<SearchHistory> = histories.asSequence()
        .filter { it.scope.isValid() }.distinctBy { it.scope }.map { history ->
            history.copy(queries = history.queries.mapNotNull(::query).distinctBy { it.lowercase() }.take(QUERIES_PER_SCOPE))
        }.filter { it.queries.isNotEmpty() }.take(SCOPES).toList()
}
