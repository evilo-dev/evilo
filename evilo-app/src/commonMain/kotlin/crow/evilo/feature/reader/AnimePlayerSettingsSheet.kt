package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSheetAppearance
import crow.evilo.ui.eviloSheetProperties
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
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
                        onClick = {
                            controller.setSpeed(1.0f)
                            controller.setScaleMode(VideoScaleMode.FIT)
                        },
                    ) {
                        Text(stringResource(Res.string.settings_plan_reader_reset_defaults))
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
                                FilterChip(
                                    selected = selected,
                                    onClick = { controller.setSpeed(speed) },
                                    label = { Text("${speed}x") },
                                    leadingIcon = if (selected) {
                                        { Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }
                                    } else null,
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
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            scaleOptions.forEachIndexed { idx, (mode, labelRes) ->
                                SegmentedButton(
                                    selected = controller.scaleMode == mode,
                                    onClick = { controller.setScaleMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, scaleOptions.size),
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(labelRes), textAlign = TextAlign.Center)
                                }
                            }
                        }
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
                                    val selected = idx == activeStreamIndex
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectStream(idx) },
                                        label = { Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = if (selected) {
                                            { Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }
                                        } else null,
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
                                modifier = Modifier.fillMaxWidth(),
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
