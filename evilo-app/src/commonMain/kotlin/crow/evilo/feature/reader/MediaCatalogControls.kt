package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.search.SearchHistoryScope
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaMetadataLimits
import crow.evilo.model.isMediaMetadataText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import crow.evilo.ui.EviloGlassSurface
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSearchHistoryChips
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloSheetProperties
import org.jetbrains.compose.resources.stringResource

internal enum class MediaCatalogSort { SOURCE, TITLE_ASCENDING, TITLE_DESCENDING }

internal enum class MediaDetailField { STATUS, ALIAS, UPDATED, POPULARITY, REGION, CATEGORY, ACCESS, LATEST_CHAPTER }

/** An explicit custom entry uses [customLabel] instead of a localized [field]. */
internal data class MediaDetailMetadata(val field: MediaDetailField?, val value: String, val customLabel: String? = null) {
    init { require((field == null) != (customLabel == null)) }
}

// Omit common URL/credential spellings; this does not establish that plugin text contains no secrets.
private val detailAddressOrCredential = Regex(
    "(?:[a-z][a-z0-9+.-]*://|www\\.|(?:token|secret|authorization|cookie|password)\\s*[:=])",
    RegexOption.IGNORE_CASE,
)
private val detailAliasWhitespace = Regex("\\s+")
private val legacyDetailDate = Regex("\\d{4}-\\d{2}-\\d{2}(?:[T ]\\d{2}:\\d{2}(?::\\d{2})?(?:\\.\\d+)?(?:Z|[+-]\\d{2}:?\\d{2})?)?")

/** Usable typed values take precedence per field. Legacy fallback only reads known presentation keys. */
internal fun mediaDetailMetadata(item: MediaItem): List<MediaDetailMetadata> {
    fun typedText(value: String?, maxLength: Int = MediaMetadataLimits.TEXT_LENGTH): String? = value?.takeIf {
        isMediaMetadataText(it, maxLength) && !it.contains(detailAddressOrCredential)
    }?.trim()

    fun legacyText(value: String?): String? = value?.trim()?.takeIf {
        it.isNotEmpty() && it.length <= 512 && it.none { c -> c < ' ' || c == '\u007f' } &&
            !it.contains(detailAddressOrCredential)
    }

    fun legacyName(raw: String?): String? {
        if (raw == null) return null
        val json = try { Json.parseToJsonElement(raw) } catch (_: IllegalArgumentException) { null }
        val value = when (json) {
            is JsonObject -> (json["name"] as? JsonPrimitive)?.contentOrNull
            is JsonPrimitive -> json.contentOrNull
            else -> if (json == null && raw.trim().firstOrNull() !in listOf('{', '[', '"')) raw else null
        }
        return legacyText(value)?.takeUnless { it.toDoubleOrNull() != null || it in setOf("null", "true", "false") }
    }

    fun aliasIdentity(value: String) = value.trim().replace(detailAliasWhitespace, " ").lowercase()
    val seenAliases = mutableSetOf(aliasIdentity(item.title))
    val typedAliases = item.aliases.take(MediaMetadataLimits.ALIAS_COUNT).mapNotNull { typedText(it) }
        .filter { seenAliases.add(aliasIdentity(it)) }
    fun legacyAliases(raw: String?): List<String> {
        if (raw == null || raw.length > 8192 || raw.contains(detailAddressOrCredential)) return emptyList()
        val json = try { Json.parseToJsonElement(raw) } catch (_: IllegalArgumentException) { null }
        val values = when (json) {
            is kotlinx.serialization.json.JsonArray -> json.mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.contentOrNull }
            is JsonPrimitive -> if (json.isString) listOfNotNull(json.contentOrNull) else emptyList()
            else -> if (json == null && raw.trim().firstOrNull() !in listOf('{', '[', '"')) listOf(raw) else emptyList()
        }
        val splitValues = if (json is kotlinx.serialization.json.JsonArray) values
            else values.flatMap { it.split(',', '，', ';', '；', '|', '、', '\n', '\r') }
        return splitValues.mapNotNull(::legacyText).filter { seenAliases.add(aliasIdentity(it)) }.take(32)
    }

    return buildList {
        fun addField(field: MediaDetailField, value: () -> String?) {
            if (none { it.field == field }) value()?.let { add(MediaDetailMetadata(field, it)) }
        }
        addField(MediaDetailField.STATUS) { typedText(item.status) }
        typedAliases.forEach { add(MediaDetailMetadata(MediaDetailField.ALIAS, it)) }
        addField(MediaDetailField.UPDATED) { item.updatedAt?.toString() }
        addField(MediaDetailField.POPULARITY) { item.popularity?.takeIf { it >= 0 }?.toString() }
        addField(MediaDetailField.REGION) { typedText(item.region) }
        addField(MediaDetailField.CATEGORY) { typedText(item.category) }
        addField(MediaDetailField.ACCESS) { typedText(item.accessLabel) }
        addField(MediaDetailField.LATEST_CHAPTER) { typedText(item.latestChapterTitle) }

        for (prefix in listOf("copymanga", "hotmanga")) {
            fun value(key: String) = item.extensions["$prefix.$key"]
            addField(MediaDetailField.STATUS) { legacyName(value("status")) }
            if (typedAliases.isEmpty()) {
                legacyAliases(value("alias")).forEach { add(MediaDetailMetadata(MediaDetailField.ALIAS, it)) }
            }
            addField(MediaDetailField.UPDATED) { legacyText(value("datetime_updated"))?.takeIf(legacyDetailDate::matches) }
            addField(MediaDetailField.POPULARITY) { value("popular")?.toLongOrNull()?.takeIf { it >= 0 }?.toString() }
            addField(MediaDetailField.REGION) { legacyName(value("region")) }
            addField(MediaDetailField.CATEGORY) { legacyName(value("reclass")) }
            addField(MediaDetailField.ACCESS) { legacyName(value("free_type")) }
            addField(MediaDetailField.LATEST_CHAPTER) { legacyText(value("last_chapter_name")) ?: legacyName(value("last_chapter")) }
        }

        addAll(item.customMetadata.take(MediaMetadataLimits.CUSTOM_ENTRY_COUNT).mapNotNull { entry ->
            val label = typedText(entry.label, MediaMetadataLimits.CUSTOM_LABEL_LENGTH) ?: return@mapNotNull null
            val value = typedText(entry.value, MediaMetadataLimits.CUSTOM_VALUE_LENGTH) ?: return@mapNotNull null
            if ("$label: $value".contains(detailAddressOrCredential)) return@mapNotNull null
            MediaDetailMetadata(field = null, value = value, customLabel = label)
        }.distinct())
    }
}

@Composable
internal fun mediaDetailFieldLabel(field: MediaDetailField): String = stringResource(when (field) {
    MediaDetailField.STATUS -> Res.string.media_detail_status
    MediaDetailField.ALIAS -> Res.string.media_detail_alias
    MediaDetailField.UPDATED -> Res.string.media_detail_updated
    MediaDetailField.POPULARITY -> Res.string.media_detail_popularity
    MediaDetailField.REGION -> Res.string.media_detail_region
    MediaDetailField.CATEGORY -> Res.string.media_detail_category
    MediaDetailField.ACCESS -> Res.string.media_detail_access
    MediaDetailField.LATEST_CHAPTER -> Res.string.media_detail_latest_chapter
})

@Composable
internal fun MediaCatalogSearch(query: String, onQuery: (String) -> Unit, onSearch: (String) -> Unit,
    onClose: () -> Unit, focusRequester: FocusRequester, historyScope: SearchHistoryScope?) {
    val active = LocalEviloPageActive.current
    val keyboard = LocalSoftwareKeyboardController.current
    val history = LocalEviloSearchHistory.current
    val entries = history?.entries?.collectAsState()?.value.orEmpty()
    val latestActive by androidx.compose.runtime.rememberUpdatedState(active)
    val latestClose by androidx.compose.runtime.rememberUpdatedState(onClose)
    // The modifier reaches TextField itself, not its non-focusable layout wrapper.
    LaunchedEffect(active, focusRequester) {
        if (active) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    crow.evilo.ui.EviloSearchTransferHost(Modifier.fillMaxWidth()) {
        val transfer = crow.evilo.ui.LocalEviloSearchTransfer.current
        Column(Modifier.fillMaxWidth().padding(top = EviloSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            EviloSearchField(query, onQuery, stringResource(Res.string.source_search_hint), Modifier.fillMaxWidth(),
                onSearch = { term -> if (active) onSearch(term) }, historyScope = historyScope, showHistory = false,
                searchIconActionable = true,
                onClose = { if (latestActive) { transfer?.cancel(); latestClose() } },
                closeContentDescription = stringResource(Res.string.media_catalog_close_search),
                focusRequester = if (active) focusRequester else null,
                transparentContainer = true)
            if (historyScope != null && history != null) EviloSearchHistoryChips(entries[historyScope].orEmpty(),
                onPick = { term -> if (active) { onQuery(term); onSearch(term) } },
                onRemove = { term -> if (active) history.remove(historyScope, term) },
                onClear = { if (active) history.clear(historyScope) }, enabled = active)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaCatalogFloatingControls(position: Int, itemCount: Int, filtered: Boolean, hasSavedPosition: Boolean,
    onJump: () -> Unit, onFilter: () -> Unit, onSearch: () -> Unit, modifier: Modifier = Modifier,
    showSearch: Boolean = true, showProviderFilters: Boolean = false) {
    val active = LocalEviloPageActive.current
    var hintVisible by remember { mutableStateOf(false) }
    var hintHeld by remember { mutableStateOf(false) }
    var positionBounds by remember { mutableStateOf<Rect?>(null) }
    val latestActive by rememberUpdatedState(active)
    val latestJump by rememberUpdatedState(onJump)
    val hint = stringResource(Res.string.media_catalog_page_hint)
    val jumpLabel = stringResource(if (hasSavedPosition) Res.string.media_catalog_restore_position else Res.string.media_catalog_top)
    val filterLabel = stringResource(Res.string.media_detail_provider_filters)
    val filterState = stringResource(Res.string.media_detail_provider_filters_active)
    EviloGlassSurface(modifier.widthIn(max = EviloLayout.ToastMaxWidth)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            if (itemCount > 0) {
                Box(Modifier.weight(1f).heightIn(min = EviloLayout.MinimumTouchTarget)
                    .onGloballyPositioned {
                        val positioned = it.boundsInWindow()
                        if (hintVisible && positionBounds != positioned) hintVisible = false
                        positionBounds = positioned
                    }.pointerInput(active) {
                        if (active) detectTapGestures(
                            onPress = {
                                try { tryAwaitRelease() }
                                finally { hintVisible = false; hintHeld = false }
                            },
                            onTap = {},
                            onDoubleTap = { if (latestActive) { hintVisible = false; latestJump() } },
                            onLongPress = { if (latestActive) { hintHeld = true; hintVisible = true } },
                        )
                    }.semantics {
                        role = Role.Button
                        this.onClick(label = hint) { hintHeld = false; hintVisible = active; active }
                        customActions = listOf(CustomAccessibilityAction(jumpLabel) { if (active) onJump(); active })
                    }, contentAlignment = AbsoluteAlignment.CenterLeft) {
                    val colors = MaterialTheme.colorScheme
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        Text(stringResource(Res.string.media_catalog_position_label), Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Surface(shape = CircleShape, color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer) {
                            Text(position.coerceIn(1, itemCount).toString(),
                                Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    crow.evilo.ui.EviloFullTextTooltip(hint, onDismiss = { hintVisible = false },
                        anchorBounds = positionBounds, visible = hintVisible && active,
                        held = hintHeld, timeoutMillis = if (hintHeld) null else 10_000L)
                }
            }
            if (showProviderFilters) IconButton(
                onClick = onFilter,
                enabled = active,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget)
                    .semantics { if (filtered) stateDescription = filterState },
            ) {
                Icon(EviloIcons.Tune, filterLabel, tint = if (filtered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            if (showSearch) IconButton(
                onClick = onSearch,
                enabled = active,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Search, stringResource(Res.string.source_search))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaCatalogMetadata(text: String, style: TextStyle, lines: Int, onClick: () -> Unit, onOpen: () -> Unit,
    modifier: Modifier = Modifier, author: Boolean = false) {
    val active = LocalEviloPageActive.current
    val slotHeight = with(LocalDensity.current) { style.lineHeight.toDp() * lines }
    crow.evilo.ui.EviloEllipsisText(text, modifier.fillMaxWidth().heightIn(min = slotHeight),
        style = style.copy(lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None, mode = LineHeightStyle.Mode.Minimum)),
        color = if (author) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = lines, textAlign = TextAlign.Center, enabled = active, onClick = onClick)
}

@Suppress("DEPRECATION")
@Composable
internal fun MediaCatalogFullText(text: String, author: Boolean, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val toasts = LocalEviloToastState.current
    val copiedMessage = stringResource(Res.string.media_catalog_copied)
    crow.evilo.ui.EviloFullTextTooltip(
        text = text,
        onDismiss = onDismiss,
        title = stringResource(if (author) Res.string.media_catalog_full_authors else Res.string.media_catalog_full_title),
        copyLabel = stringResource(Res.string.media_catalog_copy),
        onCopy = {
            clipboard.setText(AnnotatedString(text))
            toasts.show(copiedMessage)
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaDetailMetadataCapsules(metadata: List<MediaDetailMetadata>, chapterCount: String?, modifier: Modifier = Modifier) {
    // Capsules present at first composition are static; ones added by a later response fade in.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled = true }
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        metadata.forEach { entry ->
            key(entry) {
                val label = entry.customLabel ?: mediaDetailFieldLabel(checkNotNull(entry.field))
                MediaDetailMetadataCapsule("$label: ${entry.value}", entry, settled)
            }
        }
        chapterCount?.let { key("chapter-count") { MediaDetailMetadataCapsule(it, "chapter-count", settled) } }
    }
}

@Composable
private fun MediaDetailMetadataCapsule(text: String, identity: Any, entering: Boolean) {
    val colors = crow.evilo.ui.historyCapsuleColors("work-metadata", LocalEviloDarkTheme.current)
    val alpha = remember { androidx.compose.animation.core.Animatable(if (entering) 0f else 1f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, crow.evilo.ui.EviloMotion.componentSpec()) }
    Surface(Modifier.graphicsLayer { this.alpha = alpha.value }, shape = androidx.compose.foundation.shape.CircleShape,
        color = colors.container, contentColor = colors.content) {
        crow.evilo.ui.EviloEllipsisText(text = text,
            modifier = Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            style = MaterialTheme.typography.labelSmall, maxLines = 1, identity = identity,
            enabled = LocalEviloPageActive.current)
    }
}
