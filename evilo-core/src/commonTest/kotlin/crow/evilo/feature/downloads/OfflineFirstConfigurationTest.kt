package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.ConfigurableMediaSourceSession
import crow.evilo.feature.reader.MediaBrowserController
import crow.evilo.feature.reader.MediaBrowserIntent
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.feature.reader.pluginConfiguration
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.HttpTransferProgress
import crow.evilo.plugin.api.*
import crow.evilo.storage.MemoryOfflineDownloadStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstConfigurationTest {
    @Test
    fun configurationSurvivesWrappingWithoutDownloadsAndRemainsLive() {
        val fixture = Fixture()
        assertTrue(fixture.session is ConfigurableMediaSourceSession)
        assertSame(fixture.configuration, fixture.session.pluginConfiguration)
        fixture.configuration = fixture.configuration.copy(groups = emptyList())
        assertSame(fixture.configuration, fixture.session.pluginConfiguration, "Read the delegate's current configuration, not a snapshot.")
    }

    @Test
    fun controllerProviderFiltersReachTheLiveSourceThroughTheWrapper() = runTest {
        val fixture = Fixture()
        val controller = MediaBrowserController(fixture.session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.ApplyFilters(mapOf("provider" to PluginFilterValue(toggle = true))))
            runCurrent()
            assertEquals(true, fixture.requests.single().filters["provider"]?.toggle)
            assertEquals(true, controller.state.value.filters["provider"]?.toggle)
        } finally { controller.close() }
    }

    @Test
    fun controllerInteractionRequestsReachTheLiveSourceThroughTheWrapper() = runTest {
        val fixture = Fixture()
        val controller = MediaBrowserController(fixture.session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.OpenInteraction("options", PluginInteractionLocation.CATALOG, null))
            runCurrent()
            val request = fixture.requests.single()
            assertEquals(PluginOperationKind.INTERACTION, request.operation)
            assertEquals("options", request.interaction?.entryId)
            assertEquals(PluginInteractionLocation.CATALOG, request.interaction?.location)
        } finally { controller.close() }
    }

    @Test
    fun controllerSessionGrantsAndRevocationsReachTheSameLiveDelegate() = runTest {
        val fixture = Fixture()
        val controller = MediaBrowserController(fixture.session, MediaKind.MANGA, this)
        try {
            controller.grantCredential("token-account", "fixture-account", "fixture-secret")
            assertEquals(listOf(Triple("token-account", "fixture-account", "fixture-secret")), fixture.granted)
            assertEquals(setOf("account"), controller.state.value.authorizedRequirements)
            controller.dispatch(MediaBrowserIntent.Search("catalog"))
            runCurrent()
            assertEquals(mapOf("account" to fixture.reference), fixture.requests.last().credentialRefs)
            controller.revokeCredential("account")
            runCurrent()
            assertEquals(listOf(fixture.reference), fixture.revoked)
            assertTrue(controller.state.value.authorizedRequirements.isEmpty())
            assertTrue(fixture.requests.last().credentialRefs.isEmpty())
        } finally { controller.close() }
    }

    @Test
    fun configuredWrappingRetainsOfflineImagesMetadataAndSingleCloseForwarding() = runTest {
        val fixture = Fixture()
        val bytes = byteArrayOf(10, 20, 30, 40)
        fixture.store.saveChapter(fixture.workKey, "Demo", fixture.item, fixture.chapter, 0, null,
            listOf(OfflineChapterPage(0, "https://cdn.example/page.png", bytes)))
        val result = fixture.session.source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA,
            item = fixture.item, chapter = fixture.chapter))
        val url = assertNotNull(result.content?.images?.single()?.imageUrl)
        val progress = mutableListOf<HttpTransferProgress>()
        assertContentEquals(bytes, fixture.session.imageBytes(url, emptyMap(), progress::add))
        assertEquals(listOf(HttpTransferProgress(bytes.size.toLong())), progress)
        assertTrue(fixture.requests.isEmpty())
        assertTrue(fixture.imageRequests.isEmpty())
        assertEquals(fixture.live.verifiedPublisherId, fixture.session.verifiedPublisherId)
        assertEquals(fixture.live.verifiedManifestSha256, fixture.session.verifiedManifestSha256)
        assertEquals(fixture.live.libraryReferencesEnabled, fixture.session.libraryReferencesEnabled)
        assertSame(fixture.live.source.descriptor, fixture.session.source.descriptor)
        fixture.session.close()
        assertEquals(1, fixture.closeCalls)
    }

    @Test
    fun aPlainDelegateDoesNotGainUnsupportedConfigurationCapabilities() = runTest {
        val fixture = Fixture()
        val plain = object : MediaSourceSession by fixture.live {}
        val wrapped = offline(plain, fixture.store)
        assertFalse(wrapped is ConfigurableMediaSourceSession)
        assertEquals(PluginConfiguration(), wrapped.pluginConfiguration)
        wrapped.source.execute(PluginOperation(PluginOperationKind.SEARCH, MediaKind.MANGA))
        assertEquals(PluginOperationKind.SEARCH, fixture.requests.single().operation)
        assertContentEquals(fixture.remoteBytes, wrapped.imageBytes("https://cdn.example/remote.png", emptyMap()))
        wrapped.close()
        assertEquals(1, fixture.closeCalls)
    }

    private class Fixture {
        val store = MemoryOfflineDownloadStore()
        private val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "work:configuration")
        val workKey = MediaLibraryWorkKey("src", mediaId, "a".repeat(64))
        val item = MediaItem(mediaId, "Configuration fixture", "https://provider.example/work")
        val chapter = MediaChapter(mediaId, "ch:1", "Chapter 1", "https://provider.example/chapter")
        val remoteBytes = byteArrayOf(1, 2, 3)
        val requests = mutableListOf<PluginOperation>()
        val imageRequests = mutableListOf<String>()
        val granted = mutableListOf<Triple<String, String, String>>()
        val revoked = mutableListOf<PluginCredentialReference>()
        val reference = PluginCredentialReference("fixture-reference")
        var closeCalls = 0
        var configuration = PluginConfiguration(
            groups = listOf(PluginFilterGroup("test", PluginLabel("Filters"), listOf(
                PluginFilterField("provider", PluginLabel("Provider"), control = PluginFilterControl.TOGGLE,
                    defaultValue = PluginFilterValue(toggle = false))))),
            entries = listOf(PluginInteractionEntry("options", PluginLabel("Options"), setOf(PluginInteractionLocation.CATALOG))),
            access = listOf(PluginAccessRequirement("account", PluginLabel("Account"), PluginAccessKind.TOKEN, actionId = "token-account")),
            actions = listOf(PluginAccessAction("token-account", PluginLabel("Authorize"), "account", PluginAccessActionKind.SESSION_TOKEN,
                grants = listOf(PluginCredentialGrant("https://api.example.invalid", pathPrefix = "/api/")))),
        )
        val live = object : ConfigurableMediaSourceSession {
            override val configuration get() = this@Fixture.configuration
            override val verifiedPublisherId = "a".repeat(64)
            override val verifiedManifestSha256 = "b".repeat(64)
            override val libraryReferencesEnabled = true
            override val source = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    requests += operation
                    return when (operation.operation) {
                        PluginOperationKind.SEARCH -> PluginResult()
                        PluginOperationKind.INTERACTION -> PluginResult(interaction = PluginInteractionResult(
                            completion = PluginInteractionCompletion(PluginInteractionEffect.NONE)))
                        else -> error("Downloaded content must not reach the live source.")
                    }
                }
                override suspend fun close() = Unit
            }
            override fun grantCredential(actionId: String, accountId: String, secret: String): PluginCredentialReference {
                granted += Triple(actionId, accountId, secret)
                return reference
            }
            override fun revokeCredential(reference: PluginCredentialReference) { revoked += reference }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url = url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
                imageRequests += url
                return remoteBytes
            }
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() { closeCalls++ }
        }
        val session = offline(live, store)
    }

    private companion object {
        fun offline(delegate: MediaSourceSession, store: OfflineDownloadStore): MediaSourceSession =
            OfflineFirstMediaSourceSession.wrap(delegate, "src:demo.plugin", store)
    }
}
