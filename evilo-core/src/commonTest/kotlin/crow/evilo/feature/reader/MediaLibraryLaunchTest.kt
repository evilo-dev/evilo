@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.app.TestPluginSession
import crow.evilo.feature.library.HOST_MEDIA_LIBRARY_CAPABILITY
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryOpenTarget
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryReopenReference
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.installationKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.ProtocolRequirement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaLibraryLaunchTest {
    @Test
    fun exactChapterDoesNotReadProgressButDirectResumeUsesTheLatestChapter() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(work, MediaLibraryOpenTarget.Chapter("new"))))
            runCurrent()
            assertEquals(emptyList(), fixture.positionReads)
            assertEquals("new", fixture.openedChapter())
            assertNull(fixture.controller.state.value.backDestination())
            assertEquals(reopenOperations, fixture.requests.map { it.operation })
            assertEquals(MediaItem(work.key.mediaId, work.title, work.reopenReference!!.value), fixture.requests.first().item)

            fixture.requests.clear()
            fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(work, MediaLibraryOpenTarget.Resume)))
            runCurrent()
            assertEquals(listOf(work.key), fixture.positionReads)
            assertEquals("old", fixture.openedChapter())
            assertNull(fixture.controller.state.value.backDestination())
            assertEquals(reopenOperations, fixture.requests.map { it.operation })
        } finally { fixture.controller.close() }
    }

    @Test
    fun missingExactTargetIsOnlyCalledMissingWhenBothResponsesAreComplete() = runTest {
        for ((partialDetails, partialChapters) in listOf(false to false, true to false, false to true)) {
            val fixture = Fixture(this, partialDetails, partialChapters)
            try {
                fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(work, MediaLibraryOpenTarget.Chapter("missing"))))
                runCurrent()
                val state = fixture.controller.state.value
                val complete = !partialDetails && !partialChapters
                assertEquals(MediaBrowserPage.DETAILS, state.page)
                assertEquals(complete, state.savedChapterMissing)
                assertEquals(!complete, state.savedChapterListIncomplete)
                assertEquals(reopenOperations.take(2), fixture.requests.map { it.operation })
                assertTrue(fixture.positionReads.isEmpty())
                assertNull(state.backDestination())
            } finally { fixture.controller.close() }
        }
    }

    @Test
    fun detailsResumeChecksTheWorkKeyAndReadsThePositionOnClickWithoutReloadingDetails() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(work, MediaLibraryOpenTarget.Details)))
            runCurrent()
            assertTrue(fixture.positionReads.isEmpty())
            for (other in listOf(work.key.copy(sourceId = "other.source"), work.key.copy(publisherId = "b".repeat(64)),
                work.key.copy(mediaId = work.key.mediaId.copy(value = "another-work")))) {
                fixture.controller.dispatch(MediaBrowserIntent.ResumeWork(other))
                runCurrent()
                assertEquals(MediaBrowserPage.DETAILS, fixture.controller.state.value.page)
                assertTrue(fixture.positionReads.isEmpty())
            }
            fixture.chapterToResume = "new"
            fixture.controller.dispatch(MediaBrowserIntent.ResumeWork(work.key))
            runCurrent()
            assertEquals(listOf(work.key), fixture.positionReads)
            assertEquals("new", fixture.openedChapter())
            assertEquals(reopenOperations, fixture.requests.map { it.operation })
            fixture.controller.dispatch(MediaBrowserIntent.Back)
            runCurrent()
            assertEquals(MediaBrowserPage.DETAILS, fixture.controller.state.value.page)
            assertNull(fixture.controller.state.value.backDestination())
            assertEquals(reopenOperations, fixture.requests.map { it.operation })
        } finally { fixture.controller.close() }
    }

    @Test
    fun retryingFailedPositionReadKeepsTheSameDetailsAndReturnDestination() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(work, MediaLibraryOpenTarget.Details)))
            runCurrent()
            fixture.failPositionRead = true
            fixture.controller.dispatch(MediaBrowserIntent.ResumeWork(work.key))
            runCurrent()
            val failed = fixture.controller.state.value
            assertEquals(MediaBrowserPage.DETAILS, failed.page)
            assertEquals(ResumePositionFailure(work.key, returnToOrigin = false), failed.resumePositionFailure)
            assertEquals(reopenOperations.take(2), fixture.requests.map { it.operation })

            fixture.failPositionRead = false
            fixture.chapterToResume = "new"
            fixture.controller.dispatch(MediaBrowserIntent.Retry)
            runCurrent()
            val reader = fixture.controller.state.value
            assertEquals("new", fixture.openedChapter())
            assertEquals(listOf(work.key, work.key), fixture.positionReads)
            assertEquals(reopenOperations, fixture.requests.map { it.operation })
            assertEquals(MediaBrowserPage.DETAILS, reader.backDestination()?.page)
            assertNull(reader.resumePositionFailure)
        } finally { fixture.controller.close() }
    }

    @Test
    fun backingOutOfDetailsDuringPositionReadDoesNotOpenContent() = runTest {
        val fixture = Fixture(this)
        val pendingPosition = CompletableDeferred<Unit>()
        try {
            fixture.controller.dispatch(MediaBrowserIntent.OpenItem(item))
            runCurrent()
            fixture.pendingPosition = pendingPosition
            fixture.controller.dispatch(MediaBrowserIntent.ResumeWork(work.key))
            runCurrent()
            assertTrue(fixture.controller.state.value.busy)
            fixture.controller.dispatch(MediaBrowserIntent.Back)
            pendingPosition.complete(Unit)
            runCurrent()
            assertEquals(MediaBrowserPage.CATALOG, fixture.controller.state.value.page)
            assertEquals(reopenOperations.take(2), fixture.requests.map { it.operation })
        } finally { fixture.controller.close() }
    }

    @Test
    fun savedReferenceFromAnotherSourceIsNotResolvedByThisInstallation() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(
                work.copy(key = work.key.copy(sourceId = "other.source")), MediaLibraryOpenTarget.Resume)))
            runCurrent()
            val state = fixture.controller.state.value
            assertTrue(state.savedReferenceUnavailable)
            assertFalse(state.busy)
            assertTrue(fixture.requests.isEmpty())
            assertTrue(fixture.positionReads.isEmpty())
        } finally { fixture.controller.close() }
    }

    @Test
    fun videoResumeFromHistoryAndDetailsOpensSavedEpisode() = runTest {
        for (kind in listOf(MediaKind.ANIME, MediaKind.FILM)) {
            val fixture = Fixture(this, kind = kind)
            try {
                fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(fixture.work, MediaLibraryOpenTarget.Resume)))
                runCurrent()
                assertEquals("old", fixture.openedChapter())
                fixture.controller.dispatch(MediaBrowserIntent.OpenSaved(MediaLibraryLaunch(fixture.work, MediaLibraryOpenTarget.Details)))
                runCurrent()
                fixture.chapterToResume = "new"
                fixture.controller.dispatch(MediaBrowserIntent.ResumeWork(fixture.work.key))
                runCurrent()
                assertEquals("new", fixture.openedChapter())
            } finally { fixture.controller.close() }
        }
    }

    private class Fixture(scope: TestScope, partialDetails: Boolean = false, partialChapters: Boolean = false,
        kind: MediaKind = MediaKind.NOVEL) {
        private val item = Companion.item.copy(id = Companion.item.id.copy(kind = kind))
        val work = Companion.work.copy(key = Companion.work.key.copy(mediaId = item.id))
        private val chapters = Companion.chapters.map { it.copy(itemId = item.id) }
        private val descriptor = Companion.descriptor.copy(kinds = setOf(kind))
        val requests = mutableListOf<PluginOperation>()
        val positionReads = mutableListOf<MediaLibraryWorkKey>()
        var failPositionRead = false
        var chapterToResume = "old"
        var pendingPosition: CompletableDeferred<Unit>? = null
        private val session = TestPluginSession(descriptor, verifiedPublisherId = work.key.publisherId,
            libraryReferencesEnabled = true) { request ->
            requests += request
            when (request.operation) {
                PluginOperationKind.DETAILS -> PluginResult(details = item, hasNextPage = partialDetails)
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = chapters, hasNextPage = partialChapters)
                PluginOperationKind.CONTENT -> PluginResult(content = MediaContent(text = checkNotNull(request.chapter).id))
                else -> error("Saved opens must not scan the catalog.")
            }
        }
        val controller = MediaBrowserController(session, kind, scope, StandardTestDispatcher(scope.testScheduler),
            loadSavedPosition = { key ->
                positionReads += key
                pendingPosition?.await()
                check(!failPositionRead) { "Position storage unavailable." }
                if (kind != MediaKind.NOVEL) MediaLibraryPosition(chapterToResume, videoPositionMs = 1200, updatedAtEpochMillis = 1)
                else MediaLibraryPosition(chapterToResume, textCharacter = 4, updatedAtEpochMillis = 1)
            }, installationKey = work.key.installationKey)

        fun openedChapter(): String? = controller.state.value.content?.text
    }

    private companion object {
        val item = MediaItem(MediaId("test.plugin", MediaKind.NOVEL, "work"), "Work", "https://media.example.com/work")
        val work = MediaLibraryWorkSnapshot(MediaLibraryWorkKey("test.source", item.id, "a".repeat(64)), item.title,
            reopenReference = MediaLibraryReopenReference.parse(item.url))
        val chapters = listOf(MediaChapter(item.id, "old", "Old", "https://media.example.com/old"),
            MediaChapter(item.id, "new", "New", "https://media.example.com/new"))
        val descriptor = PluginDescriptor(item.id.pluginId, "Test", "1.0.0", 1, setOf(MediaKind.NOVEL), listOf("en"),
            protocol = ProtocolRequirement(optionalCapabilities = setOf(HOST_MEDIA_LIBRARY_CAPABILITY)))
        val reopenOperations = listOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS, PluginOperationKind.CONTENT)
    }
}
