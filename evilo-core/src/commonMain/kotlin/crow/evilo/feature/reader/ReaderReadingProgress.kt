@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.feature.reader

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** Source-qualified opaque identifiers. Never construct these from a request URL. */
@Serializable
data class ReaderWorkKey(
    @ProtoNumber(1) val sourceId: String = "",
    @ProtoNumber(2) val pluginId: String = "",
    @ProtoNumber(3) val mediaId: String = "",
) {
    fun isValid(): Boolean = listOf(sourceId, pluginId, mediaId).all(::readerOpaqueId)
}

@Serializable
data class ReaderReadingProgress(
    @ProtoNumber(1) val work: ReaderWorkKey = ReaderWorkKey(),
    @ProtoNumber(2) val chapterId: String = "",
    /** UTF-16 source-text offset, independent of text size or layout page number. */
    @ProtoNumber(3) val textCharacter: Int = 0,
    /** Source image-list index, not the image URL or a spread index. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(4) val imageIndex: Int? = null,
    /** Pixel offset for continuous images; text uses its character anchor instead. */
    @ProtoNumber(5) val offset: Int = 0,
    @ProtoNumber(6) val updatedAtEpochMillis: Long = 0,
) {
    fun normalized(): ReaderReadingProgress = copy(textCharacter = textCharacter.coerceAtLeast(0),
        imageIndex = imageIndex?.coerceAtLeast(0), offset = offset.coerceIn(0, 1_000_000),
        updatedAtEpochMillis = updatedAtEpochMillis.coerceAtLeast(0))
    fun isValid(): Boolean = work.isValid() && readerOpaqueId(chapterId) && textCharacter >= 0 &&
        (imageIndex == null || imageIndex >= 0) && offset in 0..1_000_000 && updatedAtEpochMillis >= 0
}

interface ReaderReadingProgressRepository {
    val readerPositions: Flow<List<ReaderReadingProgress>>
    /** Must commit before returning; a thrown storage failure does not count as a saved position. */
    suspend fun saveReaderProgress(progress: ReaderReadingProgress)
}

object ReaderProgressLimits {
    const val MAX_ENTRIES = 100
    fun normalized(values: List<ReaderReadingProgress>): List<ReaderReadingProgress> = values
        .map { it.normalized() }.filter { it.isValid() }.sortedByDescending { it.updatedAtEpochMillis }
        .distinctBy { it.work }.take(MAX_ENTRIES)
    fun save(values: List<ReaderReadingProgress>, progress: ReaderReadingProgress): List<ReaderReadingProgress> {
        val next = progress.normalized()
        require(next.isValid()) { "Invalid reader position identifiers." }
        return normalized(listOf(next) + values.filterNot { it.work == next.work })
    }
}

const val READER_GUIDE_VERSION = 1

@Serializable
data class ReaderGuideState(@ProtoNumber(1) val completedVersion: Int = 0) {
    fun needsGuide(version: Int = READER_GUIDE_VERSION): Boolean = completedVersion < version
}

interface ReaderGuideRepository {
    val readerGuide: Flow<ReaderGuideState>
    suspend fun completeReaderGuide(version: Int)
}

@Serializable
data class ReaderWorkOverride(
    @ProtoNumber(1) val work: ReaderWorkKey = ReaderWorkKey(),
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(2) val layout: ReaderLayout? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(3) val direction: ReaderDirection? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(4) val fit: ReaderFit? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(5) val background: ReaderBackground? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(6) val textLineHeightPercent: Int? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(7) val pageGapDp: Int? = null,
) {
    fun applyTo(global: ReaderSettings): ReaderSettings = global.copy(layout = layout ?: global.layout,
        direction = direction ?: global.direction, fit = fit ?: global.fit,
        background = background ?: global.background,
        textLineHeightPercent = textLineHeightPercent ?: global.textLineHeightPercent,
        pageGapDp = pageGapDp ?: global.pageGapDp).normalized()

    fun isValid(): Boolean = work.isValid() &&
        (textLineHeightPercent == null || textLineHeightPercent in 120..200) &&
        (pageGapDp == null || pageGapDp in 0..32)
}

interface ReaderWorkSettingsRepository {
    val readerWorkOverrides: Flow<List<ReaderWorkOverride>>
    suspend fun setReaderWorkOverride(override: ReaderWorkOverride)
    suspend fun clearReaderWorkOverride(work: ReaderWorkKey)
}

object ReaderWorkOverrideLimits {
    const val MAX_ENTRIES = 100
    fun normalized(values: List<ReaderWorkOverride>): List<ReaderWorkOverride> = values
        .filter { it.isValid() }.distinctBy { it.work }.take(MAX_ENTRIES)
    fun save(values: List<ReaderWorkOverride>, value: ReaderWorkOverride): List<ReaderWorkOverride> {
        require(value.isValid()) { "Invalid reader work identifiers or appearance settings." }
        return normalized(listOf(value) + values.filterNot { it.work == value.work })
    }
}

/** URLs/query credentials are not acceptable substitutes for provider IDs. */
private fun readerOpaqueId(value: String): Boolean = value.isNotBlank() && value.length <= 512 &&
    value.none { it.isISOControl() } && "://" !in value && '?' !in value && '#' !in value

/** Clamp changed content to a Unicode-safe source boundary instead of a stale layout page. */
fun readerTextAnchor(text: String, character: Int): Int {
    val offset = character.coerceIn(0, text.length)
    return if (offset in 1 until text.length && text[offset].isLowSurrogate() && text[offset - 1].isHighSurrogate())
        offset - 1 else offset
}

/** Missing chapter IDs require an explicit recovery action; never silently resume another chapter. */
fun readerResumeChapter(chapterIds: List<String>, progress: ReaderReadingProgress): Int? =
    chapterIds.indexOf(progress.chapterId).takeIf { it >= 0 }

/** Source-order image indices for a viewport spread. RTL reverses presentation, not these identities. */
fun readerImageSpreads(imageCount: Int, spread: ReaderSpread, wideViewport: Boolean): List<List<Int>> =
    ReaderDisplayGroups(0, imageCount.coerceAtLeast(0), spread, wideViewport)

/** Keep text and streams single. Compute each requested spread without materializing the chapter. */
class ReaderDisplayGroups(prefix: Int, images: Int, spread: ReaderSpread, wideViewport: Boolean) :
    AbstractList<List<Int>>(), RandomAccess {
    init {
        require(prefix >= 0 && images >= 0 && prefix <= Int.MAX_VALUE - images)
    }

    private val units = prefix + images
    private val singles = when {
        !wideViewport || spread == ReaderSpread.SINGLE || images == 0 -> units
        spread == ReaderSpread.FIRST_PAGE_ALONE -> prefix + 1
        else -> prefix
    }
    override val size = units - (units - singles) / 2
    val hasPairs: Boolean get() = size < units

    override fun get(index: Int): List<Int> {
        if (index !in indices) throw IndexOutOfBoundsException("Display group $index of $size")
        if (index < singles) return listOf(index)
        val first = singles + 2 * (index - singles)
        return if (first + 1 < units) listOf(first, first + 1) else listOf(first)
    }

    fun displayIndex(unit: Int): Int = when {
        unit !in 0 until units -> 0
        unit < singles -> unit
        else -> singles + (unit - singles) / 2
    }
}
