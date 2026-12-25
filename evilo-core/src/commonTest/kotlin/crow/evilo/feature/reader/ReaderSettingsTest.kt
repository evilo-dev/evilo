@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.model.MediaContent
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.model.Page
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderSettingsTest {
    @Test
    fun textBlocksKeepAllWhitespaceAndSurrogatePairsWithBoundedLayoutInput() {
        val text = "paragraph\n\n" + "a".repeat(2036) + "😀" + "b".repeat(8000) + "\nend\n"
        val blocks = readerTextBlocks(text)
        assertEquals(text, blocks.joinToString("") { text.substring(it.start, it.endExclusive) })
        assertTrue(blocks.all { it.endExclusive - it.start <= 2048 })
        assertTrue(blocks.zipWithNext().all { (first, second) -> first.endExclusive == second.start })
        assertTrue(blocks.dropLast(1).none { text[it.endExclusive - 1].isHighSurrogate() })
        assertTrue(readerTextBlocks("").isEmpty())
    }

    @Test
    fun rtlAndPagedLayoutChangeViewportMovementWithoutReorderingMixedContent() {
        val text = "x".repeat(5000)
        val state = MediaBrowserState(MediaKind.MANGA, content = MediaContent(text = text,
            streams = listOf(MediaStream("External", "https://media.example/video")),
            images = listOf(Page(0, "https://media.example/0"), Page(1, "https://media.example/1"))),
            readerTextBlocks = readerTextBlocks(text))
        val expected = listOf(ReaderUnitPosition(ReaderUnitKind.TEXT, 0), ReaderUnitPosition(ReaderUnitKind.TEXT, 1),
            ReaderUnitPosition(ReaderUnitKind.TEXT, 2), ReaderUnitPosition(ReaderUnitKind.STREAM, 0),
            ReaderUnitPosition(ReaderUnitKind.IMAGE, 0), ReaderUnitPosition(ReaderUnitKind.IMAGE, 1))
        for (layout in ReaderLayout.entries) for (direction in ReaderDirection.entries) {
            val settings = ReaderSettings(layout = layout, direction = direction)
            assertEquals(direction != ReaderDirection.VERTICAL, readerUsesHorizontalAxis(settings))
            assertEquals(direction == ReaderDirection.RIGHT_TO_LEFT, readerReverseLayout(settings))
            assertEquals(expected, (0 until readerUnitCount(state)).map { readerUnitPosition(state, it) })
        }
        assertNull(readerUnitPosition(state, -1))
        assertNull(readerUnitPosition(state, 6))
    }

    @Test
    fun settingsPublishOnlyAfterCommitAndRestoreOnTheNextStore() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = object : ReaderSettingsRepository {
            override val readerSettings = MutableStateFlow(ReaderSettings())
            override suspend fun setReaderSettings(settings: ReaderSettings) { gate.await(); readerSettings.value = settings }
        }
        val store = ReaderSettingsStore(repository, this)
        try {
            store.initialize()
            store.dispatch(ReaderSettingsIntent.Direction(ReaderDirection.RIGHT_TO_LEFT))
            runCurrent()
            assertTrue(store.state.value.saving)
            assertEquals(ReaderDirection.VERTICAL, store.state.value.settings.direction)
            gate.complete(Unit)
            runCurrent()
            assertEquals(ReaderDirection.RIGHT_TO_LEFT, store.state.value.settings.direction)
            assertFalse(store.state.value.saving)
            val restored = ReaderSettingsStore(repository, this)
            try { restored.initialize(); assertEquals(store.state.value.settings, restored.state.value.settings) }
            finally { restored.close() }
        } finally { gate.complete(Unit); store.close() }
    }

    @Test
    fun failedWritesKeepPreviousSettingsAndExactErrorUntilExplicitReload() = runTest {
        val repository = object : ReaderSettingsRepository {
            override val readerSettings = MutableStateFlow(ReaderSettings())
            override suspend fun setReaderSettings(settings: ReaderSettings) { error("Reader preference write failed.") }
        }
        val store = ReaderSettingsStore(repository, this)
        try {
            store.initialize()
            store.dispatch(ReaderSettingsIntent.Layout(ReaderLayout.PAGED))
            runCurrent()
            assertEquals(ReaderLayout.CONTINUOUS, store.state.value.settings.layout)
            assertTrue(store.state.value.storageError)
            assertEquals("Reader preference write failed.", store.state.value.error)
            assertFalse(store.state.value.saving)
            store.dispatch(ReaderSettingsIntent.Reload)
            runCurrent()
            assertFalse(store.state.value.storageError)
            assertNull(store.state.value.error)
        } finally { store.close() }
    }

    @Test
    fun resetDefaultsRestoresInitialReaderSettingsAndPersists() = runTest {
        val initial = ReaderSettings(
            layout = ReaderLayout.PAGED,
            direction = ReaderDirection.RIGHT_TO_LEFT,
            background = ReaderBackground.DARK,
            textSizeSp = 26,
            brightnessPercent = 40,
            ttsSpeechRatePercent = 150,
        )
        val repository = object : ReaderSettingsRepository {
            override val readerSettings = MutableStateFlow(initial)
            override suspend fun setReaderSettings(settings: ReaderSettings) { readerSettings.value = settings }
        }
        val store = ReaderSettingsStore(repository, this)
        try {
            store.initialize()
            assertEquals(initial, store.state.value.settings)
            store.dispatch(ReaderSettingsIntent.ResetDefaults)
            runCurrent()
            assertEquals(ReaderSettings(), store.state.value.settings)
            assertEquals(ReaderSettings(), repository.readerSettings.value)
            assertEquals(1L, store.state.value.resetSuccessCount)
            assertFalse(store.state.value.storageError)
            assertFalse(store.state.value.saving)
        } finally { store.close() }
    }

    @Test
    fun failedRestoreDoesNotWriteDefaultsAndCloseClearsUnstartedSaving() = runTest {
        var writes = 0
        val repository = object : ReaderSettingsRepository {
            override val readerSettings = flow<ReaderSettings> { error("Reader preference read failed.") }
            override suspend fun setReaderSettings(settings: ReaderSettings) { writes++ }
        }
        val store = ReaderSettingsStore(repository, this)
        store.initialize()
        store.dispatch(ReaderSettingsIntent.TextSize(24))
        runCurrent()
        assertEquals(0, writes)
        assertEquals("Reader preference read failed.", store.state.value.error)
        store.close()
        val writable = object : ReaderSettingsRepository {
            override val readerSettings = MutableStateFlow(ReaderSettings())
            override suspend fun setReaderSettings(settings: ReaderSettings) { writes++ }
        }
        val closing = ReaderSettingsStore(writable, this)
        closing.initialize()
        closing.dispatch(ReaderSettingsIntent.TextSize(24))
        closing.close()
        assertFalse(closing.state.value.saving)
        assertEquals(0, writes)
    }

    @Test
    fun resetAcknowledgementsAdvanceOnlyAfterSuccessfulResetCommitsAndAreNotPersisted() = runTest {
        val gate = CompletableDeferred<Unit>()
        var fail = false
        val repository = object : ReaderSettingsRepository {
            override val readerSettings = MutableStateFlow(ReaderSettings(layout = ReaderLayout.PAGED))
            override suspend fun setReaderSettings(settings: ReaderSettings) {
                gate.await()
                if (fail) error("Reset acknowledgement fixture failed.")
                readerSettings.value = settings
            }
        }
        val store = ReaderSettingsStore(repository, this)
        try {
            store.initialize()
            store.dispatch(ReaderSettingsIntent.ResetDefaults)
            runCurrent()
            assertTrue(store.state.value.saving)
            assertEquals(0L, store.state.value.resetSuccessCount)
            gate.complete(Unit)
            runCurrent()
            assertEquals(1L, store.state.value.resetSuccessCount)
            store.dispatch(ReaderSettingsIntent.Layout(ReaderLayout.PAGED))
            runCurrent()
            assertEquals(1L, store.state.value.resetSuccessCount)
            fail = true
            store.dispatch(ReaderSettingsIntent.ResetDefaults)
            runCurrent()
            assertEquals(1L, store.state.value.resetSuccessCount)
            assertEquals(ReaderLayout.PAGED, store.state.value.settings.layout)
            assertTrue(store.state.value.storageError)
            fail = false
            store.dispatch(ReaderSettingsIntent.Reload)
            runCurrent()
            store.dispatch(ReaderSettingsIntent.ResetDefaults)
            runCurrent()
            assertEquals(2L, store.state.value.resetSuccessCount)
            val reopened = ReaderSettingsStore(repository, this)
            try {
                reopened.initialize()
                assertEquals(ReaderSettings(), reopened.state.value.settings)
                assertEquals(0L, reopened.state.value.resetSuccessCount)
            } finally { reopened.close() }
        } finally { gate.complete(Unit); store.close() }
    }

    @Test
    fun persistedTextAppearanceIsClampedWithoutChangingDirectionOrLayout() {
        val settings = ReaderSettings(layout = ReaderLayout.PAGED, direction = ReaderDirection.RIGHT_TO_LEFT,
            textSizeSp = 99, textLineHeightPercent = 0, textMarginDp = -1).normalized()
        assertEquals(32, settings.textSizeSp)
        assertEquals(120, settings.textLineHeightPercent)
        assertEquals(8, settings.textMarginDp)
        assertEquals(ReaderLayout.PAGED, settings.layout)
        assertEquals(ReaderDirection.RIGHT_TO_LEFT, settings.direction)
    }
}
