@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.library

import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.font.BackupFontRestoreOutcome
import crow.evilo.font.EviloFont
import crow.evilo.font.FontCatalog
import crow.evilo.font.FontFiles
import crow.evilo.font.FontLoader
import crow.evilo.font.FontSettingsStore
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okio.ByteString.Companion.toByteString

class BackupFontSelectionTest {
    private val fontBytes = ByteArray(64).apply { this[1] = 1 }
    private val updatedBytes = fontBytes.copyOf().apply { this[10] = 7 }

    private fun testCatalog(): FontCatalog.Snapshot {
        val digest = fontBytes.toByteString().sha256().hex()
        val manifest = """
            {
              "schemaVersion": 2,
              "mirrors": ["https://gitee.com/natsuki486/fonts/releases/download/{tag}/{file}"],
              "fonts": [
                {
                  "id": "test-font",
                  "files": [ { "fileName": "Test.ttf", "tag": "v1.0.0" } ],
                  "i18n": { "en": { "name": "Test", "author": "Author", "desc": "Fixture font" } }
                }
              ]
            }
        """.trimIndent()
        val lock = """
            {
              "schemaVersion": 2,
              "files": { "test-font/Test.ttf": { "size": ${fontBytes.size}, "sha256": "$digest", "weight": 400 } }
            }
        """.trimIndent()
        return FontCatalog.parseManifest(manifest, lock)!!
    }

    private fun Runtime.font() = testCatalog().fonts.first { it.id == "test-font" }

    private fun updatedFont(base: EviloFont): EviloFont = base.copy(
        files = base.files.map { it.copy(sha256 = updatedBytes.toByteString().sha256().hex(), weight = 500) },
    )

    @Test
    fun exportCarriesFontSelectionAndImportRestoresSameVerifiedRevision() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            val font = source.font()
            source.preferences.selectFont(font.id, FontCatalog.encodeStoredFont(font))
            val json = source.service.exportJson()
            val document = Json.parseToJsonElement(json).jsonObject
            assertEquals(CURRENT_BACKUP_SCHEMA_VERSION, document["schemaVersion"]!!.jsonPrimitiveInt())
            val selection = assertNotNull(document["fontSelection"]).jsonObject
            assertEquals(font.id, selection["id"]!!.jsonPrimitiveString())
            assertEquals(FontCatalog.encodeStoredFont(font), selection["metadata"]!!.jsonPrimitiveString())

            target.files.values[font.sha256] = fontBytes.copyOf()
            target.preferences.recordDownloadedFont(font.id, font.sha256, FontCatalog.encodeStoredFont(font))
            target.fonts.initialize()
            assertTrue(font.id in target.fonts.state.value.readyIds)
            assertEquals(FontCatalog.SYSTEM_ID, target.fonts.state.value.selectedId)
            assertEquals(FontCatalog.SYSTEM_ID, target.preferences.currentSettings().selectedFontId)

            val summary = target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(BackupFontRestoreOutcome.RESTORED, summary.fontRestore)
            assertEquals(font.id, target.preferences.currentSettings().selectedFontId)
            assertEquals(FontCatalog.encodeStoredFont(font), target.preferences.currentFontPreferences().selectedFontMetadata)
            assertEquals(font.id, target.fonts.state.value.selectedId)
            assertEquals(font, target.fonts.state.value.selectedFont)
            assertTrue(font.id in target.loader.activations)

            val repeated = target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(BackupFontRestoreOutcome.RESTORED, repeated.fontRestore)
            assertEquals(font.id, target.fonts.state.value.selectedId)
            assertEquals(FontCatalog.encodeStoredFont(font), target.preferences.currentFontPreferences().selectedFontMetadata)

            source.preferences.selectFont(FontCatalog.SYSTEM_ID, "")
            val systemJson = source.service.exportJson()
            val replaced = target.service.importJson(systemJson, BackupRestoreMode.REPLACE)
            assertEquals(BackupFontRestoreOutcome.RESTORED, replaced.fontRestore)
            assertEquals(FontCatalog.SYSTEM_ID, target.preferences.currentSettings().selectedFontId)
            assertEquals("", target.preferences.currentFontPreferences().selectedFontMetadata)
            assertEquals(FontCatalog.SYSTEM_ID, target.fonts.state.value.selectedId)
        } finally {
            source.close()
            target.close()
        }
    }

    @Test
    fun restoreKeepsCurrentFontWhenTargetIsMissingOrHasAnotherRevision() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            val font = source.font()
            source.preferences.selectFont(font.id, FontCatalog.encodeStoredFont(font))
            val json = source.service.exportJson()
            target.fonts.initialize()
            assertEquals(FontCatalog.SYSTEM_ID, target.fonts.state.value.selectedId)

            val missing = target.service.importJson(json, BackupRestoreMode.REPLACE)
            assertEquals(BackupFontRestoreOutcome.NOT_INSTALLED, missing.fontRestore)
            assertEquals(FontCatalog.SYSTEM_ID, target.fonts.state.value.selectedId)
            assertEquals(FontCatalog.SYSTEM_ID, target.preferences.currentSettings().selectedFontId)
            assertEquals("", target.preferences.currentFontPreferences().selectedFontMetadata)
            assertTrue(target.files.values.isEmpty())

            val updated = updatedFont(font)
            target.files.values[updated.sha256] = updatedBytes.copyOf()
            target.preferences.recordDownloadedFont(font.id, updated.sha256, FontCatalog.encodeStoredFont(updated))
            target.preferences.selectFont(font.id, FontCatalog.encodeStoredFont(updated))
            target.fonts.initialize()
            assertEquals(updated, target.fonts.state.value.selectedFont)
            assertEquals(font.id, target.fonts.state.value.selectedId)

            val mismatch = target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(BackupFontRestoreOutcome.VERSION_MISMATCH, mismatch.fontRestore)
            assertEquals(font.id, target.preferences.currentSettings().selectedFontId)
            assertEquals(FontCatalog.encodeStoredFont(updated), target.preferences.currentFontPreferences().selectedFontMetadata)
            assertEquals(updated, target.fonts.state.value.selectedFont)
            assertEquals(updated.sha256, target.files.values.keys.single())
            assertTrue(target.fonts.state.value.errors.isEmpty())
        } finally {
            source.close()
            target.close()
        }
    }

    @Test
    fun oldBackupsWithoutFontSelectionKeepCurrentFontInBothModes() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            val document = Json.parseToJsonElement(source.service.exportJson()).jsonObject
            val oldJson = JsonObject(document - "fontSelection" + ("schemaVersion" to JsonPrimitive(3))).toString()
            val preview = target.service.prepareImport(oldJson)
            assertNull(preview.fontSelection)

            val font = target.font()
            target.files.values[font.sha256] = fontBytes.copyOf()
            target.preferences.recordDownloadedFont(font.id, font.sha256, FontCatalog.encodeStoredFont(font))
            target.preferences.selectFont(font.id, FontCatalog.encodeStoredFont(font))
            target.fonts.initialize()
            assertEquals(font.id, target.fonts.state.value.selectedId)

            val merged = target.service.restore(preview, BackupRestoreMode.MERGE)
            assertNull(merged.fontRestore)
            assertEquals(font.id, target.fonts.state.value.selectedId)
            assertEquals(FontCatalog.encodeStoredFont(font), target.preferences.currentFontPreferences().selectedFontMetadata)

            val replaced = target.service.restore(preview, BackupRestoreMode.REPLACE)
            assertNull(replaced.fontRestore)
            assertEquals(font.id, target.fonts.state.value.selectedId)
            assertEquals(FontCatalog.encodeStoredFont(font), target.preferences.currentFontPreferences().selectedFontMetadata)
        } finally {
            source.close()
            target.close()
        }
    }

    @Test
    fun invalidFontSelectionIsRejectedWithReadableErrors() = runTest {
        val source = Runtime(this)
        try {
            val document = Json.parseToJsonElement(source.service.exportJson()).jsonObject
            fun reject(selection: JsonElement): IllegalArgumentException = assertFailsWith {
                source.service.prepareImport(JsonObject(document + ("fontSelection" to selection)).toString())
            }

            val invalidId = reject(JsonObject(mapOf(
                "id" to JsonPrimitive("Bad ID!"), "metadata" to JsonPrimitive(""))))
            assertTrue(invalidId.message!!.contains("Invalid font selection ID"), invalidId.message)

            val systemMetadata = reject(JsonObject(mapOf(
                "id" to JsonPrimitive(FontCatalog.SYSTEM_ID), "metadata" to JsonPrimitive("{}"))))
            assertTrue(systemMetadata.message!!.contains("System font selection", ignoreCase = true), systemMetadata.message)

            val missingMetadata = reject(JsonObject(mapOf("id" to JsonPrimitive("test-font"))))
            assertTrue(missingMetadata.message!!.contains("missing verification metadata", ignoreCase = true), missingMetadata.message)

            val invalidMetadata = reject(JsonObject(mapOf(
                "id" to JsonPrimitive("test-font"), "metadata" to JsonPrimitive("{oops"))))
            assertTrue(invalidMetadata.message!!.contains("Invalid downloaded font selection metadata", ignoreCase = true),
                invalidMetadata.message)

            val font = testCatalog().fonts.first { it.id == "test-font" }
            val mismatched = reject(JsonObject(mapOf(
                "id" to JsonPrimitive("test-font"),
                "metadata" to JsonPrimitive(FontCatalog.encodeStoredFont(font.copy(id = "other-font"))))))
            assertTrue(mismatched.message!!.contains("does not match", ignoreCase = true), mismatched.message)

            val invalidStoredFont = reject(JsonObject(mapOf(
                "id" to JsonPrimitive("test-font"),
                "metadata" to JsonPrimitive(FontCatalog.encodeStoredFont(font.copy(
                    files = font.files.map { it.copy(sha256 = "not-a-digest") }))))))
            assertTrue(invalidStoredFont.message!!.contains("Invalid downloaded font selection metadata", ignoreCase = true),
                invalidStoredFont.message)
        } finally {
            source.close()
        }
    }

    private inner class Runtime(scope: TestScope) {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val library = MemoryMediaLibraryStore()
        val readerSettings = ReaderSettingsStore(preferences, scope)
        val searchHistory = SearchHistoryStore(preferences, scope)
        val files = TestFiles()
        val loader = RecordingLoader()
        private val http = scope.transport()
        val fonts = FontSettingsStore(preferences, files, loader, http, scope.backgroundScope, testCatalog())
        val service = MediaLibraryBackupService(library, preferences, readerSettings, searchHistory,
            fontRestorer = fonts)

        suspend fun close() {
            fonts.close()
            readerSettings.close()
            searchHistory.close()
            http.close()
        }
    }

    private class RecordingLoader : FontLoader {
        val activations = mutableListOf<String>()
        override suspend fun prepare(font: EviloFont, bytes: ByteArray) = Unit
        override fun activate(font: EviloFont) { activations += font.id }
    }

    private class TestFiles : FontFiles {
        val values = mutableMapOf<String, ByteArray>()
        override suspend fun read(font: EviloFont): ByteArray? = values[font.sha256]
        override suspend fun write(font: EviloFont, bytes: ByteArray) { values[font.sha256] = bytes }
    }

    private fun JsonElement.jsonPrimitiveString(): String = (this as JsonPrimitive).content
    private fun JsonElement.jsonPrimitiveInt(): Int = (this as JsonPrimitive).content.toInt()
}

private fun TestScope.transport(): BoundedHttpTransport {
    val engine = MockEngine { error("No network expected") }
    engine.config.dispatcher = backgroundScope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher
        ?: error("Test scope has no dispatcher")
    return BoundedHttpTransport(HttpClient(engine), requestTimeoutMillis = 0)
}
