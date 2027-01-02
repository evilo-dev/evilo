package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloCountBadge
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloTextAnchor
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloControlFill
import crow.evilo.ui.eviloStringResource as stringResource

/** Source languages are not necessarily the language of a particular work. */
@Composable
internal fun sourceLanguageLabel(code: String): String = when (code.lowercase()) {
    "zh" -> stringResource(Res.string.detail_language_zh)
    "en" -> stringResource(Res.string.detail_language_en)
    "ja" -> stringResource(Res.string.detail_language_ja)
    "ko" -> stringResource(Res.string.detail_language_ko)
    else -> code
}

private data class DetailValue(val icon: ImageVector, val label: String, val value: String, val fullValue: String = value)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun MediaDetailFacts(metadata: List<MediaDetailMetadata>, kind: MediaKind, progress: String?, lastChapter: String?,
    latestEnabled: Boolean = true, onLatest: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val status = metadata.firstOrNull { it.field == MediaDetailField.STATUS }?.value
    val region = metadata.firstOrNull { it.field == MediaDetailField.REGION }?.value
    if (status != null || region != null) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), itemVerticalAlignment = Alignment.CenterVertically) {
        if (status != null) EviloEllipsisText(status,
            Modifier.background(colors.primaryContainer, CircleShape).padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer, maxLines = 1, identity = status, copyText = status)
        if (region != null) EviloEllipsisText(region, style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant, maxLines = 1, identity = region, copyText = region)
    }
    val stats = mutableListOf<DetailValue>()
    val date = metadata.firstOrNull { it.field == MediaDetailField.UPDATED }?.value
    val popularity = metadata.firstOrNull { it.field == MediaDetailField.POPULARITY }?.value
    if (date != null) stats += DetailValue(EviloIcons.History, stringResource(Res.string.media_detail_updated),
        date.substringBefore('T').substringBefore(' '), date)
    if (popularity != null) stats += DetailValue(EviloIcons.BarChart, stringResource(Res.string.media_detail_popularity),
        popularity.reversed().chunked(3).joinToString(",").reversed(), popularity)
    if (progress != null) {
        val video = kind == MediaKind.ANIME || kind == MediaKind.FILM
        stats += DetailValue(EviloIcons.CheckCircle, stringResource(if (video) Res.string.detail_progress_watched
            else Res.string.detail_progress_read), progress)
    }
    // Provider-defined short facts use the same layout, not a hard-coded fourth slot.
    // Leave long labels and prose in the wrapping text area below.
    val compactFacts = metadata.filter { it.customLabel != null && it.customLabel.length <= 12 && it.value.length <= 16 }
    for (entry in compactFacts) stats += DetailValue(EviloIcons.Info,
        crow.evilo.ui.displayText(checkNotNull(entry.customLabel)), entry.value)
    if (stats.isNotEmpty()) DetailValues(stats)
    if (!lastChapter.isNullOrBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            Icon(EviloIcons.Bookmark, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
            // The ellipsis renderer converts the entire formatted value once, including the provider title.
            EviloEllipsisText(org.jetbrains.compose.resources.stringResource(Res.string.detail_last_position, lastChapter),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 1, identity = lastChapter, copyText = lastChapter)
        }
    }
    metadata.firstOrNull { it.field == MediaDetailField.LATEST_CHAPTER }?.let { latest ->
        val action = if (onLatest == null) Modifier else Modifier.clickable(
            enabled = latestEnabled && LocalEviloPageActive.current, role = Role.Button,
            onClickLabel = stringResource(if (kind == MediaKind.ANIME || kind == MediaKind.FILM)
                Res.string.media_detail_play_latest else Res.string.media_detail_open_latest), onClick = onLatest)
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(colors.primaryContainer).then(action)
            .heightIn(min = EviloLayout.MinimumTouchTarget).padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(EviloIcons.Updates, null, Modifier.size(16.dp), tint = colors.onPrimary)
            }
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(mediaDetailFieldLabel(MediaDetailField.LATEST_CHAPTER), style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimaryContainer)
                EviloEllipsisText(latest.value, style = MaterialTheme.typography.titleSmall, color = colors.onPrimaryContainer,
                    maxLines = 2, identity = latest, copyText = latest.value)
            }
            if (onLatest != null) Icon(EviloIcons.ChevronRight, null, Modifier.size(EviloLayout.InlineIconSize),
                tint = colors.onPrimaryContainer)
        }
    }
    val aliases = remember(metadata) {
        metadata.mapNotNull { entry -> if (entry.field == MediaDetailField.ALIAS) entry.value else null }
    }
    if (aliases.isNotEmpty()) DetailAliases(aliases)
    val remaining = metadata.filter { (it.field == null && it !in compactFacts) || it.field == MediaDetailField.ACCESS }
    if (remaining.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        var settled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { settled = true }
        for (entry in remaining) key(entry) {
            val alpha = remember { androidx.compose.animation.core.Animatable(if (settled) 0f else 1f) }
            LaunchedEffect(Unit) { alpha.animateTo(1f, EviloMotion.componentSpec()) }
            val label = entry.customLabel ?: mediaDetailFieldLabel(checkNotNull(entry.field))
            EviloEllipsisText("$label: ${entry.value}", Modifier.graphicsLayer { this.alpha = alpha.value },
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, identity = entry, copyText = entry.value)
        }
    }
}

/** One bounded row even for a provider's full list of names. Preserve punctuation and spelling in the dialog. */
@Composable
private fun DetailAliases(aliases: List<String>) {
    val active = LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val label = mediaDetailFieldLabel(MediaDetailField.ALIAS)
    val summary = remember(aliases) { aliases.take(3).joinToString("  ·  ") }
    var showing by remember(aliases, active) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(eviloControlFill())
        .clickable(enabled = active, role = Role.Button, onClickLabel = stringResource(Res.string.media_detail_aliases_show)) {
            showing = true
        }.heightIn(min = EviloLayout.MinimumTouchTarget)
        .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
        Icon(EviloIcons.Font, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(crow.evilo.ui.displayText(summary), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (aliases.size > 1) EviloCountBadge(aliases.size.toString())
        Icon(EviloIcons.ChevronRight, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.onSurfaceVariant)
    }
    if (showing && active) EviloDialog(onDismissRequest = { showing = false }, title = label, icon = EviloIcons.Font) {
        SelectionContainer {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                for (name in aliases) Text(crow.evilo.ui.displayText(name), Modifier.fillMaxWidth()
                    .background(colors.surfaceContainer, MaterialTheme.shapes.extraSmall).padding(EviloSpacing.Medium),
                    color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Compact values share a band; large text gets another line instead of narrower columns. */
@Composable
private fun DetailValues(values: List<DetailValue>) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    BoxWithConstraints(Modifier.fillMaxWidth().background(eviloControlFill(), shape)
        .animateContentSize(EviloMotion.componentSpec())
        .padding(horizontal = EviloSpacing.ExtraSmall, vertical = EviloSpacing.Medium)) {
        val density = LocalDensity.current
        val textStyle = MaterialTheme.typography.labelMedium
        val measurer = rememberTextMeasurer()
        val labelInsets = 14.dp + EviloSpacing.ExtraSmall * 3 // icon, gap and both cell insets
        val minWidth = remember(values, textStyle, measurer, density) {
            val widest = values.flatMap { it.label.split(' ') }.maxOf {
                measurer.measure(it, textStyle, softWrap = false, maxLines = 1).size.width
            }
            maxOf(96.dp * density.fontScale.coerceAtLeast(1f), with(density) { widest.toDp() } + labelInsets)
        }
        val columns = (maxWidth / minWidth).toInt().coerceIn(1, values.size)
        val rowWidth = constraints.maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            for (line in values.chunked(columns)) {
                // A translated label may take two lines. Reserve the same title height for its peers.
                val labelHeight = with(density) {
                    val width = (rowWidth / line.size - 14.dp.roundToPx() - EviloSpacing.ExtraSmall.roundToPx() * 3).coerceAtLeast(1)
                    val tallest = line.maxOf {
                        measurer.measure(it.label, textStyle, constraints = Constraints(maxWidth = width)).size.height
                    }
                    maxOf(EviloLayout.InlineIconSize, tallest.toDp())
                }
                // Only actual values participate in each row. A missing field never leaves a blank slot.
                Row(Modifier.fillMaxWidth()) {
                    for ((index, entry) in line.withIndex()) key(index, entry.label) {
                        EviloTextAnchor(entry.fullValue, Modifier.weight(1f).padding(horizontal = EviloSpacing.ExtraSmall),
                            identity = entry.label) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                Row(Modifier.heightIn(min = labelHeight), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall, Alignment.CenterHorizontally)) {
                                    Icon(entry.icon, null, Modifier.size(14.dp), tint = colors.primary)
                                    Text(entry.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                                        color = colors.onSurfaceVariant)
                                }
                                EviloAnimatedText(entry.value, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurface, textAlign = TextAlign.Center, label = "detail-value",
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
