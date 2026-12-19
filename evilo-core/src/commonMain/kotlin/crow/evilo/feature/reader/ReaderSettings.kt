@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.feature.reader

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class ReaderLayout { CONTINUOUS, PAGED }

@Serializable
enum class ReaderDirection { VERTICAL, LEFT_TO_RIGHT, RIGHT_TO_LEFT }

@Serializable
enum class ReaderFit { PAGE, WIDTH }

@Serializable
enum class ReaderBackground { THEME, LIGHT, DARK }

@Serializable
enum class ReaderSpread { SINGLE, DOUBLE, FIRST_PAGE_ALONE }

/** Reversible viewport crop, never a modification of exported image bytes. */
@Serializable
enum class ReaderCrop { NONE, EDGE }

@Serializable
enum class ReaderOrientation { SYSTEM, PORTRAIT, LANDSCAPE }

/** Host-owned preferences, separate from plugin storage and reading progress. */
@Serializable
data class ReaderSettings(
    @ProtoNumber(1) val layout: ReaderLayout = ReaderLayout.CONTINUOUS,
    @ProtoNumber(2) val direction: ReaderDirection = ReaderDirection.VERTICAL,
    @ProtoNumber(3) val fit: ReaderFit = ReaderFit.WIDTH,
    @ProtoNumber(4) val background: ReaderBackground = ReaderBackground.THEME,
    @ProtoNumber(5) val showPageIndicator: Boolean = true,
    @ProtoNumber(6) val textSizeSp: Int = 18,
    @ProtoNumber(7) val textLineHeightPercent: Int = 150,
    @ProtoNumber(8) val textMarginDp: Int = 24,
    @ProtoNumber(9) val paragraphSpacingDp: Int = 8,
    @ProtoNumber(10) val spread: ReaderSpread = ReaderSpread.SINGLE,
    @ProtoNumber(11) val crop: ReaderCrop = ReaderCrop.NONE,
    @ProtoNumber(12) val pageGapDp: Int = 0,
    @ProtoNumber(13) val keepScreenOn: Boolean = false,
    @ProtoNumber(14) val orientation: ReaderOrientation = ReaderOrientation.SYSTEM,
    @ProtoNumber(15) val volumeKeyNavigation: Boolean = false,
    /** Null follows the prior platform brightness; 1..100 is reader-only. */
    // Protobuf cannot encode null optional properties, even with encodeDefaults enabled.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ProtoNumber(16) val brightnessPercent: Int? = null,
    @ProtoNumber(17) val ttsSpeechRatePercent: Int = 100,
) {
    fun normalized(): ReaderSettings = copy(
        textSizeSp = textSizeSp.coerceIn(14, 32),
        textLineHeightPercent = textLineHeightPercent.coerceIn(120, 200),
        textMarginDp = textMarginDp.coerceIn(8, 48),
        paragraphSpacingDp = paragraphSpacingDp.coerceIn(0, 32),
        pageGapDp = pageGapDp.coerceIn(0, 32),
        brightnessPercent = brightnessPercent?.coerceIn(1, 100),
        ttsSpeechRatePercent = ttsSpeechRatePercent.coerceIn(50, 200),
    )
}

interface ReaderSettingsRepository {
    val readerSettings: Flow<ReaderSettings>
    suspend fun setReaderSettings(settings: ReaderSettings)
}

/** Text chunks bound individual Compose text layout without discarding whitespace. */
data class ReaderTextBlock(val start: Int, val endExclusive: Int)

fun readerTextBlocks(text: String): List<ReaderTextBlock> {
    val blocks = ArrayList<ReaderTextBlock>((text.length / 2048) + 1)
    var start = 0
    while (start < text.length) {
        val limit = minOf(start + 2048, text.length)
        var end = limit
        if (limit < text.length) {
            var paragraph = limit - 1
            while (paragraph >= start + 512 && text[paragraph] != '\n') paragraph--
            if (paragraph >= start + 512) end = paragraph + 1
            // Do not split a UTF-16 surrogate pair at a hard chunk boundary.
            else if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
        }
        blocks += ReaderTextBlock(start, end)
        start = end
    }
    return blocks
}

/** Text, external streams, then image pages retain the original mixed-content order. */
fun readerUnitCount(state: MediaBrowserState): Int = state.readerTextBlocks.size +
    state.content?.let { it.streams.size + it.images.size }.orZero()

private fun Int?.orZero(): Int = this ?: 0

fun readerUsesHorizontalAxis(settings: ReaderSettings): Boolean = settings.direction != ReaderDirection.VERTICAL
fun readerReverseLayout(settings: ReaderSettings): Boolean = settings.direction == ReaderDirection.RIGHT_TO_LEFT

enum class ReaderUnitKind { TEXT, STREAM, IMAGE }
data class ReaderUnitPosition(val kind: ReaderUnitKind, val index: Int)

/** RTL changes viewport movement, never source order or image-page identity. */
fun readerUnitPosition(state: MediaBrowserState, unit: Int): ReaderUnitPosition? {
    if (unit !in 0 until readerUnitCount(state)) return null
    val textCount = state.readerTextBlocks.size
    val streamCount = state.content?.streams.orEmpty().size
    return when {
        unit < textCount -> ReaderUnitPosition(ReaderUnitKind.TEXT, unit)
        unit < textCount + streamCount -> ReaderUnitPosition(ReaderUnitKind.STREAM, unit - textCount)
        else -> ReaderUnitPosition(ReaderUnitKind.IMAGE, unit - textCount - streamCount)
    }
}
