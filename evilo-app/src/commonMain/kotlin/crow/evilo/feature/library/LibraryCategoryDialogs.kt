package crow.evilo.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CategoryManagementDialog(
    library: MediaLibraryStore,
    onDismiss: () -> Unit,
) {
    val categories by remember(library) { library.categories() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<MediaLibraryCategory?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<MediaLibraryCategory?>(null) }
    val invalidError = stringResource(Res.string.category_duplicate_or_invalid)
    val saveError = stringResource(Res.string.category_save_failed)

    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.category_manage_title),
        icon = EviloIcons.Folder,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.downloads_select_done), onClick = onDismiss, enabled = !busy)
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        ) {
            val submitCreate: () -> Unit = {
                val trimmed = newName.trim()
                if (!busy && trimmed.isNotEmpty()) {
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            library.createCategory(trimmed)
                            newName = ""
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: IllegalArgumentException) {
                            errorMessage = invalidError
                        } catch (_: Exception) {
                            errorMessage = saveError
                        } finally {
                            busy = false
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(64); errorMessage = null },
                    label = { Text(stringResource(Res.string.category_name_hint)) },
                    singleLine = true,
                    enabled = !busy,
                    trailingIcon = if (newName.isNotEmpty() && !busy) {
                        {
                            IconButton(
                                onClick = { newName = ""; errorMessage = null },
                                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Close, stringResource(Res.string.home_clear_search))
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitCreate() }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !busy && newName.trim().isNotEmpty(),
                    onClick = submitCreate,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Add, stringResource(Res.string.category_create))
                }
            }
            AnimatedVisibility(
                visible = errorMessage != null,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                Text(errorMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (categories.isEmpty()) {
                Text(
                    stringResource(Res.string.category_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                categories.forEachIndexed { index, category ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = EviloSpacing.ExtraSmall),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Icon(EviloIcons.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    renaming = category
                                    renameText = category.name
                                    errorMessage = null
                                },
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Text(stringResource(Res.string.category_rename))
                            }
                        }
                        IconButton(
                            enabled = !busy,
                            onClick = { deleting = category },
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Delete, stringResource(Res.string.category_delete))
                        }
                    }
                }
            }
        }
    }
    val targetRename = renaming
    if (targetRename != null) {
        var renameError by remember(targetRename) { mutableStateOf<String?>(null) }
        val submitRename: () -> Unit = {
            val trimmed = renameText.trim()
            if (!busy && trimmed.isNotEmpty()) {
                busy = true
                renameError = null
                scope.launch {
                    try {
                        library.renameCategory(targetRename.id, trimmed)
                        renaming = null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalArgumentException) {
                        renameError = invalidError
                    } catch (_: Exception) {
                        renameError = saveError
                    } finally {
                        busy = false
                    }
                }
            }
        }
        EviloDialog(
            onDismissRequest = { renaming = null },
            title = stringResource(Res.string.category_rename),
            icon = EviloIcons.Folder,
            dismissEnabled = !busy,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { renaming = null },
                    enabled = !busy, primary = false)
                EviloDialogButton(stringResource(Res.string.category_save), onClick = submitRename,
                    enabled = !busy && renameText.trim().isNotEmpty())
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(64); renameError = null },
                    label = { Text(stringResource(Res.string.category_name_hint)) },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitRename() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                renameError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    val targetDelete = deleting
    if (targetDelete != null) {
        EviloDialog(
            onDismissRequest = { deleting = null },
            title = stringResource(Res.string.category_delete),
            icon = EviloIcons.Delete,
            tone = EviloDialogTone.DANGER,
            dismissEnabled = !busy,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { deleting = null },
                    enabled = !busy, primary = false)
                EviloDialogButton(
                    text = stringResource(Res.string.category_delete),
                    enabled = !busy,
                    danger = true,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                library.deleteCategory(targetDelete.id)
                                deleting = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                errorMessage = saveError
                                deleting = null
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            },
        ) {
            Text(stringResource(Res.string.category_delete_message, targetDelete.name))
        }
    }
}

@Composable
internal fun WorkCategoriesDialog(
    library: MediaLibraryStore,
    work: MediaLibraryWorkSnapshot,
    onManageCategories: () -> Unit,
    onDismiss: () -> Unit,
) {
    val categories by remember(library) { library.categories() }.collectAsState(emptyList())
    val assigned by remember(library, work.key) { library.favoriteCategoryIds(work.key) }.collectAsState(initial = null)
    var selected by remember(work.key) { mutableStateOf<Set<Long>>(emptySet()) }
    var synced by remember(work.key) { mutableStateOf(false) }
    LaunchedEffect(assigned) {
        val loaded = assigned
        if (loaded != null && !synced) {
            selected = loaded
            synced = true
        }
    }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.category_assign_title),
        icon = EviloIcons.Folder,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.my_cancel), onClick = onDismiss,
                enabled = !busy, primary = false)
            if (categories.isNotEmpty()) EviloDialogButton(
                text = stringResource(Res.string.category_save),
                enabled = !busy && synced,
                onClick = {
                    busy = true
                    failed = false
                    scope.launch {
                        try {
                            library.setFavoriteCategories(work.key, selected)
                            onDismiss()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            if (categories.isEmpty()) {
                Text(
                    stringResource(Res.string.category_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                categories.forEach { category ->
                    val checked = category.id in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = checked,
                                enabled = !busy && synced,
                                role = Role.Checkbox,
                            ) { isChecked ->
                                selected = if (isChecked) selected + category.id else selected - category.id
                            }
                            .padding(vertical = EviloSpacing.ExtraSmall),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !busy && synced,
                            onCheckedChange = null,
                        )
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            TextButton(
                enabled = !busy,
                onClick = onManageCategories,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Settings, null, Modifier.size(16.dp))
                Text(stringResource(Res.string.category_manage), Modifier.padding(start = EviloSpacing.Small))
            }
            if (failed) {
                Text(
                    stringResource(Res.string.category_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
