package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import crow.evilo.ui.EviloIcons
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
import org.jetbrains.compose.resources.stringResource
import kotlin.math.round

internal fun interface PluginFilterOptionLoader {
    suspend fun load(query: PluginFilterOptionQuery, draft: Map<String, PluginFilterValue>): PluginFilterOptions
}

private fun optionDraft(configuration: PluginConfiguration, fieldId: String, activeDraft: Map<String, PluginFilterValue>) = try {
    resolvePluginFilterOptionDraft(configuration, PluginFilterOptionQuery(fieldId), activeDraft)
} catch (_: IllegalArgumentException) {
    null
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DynamicPluginFilterChoices(field: PluginFilterField, selected: List<String>, draft: Map<String, PluginFilterValue>?,
    enabled: Boolean, loader: PluginFilterOptionLoader, onSelection: (List<String>) -> Unit,
    onResult: (Map<String, PluginFilterValue>, PluginFilterOptions) -> Unit, initiallyExpanded: Boolean = false) {
    var expanded by remember { mutableStateOf(selected.isNotEmpty() || initiallyExpanded) }
    var term by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    val loadingOptions = enabled && (expanded || selected.isNotEmpty()) && draft != null
    var result by remember(draft, term, attempt, loadingOptions, loader) { mutableStateOf<Result<PluginFilterOptions>?>(null) }
    val latestResultHandler by rememberUpdatedState(onResult)
    LaunchedEffect(draft, term, attempt, loadingOptions, loader) {
        val requested = draft?.takeIf { loadingOptions } ?: return@LaunchedEffect
        val requestedTerm = term.trim()
        delay(250)
        try {
            val options = loader.load(PluginFilterOptionQuery(field.id, requestedTerm), requested)
            currentCoroutineContext().ensureActive()
            if (term.trim() != requestedTerm) return@LaunchedEffect
            result = Result.success(options)
            latestResultHandler(requested, options)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            result = Result.failure(failure)
        }
    }
    if (!expanded) {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) { Text(stringResource(Res.string.plugin_filter_options_show)) }
        return
    }
    OutlinedTextField(term, { input -> term = input.filter { it >= ' ' && it != '\u007f' }.take(120) },
        Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        label = { Text(stringResource(Res.string.plugin_filter_options_search)) })
    if (!enabled) return
    val options = result?.getOrNull()?.options
    when {
        draft == null || result?.isFailure == true -> {
            Text(stringResource(Res.string.plugin_filter_options_failed), color = MaterialTheme.colorScheme.error)
            if (draft != null) TextButton(
                onClick = { attempt++ },
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) { Text(stringResource(Res.string.source_retry)) }
        }
        options == null -> Text(stringResource(Res.string.plugin_filter_options_loading), style = MaterialTheme.typography.bodySmall)
        options.isEmpty() -> Text(stringResource(Res.string.plugin_filter_options_empty), style = MaterialTheme.typography.bodySmall)
        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            options.forEach { option ->
                val chosen = option.id in selected
                FilterChip(chosen, onClick = {
                    onSelection(when {
                        chosen -> selected - option.id
                        field.multiple -> selected + option.id
                        else -> listOf(option.id)
                    })
                }, enabled = chosen || !field.multiple || selected.size < 64, label = { Text(option.label.text()) })
            }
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
    return resolveText(locale.language, locale.script, locale.region)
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

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PluginFilterSheet(configuration: PluginConfiguration, committed: Map<String, PluginFilterValue>,
    sort: MediaCatalogSort, author: String, keyword: String,
    onApply: (MediaCatalogSort, String, String, Map<String, PluginFilterValue>) -> Unit,
    onCredential: (String, String, String) -> Unit = { _, _, _ -> }, onDismiss: () -> Unit,
    authorizedRequirements: Set<String> = emptySet(), onRevoke: (String) -> Unit = {},
    onRetryAccess: () -> Unit = {}, accessOnly: Boolean = false, providerOnly: Boolean = false,
    onQueryOptions: PluginFilterOptionLoader? = null) {
    var draft by remember(configuration, committed) { mutableStateOf(pluginFilterDraftValues(configuration, committed)) }
    var draftSort by remember { mutableStateOf(sort) }
    var draftAuthor by remember { mutableStateOf(author) }
    var draftKeyword by remember { mutableStateOf(keyword) }
    var error by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val pageActive = LocalEviloPageActive.current
    val latestPageActive by rememberUpdatedState(pageActive)
    val enabled = pageActive && !closing
    val activeDraft = remember(configuration, draft) { pluginFilterActiveDraft(configuration, draft) }
    val dynamicFields = remember(configuration) { configuration.groups.flatMap { it.fields }.filter { it.dynamicOptions } }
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
        draft = next
        error = null
    }
    val accessError = stringResource(Res.string.plan_access_error)
    val filterError = stringResource(Res.string.plan_filter_error)
    val cancel: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                try { sheet.hide(); if (!sheet.isVisible) onDismiss() }
                finally { closing = false }
            }
        }
    }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (!closing) onDismiss() }, sheetState = sheet,
            sheetMaxWidth = EviloLayout.SheetMaxWidth, sheetGesturesEnabled = !closing,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current, dismissOnBack = !closing, dismissOnOutside = !closing),
            containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
            contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
            scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
            dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
            tonalElevation = crow.evilo.ui.EviloElevation.Flat) {
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(when {
                    accessOnly -> Res.string.plan_filter_access
                    providerOnly -> Res.string.media_detail_provider_filters
                    else -> Res.string.media_catalog_filter
                }),
                    Modifier.padding(horizontal = EviloSpacing.Large),
                    style = MaterialTheme.typography.titleLarge)
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(EviloSpacing.Large)
                        .animateContentSize(EviloMotion.spatialSpec()),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                ) {
                    if (!accessOnly) {
                    if (!providerOnly) {
                    Text(stringResource(Res.string.plan_filter_local), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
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
                    configuration.groups.forEach { group ->
                        val fields = group.fields.filter { it.control != PluginFilterControl.UNKNOWN &&
                            (if (providerOnly) it.scope == PluginFilterScope.PROVIDER
                             else it.scope != PluginFilterScope.LOCAL || it.localMetadataKey != null) }
                        if (fields.isEmpty()) return@forEach
                        HorizontalDivider()
                        Text(group.label.text(), style = MaterialTheme.typography.titleSmall)
                        group.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall) }
                        fields.forEach { field ->
                            val fieldEnabled = enabled && isPluginFilterEnabled(field, activeDraft)
                            val value = draft[field.id] ?: field.defaultValue ?: PluginFilterValue()
                            Text(field.label.text(), style = MaterialTheme.typography.labelLarge)
                            Text(stringResource(if (field.scope == PluginFilterScope.LOCAL) Res.string.plan_filter_local
                                else Res.string.plan_filter_provider), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall) }
                            if (!fieldEnabled && enabled) Text(stringResource(Res.string.plan_filter_dependency),
                                style = MaterialTheme.typography.bodySmall)
                            fun update(next: PluginFilterValue) = changeField(field.id, next)
                            if (!field.required && field.defaultValue == null) {
                                if (field.id !in draft) Text(stringResource(Res.string.plan_filter_unset), style = MaterialTheme.typography.bodySmall)
                                else TextButton(
                                    enabled = fieldEnabled,
                                    onClick = { changeField(field.id, null) },
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(Res.string.plan_filter_clear))
                                }
                            }
                            val loader = onQueryOptions
                            if (field.dynamicOptions) {
                                if (loader != null) key(field.id) {
                                    val requestDraft = optionDraft(configuration, field.id, activeDraft)
                                    DynamicPluginFilterChoices(field, value.choiceIds, requestDraft, fieldEnabled, loader,
                                        onSelection = { ids -> changeField(field.id, PluginFilterValue(choiceIds = ids).takeIf { ids.isNotEmpty() }) },
                                        onResult = { requested, result ->
                                            val latest = optionDraft(configuration, field.id, pluginFilterActiveDraft(configuration, draft))
                                            if (latest == requested) {
                                                if (result.unavailableChoiceIds.isEmpty()) verifiedOptions += field.id to requested
                                                else {
                                                    verifiedOptions -= field.id
                                                    val remaining = draft[field.id]?.choiceIds.orEmpty() - result.unavailableChoiceIds
                                                    changeField(field.id, PluginFilterValue(choiceIds = remaining).takeIf { remaining.isNotEmpty() })
                                                }
                                            }
                                        },
                                        initiallyExpanded = providerOnly && field.optionDependencyIds().isEmpty())
                                }
                            } else when (field.control) {
                                PluginFilterControl.CHOICE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    field.options.forEach { option -> FilterChip(option.id in value.choiceIds,
                                        enabled = fieldEnabled, onClick = {
                                            val ids = if (field.multiple) {
                                                if (option.id in value.choiceIds) value.choiceIds - option.id else value.choiceIds + option.id
                                            } else if (option.id in value.choiceIds && !field.required) emptyList() else listOf(option.id)
                                            update(PluginFilterValue(choiceIds = ids))
                                        }, label = { Text(option.label.text()) }) }
                                }
                                PluginFilterControl.TOGGLE -> PluginFilterToggleControl(
                                    label = field.label.text(),
                                    checked = value.toggle ?: false,
                                    enabled = fieldEnabled,
                                    onCheckedChange = { update(PluginFilterValue(toggle = it)) },
                                )
                                PluginFilterControl.RANGE -> PluginFilterRangeControl(
                                    label = field.label.text(),
                                    number = value.number ?: field.min,
                                    min = field.min,
                                    max = field.max,
                                    step = field.step,
                                    enabled = fieldEnabled,
                                    onNumberChange = { update(PluginFilterValue(number = it)) },
                                )
                                PluginFilterControl.TEXT -> OutlinedTextField(value.text.orEmpty(),
                                    { update(PluginFilterValue(text = it.take(field.maxLength))) }, Modifier.fillMaxWidth(),
                                    singleLine = true, enabled = fieldEnabled)
                                PluginFilterControl.UNKNOWN -> Unit
                            }
                        }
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
                            if (!providerOnly) { draftSort = MediaCatalogSort.SOURCE; draftAuthor = ""; draftKeyword = "" }
                            error = null
                        },
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.media_catalog_reset)) }
                    TextButton(
                        onClick = cancel,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.plan_cancel)) }
                    if (!accessOnly) Button(enabled = enabled && selectionsReady, modifier = Modifier.weight(1f), onClick = {
                        try {
                            val resolved = resolvePluginFilters(configuration, activeDraft)
                            val submittedSort = draftSort
                            val submittedAuthor = draftAuthor
                            val submittedKeyword = draftKeyword
                            closing = true
                            scope.launch {
                                try {
                                    sheet.hide()
                                    if (sheet.isVisible || !latestPageActive) { closing = false; return@launch }
                                    onApply(submittedSort, submittedAuthor, submittedKeyword, resolved)
                                    onDismiss()
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    closing = false
                                    throw cancelled
                                } catch (_: Exception) {
                                    closing = false; error = filterError
                                    sheet.show()
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { error = filterError }
                    }) { Text(stringResource(Res.string.media_catalog_apply)) }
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
