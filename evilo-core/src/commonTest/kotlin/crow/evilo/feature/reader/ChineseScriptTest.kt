package crow.evilo.feature.reader

import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ChineseScriptTest {
    @Test
    fun contextualFormsAndSupplementaryCharactersPreserveCharacterAnchors() {
        val source = "皇后的头发、干净的钟表、发展和复制。\r\n漫画 𠮷 📖 mixed"
        val traditional = "皇后的頭髮、乾淨的鐘表、發展和複製。\r\n漫畫 𠮷 📖 mixed"
        assertSame(source, ChineseScript.ORIGINAL.display(source))
        // OpenCC matches 的钟 before 钟表, but the standalone compound uses 錶.
        assertEquals("鐘錶", ChineseScript.TRADITIONAL.display("钟表"))
        assertEquals(traditional, ChineseScript.TRADITIONAL.display(source))
        assertEquals(source, ChineseScript.SIMPLIFIED.display(traditional))
        assertEquals(readerTextBlocks(source.repeat(200)), readerTextBlocks(traditional.repeat(200)))
    }

    @Test
    fun chapterChunksKeepPhrasesAcrossBoundariesAndDoNotSplitSurrogatePairs() = runTest {
        val source = "a".repeat(8191) + "钟表" + "b".repeat(8191) + "📚\n头发和出发"
        val converted = ChineseScript.TRADITIONAL.displayChapterText(source)
        assertEquals(ChineseScript.TRADITIONAL.display(source), converted)
        assertEquals("鐘錶", converted.substring(8191, 8193))
        assertEquals(source.length, converted.length)
        assertEquals(source, ChineseScript.SIMPLIFIED.displayChapterText(converted))
    }

    @Test
    fun scriptIsAnAppPreferenceAndNotAReaderOrPluginOverride() = runTest {
        val storage = MemoryDataStore(EviloPreferences())
        val store = AppearanceSettingsStore(EviloPreferencesRepository(storage), backgroundScope)
        try {
            store.initialize()
            assertEquals(ChineseScript.ORIGINAL, store.state.value.settings.chineseScript)
            store.dispatch(AppearanceSettingsIntent.SelectChineseScript(ChineseScript.TRADITIONAL))
            runCurrent()
            val decoded = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(storage.data.first()))
            assertEquals(ChineseScript.TRADITIONAL, decoded.chineseScript)
            assertEquals(ReaderSettings(), decoded.readerSettings)
            assertEquals(emptyMap(), decoded.pluginValues)
        } finally { store.close() }
    }
}
