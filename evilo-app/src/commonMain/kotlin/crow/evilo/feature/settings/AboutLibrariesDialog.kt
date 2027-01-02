package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Library
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSettingContent
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import crow.evilo.ui.eviloStringResource as stringResource

private data class LibrariesLoad(val libraries: Libs? = null, val failed: Boolean = false)

private enum class LibrariesPhase { FAILED, LOADING, EMPTY, READY }

internal fun matchesOpenSourceLibrary(library: Library, rawQuery: String): Boolean {
    val needle = rawQuery.trim()
    if (needle.isEmpty()) return true
    return library.name.contains(needle, ignoreCase = true) ||
        library.uniqueId.contains(needle, ignoreCase = true) ||
        library.artifactVersion?.contains(needle, ignoreCase = true) == true ||
        library.licenses.any { it.name.contains(needle, ignoreCase = true) }
}

/** Read only the Gradle-exported definitions packaged in the shared Compose resources. */
@Composable
internal fun AboutLibrariesScreen(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    val active = LocalEviloPageActive.current
    val uri = LocalUriHandler.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)
    var reload by rememberSaveable { mutableStateOf(0) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val target = state.settingsSearchTarget?.takeIf { it.destination == HomePage.Libraries }
    val loaded by produceState(LibrariesLoad(), reload) {
        value = LibrariesLoad()
        value = try {
            withContext(Dispatchers.Default) {
                LibrariesLoad(Libs.Builder().withJson(Res.readBytes("files/aboutlibraries.json").decodeToString()).build())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LibrariesLoad(failed = true)
        }
    }
    fun open(url: String) {
        if (!active) return
        try { uri.openUri(url) }
        catch (_: Exception) { toasts.show(errorTitle, title = errorTitle, error = true) }
    }
    val allLibraries = loaded.libraries?.libraries.orEmpty()
    val filteredLibraries = remember(allLibraries, filterQuery) {
        if (filterQuery.isBlank()) allLibraries else allLibraries.filter { matchesOpenSourceLibrary(it, filterQuery) }
    }
    val phase = when {
        loaded.failed -> LibrariesPhase.FAILED
        loaded.libraries == null -> LibrariesPhase.LOADING
        allLibraries.isEmpty() -> LibrariesPhase.EMPTY
        else -> LibrariesPhase.READY
    }
    CompositionLocalProvider(LocalSettingsSearchTarget provides target, LocalSettingsSearchItem provides null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val horizontalPadding = settingsHorizontalPadding(maxWidth, EviloLayout.ReaderMaxWidth)
            val verticalPadding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            Column(Modifier.fillMaxSize()) {
                SettingsSearchAnchor("about.licenses") {
                    Text(
                        stringResource(Res.string.settings_experience_open_source_summary),
                        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = verticalPadding),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedContent(
                    targetState = phase,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
                    label = "about-libraries-phase",
                ) { currentPhase ->
                    when (currentPhase) {
                        LibrariesPhase.FAILED -> EviloRetryState(
                            stringResource(Res.string.settings_plan_libraries_error_title),
                            stringResource(Res.string.settings_plan_libraries_error_hint),
                            { if (active) reload++ },
                            Modifier.fillMaxSize(),
                        )
                        LibrariesPhase.LOADING -> EviloLoadingState(
                            stringResource(Res.string.settings_experience_libraries_loading),
                            Modifier.fillMaxSize(),
                        )
                        LibrariesPhase.EMPTY -> EviloEmptyState(
                            EviloIcons.Book,
                            stringResource(Res.string.settings_plan_libraries_empty_title),
                            stringResource(Res.string.settings_plan_libraries_empty_hint),
                            Modifier.fillMaxSize(),
                        ) { }
                        LibrariesPhase.READY -> {
                            val listState = rememberSettingsListState(emptyList())
                            val countText = if (filterQuery.isNotBlank()) {
                                stringResource(Res.string.settings_plan_libraries_filtered_count, filteredLibraries.size, allLibraries.size)
                            } else {
                                stringResource(Res.string.settings_plan_libraries_count, allLibraries.size)
                            }
                            Column(Modifier.fillMaxSize()) {
                                EviloSearchField(
                                    value = filterQuery,
                                    onValueChange = { filterQuery = it },
                                    hint = stringResource(Res.string.settings_plan_libraries_search_hint),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
                                    enabled = active,
                                    showHistory = false,
                                )
                                EviloChangingText(
                                    text = countText,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = EviloSpacing.Small),
                                )
                                AnimatedContent(
                                    targetState = filteredLibraries.isEmpty(),
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
                                    label = "about-libraries-filter-phase",
                                ) { noMatch ->
                                    if (noMatch) {
                                        Box(
                                            Modifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = verticalPadding),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            EviloEmptyState(
                                                icon = EviloIcons.Search,
                                                title = stringResource(Res.string.settings_plan_libraries_no_match_title),
                                                description = stringResource(Res.string.settings_plan_libraries_no_match_hint, filterQuery.trim()),
                                            ) {
                                                OutlinedButton(
                                                    enabled = active,
                                                    onClick = { filterQuery = "" },
                                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                                ) {
                                                    Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                                                    Text(stringResource(Res.string.home_clear_filters), Modifier.padding(start = 6.dp))
                                                }
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            Modifier.fillMaxSize(),
                                            state = listState,
                                            contentPadding = PaddingValues(
                                                start = horizontalPadding,
                                                end = horizontalPadding,
                                                top = EviloSpacing.Small,
                                                bottom = verticalPadding,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                        ) {
                                            items(filteredLibraries, key = { it.uniqueId }) { library ->
                                                OpenSourceLibrary(library, ::open, Modifier.animateItem())
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** App-owned MD3 rows avoid depending on unverified Compose-library web variants. */
@Composable
internal fun OpenSourceLibrary(library: Library, openUri: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(library.uniqueId) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) -90f else 90f,
        animationSpec = EviloMotion.componentSpec(),
        label = "license-chevron-${library.uniqueId}",
    )
    val stateText = stringResource(if (expanded) Res.string.settings_plan_license_expanded else Res.string.settings_plan_license_collapsed)
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = modifier.clip(shape)
            .clickable(enabled = LocalEviloPageActive.current, role = Role.Button,
                onClickLabel = stringResource(if (expanded) Res.string.settings_plan_license_collapse else Res.string.settings_plan_license_expand)) {
                expanded = !expanded
            }
            .semantics { stateDescription = stateText },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            EviloSettingContent(EviloIcons.Book, library.name,
                listOfNotNull(library.artifactVersion, library.licenses.joinToString { it.name }.takeIf { it.isNotBlank() })
                    .joinToString(" · ")) {
                Icon(
                    EviloIcons.ChevronRight,
                    stringResource(if (expanded) Res.string.settings_plan_license_collapse else Res.string.settings_plan_license_expand),
                    Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                Column(
                    Modifier.padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    if (library.licenses.isEmpty()) Text(stringResource(Res.string.settings_experience_license_missing),
                        style = MaterialTheme.typography.bodySmall)
                    library.licenses.forEach { license ->
                        Text(license.name, style = MaterialTheme.typography.titleSmall)
                        SelectionContainer {
                            Text(license.licenseContent?.takeIf { it.isNotBlank() }
                                ?: stringResource(Res.string.settings_experience_license_missing),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        license.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { url ->
                            TextButton(
                                onClick = { openUri(url) },
                                enabled = LocalEviloPageActive.current,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Text(stringResource(Res.string.settings_experience_license_link))
                            }
                        }
                    }
                }
            }
        }
    }
}
