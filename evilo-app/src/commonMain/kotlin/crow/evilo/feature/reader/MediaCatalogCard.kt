package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.SessionImages
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.catalog_cover_actions
import crow.evilo.app.resources.media_catalog_full_authors
import crow.evilo.app.resources.media_catalog_full_title
import crow.evilo.app.resources.media_catalog_open_work
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import org.jetbrains.compose.resources.stringResource

internal const val CoverlessCatalogExtensionKey = "evilo.catalog.coverless"
internal const val CoverlessCatalogMaxAuthors = 3
internal const val CoverlessCatalogMaxTags = 8

internal enum class CoverlessTagTone { AUTHOR, METADATA, TAG }

internal data class CoverlessCatalogPill(val text: String, val tone: CoverlessTagTone)

internal fun isCoverlessCatalog(descriptorExtensions: Map<String, String>, items: List<MediaItem>): Boolean {
    val declared = descriptorExtensions[CoverlessCatalogExtensionKey]?.trim()
    if (declared.equals("true", ignoreCase = true)) return true
    if (declared.equals("false", ignoreCase = true)) return false
    return items.isNotEmpty() && items.all { it.coverUrl.isNullOrBlank() }
}

internal fun coverlessCatalogPills(item: MediaItem): List<CoverlessCatalogPill> = buildList {
    val authors = item.authors.map(String::trim).filter(String::isNotEmpty).distinct()
    if (authors.isNotEmpty()) {
        add(CoverlessCatalogPill(authors.take(CoverlessCatalogMaxAuthors).joinToString(", "), CoverlessTagTone.AUTHOR))
    }

    val seenMeta = mutableSetOf<String>()
    fun addMeta(raw: String?) {
        val text = raw?.trim()?.takeIf(String::isNotEmpty) ?: return
        if (seenMeta.add(text.lowercase())) add(CoverlessCatalogPill(text, CoverlessTagTone.METADATA))
    }

    fun formatSuffixed(raw: String?, suffix: String, vararg alreadyPresent: String): String? {
        val text = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return if (alreadyPresent.any { text.endsWith(it, ignoreCase = true) }) text else "$text $suffix"
    }

    addMeta(item.status)
    addMeta(item.category)
    addMeta(item.region)
    addMeta(item.latestChapterTitle)
    item.customMetadata.forEach { entry ->
        val label = entry.label.trim()
        val value = entry.value.trim()
        if (value.isNotEmpty()) {
            addMeta(if (label.isNotEmpty()) "$label: $value" else value)
        }
    }

    addMeta(item.extensions["ao3.rating"])
    addMeta(item.extensions["ao3.language"])
    addMeta(formatSuffixed(item.extensions["ao3.words"], "words", "words", "word"))
    addMeta(formatSuffixed(item.extensions["ao3.chapters"], "ch", "ch", "chapters", "chapter"))
    addMeta(formatSuffixed(item.extensions["ao3.kudos"], "kudos", "kudos"))
    addMeta(item.extensions["ao3.updated"])

    item.tags
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinctBy(String::lowercase)
        .take(CoverlessCatalogMaxTags)
        .forEach { tag -> add(CoverlessCatalogPill(tag, CoverlessTagTone.TAG)) }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CoverlessMediaCatalogRow(
    item: MediaItem,
    onItem: () -> Unit,
    onTitle: () -> Unit,
    onAuthors: () -> Unit,
    modifier: Modifier = Modifier,
    hideAuthors: Boolean = false,
    enabled: Boolean = true,
) {
    val active = enabled && LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val authors = remember(item.authors) { item.authors.map(String::trim).filter(String::isNotEmpty).distinct().joinToString(", ") }
    val pills = remember(item, hideAuthors) {
        val all = coverlessCatalogPills(item)
        if (hideAuthors) all.filterNot { it.tone == CoverlessTagTone.AUTHOR } else all
    }
    val summary = remember(item.description) { item.description?.trim()?.takeIf(String::isNotEmpty) }
    val titleLabel = stringResource(Res.string.media_catalog_full_title)
    val authorLabel = stringResource(Res.string.media_catalog_full_authors)
    val openLabel = stringResource(Res.string.media_catalog_open_work)
    val activation = modifier
        .fillMaxWidth()
        .catalogKeys(active, onTitle, null)
        .combinedClickable(
            enabled = active,
            onClickLabel = openLabel,
            role = Role.Button,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { if (active) onItem() },
        )
        .semantics(mergeDescendants = false) {
            customActions = buildList {
                if (item.title.isNotBlank()) add(CustomAccessibilityAction(titleLabel) {
                    if (active) onTitle()
                    active
                })
                if (authors.isNotBlank()) add(CustomAccessibilityAction(authorLabel) {
                    if (active) onAuthors()
                    active
                })
            }
        }
    Surface(
        modifier = activation,
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.85f)),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            CatalogText(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                lines = 2,
                author = false,
                textAlign = TextAlign.Start,
                contentAlignment = Alignment.CenterStart,
                identity = item.id, enabled = active, onItem = onItem,
            )
            if (pills.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pills.forEach { pill ->
                        val (containerColor, contentColor) = when (pill.tone) {
                            CoverlessTagTone.AUTHOR -> colors.primaryContainer to colors.onPrimaryContainer
                            CoverlessTagTone.METADATA -> colors.secondaryContainer to colors.onSecondaryContainer
                            CoverlessTagTone.TAG -> colors.surfaceContainerHigh to colors.onSurface
                        }
                        CatalogTagPill(pill.text, containerColor, contentColor)
                    }
                }
            }
            if (summary != null) {
                Text(
                    text = summary,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CatalogTagPill(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact pills for vertical list rows: authors first, then concise status/tag hints. */
internal fun listRowCatalogPills(item: MediaItem): List<CoverlessCatalogPill> = buildList {
    val authors = item.authors.map(String::trim).filter(String::isNotEmpty).distinct()
    authors.take(2).forEach { author ->
        add(CoverlessCatalogPill(author, CoverlessTagTone.AUTHOR))
    }
    val seen = authors.map(String::lowercase).toMutableSet()
    fun addMeta(raw: String?) {
        val text = raw?.trim()?.takeIf(String::isNotEmpty) ?: return
        if (seen.add(text.lowercase())) add(CoverlessCatalogPill(text, CoverlessTagTone.METADATA))
    }
    addMeta(item.status)
    addMeta(item.category)
    addMeta(item.latestChapterTitle)
    item.tags.asSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .filter { seen.add(it.lowercase()) }
        .take(3)
        .forEach { tag -> add(CoverlessCatalogPill(tag, CoverlessTagTone.TAG)) }
}

internal fun catalogCoverRatio(kind: MediaKind): Float = if (kind == MediaKind.FILM) 16f / 9f else 4f / 5f

/** An overlaid caption shares its cover edge; below-cover metadata remains outside the clip. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MediaCatalogCard(item: MediaItem, images: SessionImages, transitions: SharedTransitionScope,
    shareCovers: Boolean, listLayout: Boolean, onItem: () -> Unit, onTitle: () -> Unit, onAuthors: () -> Unit,
    onPluginDetails: (() -> Unit)?, modifier: Modifier = Modifier,
    cardTitleLayout: CatalogCardTitleLayout = CatalogCardTitleLayout.OVERLAY,
    coverRadiusDp: Int = CatalogDisplaySettings.DefaultCoverRadiusDp,
    titleWithCover: Boolean = false,
    coverPlaceholder: CatalogCoverArt = CatalogCoverArt(), enabled: Boolean = true) {
    val coverShape = RoundedCornerShape(coverRadiusDp.dp)
    val rim = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
    val active = enabled && LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val captionId = remember(images, item.id, item.coverUrl) { Any() }
    val landscape = item.id.kind == MediaKind.FILM
    val ratio = catalogCoverRatio(item.id.kind)
    // Use the painter's own fade, including its instant memory-hit path. A failed
    // request releases the caption permanently for this mount, even during retry.
    val syncTitle = titleWithCover && !item.coverUrl.isNullOrBlank() &&
        (listLayout || cardTitleLayout == CatalogCardTitleLayout.BELOW)
    var arrival by remember(images, item.id, item.coverUrl, listLayout, syncTitle) { mutableStateOf<State<Float>?>(null) }
    val revealTitle: ((State<Float>) -> Unit)? = if (syncTitle && arrival == null) ({ arrival = it }) else null
    val captionLayer = if (syncTitle) {
        Modifier.graphicsLayer { alpha = arrival?.value ?: 0f }
            .then(if (arrival == null) Modifier.clearAndSetSemantics {} else Modifier)
    } else Modifier
    val authors = item.authors.joinToString(", ")
    val titleLabel = stringResource(Res.string.media_catalog_full_title)
    val authorLabel = stringResource(Res.string.media_catalog_full_authors)
    val openLabel = stringResource(Res.string.media_catalog_open_work)
    val showCover = if (item.coverUrl.isNullOrBlank()) null else rememberCoverActions(item, images, active, onPluginDetails)
    val coverLabel = if (showCover != null) stringResource(Res.string.catalog_cover_actions) else null
    val activation = modifier.fillMaxWidth().catalogKeys(active, onTitle, showCover).combinedClickable(enabled = active,
        onClickLabel = openLabel, role = Role.Button,
        onLongClick = showCover, onLongClickLabel = coverLabel,
        interactionSource = remember { MutableInteractionSource() }, indication = null,
        onClick = { if (active) onItem() }).semantics(mergeDescendants = false) {
        customActions = buildList {
            if (item.title.isNotBlank()) add(CustomAccessibilityAction(titleLabel) {
                if (active) onTitle()
                active
            })
            if (authors.isNotBlank()) add(CustomAccessibilityAction(authorLabel) {
                if (active) onAuthors()
                active
            })
        }
    }
    if (listLayout) {
        val rowPills = remember(item, cardTitleLayout) {
            val pills = listRowCatalogPills(item)
            if (cardTitleLayout == CatalogCardTitleLayout.OVERLAY) {
                pills.filterNot { it.tone == CoverlessTagTone.AUTHOR }
            } else pills
        }
        Surface(
            modifier = activation,
            shape = MaterialTheme.shapes.large,
            color = colors.surface,
            border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaCover(
                    item,
                    images,
                    transitions,
                    shareCovers,
                    Modifier.width(if (landscape) EviloLayout.CatalogListVideoCoverWidth else EviloLayout.CatalogListCoverWidth)
                        .aspectRatio(ratio),
                    onPluginDetails, shape = coverShape, coverPlaceholder = coverPlaceholder, onTitleReady = revealTitle,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    horizontalAlignment = Alignment.Start,
                ) {
                    CatalogText(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        lines = 2,
                        modifier = captionLayer,
                        author = false,
                        textAlign = TextAlign.Start,
                        contentAlignment = Alignment.CenterStart,
                        identity = captionId, onItem = onItem, enabled = active && (!syncTitle || arrival != null),
                    )
                    if (rowPills.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowPills.forEach { pill ->
                                val (containerColor, contentColor) = when (pill.tone) {
                                    CoverlessTagTone.AUTHOR -> colors.primaryContainer to colors.onPrimaryContainer
                                    CoverlessTagTone.METADATA -> colors.secondaryContainer to colors.onSecondaryContainer
                                    CoverlessTagTone.TAG -> colors.surfaceContainerHigh to colors.onSurface
                                }
                                CatalogTagPill(pill.text, containerColor, contentColor)
                            }
                        }
                    }
                }
            }
        }
    } else if (cardTitleLayout == CatalogCardTitleLayout.OVERLAY) {
        Box(activation.border(EviloLayout.BorderWidth, rim, coverShape).clip(coverShape)) {
            MediaCover(item, images, transitions, shareCovers,
                Modifier.fillMaxWidth().aspectRatio(ratio), onPluginDetails, shape = coverShape,
                coverPlaceholder = coverPlaceholder, titleWithCover = titleWithCover,
                fallbackCaption = { style ->
                    EviloEllipsisText(item.title, style = style, maxLines = 2, color = colors.onSurface,
                        identity = captionId, enabled = active, parentTap = onItem, copyOnHold = true)
                }) {
                Box(
                    Modifier.fillMaxWidth().align(Alignment.BottomStart)
                        .background(Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.32f to Color.Black.copy(alpha = 0.64f),
                            1f to Color.Black.copy(alpha = 0.84f),
                        ))
                        .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small)
                        .padding(top = EviloSpacing.Large),
                ) {
                    EviloEllipsisText(item.title, Modifier.fillMaxWidth(), color = Color.White,
                        style = MaterialTheme.typography.titleSmall, maxLines = 2, identity = captionId,
                        enabled = active, parentTap = onItem, copyOnHold = true)
                }
            }
        }
    } else {
        Column(activation, verticalArrangement = Arrangement.spacedBy(EviloLayout.CatalogCoverTitleGap)) {
            MediaCover(item, images, transitions, shareCovers,
                Modifier.fillMaxWidth().aspectRatio(ratio)
                    .border(EviloLayout.BorderWidth, rim, coverShape), onPluginDetails, shape = coverShape,
                coverPlaceholder = coverPlaceholder, onTitleReady = revealTitle)
            Column(captionLayer.fillMaxWidth().padding(bottom = EviloSpacing.ExtraSmall),
                verticalArrangement = Arrangement.spacedBy(EviloLayout.CatalogTitleAuthorGap),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val captionEnabled = active && (!syncTitle || arrival != null)
                CatalogText(item.title, MaterialTheme.typography.titleSmall, 2, author = false,
                    identity = captionId, enabled = captionEnabled, onItem = onItem)
                CatalogText(authors, MaterialTheme.typography.bodySmall, 1, author = true,
                    identity = captionId, enabled = captionEnabled, onItem = onItem)
            }
        }
    }
}

@Composable
internal fun CatalogText(
    text: String,
    style: TextStyle,
    lines: Int,
    author: Boolean,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
    contentAlignment: Alignment = Alignment.Center,
    identity: Any? = Unit,
    enabled: Boolean = true,
    onItem: (() -> Unit)? = null,
) {
    val slotHeight = with(LocalDensity.current) { style.lineHeight.toDp() * lines }
    Box(modifier.fillMaxWidth().heightIn(min = slotHeight), contentAlignment = contentAlignment) {
        EviloEllipsisText(text, Modifier.fillMaxWidth(), style = style.copy(lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.None,
            mode = LineHeightStyle.Mode.Minimum)),
            color = if (author) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = lines, textAlign = textAlign, identity = identity, enabled = enabled,
            parentTap = onItem, copyOnHold = !author && onItem != null)
    }
}
