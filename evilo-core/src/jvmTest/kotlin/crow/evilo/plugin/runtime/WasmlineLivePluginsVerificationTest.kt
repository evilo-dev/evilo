package crow.evilo.plugin.runtime

import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.PluginHttpClient
import crow.evilo.network.ktor.PluginNetworkPolicy
import crow.evilo.network.ktor.createEviloHttpClient
import crow.evilo.plugin.api.EviloHostService
import crow.evilo.plugin.api.EviloPluginService
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.SourceHttpClient
import crow.evilo.plugin.api.SourceMetadata
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.api.SourceResponse
import crow.evilo.storage.MemoryKeyValueStore
import crow.wasmline.WasmlineLoadResult
import crow.wasmline.bind
import crow.wasmline.link
import crow.wasmline.loader.WasmlineLoadOptions
import crow.wasmline.loader.WasmlineLoader
import crow.wasmline.loader.WasmlineSource
import crow.wasmline.loader.WasmlineTrustedKeys
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.decodeHex
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end Wasmline runtime verification for compiled AO3 and CopyManga plugins.
 * Automatically skips if sibling plugin artifacts are not present on the host machine.
 */
class WasmlineLivePluginsVerificationTest {
    private val hostDescriptor = HostDescriptor(
        appVersion = "1.0.0",
        appVersionCode = 2,
        capabilities = setOf(
            "media.catalog.v1",
            "configuration.filters.v1",
            "storage.kv.v1",
            HOST_TRANSPORT_FAILURE_CAPABILITY,
            "media.library.v1",
        ),
    )

    private fun localPublisherKeys(): WasmlineTrustedKeys? {
        val pubFile = File(System.getProperty("user.home"), ".evilo/ao3-signing/public.key")
        if (!pubFile.isFile) return null
        val bytes = pubFile.readText().trim().decodeHex().toByteArray()
        return WasmlineTrustedKeys { _, _ -> bytes }
    }

    @Test
    fun compiledAo3WasmPluginRunsEndToEndInWasmline() = runBlocking {
        val manifestFile = File("/mnt/hdd/develop/github/evilo-plugin-ao3/releases/1.0.0/manifest.wlm")
        val trustedKeys = localPublisherKeys()
        if (!manifestFile.isFile || trustedKeys == null) return@runBlocking

        val loaded = WasmlineLoader.load(
            WasmlineSource.LocalManifestPath(manifestFile.absolutePath),
            WasmlineLoadOptions(trustedKeys = trustedKeys),
        )
        assertTrue(loaded is WasmlineLoadResult.Success, "Failed to load AO3 manifest: $loaded")
        val wasmline = loaded.wasmline
        val store = MemoryKeyValueStore()
        try {
            wasmline.bind(EviloHostService::class, PluginHostStorageService("crow.evilo.source.ao3", hostDescriptor, store))
            val service = wasmline.link<EviloPluginService>()
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(service.describe())
            assertEquals("crow.evilo.source.ao3", descriptor.id)
            assertEquals(setOf(MediaKind.NOVEL), descriptor.kinds)

            val mockHttp = object : SourceHttpClient {
                override suspend fun execute(source: SourceMetadata, request: SourceRequest): SourceResponse = when {
                    request.url.contains("/works?page=1") -> SourceResponse(
                        request.url, 200, emptyMap(),
                        """<html><body><ol class="work index group">
                            <li id="work_424242" class="work blurb group">
                              <div class="header module"><h4 class="heading"><a href="/works/424242">Starlight Over London</a> by <a rel="author" href="/users/test">TestAuthor</a></h4>
                              <h5 class="fandoms heading"><a class="tag" href="/tags/Original">Original Work</a></h5></div>
                              <blockquote class="userstuff summary"><p>A short test work.</p></blockquote>
                            </li></ol></body></html>""",
                    )
                    request.url.contains("/works/424242/navigate") -> SourceResponse(
                        request.url, 200, emptyMap(),
                        """<html><body><ol class="chapter index group">
                            <li><a href="/works/424242/chapters/777">1. Prologue</a></li></ol></body></html>""",
                    )
                    request.url.contains("/works/424242/chapters/777") -> SourceResponse(
                        request.url, 200, emptyMap(),
                        """<html><body><div id="chapters"><div class="userstuff module" role="article">
                            <h3 class="landmark heading">Chapter Text</h3>
                            <p>The lantern flickered in the autumn mist.</p>
                            <p>Everything was ready for the journey ahead.</p>
                        </div></div></body></html>""",
                    )
                    else -> SourceResponse(
                        request.url, 200, emptyMap(),
                        """<html><body><div class="preface group"><h2 class="title heading">Starlight Over London</h2>
                            <div class="summary module"><blockquote class="userstuff"><p>Full summary text.</p></blockquote></div></div></body></html>""",
                    )
                }
            }

            val mediaSource = WasmlineMediaSource(descriptor, service, mockHttp, wasmline, hostDescriptor)
            val search = mediaSource.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.NOVEL, page = 1))
            assertEquals(1, search.items.size)
            val work = search.items.single()
            assertEquals("Starlight Over London", work.title)

            val details = mediaSource.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.NOVEL, item = work))
            assertTrue(details.details!!.description!!.contains("Full summary text"))

            val chapters = mediaSource.execute(PluginOperation(PluginOperationKind.CHAPTERS, MediaKind.NOVEL, item = details.details))
            assertEquals(1, chapters.chapters.size)

            val content = mediaSource.execute(
                PluginOperation(PluginOperationKind.CONTENT, MediaKind.NOVEL, item = details.details, chapter = chapters.chapters.single()),
            )
            assertTrue(content.content!!.text!!.contains("The lantern flickered in the autumn mist."))
        } finally {
            wasmline.close()
        }
    }

    @Test
    fun compiledCopyMangaWasmPluginFetchesLiveNovelAndAnimeEndToEnd() = runBlocking {
        val manifestFile = File("/mnt/hdd/develop/github/evilo-plugin-copymanga/evilo-plugin-copymanga/build/release/crow.evilo.source.copymanga-1.0.3/manifest.wlm")
        val trustedKeys = localPublisherKeys()
        if (!manifestFile.isFile || trustedKeys == null) return@runBlocking

        val loaded = WasmlineLoader.load(
            WasmlineSource.LocalManifestPath(manifestFile.absolutePath),
            WasmlineLoadOptions(trustedKeys = trustedKeys),
        )
        assertTrue(loaded is WasmlineLoadResult.Success, "Failed to load CopyManga 1.0.3 manifest: $loaded")
        val wasmline = loaded.wasmline
        val store = MemoryKeyValueStore()
        val client = createEviloHttpClient()
        try {
            wasmline.bind(EviloHostService::class, PluginHostStorageService("crow.evilo.source.copymanga", hostDescriptor, store))
            val service = wasmline.link<EviloPluginService>()
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(service.describe())
            assertEquals(setOf(MediaKind.MANGA, MediaKind.NOVEL, MediaKind.ANIME), descriptor.kinds)

            val http = PluginHttpClient(
                BoundedHttpTransport(client, requestTimeoutMillis = 25_000L),
                PluginNetworkPolicy(descriptor.id, allowHttp = false),
            )
            val source = WasmlineMediaSource(descriptor, service, http, wasmline, hostDescriptor)

            // 1. LIVE CopyManga Novel flow (catalog -> details -> volumes -> GBK decoded text!)
            val novelSearch = source.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.NOVEL, page = 1))
            assertTrue(novelSearch.items.isNotEmpty(), "Expected live CopyManga novel catalog items")
            val firstNovel = novelSearch.items.first()
            val novelDetails = source.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.NOVEL, item = firstNovel))
            assertTrue(novelDetails.details != null)
            val novelVolumes = source.execute(PluginOperation(PluginOperationKind.CHAPTERS, MediaKind.NOVEL, item = novelDetails.details))
            assertTrue(novelVolumes.chapters.isNotEmpty(), "Expected live CopyManga novel volumes")
            val novelContent = source.execute(
                PluginOperation(PluginOperationKind.CONTENT, MediaKind.NOVEL, item = novelDetails.details, chapter = novelVolumes.chapters.first()),
            )
            val novelText = novelContent.content?.text.orEmpty()
            assertTrue(novelText.length > 50, "Expected decoded novel text, got length=${novelText.length}")
            assertTrue(!novelText.contains('�'), "GBK novel text must decode cleanly without replacement chars")
            println("[E2E] CopyManga Novel OK: title=${firstNovel.title}, volume=${novelVolumes.chapters.first().title}, textLen=${novelText.length}")

            // 2. LIVE CopyManga Anime flow (catalog -> details -> episodes -> guest auth -> HLS m3u8!)
            val animeSearch = source.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.ANIME, page = 1))
            assertTrue(animeSearch.items.isNotEmpty(), "Expected live CopyManga anime catalog items")
            val firstAnime = animeSearch.items.first()
            val animeDetails = source.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.ANIME, item = firstAnime))
            assertTrue(animeDetails.details != null)
            val animeEpisodes = source.execute(PluginOperation(PluginOperationKind.CHAPTERS, MediaKind.ANIME, item = animeDetails.details))
            assertTrue(animeEpisodes.chapters.isNotEmpty(), "Expected live CopyManga anime episodes")
            val animeContent = source.execute(
                PluginOperation(PluginOperationKind.CONTENT, MediaKind.ANIME, item = animeDetails.details, chapter = animeEpisodes.chapters.first()),
            )
            val stream = animeContent.content?.streams?.firstOrNull()
            assertTrue(stream != null && stream.url.startsWith("https://"), "Expected live HLS stream URL, got $stream")
            println("[E2E] CopyManga Anime OK: title=${firstAnime.title}, ep=${animeEpisodes.chapters.first().title}, stream=${stream.url}")
        } finally {
            client.close()
            wasmline.close()
        }
    }
}
