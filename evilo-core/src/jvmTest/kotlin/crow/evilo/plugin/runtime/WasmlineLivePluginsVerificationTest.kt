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
import crow.wasmline.Wasmline
import crow.wasmline.WasmlineLoadResult
import crow.wasmline.bind
import crow.wasmline.link
import crow.wasmline.loader.WasmlineLoadOptions
import crow.wasmline.loader.WasmlineLoader
import crow.wasmline.loader.WasmlineSource
import crow.wasmline.loader.WasmlineTrustedKeys
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.decodeHex
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end Wasmline runtime verification for compiled AO3, HotManga and CopyManga plugins.
 * Opt in per provider with a signed manifest and its own publisher verification key.
 * Unconfigured fixtures are skipped; a partial or invalid configuration fails the test.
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

    private suspend fun loadFixture(provider: String): Wasmline {
        val prefix = "EVILO_TEST_${provider}_"
        val manifest = System.getenv("${prefix}MANIFEST")?.let(::File)
        val publicKey = System.getenv("${prefix}PUBLIC_KEY")?.let(::File)
        assumeTrue("No signed $provider fixture configured", manifest != null || publicKey != null)
        require(manifest != null && manifest.isFile) { "Set ${prefix}MANIFEST to the signed manifest file" }
        require(publicKey != null && publicKey.isFile) { "Set ${prefix}PUBLIC_KEY to the publisher public key file" }
        val bytes = publicKey.readText().trim().decodeHex().toByteArray()
        val loaded = WasmlineLoader.load(
            WasmlineSource.LocalManifestPath(manifest.absolutePath),
            WasmlineLoadOptions(trustedKeys = WasmlineTrustedKeys { _, _ -> bytes }),
        )
        assertTrue(loaded is WasmlineLoadResult.Success, "Failed to load $provider manifest: $loaded")
        return loaded.wasmline
    }

    @Test
    fun compiledAo3WasmPluginRunsEndToEndInWasmline() = runBlocking {
        val wasmline = loadFixture("AO3")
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
    fun compiledHotMangaPluginResolvesPagesWithItsOwnPublisher() = runBlocking {
        val wasmline = loadFixture("HOTMANGA")
        val id = "crow.evilo.source.hotmanga"
        try {
            wasmline.bind(EviloHostService::class, PluginHostStorageService(id, hostDescriptor, MemoryKeyValueStore()))
            val service = wasmline.link<EviloPluginService>()
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(service.describe())
            assertEquals(id, descriptor.id)
            assertEquals(setOf(MediaKind.MANGA), descriptor.kinds)
            val fixture = object : SourceHttpClient {
                override suspend fun execute(source: SourceMetadata, request: SourceRequest): SourceResponse {
                    val result = when {
                        "/comics?" in request.url -> """{"list":[{"path_word":"pass","name":"The Pass"}],"total":1,"offset":0}"""
                        "/comic2/pass?" in request.url -> """{"comic":{"name":"The Pass","path_word":"pass"},"groups":{"default":{"count":1}}}"""
                        "/group/default/chapters?" in request.url -> """{"total":1,"list":[{"uuid":"a","name":"Arrival"}]}"""
                        "/chapter/a?" in request.url -> """{"chapter":{"uuid":"a","size":1,"contents":[{"url":"https://sm.mangafunb.fun/m/one.webp"}]}}"""
                        else -> error("Unexpected provider operation")
                    }
                    return SourceResponse(request.url, 200, emptyMap(), """{"code":200,"results":$result}""")
                }
            }
            val source = WasmlineMediaSource(descriptor, service, fixture, wasmline, hostDescriptor)
            val item = source.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.MANGA)).items.single()
            assertEquals(id, item.id.pluginId)
            assertTrue("media.library.v1" in descriptor.protocol.optionalCapabilities)
            val reference = crow.evilo.feature.library.MediaLibraryReopenReference.parse(item.url)
            val saved = crow.evilo.model.MediaItem(item.id, item.title, checkNotNull(reference).value)
            val details = source.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.MANGA, item = saved)).details!!
            val chapter = source.execute(PluginOperation(PluginOperationKind.CHAPTERS, MediaKind.MANGA, item = details)).chapters.single()
            val result = source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA, item = details, chapter = chapter))
            assertEquals("https://sm.mangafunb.fun/m/one.webp", result.content!!.images.single().imageUrl)
        } finally {
            wasmline.close()
        }
    }

    @Test
    fun liveHotMangaCatalogAndChapterImages() = runBlocking {
        assumeTrue("Live provider test is opt-in", System.getenv("EVILO_TEST_HOTMANGA_LIVE") == "true")
        val wasmline = loadFixture("HOTMANGA")
        val client = createEviloHttpClient()
        try {
            val id = "crow.evilo.source.hotmanga"
            wasmline.bind(EviloHostService::class, PluginHostStorageService(id, hostDescriptor, MemoryKeyValueStore()))
            val service = wasmline.link<EviloPluginService>()
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(service.describe())
            val transport = BoundedHttpTransport(client, requestTimeoutMillis = 25_000L)
            val http = PluginHttpClient(transport, PluginNetworkPolicy(descriptor.id, allowHttp = false))
            val source = WasmlineMediaSource(descriptor, service, http, wasmline, hostDescriptor)
            val item = source.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.MANGA)).items.first()
            val details = source.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.MANGA, item = item)).details!!
            val chapters = source.execute(PluginOperation(PluginOperationKind.CHAPTERS, MediaKind.MANGA, item = details))
            val content = source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA,
                item = details, chapter = chapters.chapters.first())).content!!
            assertTrue(content.images.isNotEmpty() && content.images.all { it.imageUrl.startsWith("https://") })
        } finally {
            client.close()
            wasmline.close()
        }
    }

    @Test
    fun compiledCopyMangaWasmPluginFetchesLiveNovelAndAnimeEndToEnd() = runBlocking {
        val wasmline = loadFixture("COPYMANGA")
        val store = MemoryKeyValueStore()
        val client = createEviloHttpClient()
        try {
            wasmline.bind(EviloHostService::class, PluginHostStorageService("crow.evilo.source.copymanga", hostDescriptor, store))
            val service = wasmline.link<EviloPluginService>()
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(service.describe())
            assertEquals("crow.evilo.source.copymanga", descriptor.id)
            assertEquals(setOf(MediaKind.MANGA, MediaKind.NOVEL, MediaKind.ANIME), descriptor.kinds)

            val http = PluginHttpClient(
                BoundedHttpTransport(client, requestTimeoutMillis = 25_000L),
                PluginNetworkPolicy(descriptor.id, allowHttp = false),
            )
            val source = WasmlineMediaSource(descriptor, service, http, wasmline, hostDescriptor)

            // Novel: catalog, details, volumes and GBK text decoding.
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

            // Anime: catalog, details, episodes and guest stream resolution.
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
            assertTrue(stream != null && stream.url.startsWith("https://"), "Expected an HTTPS stream URL")
        } finally {
            client.close()
            wasmline.close()
        }
    }
}
