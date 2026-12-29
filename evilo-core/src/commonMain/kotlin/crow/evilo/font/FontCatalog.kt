package crow.evilo.font

import crow.evilo.network.ktor.PluginUrlPolicy
import io.ktor.http.Url
import crow.evilo.plugin.subscription.crypto.Ed25519
import okio.Buffer
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlin.math.abs

/** One downloadable font file. A font may publish several weights and mirror URLs. */
@Serializable
data class EviloFontFile(
    val fileName: String,
    /** Expanded mirror URLs in configured order. */
    val urls: List<String>,
    val size: Long,
    val sha256: String,
    val weight: Int = 400,
)

/** Display metadata resolved from the manifest's per-locale entries. */
@Serializable
data class FontText(
    val name: String,
    val author: String = "",
    val description: String = "",
)

/**
 * Host-owned font assets, separate from plugin network permissions.
 *
 * The manifest can publish several weights, but the current theme applies one family with
 * one weight; [primaryFile] is the published file nearest 400. Additional weights stay
 * unused until the reader/theme gains per-weight families.
 */
@Serializable
data class EviloFont(
    val id: String,
    val name: String,
    val author: String = "",
    val description: String = "",
    val files: List<EviloFontFile> = emptyList(),
    val i18n: Map<String, FontText> = emptyMap(),
) {
    val isSystem: Boolean get() = id == FontCatalog.SYSTEM_ID
    val primaryFile: EviloFontFile? get() = files.minByOrNull { abs(it.weight - 400) }
    val fileName: String? get() = primaryFile?.fileName
    val size: Long get() = primaryFile?.size ?: 0
    val weight: Int get() = primaryFile?.weight ?: 400
    val sha256: String get() = primaryFile?.sha256.orEmpty()
    val downloadUrls: List<String> get() = primaryFile?.urls.orEmpty()

    /** First matching locale, then the same language, then any published entry. */
    fun text(tags: List<String>): FontText {
        for (tag in tags) {
            i18n.entries.firstOrNull { it.key.equals(tag, ignoreCase = true) }?.let { return it.value }
        }
        for (tag in tags) {
            val language = tag.substringBefore('-')
            i18n.entries.firstOrNull { it.key.substringBefore('-').equals(language, ignoreCase = true) }
                ?.let { return it.value }
        }
        return listOf("zh-Hans", "zh-Hant", "en").firstNotNullOfOrNull { fallback ->
            i18n.entries.firstOrNull { it.key.equals(fallback, ignoreCase = true) }?.value
        } ?: i18n.values.firstOrNull() ?: FontText(name, author, description)
    }
}

/**
 * Font catalog loaded from the fonts repository's `fonts.json` and `fonts.lock.json`.
 *
 * `fonts.json` is human-owned (ids, release tags, mirror templates, localized text);
 * `fonts.lock.json` is generated and holds size/SHA-256 keyed by `<id>/<fileName>`.
 * Remote documents require the repository's detached Ed25519 signatures. The pinned public
 * key and domain come from its public signing tool, independently of plugin signing keys.
 * Download origins remain restricted to the existing release hosts and attachment CDNs.
 */
object FontCatalog {
    const val SYSTEM_ID = "system"

    /** Canger JinKai is 18.8 MB; keep headroom for future releases without unbounded bodies. */
    const val MAX_FONT_BYTES = 32 * 1024 * 1024
    const val MAX_MANIFEST_BYTES = 256 * 1024
    const val MAX_LOCK_BYTES = 256 * 1024

    const val MANIFEST_URL = "https://gitee.com/natsuki486/fonts/raw/main/fonts.json"
    const val LOCK_URL = "https://gitee.com/natsuki486/fonts/raw/main/fonts.lock.json"
    const val MANIFEST_SIGNATURE_URL = "$MANIFEST_URL.sig"
    const val LOCK_SIGNATURE_URL = "$LOCK_URL.sig"
    const val MAX_SIGNATURE_BYTES = 256
    private const val SIGNING_DOMAIN = "cutmangax.config.v1"
    private val PUBLIC_KEY = "UT3NHu+qcX9rnydnREZvy3jOEb5cUSMJr6BrwtG2/4I=".decodeBase64()!!
    const val RELEASE_URL = "https://gitee.com/natsuki486/fonts/releases/tag/v1.0.0"

    private const val REPO_PATH = "/natsuki486/fonts"
    private const val RELEASE_DOWNLOAD = "https://gitee.com/natsuki486/fonts/releases/download/v1.0.0"
    private const val MANIFEST_PATH = "$REPO_PATH/raw/main/fonts.json"
    private const val LOCK_PATH = "$REPO_PATH/raw/main/fonts.lock.json"
    private const val MAX_FONTS = 64
    private const val MAX_FILES = 8
    private const val MAX_MIRRORS = 8
    private const val MAX_LOCALES = 16
    private val RELEASE_HOSTS = setOf("gitee.com", "github.com", "gitlab.com")

    private val JSON = Json { ignoreUnknownKeys = true }
    private val ID = Regex("[a-z][a-z0-9-]{0,63}")
    private val LOCALE = Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{2,8}){0,3}")
    private val SHA256 = Regex("[0-9a-f]{64}")
    private val FILE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}")
    private val TAG = Regex("[A-Za-z0-9._-]{1,64}")
    private val LOCK_KEY = Regex("[a-z][a-z0-9-]{0,63}/[A-Za-z0-9][A-Za-z0-9._-]{0,95}")

    @Serializable
    private data class ManifestDto(
        val schemaVersion: Int = 0,
        val releaseUrl: String = "",
        val mirrors: List<String> = emptyList(),
        val fonts: List<FontDto> = emptyList(),
    )

    @Serializable
    private data class FontDto(
        val id: String = "",
        val files: List<FileDto> = emptyList(),
        val i18n: Map<String, TextDto> = emptyMap(),
    )

    @Serializable
    private data class FileDto(
        val fileName: String = "",
        val tag: String = "",
    )

    @Serializable
    private data class TextDto(
        val name: String = "",
        val author: String = "",
        val desc: String = "",
    )

    @Serializable
    private data class LockDto(
        val schemaVersion: Int = 0,
        val files: Map<String, LockFileDto> = emptyMap(),
    )

    @Serializable
    private data class LockFileDto(
        val size: Long = 0L,
        val sha256: String = "",
        val weight: Int = 0,
    )

    private data class LockedFile(val size: Long, val sha256: String, val weight: Int)

    private val SYSTEM = EviloFont(SYSTEM_ID, "SYSTEM DEFAULT")

    /**
     * Bundled snapshot for the first launch without network. It does not need to track new
     * catalog entries: once the manifest is fetched and cached it takes over until replaced.
     */
    private val FALLBACK_FONTS: List<EviloFont> = listOf(
        SYSTEM,
        EviloFont(
            "hanchan-half-round", "寒蝉半圆体 · ChillRoundM", "寒蝉字库",
            "Rounded stroke ends with a narrow face for body text.",
            files = listOf(EviloFontFile("ChillRoundM.ttf", listOf("$RELEASE_DOWNLOAD/ChillRoundM.ttf"),
                6_515_060, "a7d2fb200b7336cbf7171c2205b7e4d75fdcf11f936da8a8e645cb061e7f0024")),
            i18n = mapOf(
                "zh-Hans" to FontText("寒蝉半圆体", "寒蝉字库", "笔画收圆、字面偏窄，适合正文。"),
                "zh-Hant" to FontText("寒蟬半圓體", "寒蟬字庫", "筆畫收圓、字面偏窄，適合正文。"),
                "en" to FontText("Chill Round M · Half Round", "Hanchan Fonts",
                    "Rounded stroke ends with a narrow face for body text."),
            ),
        ),
        EviloFont(
            "hanchan-full-round", "寒蝉全圆体 · ChillRoundF", "寒蝉字库",
            "Fully rounded strokes and corners for a softer texture.",
            files = listOf(EviloFontFile("ChillRoundF.ttf", listOf("$RELEASE_DOWNLOAD/ChillRoundF.ttf"),
                9_611_828, "ebeb471ae9778a26012a18136f8a9ae99450832cd8bb259265684720d60839f0")),
            i18n = mapOf(
                "zh-Hans" to FontText("寒蝉全圆体", "寒蝉字库", "笔画与转折全部收圆，圆润度更高。"),
                "zh-Hant" to FontText("寒蟬全圓體", "寒蟬字庫", "筆畫與轉折全部收圓，圓潤度更高。"),
                "en" to FontText("Chill Round F · Full Round", "Hanchan Fonts",
                    "Fully rounded strokes and corners for a softer texture."),
            ),
        ),
        EviloFont(
            "lxgw-wenkai", "霞鹜文楷 · LXGW WenKai Lite", "LXGW",
            "Handwritten regular-script letterforms.",
            files = listOf(EviloFontFile("LXGWWenKaiLite-Medium.ttf",
                listOf("$RELEASE_DOWNLOAD/LXGWWenKaiLite-Medium.ttf"),
                13_801_408, "9282063131640c9558a102560cf6d6f8ecc4bb441e74f2bcff032ce4786238d0", 500)),
            i18n = mapOf(
                "zh-Hans" to FontText("霞鹜文楷", "LXGW", "楷体风格，笔画带书写感。"),
                "zh-Hant" to FontText("霞鶩文楷", "LXGW", "楷體風格，筆畫帶書寫感。"),
                "en" to FontText("LXGW WenKai Lite", "LXGW", "Handwritten regular-script letterforms."),
            ),
        ),
        EviloFont(
            "canger-jin-kai-01-w04", "仓耳今楷 01 W04 · TsangerJinKai", "仓耳字库",
            "Contemporary regular script with a clean, readable face.",
            files = listOf(EviloFontFile("CangerJinKai01-W04.ttf",
                listOf("$RELEASE_DOWNLOAD/CangerJinKai01-W04.ttf"),
                18_830_960, "40f10ed5310d69207b008eb3688fe2a5ae7483584998c637ee3207948aaa7836")),
            i18n = mapOf(
                "zh-Hans" to FontText("仓耳今楷 01 W04", "仓耳字库", "现代楷体，字面清秀，适合正文。"),
                "zh-Hant" to FontText("倉耳今楷 01 W04", "倉耳字庫", "現代楷體，字面清秀，適合正文。"),
                "en" to FontText("Tsanger JinKai 01 W04", "Tsanger Fonts",
                    "Contemporary regular script with a clean, readable face."),
            ),
        ),
    )

    data class Snapshot(val fonts: List<EviloFont>, val releaseUrl: String)

    /** Immutable first-launch snapshot. Each FontSettingsStore owns its live catalog. */
    val bundled = Snapshot(FALLBACK_FONTS, RELEASE_URL)
    val fonts: List<EviloFont> get() = bundled.fonts
    val releaseUrl: String get() = bundled.releaseUrl
    fun find(id: String): EviloFont? = fonts.firstOrNull { it.id == id }

    internal fun verifySignature(fileId: String, bytes: ByteArray, signatureRaw: String): Boolean {
        if (fileId !in setOf("fonts.json", "fonts.lock.json")) return false
        val limit = if (fileId == "fonts.json") MAX_MANIFEST_BYTES else MAX_LOCK_BYTES
        if (bytes.isEmpty() || bytes.size > limit || signatureRaw.length > MAX_SIGNATURE_BYTES) return false
        val signature = signatureRaw.trim()
        if (!Regex("[0-9a-fA-F]{128}").matches(signature)) return false
        val message = Buffer().writeUtf8(SIGNING_DOMAIN).writeByte(0)
            .writeUtf8(fileId).writeByte(0).write(bytes).readByteString()
        return runCatching { Ed25519.verify(message, signature.decodeHex(), PUBLIC_KEY) }.getOrDefault(false)
    }

    /** A downloaded revision matches independently of mutable display text or mirror URLs. */
    fun sameRevision(first: EviloFont, second: EviloFont): Boolean = first.id == second.id &&
        first.fileName == second.fileName && first.size == second.size && first.sha256 == second.sha256 &&
        first.weight == second.weight

    fun isValidFontId(id: String): Boolean = ID.matches(id)

    /** Validate a host-owned file identity, including revisions removed from the live catalog. */
    fun validStoredFont(font: EviloFont): Boolean = isValidFontId(font.id) && !font.isSystem &&
        font.primaryFile?.let { file -> FILE_NAME.matches(file.fileName) && !file.fileName.contains("..") &&
            file.size in 4..MAX_FONT_BYTES.toLong() && SHA256.matches(file.sha256) && file.weight in 100..900 } == true

    internal fun encodeStoredFont(font: EviloFont): String = JSON.encodeToString(EviloFont.serializer(), font)
    internal fun decodeStoredFont(raw: String): EviloFont? = runCatching {
        JSON.decodeFromString(EviloFont.serializer(), raw).takeIf(::validStoredFont)
    }.getOrNull()

    /**
     * Replace the catalog from a manifest and its generated lock.
     *
     * Any invalid entry rejects the whole pair: a partially updated list is harder to
     * explain than keeping the previous one. Callers persist both texts only on success.
     */
    internal fun parseManifest(manifestRaw: String, lockRaw: String): Snapshot? {
        if (manifestRaw.isBlank() || manifestRaw.encodeToByteArray().size > MAX_MANIFEST_BYTES) return null
        if (lockRaw.isBlank() || lockRaw.encodeToByteArray().size > MAX_LOCK_BYTES) return null

        // Generated file metadata belongs only in the lock, never in the author-owned manifest.
        val generatedInline = runCatching {
            JSON.parseToJsonElement(manifestRaw).jsonObject["fonts"]!!.jsonArray.any { font ->
                font.jsonObject["files"]!!.jsonArray.any { file ->
                    file.jsonObject.keys.any { it in setOf("size", "sha256", "weight") }
                }
            }
        }.getOrNull() ?: return null
        if (generatedInline) return null
        val manifest = runCatching { JSON.decodeFromString(ManifestDto.serializer(), manifestRaw) }.getOrNull()
            ?: return null
        if (manifest.schemaVersion != 2) return null
        if (manifest.mirrors.isEmpty() || manifest.mirrors.size > MAX_MIRRORS) return null
        if (manifest.mirrors.any { !isMirrorTemplate(it) }) return null
        if (manifest.fonts.isEmpty() || manifest.fonts.size > MAX_FONTS) return null
        if (manifest.releaseUrl.isNotEmpty() && !approvesReleaseUrl(manifest.releaseUrl)) return null

        val lock = parseLock(lockRaw) ?: return null
        val ids = HashSet<String>()
        val fonts = ArrayList<EviloFont>(manifest.fonts.size)
        for (entry in manifest.fonts) {
            if (!ID.matches(entry.id) || entry.id == SYSTEM_ID || !ids.add(entry.id)) return null
            if (entry.files.isEmpty() || entry.files.size > MAX_FILES) return null
            if (entry.i18n.isEmpty() || entry.i18n.size > MAX_LOCALES) return null
            if (entry.i18n.keys.any { !LOCALE.matches(it) }) return null

            val texts = LinkedHashMap<String, FontText>(entry.i18n.size)
            for ((tag, value) in entry.i18n) {
                if (value.name.isBlank() || value.name.length > 120) return null
                if (value.author.length > 120 || value.desc.length > 500) return null
                texts[tag] = FontText(value.name, value.author, value.desc)
            }
            val fallback = texts["en"] ?: texts.values.first()

            val names = HashSet<String>()
            val files = entry.files.map { file ->
                if (!FILE_NAME.matches(file.fileName) || file.fileName.contains("..") || !names.add(file.fileName)) return null
                if (!TAG.matches(file.tag)) return null
                val locked = lock[entry.id + "/" + file.fileName] ?: return null
                if (locked.size > MAX_FONT_BYTES.toLong()) return null
                val urls = manifest.mirrors.map { expandMirror(it, file.tag, file.fileName) }
                if (urls.any { !isHttpsUrl(it) }) return null
                EviloFontFile(file.fileName, urls, locked.size, locked.sha256, locked.weight)
            }
            fonts += EviloFont(entry.id, fallback.name, fallback.author, fallback.description, files, texts)
        }
        return Snapshot(listOf(SYSTEM) + fonts, manifest.releaseUrl.ifEmpty { RELEASE_URL })
    }

    /**
     * Font bytes are pinned by size/SHA-256 in the lock, so redirect hosts do not need a
     * filename allowlist. Require only a plain HTTPS hop; the signed/verified lock decides
     * whether the downloaded bytes are accepted.
     */
    internal fun approvesAssetTransport(url: String): Boolean = isHttpsUrl(url)

    /** The manifest/lock URLs and Gitee's signed raw-CDN redirect. */
    internal fun approvesManifestUrl(url: String): Boolean {
        val parsed = PluginUrlPolicy.check(url)
        if (parsed.protocol.name != "https" || parsed.port != 443 || parsed.user != null || parsed.password != null ||
            parsed.fragment.isNotEmpty()) return false
        return when (parsed.host) {
            "gitee.com" -> parsed.encodedPath in setOf(MANIFEST_PATH, LOCK_PATH, "$MANIFEST_PATH.sig", "$LOCK_PATH.sig") &&
                parsed.encodedQuery.isEmpty()
            "raw.giteeusercontent.com" ->
                parsed.encodedPath in setOf(MANIFEST_PATH, LOCK_PATH, "$MANIFEST_PATH.sig", "$LOCK_PATH.sig") &&
                    allowsOnlyQuery(parsed, setOf("signature"))
            else -> false
        }
    }

    private fun parseLock(raw: String): Map<String, LockedFile>? {
        val dto = runCatching { JSON.decodeFromString(LockDto.serializer(), raw) }.getOrNull() ?: return null
        if (dto.schemaVersion != 2) return null
        if (dto.files.isEmpty() || dto.files.size > MAX_FONTS * MAX_FILES) return null
        val result = HashMap<String, LockedFile>(dto.files.size)
        for ((key, value) in dto.files) {
            if (!LOCK_KEY.matches(key)) return null
            if (value.size <= 0L || value.size > MAX_FONT_BYTES.toLong()) return null
            if (!SHA256.matches(value.sha256)) return null
            if (value.weight !in 100..900) return null
            result[key] = LockedFile(value.size, value.sha256, value.weight)
        }
        return result
    }

    private fun approvesReleaseUrl(url: String): Boolean = runCatching {
        val parsed = PluginUrlPolicy.check(url)
        parsed.protocol.name == "https" && parsed.port == 443 && parsed.user == null && parsed.password == null &&
            parsed.fragment.isEmpty() && parsed.encodedQuery.isEmpty() &&
            parsed.host == "gitee.com" && parsed.encodedPath.startsWith("$REPO_PATH/releases/tag/")
    }.getOrDefault(false)

    private fun isMirrorTemplate(template: String): Boolean {
        if (!template.contains("{tag}") || !template.contains("{file}")) return false
        return runCatching {
            val parsed = PluginUrlPolicy.check(expandMirror(template, "v1.0.0", "File.ttf"))
            parsed.protocol.name == "https" && parsed.host in RELEASE_HOSTS && parsed.user == null &&
                parsed.password == null && parsed.fragment.isEmpty()
        }.getOrDefault(false)
    }

    private fun expandMirror(template: String, tag: String, fileName: String): String =
        template.replace("{tag}", tag).replace("{file}", fileName)

    private fun isHttpsUrl(url: String): Boolean = runCatching {
        val parsed = PluginUrlPolicy.check(url)
        parsed.protocol.name == "https" && parsed.host.isNotBlank() && parsed.user == null &&
            parsed.password == null && parsed.fragment.isEmpty()
    }.getOrDefault(false)

    private fun allowsOnlyQuery(url: Url, keys: Set<String>): Boolean {
        if (url.encodedQuery.isEmpty()) return true
        val entries = url.encodedQuery.split('&')
        return entries.size <= keys.size &&
            entries.all { '=' in it && it.substringBefore('=') in keys && it.substringAfter('=').isNotEmpty() } &&
            entries.map { it.substringBefore('=') }.distinct().size == entries.size
    }
}

interface FontFiles {
    suspend fun read(font: EviloFont): ByteArray?
    /** Publish only a complete file. Interrupted network responses never reach this method. */
    suspend fun write(font: EviloFont, bytes: ByteArray)
}

interface FontLoader {
    /** Decode actual outlines before making a font available to the UI. */
    suspend fun prepare(font: EviloFont, bytes: ByteArray)
    /** Activate only after the selected revision has been committed to preferences. */
    fun activate(font: EviloFont) = Unit
}
