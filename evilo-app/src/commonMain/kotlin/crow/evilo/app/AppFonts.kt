package crow.evilo.app

import androidx.compose.ui.text.font.FontFamily
import coil3.PlatformContext
import crow.evilo.font.EviloFont
import crow.evilo.font.FontCatalog
import crow.evilo.font.FontFiles
import crow.evilo.font.FontLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path
import okio.ByteString.Companion.toByteString

internal class AppFont(val family: FontFamily, val close: () -> Unit = {})

internal expect suspend fun createDownloadedFont(context: PlatformContext, font: EviloFont, bytes: ByteArray): AppFont

internal class AppFontLoader(private val context: PlatformContext) : FontLoader {
    private val families = MutableStateFlow<Map<String, AppFont>>(emptyMap())
    private val preparation = kotlinx.coroutines.sync.Mutex()
    private val active = MutableStateFlow<Map<String, String>>(emptyMap())
    private fun key(font: EviloFont) = "${font.id}:${font.sha256}:${font.weight}"
    override suspend fun prepare(font: EviloFont, bytes: ByteArray) = preparation.withLock {
        check(bytes.toByteString().sha256().hex() == font.sha256) { "Font checksum mismatch." }
        val revision = key(font)
        if (families.value[revision] == null) {
            // Retain all acquired revisions until environment disposal; Compose may still draw an old family.
            withContext(kotlinx.coroutines.NonCancellable) {
                val family = createDownloadedFont(context, font, bytes)
                families.update { it + (revision to family) }
            }
        }
    }
    override fun activate(font: EviloFont) {
        if (!font.isSystem) {
            check(families.value[key(font)] != null) { "Font revision has not been prepared." }
            active.update { it + (font.id to key(font)) }
        }
    }
    fun family(id: String): FontFamily = active.value[id]?.let { families.value[it]?.family } ?: FontFamily.Default
    fun family(font: EviloFont): FontFamily = families.value[key(font)]?.family ?: FontFamily.Default
    suspend fun close() = preparation.withLock {
        val owned = families.value.values.toList()
        families.value = emptyMap()
        active.value = emptyMap()
        crow.evilo.architecture.closeResources(*owned.map { font -> suspend { font.close() } }.toTypedArray())
    }
}

internal expect fun platformFontFileSystem(): FileSystem?

internal class FileSystemFontFiles(
    private val directory: Path,
    private val fileSystem: FileSystem = requireNotNull(platformFontFileSystem()) { "Filesystem font storage is unavailable on this platform." },
) : FontFiles {
    override suspend fun read(font: EviloFont): ByteArray? = withContext(Dispatchers.Default) {
        val revision = path(font)
        val legacy = directory / "${font.id}.ttf"
        val path = if (fileSystem.exists(revision)) revision else legacy
        if (!fileSystem.exists(path)) return@withContext null
        check(fileSystem.metadata(path).size == font.size) { "Stored font size does not match the catalog." }
        fileSystem.read(path) {
            val buffer = okio.Buffer()
            while (buffer.size <= FontCatalog.MAX_FONT_BYTES) {
                if (read(buffer, minOf(8192L, FontCatalog.MAX_FONT_BYTES + 1L - buffer.size)) == -1L) break
            }
            check(buffer.size == font.size) { "Stored font size does not match the catalog." }
            buffer.readByteArray()
        }
    }
    override suspend fun write(font: EviloFont, bytes: ByteArray) = withContext(Dispatchers.Default) {
        check(bytes.size <= FontCatalog.MAX_FONT_BYTES && bytes.size.toLong() == font.size) { "Invalid font file size." }
        fileSystem.createDirectories(directory)
        val target = path(font)
        val part = directory / "${font.id}.part"
        try {
            fileSystem.write(part) { write(bytes) }
            fileSystem.atomicMove(part, target)
        } finally {
            fileSystem.delete(part, mustExist = false)
        }
    }
    private fun path(font: EviloFont): Path {
        require(FontCatalog.validStoredFont(font)) { "Invalid font revision." }
        return directory / "${font.id}-${font.sha256}.ttf"
    }
}

internal class PreviewFontFiles : FontFiles {
    override suspend fun read(font: EviloFont): ByteArray? = null
    override suspend fun write(font: EviloFont, bytes: ByteArray) { error("Font downloads are unavailable in previews.") }
}
