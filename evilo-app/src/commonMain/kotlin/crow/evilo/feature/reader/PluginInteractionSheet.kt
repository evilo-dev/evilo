package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.plugin.api.PluginFormControl
import crow.evilo.plugin.api.PluginFormValue
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.ui.EviloElevation
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSheetAppearance
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloSheetProperties
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PluginInteractionMenu(entries: List<PluginInteractionEntry>, enabled: Boolean, onOpen: (String) -> Unit,
    onLegacyAccess: (() -> Unit)? = null) {
    if (entries.isEmpty() && onLegacyAccess == null) return
    var menuOpen by remember { mutableStateOf(false) }
    IconButton(
        onClick = { menuOpen = true },
        enabled = enabled,
        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.More, stringResource(Res.string.plugin_interaction_menu))
    }
    DropdownMenu(expanded = menuOpen && enabled, onDismissRequest = { menuOpen = false }) {
        entries.forEach { entry -> DropdownMenuItem(text = {
            Text(entry.label.text(), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }, onClick = {
            menuOpen = false
            onOpen(entry.id)
        }) }
        onLegacyAccess?.let { open -> DropdownMenuItem(text = { Text(stringResource(Res.string.plan_filter_access)) }, onClick = {
            menuOpen = false
            open()
        }) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PluginInteractionSheet(state: PluginInteractionScreenState, ownerLabel: String, onDismiss: () -> Unit,
    onRetryOpen: () -> Unit, onSubmit: (Long, String, Map<String, PluginFormValue>) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val page = state.page
    val submitting = state.busy && page != null
    val enabled = !state.busy
    val textFieldIds = remember(page?.fields) {
        page?.fields.orEmpty().filter { it.control == PluginFormControl.TEXT }.map { it.id }
    }
    val primarySubmitAction = remember(page?.actions) {
        page?.actions?.firstOrNull { it.submitsValues }
    }
    val pageScroll = key(state.pageRevision) { rememberScrollState() }
    var values by remember(state.pageRevision) { mutableStateOf(page?.fields.orEmpty().mapNotNull { field ->
        val value = field.initialValue ?: PluginFormValue(toggle = false).takeIf { field.control == PluginFormControl.TOGGLE && field.required }
        value?.let { field.id to it }
    }.toMap()) }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (!submitting) onDismiss() }, sheetState = sheet,
            sheetMaxWidth = EviloLayout.SheetMaxWidth, sheetGesturesEnabled = !submitting,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current, dismissOnBack = !submitting, dismissOnOutside = !submitting),
            containerColor = EviloSheetAppearance.containerColor, contentColor = EviloSheetAppearance.contentColor,
            scrimColor = EviloSheetAppearance.scrimColor, dragHandle = { EviloSheetAppearance.DragHandle() },
            tonalElevation = EviloElevation.Flat) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    Text(ownerLabel, style = MaterialTheme.typography.labelMedium)
                    Text(page?.title?.text() ?: state.entry.label.text(), style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(pageScroll)
                    .animateContentSize(EviloMotion.componentSpec()).padding(EviloSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    page?.description?.let { Text(it.text()) }
                    page?.message?.let { Text(it.text()) }
                    if (page?.fields?.any { it.control == PluginFormControl.TEXT } == true)
                        Text(stringResource(Res.string.plugin_interaction_no_secrets), style = MaterialTheme.typography.bodySmall)
                    if (page != null) page.fields.forEach { field -> key(field.id) {
                        val current = values[field.id] ?: PluginFormValue()
                        val fieldError = page.fieldErrors[field.id]
                        var lastFieldError by remember { mutableStateOf(fieldError) }
                        if (fieldError != null) lastFieldError = fieldError
                        fun update(value: PluginFormValue) { values = values + (field.id to value) }
                        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            when (field.control) {
                                PluginFormControl.CHOICE -> {
                                    Text(field.label.text(), style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                        field.options.forEach { option ->
                                            val selected = option.id in current.choiceIds
                                            FilterChip(selected, onClick = {
                                                val ids = if (field.multiple) {
                                                    if (selected) current.choiceIds - option.id else current.choiceIds + option.id
                                                } else if (selected && !field.required) emptyList() else listOf(option.id)
                                                update(PluginFormValue(choiceIds = ids))
                                            }, enabled = enabled, label = { Text(option.label.text()) })
                                        }
                                    }
                                }
                                PluginFormControl.TOGGLE -> Row(
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = EviloLayout.MinimumTouchTarget)
                                        .toggleable(
                                            value = current.toggle ?: false,
                                            enabled = enabled,
                                            role = Role.Switch,
                                            onValueChange = { update(PluginFormValue(toggle = it)) },
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(field.label.text(), Modifier.weight(1f))
                                    Switch(current.toggle ?: false, onCheckedChange = null, enabled = enabled)
                                }
                                PluginFormControl.TEXT -> {
                                    val textValue = current.text.orEmpty()
                                    val isLastText = field.id == textFieldIds.lastOrNull()
                                    OutlinedTextField(
                                        value = textValue,
                                        onValueChange = { update(PluginFormValue(text = it.filter { c -> c >= ' ' && c != '\u007f' }.take(field.maxLength))) },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text(field.label.text()) },
                                        singleLine = true,
                                        enabled = enabled,
                                        isError = fieldError != null,
                                        trailingIcon = if (textValue.isNotEmpty()) {
                                            {
                                                IconButton(
                                                    onClick = { update(PluginFormValue(text = "")) },
                                                    enabled = enabled,
                                                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                                ) {
                                                    Icon(EviloIcons.Close, stringResource(Res.string.home_clear_search))
                                                }
                                            }
                                        } else null,
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = if (isLastText && primarySubmitAction != null) ImeAction.Done else ImeAction.Next,
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                            onDone = {
                                                focusManager.clearFocus()
                                                if (enabled && primarySubmitAction != null) {
                                                    onSubmit(state.pageRevision, primarySubmitAction.id, values)
                                                }
                                            },
                                        ),
                                    )
                                }
                            }
                            field.help?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall) }
                            AnimatedVisibility(
                                visible = fieldError != null,
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                lastFieldError?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    } }
                    var lastFailure by remember { mutableStateOf(state.failure) }
                    if (state.failure != null) lastFailure = state.failure
                    AnimatedVisibility(
                        visible = state.failure != null,
                        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        when (lastFailure) {
                            PluginInteractionFailure.REQUEST -> Text(stringResource(Res.string.plugin_interaction_error), color = MaterialTheme.colorScheme.error)
                            PluginInteractionFailure.INVALID_INPUT -> Text(stringResource(Res.string.plugin_interaction_invalid_input), color = MaterialTheme.colorScheme.error)
                            null -> Unit
                        }
                    }
                    AnimatedVisibility(
                        visible = state.busy,
                        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        EviloLoadingState(stringResource(Res.string.source_loading_content))
                    }
                }
                HorizontalDivider()
                FlowRow(Modifier.fillMaxWidth().padding(EviloSpacing.Large), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !submitting,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.plan_cancel)) }
                    if (page == null && state.failure == PluginInteractionFailure.REQUEST)
                        Button(
                            onClick = onRetryOpen,
                            enabled = enabled,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) { Text(stringResource(Res.string.source_retry)) }
                    page?.actions?.forEach { action ->
                        Button(
                            enabled = enabled,
                            onClick = {
                                onSubmit(state.pageRevision, action.id, if (action.submitsValues) values else emptyMap())
                            },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) { Text(action.label.text()) }
                    }
                }
            }
        }
    }
}
