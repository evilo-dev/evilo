package crow.evilo.feature.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource

/** A scroll request for one matched source character; revisions re-trigger the same match. */
internal data class NovelReaderSearchTarget(val revision: Int, val character: Int)

/**
 * Chapter-scoped search state. Key it by the chapter so switching chapters or
 * re-entering the reader creates a clean session without stale highlights or targets.
 */
internal class NovelReaderSearchSession(
    private val text: String,
    private val find: (String, String) -> NovelChapterSearchResult = ::searchNovelChapter,
) {
    var open by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
        private set
    var index by mutableIntStateOf(0)
        private set
    var target by mutableStateOf<NovelReaderSearchTarget?>(null)
        private set
    var result by mutableStateOf(NovelChapterSearchResult())
        private set
    private var revision = 0

    fun openSearch() {
        open = true
    }

    /** Closing clears the query, matches, highlights and any pending scroll target. */
    fun close() {
        open = false
        query = ""
        index = 0
        target = null
        result = NovelChapterSearchResult()
    }

    fun updateQuery(next: String) {
        if (next == query) return
        query = next
        result = find(text, next)
        index = 0
        val first = result.matches.firstOrNull()
        if (open && first != null) jumpTo(first.start) else target = null
    }

    /** Previous/next wraps around the current matches and re-issues the scroll target. */
    fun step(delta: Int) {
        if (!open || result.matches.isEmpty()) return
        val next = result.wrappedIndex(index, delta)
        index = next
        jumpTo(result.matches[next].start)
    }

    private fun jumpTo(character: Int) {
        revision++
        target = NovelReaderSearchTarget(revision, character)
    }
}

/**
 * Clips chapter search matches to one rendered fragment. The current match adds an
 * underline so its state is not conveyed by background color alone.
 */
internal fun buildNovelSearchAnnotatedText(
    displayed: String,
    sourceStart: Int,
    matches: List<NovelChapterSearchMatch>,
    current: NovelChapterSearchMatch?,
    currentStyle: SpanStyle,
    otherStyle: SpanStyle,
): AnnotatedString {
    val shown = displayed.ifEmpty { " " }
    if (displayed.isEmpty() || matches.isEmpty()) return AnnotatedString(shown)
    val sourceEnd = sourceStart + displayed.length
    return buildAnnotatedString {
        append(shown)
        matches.forEach { match ->
            val rangeStart = maxOf(match.start, sourceStart)
            val rangeEnd = minOf(match.endExclusive, sourceEnd)
            if (rangeStart >= rangeEnd) return@forEach
            val isCurrent = current != null &&
                current.start == match.start && current.endExclusive == match.endExclusive
            addStyle(
                if (isCurrent) currentStyle else otherStyle,
                rangeStart - sourceStart,
                rangeEnd - sourceStart,
            )
        }
    }
}

/**
 * Top chapter-search panel. It replaces the reader toolbar while open; the field's
 * trailing close action and the match controls keep 48dp targets at narrow widths.
 */
@Composable
internal fun NovelReaderSearchPanel(
    query: String,
    result: NovelChapterSearchResult,
    currentIndex: Int,
    enabled: Boolean,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val active = enabled && LocalEviloPageActive.current
    LaunchedEffect(active) {
        if (active) focusRequester.requestFocus()
    }
    val scheme = MaterialTheme.colorScheme
    val hasMatches = result.matches.isNotEmpty()
    val current = if (hasMatches) currentIndex.coerceIn(0, result.matches.lastIndex) + 1 else 0
    val countText = when {
        query.isBlank() -> ""
        !hasMatches -> stringResource(Res.string.novel_search_no_matches)
        result.truncated -> stringResource(Res.string.novel_search_position_truncated, current, result.matches.size)
        else -> stringResource(Res.string.novel_search_position, current, result.matches.size)
    }
    Surface(
        modifier = modifier
            .widthIn(max = EviloLayout.ReaderMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small)
            // Keep taps on the panel from toggling reader chrome on the page below.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) },
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(EviloLayout.BorderWidth, scheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            EviloSearchField(
                value = query,
                onValueChange = onQueryChange,
                hint = stringResource(Res.string.novel_search_hint),
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                showHistory = false,
                onClose = onClose,
                closeContentDescription = stringResource(Res.string.novel_search_close),
                focusRequester = if (active) focusRequester else null,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            ) {
                Text(
                    text = countText,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = if (query.isNotBlank() && !hasMatches) scheme.error else scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = onPrevious,
                    enabled = active && hasMatches,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Up, stringResource(Res.string.novel_search_previous))
                }
                IconButton(
                    onClick = onNext,
                    enabled = active && hasMatches,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Down, stringResource(Res.string.novel_search_next))
                }
            }
        }
    }
}
