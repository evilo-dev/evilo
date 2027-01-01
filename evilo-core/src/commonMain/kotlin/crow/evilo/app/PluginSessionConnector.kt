package crow.evilo.app

import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.PluginRelease
import kotlin.time.TimeMark
import kotlin.time.TimeSource

enum class PluginLoadPhase {
    PRECHECK, LOADING_PACKAGE, FETCHING_MANIFEST, VERIFYING_PACKAGE,
    DOWNLOADING_ARTIFACT, INITIALIZING_RUNTIME, NEGOTIATING, RECORDING_INSTALLATION,
}

data class PluginLoadTiming(val phase: PluginLoadPhase, val startedAtMs: Long, val finishedAtMs: Long? = null,
    val started: TimeMark = TimeSource.Monotonic.markNow())

/** Host-only observations. Neither package addresses nor headers reach the UI. */
fun interface PluginLoadObserver {
    operator fun invoke(phase: PluginLoadPhase)
    fun onTransfer(progress: PluginTransferProgress) {}
}

fun interface PluginSessionConnector {
    suspend fun connect(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        onPhase: PluginLoadObserver): MediaSourceSession

    suspend fun connectInstalled(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String?, onPhase: PluginLoadObserver): MediaSourceSession =
        connect(plugin, release, allowHttp, onPhase)

    /** A pinned session with fresh credentials and no durable guest settings writes. */
    suspend fun connectForChapterCheck(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String): MediaSourceSession = error("An isolated chapter-check session is unavailable.")

    /** A pinned session isolated for aggregated cross-plugin search with no durable KV writes. */
    suspend fun connectForSearch(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String): MediaSourceSession =
        connectInstalled(plugin, release, allowHttp, approvedManifestSha256) {}

    /** Persist downloaded bytes only after signed loading and installation acceptance both succeed. */
    suspend fun cacheVerifiedManifest(session: MediaSourceSession) = Unit
}
