package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSheetAppearance
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.eviloSheetProperties
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloStringResource as stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AnimePlayerSettingsSheet(
    controller: AnimeVideoController,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    keepScreenOn: Boolean,
    hasExternalUrl: Boolean,
    onSelectStream: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    autoNext: Boolean,
    onAutoNextChange: (Boolean) -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val scaleOptions = listOf(
        VideoScaleMode.FIT to Res.string.anime_scale_fit,
        VideoScaleMode.FILL to Res.string.anime_scale_fill,
        VideoScaleMode.ZOOM to Res.string.anime_scale_zoom,
    )
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = EviloSheetAppearance.containerColor,
            contentColor = EviloSheetAppearance.contentColor,
            scrimColor = EviloSheetAppearance.scrimColor,
            dragHandle = { EviloSheetAppearance.DragHandle() },
            tonalElevation = 0.dp,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(EviloMotion.componentSpec())
                    .padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            ) {
                val canResetPlayback = kotlin.math.abs(controller.playbackSpeed - 1.0f) >= 0.01f ||
                    controller.scaleMode != VideoScaleMode.FIT
                val resetLabel = stringResource(Res.string.settings_plan_reader_reset_defaults)
                val resetPlayback: () -> Unit = {
                    controller.setSpeed(1.0f)
                    controller.setScaleMode(VideoScaleMode.FIT)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = maxWidth < 420.dp || LocalDensity.current.fontScale > 1.3f
                    if (stacked) {
                        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            Text(
                                text = stringResource(Res.string.anime_player_settings),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            TextButton(
                                enabled = canResetPlayback,
                                onClick = resetPlayback,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) { Text(resetLabel) }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(Res.string.anime_player_settings),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            TextButton(
                                enabled = canResetPlayback,
                                onClick = resetPlayback,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) { Text(resetLabel) }
                        }
                    }
                }

                // Playback Speed
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = EviloSheetAppearance.groupColor,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Text(
                            text = stringResource(Res.string.anime_playback_speed),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                            modifier = Modifier.fillMaxWidth().selectableGroup(),
                        ) {
                            speeds.forEach { speed ->
                                val selected = kotlin.math.abs(controller.playbackSpeed - speed) < 0.01f
                                AnimeChoicePill(
                                    label = "${speed}x",
                                    selected = selected,
                                    onClick = { controller.setSpeed(speed) },
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )

                        // Video Scale
                        Text(
                            text = stringResource(Res.string.anime_video_scale),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        EviloSingleChoice(
                            title = stringResource(Res.string.anime_video_scale),
                            current = controller.scaleMode,
                            choices = scaleOptions.map { (mode, labelRes) -> mode to stringResource(labelRes) },
                            enabled = true,
                            onSelect = { controller.setScaleMode(it) },
                        )
                    }
                }

                // Stream/Line selector if > 1
                if (streams.size > 1) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = EviloSheetAppearance.groupColor,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            Text(
                                text = stringResource(Res.string.anime_stream_line),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                modifier = Modifier.fillMaxWidth().selectableGroup(),
                            ) {
                                streams.forEachIndexed { idx, stream ->
                                    AnimeChoicePill(
                                        label = stream.title,
                                        selected = idx == activeStreamIndex,
                                        onClick = { onSelectStream(idx) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Keep screen on + External Player
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = EviloSheetAppearance.groupColor,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = EviloLayout.MinimumTouchTarget)
                                .toggleable(
                                    value = keepScreenOn,
                                    role = Role.Switch,
                                    onValueChange = onKeepScreenOnChange,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = stringResource(Res.string.reader_keep_screen_on),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = keepScreenOn, onCheckedChange = null)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = EviloLayout.MinimumTouchTarget)
                                .toggleable(
                                    value = autoNext,
                                    role = Role.Switch,
                                    onValueChange = onAutoNextChange,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = stringResource(Res.string.video_auto_next),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = autoNext, onCheckedChange = null)
                        }
                        if (hasExternalUrl) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            FilledTonalButton(
                                onClick = onOpenExternal,
                                modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Link, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(Res.string.anime_external_player))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surface,
        EviloMotion.componentSpec(),
        label = "anime-choice-container",
    )
    val content by animateColorAsState(
        if (selected) colors.onSecondaryContainer else colors.onSurface,
        EviloMotion.componentSpec(),
        label = "anime-choice-content",
    )
    val borderColor by animateColorAsState(
        if (selected) colors.primary else colors.outlineVariant,
        EviloMotion.componentSpec(),
        label = "anime-choice-border",
    )
    Surface(
        modifier = modifier.heightIn(min = EviloLayout.CompactActionHeight).selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = onClick,
        ),
        shape = CircleShape,
        color = container,
        contentColor = content,
        border = BorderStroke(EviloLayout.BorderWidth, borderColor),
    ) {
        Row(
            modifier = Modifier.heightIn(min = EviloLayout.CompactActionHeight).padding(horizontal = EviloSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
