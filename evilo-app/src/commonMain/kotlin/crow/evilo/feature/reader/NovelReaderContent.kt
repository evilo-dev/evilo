package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloMotion
import kotlinx.coroutines.flow.collect
import crow.evilo.ui.eviloStringResource as stringResource

/**
 * One chapter only. The parent owns chapter navigation, chrome, persistence and image actions.
 * Existing SDK ordering is text, streams, then images; it has no inline-image anchor model.
 * Supply already safe content bounds in modifier; text margins are deducted before measuring.
 */
@Composable
internal fun NovelReaderContent(
    text: String,
    contentRevision: String,
    settings: ReaderSettings,
    fontRevision: String,
    anchor: NovelReaderAnchor = NovelReaderAnchor(),
    requestedPage: Int? = null,
    active: Boolean = true,
    onPosition: (NovelReaderPosition) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    trailingUnitCount: Int = 0,
    trailingUnit: @Composable (Int) -> Unit = {},
    userScrollEnabled: Boolean = active,
    onVisibleText: ((Int) -> Unit)? = null,
    searchMatches: List<NovelChapterSearchMatch> = emptyList(),
    searchCurrent: NovelChapterSearchMatch? = null,
    searchTarget: NovelReaderSearchTarget? = null,
) {
    val normalized = settings.normalized()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = normalized.textSizeSp.sp,
        lineHeight = (normalized.textSizeSp * normalized.textLineHeightPercent / 100f).sp,
        color = MaterialTheme.colorScheme.onBackground)
    val latestPosition by rememberUpdatedState(onPosition)
    val latestVisibleText by rememberUpdatedState(onVisibleText)
    val latestAnchor by rememberUpdatedState(anchor)
    var retained by remember(contentRevision) { mutableStateOf(anchor) }
    var hasRetainedAnchor by remember(contentRevision) { mutableStateOf(false) }
    var consumedRequest by remember(contentRevision) { mutableStateOf<Int?>(null) }
    var consumedSearchTarget by remember(contentRevision) { mutableStateOf<Int?>(null) }
    var trustRestoredAnchor by remember(contentRevision) { mutableStateOf(true) }
    // Null can arrive while pagination is loading; clear consumption outside the ready subtree.
    LaunchedEffect(requestedPage) { if (requestedPage == null) consumedRequest = null }
    LaunchedEffect(searchTarget) { if (searchTarget == null) consumedSearchTarget = null }
    key(contentRevision, text, fontRevision, style, density.density, density.fontScale, normalized.layout, normalized.direction) {
    BoxWithConstraints(modifier.fillMaxSize().padding(normalized.textMarginDp.dp)) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = with(density) { normalized.paragraphSpacingDp.dp.roundToPx() }
        key(width, height, gap) {
        val measure: (String) -> TextLayoutResult = { value ->
            measurer.measure(value, style = style, constraints = Constraints(maxWidth = width),
                density = density, layoutDirection = LayoutDirection.Ltr)
        }
        // FontFamily/weight live in style; fontRevision also invalidates asynchronous font replacement.
        val pagination by produceState<NovelPagination?>(null, text, contentRevision, fontRevision,
            style, width, height, gap, density.density, density.fontScale) {
            value = null
            value = if (width <= 0 || width == Constraints.Infinity || height == Constraints.Infinity)
                NovelPagination(emptyList(), error = true)
            else paginateNovelText(text, height, gap) { value ->
                val result = measure(value)
                List(result.lineCount) { line -> NovelMeasuredLine(result.getLineEnd(line, visibleEnd = false),
                    result.getLineBottom(line)) }
            }
        }
        AnimatedContent(
            targetState = pagination,
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            contentKey = { state -> if (state == null) "loading" else if (state.error) "error" else "ready" },
            label = "novel-pagination",
            transitionSpec = {
                (fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec())).using(null)
            },
        ) { displayed ->
            if (displayed == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (displayed.error) {
                Text(stringResource(Res.string.novel_layout_unavailable))
            } else {
                val pages = displayed
                val textCount = pages.pages.size
                val count = textCount + trailingUnitCount.coerceAtLeast(0)
                if (count == 0) return@AnimatedContent
                val pager = rememberPagerState { count }
                val list = rememberLazyListState()
                val paged = normalized.layout == ReaderLayout.PAGED
                fun anchorPage(value: NovelReaderAnchor): Int = value.trailingUnitIndex?.let {
                    (textCount + it).coerceIn(0, count - 1)
                } ?: pages.pageFor(readerTextAnchor(text, value.textCharacter)).coerceIn(0, count - 1)
                // Freeze reports until restore/repagination positions the actual viewport.
                var positioned by remember(pages, paged, active) { mutableStateOf(false) }
                LaunchedEffect(pages, paged, normalized.direction, active) {
                    positioned = false
                    if (!active) return@LaunchedEffect
                    val wantedAnchor = if (hasRetainedAnchor) retained else latestAnchor
                    val restore = wantedAnchor.copy(textCharacter = readerTextAnchor(text, wantedAnchor.textCharacter),
                        trailingUnitIndex = wantedAnchor.trailingUnitIndex?.takeIf { trailingUnitCount > 0 }
                            ?.coerceIn(0, trailingUnitCount - 1))
                    retained = restore
                    val wanted = anchorPage(restore)
                    if (paged) pager.scrollToPage(wanted) else {
                        val character = restore.textCharacter
                        val page = if (normalized.direction == ReaderDirection.VERTICAL) pages.pages.getOrNull(wanted) else null
                        val fragment = page?.fragments?.lastOrNull { it.start <= character }
                        val offset = if (fragment == null) 0 else {
                            val result = measure(text.substring(fragment.start, fragment.displayEnd).ifEmpty { " " })
                            val line = result.getLineForOffset((character - fragment.start).coerceIn(0, result.layoutInput.text.length))
                            fragment.topPx + result.getLineTop(line).toInt()
                        }
                        list.scrollToItem(wanted, offset)
                    }
                    hasRetainedAnchor = true
                    trustRestoredAnchor = true
                    positioned = true
                }
                LaunchedEffect(requestedPage, pages, paged, active, positioned) {
                    if (requestedPage == null) consumedRequest = null
                    else if (active && positioned && requestedPage != consumedRequest) {
                        val wanted = requestedPage.coerceIn(0, count - 1)
                        if (paged) pager.scrollToPage(wanted) else list.scrollToItem(wanted)
                        consumedRequest = requestedPage
                    }
                }
                LaunchedEffect(searchTarget, pages, paged, normalized.direction, active, positioned) {
                    val target = searchTarget ?: return@LaunchedEffect
                    if (!active || !positioned || target.revision == consumedSearchTarget) return@LaunchedEffect
                    if (pages.pages.isEmpty()) return@LaunchedEffect
                    val character = readerTextAnchor(text, target.character).coerceIn(0, text.length)
                    val wanted = pages.pageFor(character).coerceIn(0, count - 1)
                    // The match may move within the restored page; report the actual viewport instead.
                    trustRestoredAnchor = false
                    if (paged) pager.scrollToPage(wanted)
                    else {
                        val page = pages.pages.getOrNull(wanted)
                        val fragment = page?.fragments?.lastOrNull { it.start <= character }
                            ?: page?.fragments?.firstOrNull()
                        val offset = if (fragment == null || normalized.direction != ReaderDirection.VERTICAL) 0 else {
                            val result = measure(text.substring(fragment.start, fragment.displayEnd).ifEmpty { " " })
                            val line = result.getLineForOffset(
                                (character - fragment.start).coerceIn(0, result.layoutInput.text.length),
                            )
                            fragment.topPx + result.getLineTop(line).toInt()
                        }
                        list.scrollToItem(wanted, offset)
                    }
                    consumedSearchTarget = target.revision
                }
                val trackText = onVisibleText != null && remember(text) { text.isNotBlank() }
                val drawnTextPages = remember(pages, paged, normalized.direction, trackText) { mutableStateMapOf<Int, Any>() }
                LaunchedEffect(pages, paged, active, positioned, trackText) {
                    if (!active || !positioned) return@LaunchedEffect
                    val restoredAnchor = retained
                    val restoredPage = anchorPage(restoredAnchor)
                    var movedFromRestoredPage = false
                    var firstReport = true
                    var reportedViewport: Pair<Int, Int>? = null
                    snapshotFlow {
                        val index = if (paged) pager.currentPage else list.firstVisibleItemIndex
                        val offset = if (!paged && normalized.direction == ReaderDirection.VERTICAL) list.firstVisibleItemScrollOffset else 0
                        val visible = if (!trackText || index !in drawnTextPages) false else if (paged) {
                            val layout = pager.layoutInfo
                            layout.visiblePagesInfo.any { it.index == index &&
                                readerIntersectsViewport(it.offset, layout.pageSize, layout.viewportStartOffset, layout.viewportEndOffset) }
                        } else {
                            val layout = list.layoutInfo
                            layout.visibleItemsInfo.any { it.index == index &&
                                readerIntersectsViewport(it.offset, it.size, layout.viewportStartOffset, layout.viewportEndOffset) }
                        }
                        Triple(index, offset, visible)
                    }.collect { (index, scrollOffset, visible) ->
                        val page = pages.pages.getOrNull(index)
                        val viewport = index to scrollOffset
                        if (viewport != reportedViewport) {
                            if (index != restoredPage) movedFromRestoredPage = true
                            val logical = if (trustRestoredAnchor && (paged || firstReport) && !movedFromRestoredPage && index == restoredPage) restoredAnchor
                            else if (page == null) NovelReaderAnchor(text.length, index - textCount) else {
                                val fragment = page.fragments.lastOrNull { it.topPx <= scrollOffset } ?: page.fragments.first()
                                val result = measure(text.substring(fragment.start, fragment.displayEnd).ifEmpty { " " })
                                val line = result.getLineForVerticalPosition((scrollOffset - fragment.topPx).coerceAtLeast(0).toFloat())
                                NovelReaderAnchor(readerTextAnchor(text, fragment.start + result.getLineStart(line)))
                            }
                            firstReport = false
                            reportedViewport = viewport
                            retained = logical
                            latestPosition(
                                NovelReaderPosition(
                                    pageIndex = index,
                                    pageCount = count,
                                    anchor = logical,
                                    pageStart = page?.start ?: 0,
                                    pageEnd = page?.endExclusive ?: 0,
                                ),
                            )
                        }
                        if (visible && page != null && retained.trailingUnitIndex == null) {
                            latestVisibleText?.invoke(retained.textCharacter)
                        }
                    }
                }
                val pageContent: @Composable (Int) -> Unit = { index ->
                    val page = pages.pages.getOrNull(index)
                    if (page == null) trailingUnit(index - textCount)
                    else {
                        val owner = remember(page, drawnTextPages) { Any() }
                        if (trackText) DisposableEffect(owner) {
                            onDispose { if (drawnTextPages[index] === owner) drawnTextPages.remove(index) }
                        }
                        val readingDraw = if (!trackText) Modifier else Modifier.drawWithContent {
                            drawContent()
                            if (size.width > 0f && size.height > 0f && drawnTextPages[index] !== owner) {
                                drawnTextPages[index] = owner
                            }
                        }
                        val pageMatches = remember(searchMatches, page) {
                            searchMatches.filter { it.overlaps(page.start, page.endExclusive) }
                        }
                        NovelTextPageContent(text, page, style, height, pageMatches, searchCurrent,
                            Modifier.fillMaxWidth().height(with(density) { height.toDp() })
                                .then(readingDraw).pointerInput(active, onTap) { detectTapGestures(onTap = { if (active) onTap() }) })
                    }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    when {
                        !paged && normalized.direction != ReaderDirection.VERTICAL -> LazyRow(state = list,
                            modifier = Modifier.fillMaxSize(), userScrollEnabled = active && userScrollEnabled,
                            reverseLayout = normalized.direction == ReaderDirection.RIGHT_TO_LEFT) {
                            items(count, key = { it }) {
                                Box(Modifier.fillParentMaxWidth().fillParentMaxHeight()) { pageContent(it) }
                            }
                        }
                        !paged -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), userScrollEnabled = active && userScrollEnabled) {
                            items(count, key = { it }) { pageContent(it) }
                        }
                        normalized.direction == ReaderDirection.VERTICAL -> VerticalPager(state = pager,
                            modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 0, userScrollEnabled = active && userScrollEnabled) { pageContent(it) }
                        else -> HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(),
                            reverseLayout = normalized.direction == ReaderDirection.RIGHT_TO_LEFT,
                            beyondViewportPageCount = 0, userScrollEnabled = active && userScrollEnabled) { pageContent(it) }
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun NovelTextPageContent(text: String, page: NovelTextPage, style: TextStyle, heightPx: Int,
    pageMatches: List<NovelChapterSearchMatch>, currentMatch: NovelChapterSearchMatch?, modifier: Modifier) {
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val currentStyle = SpanStyle(
        background = scheme.primary.copy(alpha = 0.38f),
        textDecoration = TextDecoration.Underline,
    )
    val otherStyle = SpanStyle(background = scheme.tertiaryContainer.copy(alpha = 0.82f))
    SelectionContainer(modifier) {
        Box(Modifier.fillMaxWidth().height(with(density) { heightPx.toDp() })) {
            page.fragments.forEach { fragment ->
                val displayed = text.substring(fragment.start, fragment.displayEnd)
                val content = remember(displayed, fragment.start, pageMatches, currentMatch, currentStyle, otherStyle) {
                    buildNovelSearchAnnotatedText(displayed, fragment.start, pageMatches, currentMatch,
                        currentStyle, otherStyle)
                }
                BasicText(content, style = style,
                    modifier = Modifier.fillMaxWidth().offset { IntOffset(0, fragment.topPx) })
            }
        }
    }
}
