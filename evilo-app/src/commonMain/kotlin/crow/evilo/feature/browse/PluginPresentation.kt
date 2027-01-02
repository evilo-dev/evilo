package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloStatusColors
import kotlinx.coroutines.delay
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import crow.evilo.ui.eviloStringResource as stringResource

internal const val SourceCheckMinimumMillis = 600L

internal fun showOverseasBadge(overseas: Boolean, language: String): Boolean =
    overseas && language.substringBefore('-').substringBefore('_').equals("zh", ignoreCase = true)

@Composable
internal fun PluginRegionBadge(overseas: Boolean) {
    if (showOverseasBadge(overseas, Locale.current.language)) PluginBadge(stringResource(Res.string.plugin_overseas))
}

@Composable
internal fun PluginBadge(text: String, warning: Boolean = false, success: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    // Use one scaled line box for all states; installation is a label, never an icon.
    val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    val badgeHeight = maxOf(EviloLayout.IconSize, lineHeight + EviloSpacing.ExtraSmall * 2)
    Surface(shape = MaterialTheme.shapes.small, color = when {
        warning -> colors.errorContainer
        success -> EviloStatusColors.installedContainer
        else -> colors.surfaceContainer
    }, contentColor = when {
        warning -> colors.onErrorContainer
        success -> EviloStatusColors.onInstalledContainer
        else -> colors.onSurfaceVariant
    }) {
        Box(Modifier.height(badgeHeight)
            .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Presentation-only delay: source requests and store updates are never held back. */
@Composable
internal fun rememberMinimumSourceCheck(running: Boolean, owner: Any?, timeSource: TimeSource = TimeSource.Monotonic, requested: Int = 0): Boolean {
    var visible by remember(owner) { mutableStateOf(running) }
    var started by remember(owner) { mutableStateOf<TimeMark?>(null) }
    var previousRequest by remember(owner) { mutableStateOf(requested) }
    val newRequest = requested != previousRequest
    LaunchedEffect(owner, running, requested) {
        previousRequest = requested
        if (running || newRequest) {
            if (newRequest || started == null) started = timeSource.markNow()
            visible = true
        }
        if (!running) {
            if (visible) delay((SourceCheckMinimumMillis - (started?.elapsedNow()?.inWholeMilliseconds ?: SourceCheckMinimumMillis)).coerceAtLeast(0))
            visible = false
            started = null
        }
    }
    // The click is observable immediately, even before this effect can start.
    return running || visible || newRequest
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SourceCheckIndicator(visible: Boolean, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.source_checking)
    AnimatedVisibility(visible, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
        Box(modifier.semantics { contentDescription = description }) {
            LoadingIndicator(Modifier.size(EviloLayout.InlineLoadingIndicatorSize), color = MaterialTheme.colorScheme.primary)
        }
    }
}
