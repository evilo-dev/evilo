package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloPlaceholder
import crow.evilo.ui.rememberEviloShimmer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import crow.evilo.ui.eviloVerticalEdgeFade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.intl.Locale
import crow.evilo.app.resources.*
import crow.evilo.model.MediaItem
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterOption
import crow.evilo.plugin.api.PluginFilterOptionQuery
import crow.evilo.plugin.api.PluginFilterOptions
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginLabel
import crow.evilo.plugin.api.isPluginFilterEnabled
import crow.evilo.plugin.api.optionDependencyIds
import crow.evilo.plugin.api.resolvePluginFilterOptionDraft
import crow.evilo.plugin.api.resolvePluginFilters
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSheetHeading
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSoftHeading
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.math.round

/** Project only working controls. Older plugins exposed transport page size as their only
 * "filter"; it doesn't narrow the catalog and its default still belongs to the plugin. */
internal fun PluginConfiguration.workFilterGroups(canLoadOptions: Boolean): List<PluginFilterGroup> {
    val visible = mutableSetOf<String>()
    return groups.mapNotNull { group ->
        val fields = group.fields.filter { field ->
            if (field.scope != PluginFilterScope.PROVIDER || !visible.containsAll(field.optionDependencyIds())) return@filter false
            val usable = when (field.control) {
                PluginFilterControl.CHOICE -> if (field.dynamicOptions) canLoadOptions else field.options.isNotEmpty()
                PluginFilterControl.RANGE -> field.max - field.min >= field.step &&
                    !(group.id == "requests" && field.id == "page-size" && !field.required)
                PluginFilterControl.UNKNOWN -> false
                else -> true
            }
            if (usable) visible += field.id
            usable
        }
        group.copy(fields = fields).takeIf { fields.isNotEmpty() }
    }
}

internal fun interface PluginFilterOptionLoader {
    suspend fun load(query: PluginFilterOptionQuery, draft: Map<String, PluginFilterValue>): PluginFilterOptions
    fun cached(query: PluginFilterOptionQuery, draft: Map<String, PluginFilterValue>): PluginFilterOptions? = null
}

private fun optionDraft(configuration: PluginConfiguration, fieldId: String, activeDraft: Map<String, PluginFilterValue>) = try {
    resolvePluginFilterOptionDraft(configuration, PluginFilterOptionQuery(fieldId), activeDraft)
} catch (_: IllegalArgumentException) {
    null
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilterChoices(field: PluginFilterField, options: List<PluginFilterOption>, selected: List<String>,
    enabled: Boolean, onSelection: (List<String>) -> Unit) {
    val hasDefault = !field.defaultValue?.choiceIds.isNullOrEmpty()
    if (!field.multiple && hasDefault && options.size in 2..3) {
        EviloSingleChoice(field.label.text(), selected.singleOrNull(), options.map { it.id to it.label.text() },
            enabled, onSelect = { if (it != null) onSelection(listOf(it)) })
        return
    }
    val showAny = !field.required && !hasDefault
    val count = options.size + if (showAny) 1 else 0
    val anyLabel = stringResource(Res.string.media_catalog_filter_any)
    val labels = options.map { it.label.text() }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    // A long translated label can wrap between words without widening every option.
    // Bound a single unbroken provider string so it cannot force a 64-row layout.
    val minWidth = remember(labels, anyLabel, showAny, measurer, style, density) {
        val words = (if (showAny) labels + anyLabel else labels).flatMap { it.split(' ') }
        val widest = words.maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
        val scale = density.fontScale.coerceAtLeast(1f)
        (with(density) { widest.toDp() } + EviloSpacing.Small * 2 + EviloLayout.BorderWidth * 2)
            .coerceIn(72.dp * scale, 144.dp * scale)
    }
    // Keep the partial last row on the same tracks. The sheet owns scrolling.
    BoxWithConstraints(Modifier.fillMaxWidth().then(if (!field.multiple) Modifier.selectableGroup() else Modifier)) {
        val gap = EviloSpacing.Small
        val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, count.coerceIn(1, 6))
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (start in 0 until count step columns) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(columns) { column ->
                        val index = start + column
                        val cell = Modifier.weight(1f).fillMaxHeight()
                        if (index >= count) Spacer(Modifier.weight(1f))
                        else if (index == 0 && showAny) {
                            FilterPill(anyLabel, selected.isEmpty(), enabled, field.multiple, cell) { onSelection(emptyList()) }
                        } else {
                            val optionIndex = if (showAny) index - 1 else index
                            val option = options[optionIndex]
                            val chosen = option.id in selected
                            key(option.id) {
                                FilterPill(labels[optionIndex], chosen,
                                    enabled && (chosen || !field.multiple || selected.size < 64), field.multiple, cell) {
                                    val ids = when {
                                        chosen && field.multiple -> selected - option.id
                                        field.multiple -> selected + option.id
                                        else -> listOf(option.id)
                                    }
                                    if (ids != selected) onSelection(ids)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, chosen: Boolean, enabled: Boolean, multiple: Boolean,
    modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(when {
        !chosen -> colors.surface
        enabled -> colors.primary
        else -> colors.primaryContainer
    }, EviloMotion.componentSpec(), label = "choice-fill")
    val stroke by animateColorAsState(if (chosen) colors.primary else colors.outlineVariant.copy(alpha = .6f),
        EviloMotion.componentSpec(), label = "choice-outline")
    val ink by animateColorAsState(when {
        !enabled -> colors.onSurface.copy(alpha = .38f)
        chosen -> colors.onPrimary
        else -> colors.onSurfaceVariant
    }, EviloMotion.componentSpec(), label = "choice-ink")
    val shape = MaterialTheme.shapes.small
    Row(modifier.heightIn(min = EviloLayout.MinimumTouchTarget)
        .clip(shape).background(fill).border(EviloLayout.BorderWidth, stroke, shape)
        .then(if (multiple) Modifier.toggleable(chosen, enabled, Role.Checkbox) { onClick() }
            else Modifier.selectable(chosen, enabled, Role.RadioButton, onClick = onClick))
        .padding(EviloSpacing.Small),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FilterHeading(field: PluginFilterField) {
    // Hints affect the glyph only. Controls, choices and labels always come from the provider.
    val icon = when (field.id.lowercase()) {
        "region", "country", "area" -> EviloIcons.Browse
        "status", "availability" -> EviloIcons.CheckCircle
        "sort", "order" -> EviloIcons.Episodes
        "direction" -> EviloIcons.Down
        else -> when {
            field.dynamicOptions -> EviloIcons.Folder
            field.control == PluginFilterControl.TEXT -> EviloIcons.Search
            else -> EviloIcons.Tune
        }
    }
    EviloSoftHeading(icon, field.label.text())
    field.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Keep the provider's selections and invalidations authoritative even on a full 64-option page. */
internal fun mergeOptionMatches(response: PluginFilterOptions, local: List<PluginFilterOption>,
    localSearch: Boolean, selected: List<String>): List<PluginFilterOption> {
    if (local.isEmpty()) return response.options
    if (localSearch) {
        val matches = local.mapTo(mutableSetOf()) { it.id }
        return response.options.filter { it.id in selected || it.id in matches }
    }
    val pinned = response.options.filter { it.id in selected }
    val byId = response.options.associateBy { it.id }
    val extra = local.filterNot { it.id in response.unavailableChoiceIds }.map { byId[it.id] ?: it }
    return (pinned + extra + response.options).distinctBy { it.id }.take(64)
}

@Composable
private fun DynamicPluginFilterChoices(field: PluginFilterField, selected: List<String>, draft: Map<String, PluginFilterValue>?,
    enabled: Boolean, loader: PluginFilterOptionLoader, onSelection: (List<String>) -> Unit,
    onResult: (Map<String, PluginFilterValue>, PluginFilterOptions, Boolean) -> Unit, initiallyExpanded: Boolean = false) {
    var expanded by remember { mutableStateOf(selected.isNotEmpty() || initiallyExpanded) }
    val parents = draft?.minus(field.id)
    var term by remember(parents) { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    val loadingOptions = enabled && (expanded || selected.isNotEmpty()) && draft != null
    val initialQuery = remember(field.id) { PluginFilterOptionQuery(field.id) }
    // Preserve the original provider labels as an index only within this dependency set.
    val cached = remember(loader, draft, initialQuery, attempt) {
        if (draft != null) loader.cached(initialQuery, draft) else null
    }
    var initial by remember(parents, loader) { mutableStateOf(cached) }
    val searchable = (initial?.options?.size ?: 0) > 10
    val local = remember(initial, term) {
        if (term.isBlank()) emptyList() else matchingFilterOptions(initial?.options.orEmpty(), term)
    }
    // For an already visible category use the cached provider result, including when
    // 爱情 matches 愛情. Unknown terms and potentially truncated sets still go to the plugin.
    val localSearch = local.isNotEmpty() && (initial?.options?.size ?: 0) < 64
    val query = if (localSearch) initialQuery else PluginFilterOptionQuery(field.id, term.trim())
    var result by remember(parents, query, loader, attempt) {
        mutableStateOf(if (query.term.isEmpty()) cached?.let { Result.success(it) } else null)
    }
    val latestResultHandler by rememberUpdatedState(onResult)
    LaunchedEffect(draft, query, attempt, loadingOptions, loader) {
        val requested = draft?.takeIf { loadingOptions } ?: return@LaunchedEffect
        if (query.term.isNotEmpty()) delay(250)
        try {
            val options = if (query.term.isEmpty() && cached != null) cached else loader.load(query, requested)
            currentCoroutineContext().ensureActive()
            if (query.term.isEmpty()) initial = options
            result = Result.success(options)
            latestResultHandler(requested, options, query.term.isEmpty())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            result = Result.failure(failure)
        }
    }
    val response = result?.getOrNull()
    val options = remember(response, local, localSearch, selected) {
        response?.let { mergeOptionMatches(it, local, localSearch, selected) }
    }
    // An empty unfiltered response means this field does not apply, not a failed search.
    val unavailable = options?.isEmpty() == true && term.isBlank() && selected.isEmpty() && !searchable
    crow.evilo.ui.EviloBarTransition(!unavailable) {
        Column(Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            FilterHeading(field)
            if (!expanded) {
                TextButton(onClick = { expanded = true }, enabled = enabled,
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)) {
                    Text(stringResource(Res.string.plugin_filter_options_show))
                }
                return@Column
            }
            if (searchable || term.isNotEmpty()) {
                crow.evilo.ui.EviloSearchField(term, { input -> term = input.filter { it >= ' ' && it != '\u007f' }.take(120) },
                    hint = stringResource(Res.string.media_catalog_filter_search, field.label.text()),
                    modifier = Modifier.fillMaxWidth(), enabled = enabled, showHistory = false)
            }
            val phase = when {
                draft == null || result?.isFailure == true -> MediaLoadPhase.ERROR
                options == null -> MediaLoadPhase.LOADING
                options.isEmpty() -> MediaLoadPhase.EMPTY
                else -> MediaLoadPhase.CONTENT
            }
            EviloContentTransition(phase to options, contentKey = { it.first }, inlineContent = true,
                label = "filter-options", modifier = Modifier.fillMaxWidth()) { (state, displayed) ->
                val interactive = enabled && LocalEviloPageActive.current
                when (state) {
                    MediaLoadPhase.ERROR -> Column {
                        Text(stringResource(Res.string.plugin_filter_options_failed), color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            if (draft != null) TextButton(onClick = { attempt++ }, enabled = interactive,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)) { Text(stringResource(Res.string.source_retry)) }
                            if (selected.isNotEmpty()) TextButton(onClick = { onSelection(emptyList()) }, enabled = interactive,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)) { Text(stringResource(Res.string.plan_filter_clear)) }
                        }
                    }
                    MediaLoadPhase.LOADING -> FilterChoicePlaceholders()
                    MediaLoadPhase.EMPTY -> Text(stringResource(Res.string.plugin_filter_options_empty), style = MaterialTheme.typography.bodySmall)
                    MediaLoadPhase.CONTENT -> FilterChoices(field, displayed.orEmpty(), selected, interactive, onSelection)
                }
            }
        }
    }
}

@Composable
private fun FilterChoicePlaceholders() {
    val loading = stringResource(Res.string.plugin_filter_options_loading)
    val shimmer = rememberEviloShimmer()
    Row(Modifier.fillMaxWidth().height(EviloLayout.MinimumTouchTarget).semantics { contentDescription = loading },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        listOf(.8f, 1.2f, 1f, .9f).forEach { width ->
            EviloPlaceholder(shimmer, Modifier.weight(width).height(EviloLayout.CompactActionHeight))
        }
    }
}

internal fun PluginLabel.resolveText(language: String, script: String = "", region: String = ""): String {
    if (localized.isEmpty()) return fallback
    val normalized = localized.entries.map { it.key.replace('_', '-') to it.value }
    val lang = language.lowercase()
    val preferred = buildList {
        if (lang.isNotEmpty()) {
            if (script.isNotEmpty() && region.isNotEmpty()) add("$lang-$script-$region")
            if (region.isNotEmpty()) add("$lang-$region")
            if (script.isNotEmpty()) add("$lang-$script")
            if (lang == "zh") {
                val hant = script.equals("Hant", ignoreCase = true) || region.uppercase() in setOf("TW", "HK", "MO")
                if (hant) {
                    add("zh-Hant"); add("zh-TW"); add("zh-HK"); add("zh-MO")
                } else {
                    add("zh-Hans"); add("zh-CN"); add("zh-SG")
                }
            }
            add(lang)
        }
    }.distinct()
    preferred.firstNotNullOfOrNull { tag -> normalized.firstOrNull { it.first.equals(tag, ignoreCase = true) }?.second }
        ?.let { return it }
    if (lang.isNotEmpty()) {
        normalized.firstOrNull { it.first.substringBefore('-').equals(lang, ignoreCase = true) }?.second
            ?.let { return it }
    }
    return fallback
}

@Composable
internal fun PluginLabel.text(): String {
    val locale = Locale.current
    return crow.evilo.ui.displayText(resolveText(locale.language, locale.script, locale.region))
}

/** Incomplete required values are allowed while editing; strict validation belongs to Apply. */
internal fun pluginFilterDraftValues(configuration: PluginConfiguration,
    values: Map<String, PluginFilterValue>): Map<String, PluginFilterValue> =
    configuration.groups.flatMap { it.fields }.filter { it.control != PluginFilterControl.UNKNOWN &&
        (it.scope != PluginFilterScope.LOCAL || it.localMetadataKey != null) }
        .mapNotNull { field -> (values[field.id] ?: field.defaultValue)?.let { field.id to it } }.toMap()

/** A source-only Reset must not modify hidden local filter values. */
internal fun pluginProviderFilterReset(configuration: PluginConfiguration,
    draft: Map<String, PluginFilterValue>): Map<String, PluginFilterValue> {
    val fields = configuration.groups.flatMap { it.fields }
    val providerIds = fields.filter { it.scope == PluginFilterScope.PROVIDER }.map { it.id }.toSet()
    return draft.filterKeys { it !in providerIds } +
        pluginFilterDraftValues(configuration, emptyMap()).filterKeys { it in providerIds }
}

/** Evaluate dependencies in declaration order so disabled parents cannot enable grandchildren. */
internal fun pluginFilterActiveDraft(configuration: PluginConfiguration,
    draft: Map<String, PluginFilterValue>): Map<String, PluginFilterValue> {
    val active = linkedMapOf<String, PluginFilterValue>()
    configuration.groups.flatMap { it.fields }.forEach { field ->
        if (field.control != PluginFilterControl.UNKNOWN &&
            (field.scope != PluginFilterScope.LOCAL || field.localMetadataKey != null) && isPluginFilterEnabled(field, active)) {
            draft[field.id]?.let { active[field.id] = it }
        }
    }
    return active
}

/** Changing a dependency invalidates dynamic selections, including through other dynamic fields. */
internal fun pluginFilterDraftAfterChange(configuration: PluginConfiguration, draft: Map<String, PluginFilterValue>,
    id: String, value: PluginFilterValue?): Map<String, PluginFilterValue> {
    val previous = pluginFilterActiveDraft(configuration, draft)
    val next = draft.toMutableMap()
    if (value == null) next.remove(id) else next[id] = value
    val active = mutableMapOf<String, PluginFilterValue>()
    val changed = mutableSetOf<String>()
    configuration.groups.flatMap { it.fields }.forEach { field ->
        if (field.control == PluginFilterControl.UNKNOWN || field.scope == PluginFilterScope.LOCAL && field.localMetadataKey == null)
            return@forEach
        val enabled = isPluginFilterEnabled(field, active)
        val dependenciesChanged = field.optionDependencyIds().any { it in changed }
        if (field.dynamicOptions && (dependenciesChanged || !enabled)) next.remove(field.id)
        if (enabled) next[field.id]?.let { active[field.id] = it }
        if (dependenciesChanged || previous[field.id] != active[field.id]) changed += field.id
    }
    return next
}

/** Plugin-local fields compare explicit returned metadata; no provider requests are implied. */
internal fun pluginLocalProjection(items: List<MediaItem>, configuration: PluginConfiguration,
    values: Map<String, PluginFilterValue>): List<MediaItem> {
    if (values.isEmpty() || items.isEmpty()) return items
    val fields = configuration.groups.flatMap { it.fields }.filter { it.scope == PluginFilterScope.LOCAL }
    return items.filter { item -> fields.all { field ->
        val value = values[field.id] ?: return@all true
        val key = field.localMetadataKey ?: return@all true
        val metadata = item.extensions[key]
        when (field.control) {
            PluginFilterControl.CHOICE -> value.choiceIds.isEmpty() || metadata in value.choiceIds
            PluginFilterControl.TEXT -> value.text.isNullOrBlank() || metadata?.contains(value.text.orEmpty(), true) == true
            PluginFilterControl.TOGGLE -> value.toggle == null || metadata?.toBooleanStrictOrNull() == value.toggle
            PluginFilterControl.RANGE -> value.number == null || metadata?.toDoubleOrNull() == value.number
            PluginFilterControl.UNKNOWN -> true
        }
    } }
}

// Desktop verticalScroll handles the wheel, but not mouse drags. An unclaimed mouse
// drag on the list would otherwise start dragging the sheet, even at its lower edge.
private fun Modifier.filterMouseScroll(scroll: ScrollState): Modifier = pointerInput(scroll) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.type != PointerType.Mouse) return@awaitEachGesture
        var dragging = false
        while (true) {
            val change = awaitPointerEvent().changes.singleOrNull { it.id == down.id } ?: break
            if (!change.pressed || change.isConsumed) break
            if (!dragging) {
                val delta = change.position - down.position
                // The sheet's mouse recognizer starts on the first move, well before touch slop.
                if (delta.y == 0f) continue
                if (kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) break
                dragging = true
            }
            scroll.dispatchRawDelta(change.previousPosition.y - change.position.y)
            change.consume()
        }
    }
}

// Consume only the list's unspent vertical motion. Let the handle and header drag the sheet normally.
private object FilterScrollBoundary : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(0f, available.y)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(0f, available.y)
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PluginFilterSheet(configuration: PluginConfiguration, committed: Map<String, PluginFilterValue>,
    sort: MediaCatalogSort, author: String, keyword: String,
    onApply: (MediaCatalogSort, String, String, Map<String, PluginFilterValue>) -> Unit,
    onCredential: (String, String, String) -> Unit = { _, _, _ -> }, onDismiss: () -> Unit,
    authorizedRequirements: Set<String> = emptySet(), onRevoke: (String) -> Unit = {},
    onRetryAccess: () -> Unit = {}, accessOnly: Boolean = false, providerOnly: Boolean = false,
    onQueryOptions: PluginFilterOptionLoader? = null,
    onNoChoices: () -> Unit = {}) {
    var draft by remember(configuration, committed) { mutableStateOf(pluginFilterDraftValues(configuration, committed)) }
    var draftSort by remember { mutableStateOf(sort) }
    var draftAuthor by remember { mutableStateOf(author) }
    var draftKeyword by remember { mutableStateOf(keyword) }
    var error by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val pageActive = LocalEviloPageActive.current
    val latestPageActive by rememberUpdatedState(pageActive)
    val enabled = pageActive && !closing
    val activeDraft = remember(configuration, draft) { pluginFilterActiveDraft(configuration, draft) }
    val groups = remember(configuration, providerOnly, onQueryOptions != null) {
        if (providerOnly) configuration.workFilterGroups(onQueryOptions != null) else configuration.groups
    }
    val dynamicFields = remember(groups) { groups.flatMap { it.fields }.filter { it.dynamicOptions } }
    var emptyFields by remember(groups, committed) { mutableStateOf(emptySet<String>()) }
    var resetIndex by remember { mutableStateOf(0) }
    val noChoices = providerOnly && groups.all { group -> group.fields.all { it.id in emptyFields } }
    var verifiedOptions by remember(configuration, committed) { mutableStateOf<Map<String, Map<String, PluginFilterValue>>>(emptyMap()) }
    val selectionsReady = dynamicFields.all { field ->
        if (activeDraft[field.id]?.choiceIds.isNullOrEmpty()) true
        else optionDraft(configuration, field.id, activeDraft)?.let { verifiedOptions[field.id] == it } == true
    }
    fun changeField(id: String, value: PluginFilterValue?) {
        val next = pluginFilterDraftAfterChange(configuration, draft, id, value)
        val nextActive = pluginFilterActiveDraft(configuration, next)
        verifiedOptions = verifiedOptions.filter { (fieldId, verified) ->
            optionDraft(configuration, fieldId, nextActive) == verified
        }
        emptyFields = emptyFields.intersect(verifiedOptions.keys)
        draft = next
        error = null
    }
    val accessError = stringResource(Res.string.plan_access_error)
    val filterError = stringResource(Res.string.plan_filter_error)
    fun dismiss() {
        if (noChoices) onNoChoices()
        onDismiss()
    }
    val cancel: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                try { sheet.hide(); if (!sheet.isVisible) dismiss() }
                finally { closing = false }
            }
        }
    }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (!closing) dismiss() }, sheetState = sheet,
            sheetMaxWidth = EviloLayout.SheetMaxWidth, sheetGesturesEnabled = !closing,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current, dismissOnBack = !closing, dismissOnOutside = !closing),
            containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
            contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
            scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
            dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
            tonalElevation = crow.evilo.ui.EviloElevation.Flat) {
            Column(Modifier.fillMaxWidth()) {
                val heading = Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large)
                if (providerOnly) {
                    EviloSheetHeading(EviloIcons.Tune, stringResource(Res.string.media_detail_provider_filters),
                        stringResource(Res.string.plan_cancel), cancel, modifier = heading, enabled = enabled)
                } else {
                    Text(stringResource(if (accessOnly) Res.string.plan_filter_access else Res.string.media_catalog_filter),
                        heading, style = MaterialTheme.typography.titleLarge)
                }
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .then(if (providerOnly) Modifier.nestedScroll(FilterScrollBoundary).filterMouseScroll(scroll)
                            .eviloVerticalEdgeFade(scroll, length = EviloSpacing.Large)
                            .verticalScroll(scroll, overscrollEffect = null)
                        else Modifier.verticalScroll(scroll))
                        .padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium)
                        .then(if (providerOnly) Modifier else Modifier.animateContentSize(EviloMotion.componentSpec())),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                ) {
                    if (!accessOnly) {
                    if (!providerOnly) {
                    Text(stringResource(Res.string.plan_filter_local), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        MediaCatalogSort.entries.forEach { option -> FilterChip(option == draftSort,
                            onClick = { draftSort = option }, enabled = enabled,
                            label = { Text(stringResource(when (option) {
                                MediaCatalogSort.SOURCE -> Res.string.media_catalog_sort_source
                                MediaCatalogSort.TITLE_ASCENDING -> Res.string.media_catalog_sort_title_ascending
                                MediaCatalogSort.TITLE_DESCENDING -> Res.string.media_catalog_sort_title_descending
                            })) }) }
                    }
                    val focusManager = LocalFocusManager.current
                    OutlinedTextField(
                        value = draftAuthor,
                        onValueChange = { draftAuthor = it.take(200) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = { Text(stringResource(Res.string.media_catalog_author)) },
                        trailingIcon = if (draftAuthor.isNotEmpty() && enabled) {
                            {
                                IconButton(
                                    onClick = { draftAuthor = "" },
                                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                ) {
                                    Icon(EviloIcons.Close, stringResource(Res.string.home_clear_search))
                                }
                            }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    )
                    OutlinedTextField(
                        value = draftKeyword,
                        onValueChange = { draftKeyword = it.take(200) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = { Text(stringResource(Res.string.media_catalog_keyword)) },
                        trailingIcon = if (draftKeyword.isNotEmpty() && enabled) {
                            {
                                IconButton(
                                    onClick = { draftKeyword = "" },
                                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                ) {
                                    Icon(EviloIcons.Close, stringResource(Res.string.home_clear_search))
                                }
                            }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    )
                    }
                    if (noChoices) Text(stringResource(Res.string.media_catalog_filter_no_choices),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    groups.forEach { group ->
                        val fields = group.fields.filter { it.control != PluginFilterControl.UNKNOWN &&
                            (it.scope != PluginFilterScope.LOCAL || it.localMetadataKey != null) }
                        if (fields.isEmpty()) return@forEach
                        if (!providerOnly || groups.size > 1 && fields.any { it.id !in emptyFields }) {
                            HorizontalDivider()
                            Text(group.label.text(), style = MaterialTheme.typography.titleMedium)
                        }
                        group.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall) }
                        fields.forEach { field -> key(field.id, resetIndex) {
                            val available = isPluginFilterEnabled(field, activeDraft)
                            val fieldEnabled = enabled && available
                            val value = draft[field.id] ?: field.defaultValue ?: PluginFilterValue()
                            fun select(ids: List<String>) {
                                changeField(field.id, PluginFilterValue(choiceIds = ids).takeIf { ids.isNotEmpty() })
                            }
                            if (field.dynamicOptions && available && onQueryOptions != null) {
                                val requestDraft = optionDraft(configuration, field.id, activeDraft)
                                DynamicPluginFilterChoices(field, value.choiceIds, requestDraft, fieldEnabled, onQueryOptions,
                                    onSelection = ::select,
                                    onResult = { requested, result, unfiltered ->
                                        val latest = optionDraft(configuration, field.id, pluginFilterActiveDraft(configuration, draft))
                                        if (latest == requested) {
                                            if (unfiltered) emptyFields = if (result.options.isEmpty()) emptyFields + field.id else emptyFields - field.id
                                            if (result.unavailableChoiceIds.isEmpty()) verifiedOptions += field.id to requested
                                            else select(draft[field.id]?.choiceIds.orEmpty() - result.unavailableChoiceIds)
                                        }
                                    }, initiallyExpanded = providerOnly)
                            } else if (!field.dynamicOptions || !available) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) { FilterHeading(field) }
                                        if (field.control == PluginFilterControl.TOGGLE) PluginFilterToggleControl(
                                            field.label.text(), value.toggle ?: false, fieldEnabled,
                                            onCheckedChange = { changeField(field.id, PluginFilterValue(toggle = it)) })
                                        if (field.control != PluginFilterControl.CHOICE && !field.required &&
                                            field.defaultValue == null && field.id in draft) {
                                            TextButton(onClick = { changeField(field.id, null) }, enabled = fieldEnabled,
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)) {
                                                Text(stringResource(Res.string.plan_filter_clear))
                                            }
                                        }
                                    }
                                    if (!available) Text(stringResource(Res.string.plan_filter_dependency),
                                        style = MaterialTheme.typography.bodySmall)
                                    else when (field.control) {
                                        PluginFilterControl.CHOICE -> FilterChoices(field, field.options, value.choiceIds,
                                            fieldEnabled, ::select)
                                        PluginFilterControl.RANGE -> PluginFilterRangeControl(field.label.text(), value.number ?: field.min,
                                            field.min, field.max, field.step, fieldEnabled,
                                            onNumberChange = { changeField(field.id, PluginFilterValue(number = it)) })
                                        PluginFilterControl.TEXT -> OutlinedTextField(value.text.orEmpty(),
                                            { changeField(field.id, PluginFilterValue(text = it.take(field.maxLength))) },
                                            Modifier.fillMaxWidth(), singleLine = true, enabled = fieldEnabled)
                                        else -> Unit
                                    }
                                }
                            }
                        } }
                    }
                    }
                    if (accessOnly) {
                        configuration.access.filter { requirement -> configuration.actions.any { action ->
                            action.id == requirement.actionId && action.kind == PluginAccessActionKind.SESSION_TOKEN
                        } }.forEach { requirement ->
                            Text(requirement.label.text(), style = MaterialTheme.typography.labelLarge)
                            val action = configuration.actions.firstOrNull { it.id == requirement.actionId }
                            if (action?.kind == PluginAccessActionKind.SESSION_TOKEN) {
                                var account by remember(action.id) { mutableStateOf("") }
                                var secret by remember(action.id) { mutableStateOf("") }
                                action.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall) }
                                Text(stringResource(Res.string.plan_access_session_only), style = MaterialTheme.typography.bodySmall)
                                action.grants.forEach { grant -> Text("${grant.origin}${grant.pathPrefix} · ${grant.methods.joinToString()} · ${grant.headerName}",
                                    style = MaterialTheme.typography.bodySmall) }
                                OutlinedTextField(account, { account = it.take(128) }, Modifier.fillMaxWidth(), enabled = enabled,
                                    label = { Text(stringResource(Res.string.plan_access_account)) }, singleLine = true)
                                OutlinedTextField(secret, { secret = it.take(4096) }, Modifier.fillMaxWidth(), enabled = enabled,
                                    label = { Text(stringResource(Res.string.plan_access_token)) }, singleLine = true,
                                    visualTransformation = PasswordVisualTransformation())
                                if (requirement.id in authorizedRequirements) {
                                    Text(stringResource(Res.string.plan_access_granted), style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                        TextButton(
                                            enabled = enabled,
                                            onClick = { onRevoke(requirement.id); secret = ""; account = "" },
                                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                        ) {
                                            Text(stringResource(Res.string.plan_access_revoke))
                                        }
                                        TextButton(
                                            enabled = enabled,
                                            onClick = {
                                                closing = true
                                                scope.launch {
                                                    try {
                                                        sheet.hide()
                                                        if (!sheet.isVisible && latestPageActive) { onDismiss(); onRetryAccess() }
                                                    } finally { closing = false }
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                        ) { Text(stringResource(Res.string.source_retry)) }
                                    }
                                }
                                TextButton(
                                    enabled = enabled && account.isNotBlank() && secret.isNotBlank(),
                                    onClick = {
                                        try { onCredential(action.id, account, secret); secret = ""; account = ""; error = null }
                                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                        catch (_: Exception) { secret = ""; error = accessError }
                                    },
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) { Text(action.label.text()) }
                            } else Text(stringResource(Res.string.plan_access_unsupported), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(EviloSpacing.Large), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    if (!accessOnly) TextButton(
                        onClick = {
                            draft = if (providerOnly) pluginProviderFilterReset(configuration, draft)
                                else pluginFilterDraftValues(configuration, emptyMap())
                            verifiedOptions = emptyMap()
                            emptyFields = emptySet()
                            resetIndex++
                            if (!providerOnly) { draftSort = MediaCatalogSort.SOURCE; draftAuthor = ""; draftKeyword = "" }
                            error = null
                        },
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.media_catalog_reset)) }
                    if (!providerOnly) TextButton(
                        onClick = cancel,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.plan_cancel)) }
                    if (!accessOnly) EviloButton(
                        label = stringResource(if (providerOnly) Res.string.plan_filter_results else Res.string.media_catalog_apply),
                        enabled = enabled && selectionsReady && (!noChoices || committed.isNotEmpty()),
                        modifier = Modifier.weight(1f), tone = EviloButtonTone.PRIMARY, maxLines = 2,
                        onClick = {
                            try {
                                val resolved = resolvePluginFilters(configuration, activeDraft)
                                closing = true
                                scope.launch {
                                    try {
                                        sheet.hide()
                                        if (sheet.isVisible || !latestPageActive) { closing = false; return@launch }
                                        onApply(draftSort, draftAuthor, draftKeyword, resolved)
                                        dismiss()
                                    } catch (cancelled: CancellationException) {
                                        closing = false
                                        throw cancelled
                                    } catch (_: Exception) {
                                        closing = false; error = filterError
                                        sheet.show()
                                    }
                                }
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = filterError }
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun PluginFilterToggleControl(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Switch(
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
internal fun PluginFilterRangeControl(
    label: String,
    number: Double,
    min: Double,
    max: Double,
    step: Double,
    enabled: Boolean,
    onNumberChange: (Double) -> Unit,
) {
    val valueText = number.toString()
    val stateText = stringResource(Res.string.plan_filter_range_state, valueText)
    Text(valueText, style = MaterialTheme.typography.bodySmall)
    if (min < max) {
        Slider(
            value = number.toFloat(),
            enabled = enabled,
            valueRange = min.toFloat()..max.toFloat(),
            onValueChange = { raw ->
                if (enabled) {
                    onNumberChange(
                        min + round((raw - min) / step)
                            .coerceIn(0.0, kotlin.math.floor((max - min) / step)) * step,
                    )
                }
            },
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = stateText
            },
        )
    }
}
