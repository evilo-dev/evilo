package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.ImageExportAction
import crow.evilo.app.ImageExportResult
import crow.evilo.app.ImageExportService
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.SessionImages
import crow.evilo.app.rememberImageExportService
import crow.evilo.app.resources.*
import crow.evilo.model.MediaItem
import crow.evilo.ui.*
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/** Only the card has keyboard focus. A normal Enter/Space remains Open work. */
internal fun Modifier.catalogKeys(active: Boolean, title: () -> Unit, cover: (() -> Unit)?) = onKeyEvent { event ->
    if (!active) return@onKeyEvent false
    val action = when {
        event.key == Key.F10 && event.isShiftPressed -> cover
        event.key == Key.C && (event.isCtrlPressed || event.isMetaPressed) -> title
        else -> null
    } ?: return@onKeyEvent false
    if (event.type == KeyEventType.KeyUp) action()
    true
}

/** Store no saved item or URL. Removing or rebinding a lazy cell invalidates its menu and preview. */
@Composable
internal fun rememberCoverActions(item: MediaItem, images: SessionImages, active: Boolean,
    onPluginDetails: (() -> Unit)?): (() -> Unit)? {
    var open by remember(images, item.id, item.coverUrl, active) { mutableStateOf(false) }
    val latestActive by rememberUpdatedState(active)
    val overlay = LocalEviloFullscreenOverlay.current
    val owner = remember(images, item.id, item.coverUrl) { Any() }
    DisposableEffect(overlay, owner) {
        onDispose { if (overlay.entry?.owner === owner) overlay.dismiss() }
    }
    if (open && active) {
        val diagnostics = LocalAppDiagnostics.current
        CatalogCoverActions(item, images, onDismiss = { open = false }, onPreview = {
            open = false
            if (latestActive && images.connected.value) overlay.show(CatalogPreviewKey, owner) { dismiss ->
                val enabled = LocalEviloPageActive.current
                val toasts = remember { EviloToastState() }
                CompositionLocalProvider(LocalAppDiagnostics provides diagnostics, LocalEviloToastState provides toasts) {
                    Box(Modifier.fillMaxSize()) {
                        CoverPreviewContent(item, images, enabled, enabled, onDismiss = { dismiss(null) },
                            onPluginDetails = onPluginDetails?.let { details ->
                                { dismiss { if (images.connected.value) details() } }
                            })
                        EviloToastHost(toasts, expanded = false)
                    }
                }
            }
        })
    }
    if (!active || !images.connected.value) return null
    return { if (latestActive && images.connected.value && !overlay.active) open = true }
}

internal const val CatalogPreviewKey = "catalog-cover-preview"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CatalogCoverActions(item: MediaItem, images: SessionImages, onDismiss: () -> Unit,
    onPreview: () -> Unit, service: ImageExportService = rememberImageExportService()) {
    val connected by images.connected.collectAsState()
    val request = remember(images, item.coverUrl) { images.request(item.coverUrl, emptyMap()) }
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val enabled = !closing && connected && request != null && LocalEviloPageActive.current
    val export = rememberCoverExport(images, request, enabled, service)
    LaunchedEffect(connected, request) { if (!connected || request == null) onDismiss() }
    fun close(preview: Boolean) {
        if (closing) return
        closing = true
        export.close()
        scope.launch {
            try {
                sheet.hide()
                if (!sheet.isVisible) {
                    if (preview && images.connected.value) onPreview() else onDismiss()
                }
            } finally { closing = false }
        }
    }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (!closing) onDismiss() }, sheetState = sheet,
            sheetMaxWidth = EviloLayout.SheetMaxWidth, sheetGesturesEnabled = !closing,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current, dismissOnBack = !closing, dismissOnOutside = !closing),
            containerColor = EviloSheetAppearance.containerColor, contentColor = EviloSheetAppearance.contentColor,
            scrimColor = EviloSheetAppearance.scrimColor, dragHandle = { EviloSheetAppearance.DragHandle() },
            tonalElevation = EviloElevation.Flat) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).animateContentSize(EviloMotion.componentSpec())
                .padding(horizontal = EviloSpacing.Large).padding(bottom = EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloSheetHeading(EviloIcons.Image, stringResource(Res.string.catalog_cover_actions),
                    stringResource(Res.string.image_actions_close), { close(false) }, enabled = !closing)
                if (item.title.isNotBlank()) Text(crow.evilo.ui.displayText(item.title), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                CoverAction(EviloIcons.Fullscreen, stringResource(Res.string.media_cover_preview), enabled && !export.pending,
                    highlighted = true) { close(true) }
                val actions = ImageExportAction.entries.filter(export.capabilities::supports)
                for (action in actions) {
                    val (icon, label) = when (action) {
                        ImageExportAction.SAVE -> EviloIcons.Save to Res.string.catalog_cover_save
                        ImageExportAction.SHARE -> EviloIcons.Share to Res.string.catalog_cover_share
                        ImageExportAction.WALLPAPER -> EviloIcons.Image to Res.string.catalog_cover_wallpaper
                    }
                    CoverAction(icon, stringResource(label), enabled && !export.pending,
                        highlighted = export.prepared && export.action == action) { export.perform(action) }
                }
                if (actions.isNotEmpty()) {
                    val message = export.statusMessage() ?: stringResource(Res.string.catalog_cover_prepare)
                    EviloAnimatedText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (export.result == ImageExportResult.FAILED) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, label = "cover-export-status")
                }
            }
        }
    }
}

@Composable
private fun CoverAction(icon: ImageVector, text: String, enabled: Boolean, highlighted: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.small, color = if (highlighted) colors.primaryContainer else eviloControlFill(),
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface) {
        Row(Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).padding(EviloSpacing.Medium),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(EviloLayout.IconSize))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
