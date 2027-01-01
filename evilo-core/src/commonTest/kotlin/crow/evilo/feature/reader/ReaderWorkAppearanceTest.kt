@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.datastore.core.CorruptionException
import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.CURRENT_BACKUP_SCHEMA_VERSION
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

class ReaderWorkAppearanceTest {
    private val work = ReaderWorkKey("source", "plugin", "MANGA:work")
    private val global = ReaderSettings(background = ReaderBackground.LIGHT, textLineHeightPercent = 145, pageGapDp = 4,
        textSizeSp = 25, textMarginDp = 31, paragraphSpacingDp = 12, brightnessPercent = 63)
    private val local = ReaderWorkOverride(work, ReaderLayout.PAGED, ReaderDirection.RIGHT_TO_LEFT, ReaderFit.PAGE,
        ReaderBackground.DARK, 180, 24)

    @Test
    fun appendedFieldsRoundTripAndChangeOnlyTheirExplicitWork() {
        val original = EviloPreferences(readerSettings = global, readerWorkOverrides = listOf(local))
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(original))
        assertEquals(original, restored)
        val state = ReaderSettingsState(restored.readerSettings, workOverrides = restored.readerWorkOverrides)
        assertEquals(global.copy(layout = ReaderLayout.PAGED, direction = ReaderDirection.RIGHT_TO_LEFT, fit = ReaderFit.PAGE,
            background = ReaderBackground.DARK, textLineHeightPercent = 180, pageGapDp = 24), state.forWork(work))
        assertEquals(global, state.forWork(work.copy(sourceId = "another")))
        assertEquals(global, state.forWork(work.copy(mediaId = "NOVEL:work")))
        val minimum = local.copy(background = ReaderBackground.THEME, textLineHeightPercent = 120, pageGapDp = 0)
        assertEquals(minimum, EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(EviloPreferences(readerWorkOverrides = listOf(minimum)))).readerWorkOverrides.single())
        assertEquals(0, minimum.applyTo(global).pageGapDp, "Explicit zero spacing must not be omitted.")
    }

    @Test
    fun actualOldProtobufFieldsKeepModeAndFitAndInheritNewGlobalAppearance() {
        val legacy = LegacyPreferences(listOf(LegacyOverride(work, ReaderLayout.PAGED, ReaderDirection.RIGHT_TO_LEFT, ReaderFit.PAGE)))
        val bytes = ProtoBuf { encodeDefaults = true }.encodeToByteArray(LegacyPreferences.serializer(), legacy)
        val restored = EviloPreferencesCodec.decode(bytes).readerWorkOverrides.single()
        assertNull(restored.background)
        assertNull(restored.textLineHeightPercent)
        assertNull(restored.pageGapDp)
        assertEquals(global.copy(layout = ReaderLayout.PAGED, direction = ReaderDirection.RIGHT_TO_LEFT, fit = ReaderFit.PAGE), restored.applyTo(global))
        assertEquals(restored, EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(EviloPreferences(readerWorkOverrides = listOf(restored)))).readerWorkOverrides.single())
    }

    @Test
    fun workSaveCommitsAppearanceWithoutTouchingGlobalsAndClearRestoresInheritance() = runTest {
        val data = MemoryDataStore(EviloPreferences(readerSettings = global))
        val repository = EviloPreferencesRepository(data)
        val store = ReaderSettingsStore(repository, backgroundScope)
        try {
            store.initialize()
            store.setWorkSettings(work, local.applyTo(global))
            runCurrent()
            assertEquals(listOf(local), repository.readerWorkOverrides.first())
            assertEquals(local.applyTo(global), store.state.value.forWork(work))
            assertEquals(global, repository.readerSettings.first())
            store.clearWorkSettings(work)
            runCurrent()
            assertTrue(repository.readerWorkOverrides.first().isEmpty())
            assertEquals(global, store.state.value.forWork(work))
        } finally { store.close() }
    }

    @Test
    fun invalidNewAppearanceFieldsAreRejectedBeforePreferenceOrBackupWrites() = runTest {
        val data = MemoryDataStore(EviloPreferences(readerSettings = global))
        val repository = EviloPreferencesRepository(data)
        for (invalid in listOf(local.copy(textLineHeightPercent = 119), local.copy(textLineHeightPercent = 201),
            local.copy(pageGapDp = -1), local.copy(pageGapDp = 33))) {
            assertFailsWith<IllegalArgumentException> { repository.setReaderWorkOverride(invalid) }
            val badPreferences = EviloPreferences(readerWorkOverrides = listOf(invalid))
            assertFailsWith<IllegalArgumentException> { EviloPreferencesCodec.encode(badPreferences) }
            assertFailsWith<CorruptionException> { EviloPreferencesCodec.decode(ProtoBuf.encodeToByteArray(EviloPreferences.serializer(), badPreferences)) }
            assertTrue(repository.readerWorkOverrides.first().isEmpty())
        }
    }

    @Test
    fun backupMergeReplaceAndOldSchemaKeepWorkAppearanceCompatibleAndIdempotent() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            source.preferences.setReaderSettings(global)
            source.preferences.setReaderWorkOverride(local)
            val json = source.service.exportJson()
            assertEquals(10, CURRENT_BACKUP_SCHEMA_VERSION)
            val unrelated = local.copy(work = work.copy(sourceId = "unrelated"), background = ReaderBackground.THEME)
            target.preferences.setReaderWorkOverride(unrelated)
            target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(listOf(local, unrelated), target.preferences.readerWorkOverrides.first())
            target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(listOf(local, unrelated), target.preferences.readerWorkOverrides.first())
            target.service.importJson(json, BackupRestoreMode.REPLACE)
            assertEquals(listOf(local), target.preferences.readerWorkOverrides.first())
            assertEquals(local.applyTo(global), target.settings.state.value.forWork(work))
            val document = Json.parseToJsonElement(json).jsonObject
            val entry = document["readerWorkOverrides"]!!.jsonArray.single().jsonObject
            val oldEntry = JsonObject(entry - setOf("background", "textLineHeightPercent", "pageGapDp"))
            val old = JsonObject(document + ("schemaVersion" to JsonPrimitive(6)) + ("readerWorkOverrides" to JsonArray(listOf(oldEntry)))).toString()
            target.service.importJson(old, BackupRestoreMode.REPLACE)
            val historical = target.preferences.readerWorkOverrides.first().single()
            assertEquals(local.copy(background = null, textLineHeightPercent = null, pageGapDp = null), historical)
            assertEquals(global.copy(layout = local.layout!!, direction = local.direction!!, fit = local.fit!!), target.settings.state.value.forWork(work))
            val invalid = JsonObject(document + ("readerWorkOverrides" to JsonArray(listOf(JsonObject(entry + ("pageGapDp" to JsonPrimitive(99))))))).toString()
            val failure = assertFailsWith<IllegalArgumentException> { target.service.prepareImport(invalid) }
            assertTrue(failure.message!!.contains("appearance"))
            assertEquals(listOf(historical), target.preferences.readerWorkOverrides.first())
        } finally { source.close(); target.close() }
    }

    @Serializable
    private data class LegacyOverride(@ProtoNumber(1) val work: ReaderWorkKey,
        @EncodeDefault(EncodeDefault.Mode.NEVER) @ProtoNumber(2) val layout: ReaderLayout? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) @ProtoNumber(3) val direction: ReaderDirection? = null,
        @EncodeDefault(EncodeDefault.Mode.NEVER) @ProtoNumber(4) val fit: ReaderFit? = null)
    @Serializable
    private data class LegacyPreferences(@ProtoNumber(26) val overrides: List<LegacyOverride>)

    private class Runtime(scope: TestScope) {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val settings = ReaderSettingsStore(preferences, scope.backgroundScope)
        private val histories = SearchHistoryStore(preferences, scope.backgroundScope)
        val service = MediaLibraryBackupService(MemoryMediaLibraryStore(), preferences, settings, histories)
        suspend fun close() { settings.close(); histories.close() }
    }
}
