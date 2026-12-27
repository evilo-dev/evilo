package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

internal enum class PageFooterState { Error, Loading, More, End, Hidden }

internal fun pageFooterState(loading: Boolean, failed: Boolean, hasMore: Boolean,
    refreshing: Boolean = false, showEnd: Boolean = false): PageFooterState = when {
    failed -> PageFooterState.Error
    refreshing -> PageFooterState.Hidden
    loading -> PageFooterState.Loading
    hasMore -> PageFooterState.More
    showEnd -> PageFooterState.End
    else -> PageFooterState.Hidden
}

@Composable
internal fun EviloPageFooter(state: PageFooterState, enabled: Boolean, moreLabel: String,
    onMore: () -> Unit, modifier: Modifier = Modifier, endLabel: String? = null,
    error: @Composable () -> Unit) {
    AnimatedContent(
        targetState = state,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            (fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()))
                .using(SizeTransform(clip = false) { _, _ -> EviloMotion.componentSpec() })
        },
        contentAlignment = Alignment.Center,
        label = "evilo-page-footer",
    ) { target ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (target) {
                PageFooterState.Error -> error()
                PageFooterState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                PageFooterState.More -> OutlinedButton(
                    onClick = onMore,
                    enabled = enabled && target == state,
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                ) { Text(moreLabel) }
                PageFooterState.End -> if (endLabel != null) Text(endLabel, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                PageFooterState.Hidden -> Unit
            }
        }
    }
}

@Composable
internal fun EviloInlineRetry(
    message: String,
    retryLabel: String,
    enabled: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        horizontalAlignment = horizontalAlignment,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = if (horizontalAlignment == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(
            onClick = onRetry,
            enabled = enabled,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) { Text(retryLabel) }
    }
}
