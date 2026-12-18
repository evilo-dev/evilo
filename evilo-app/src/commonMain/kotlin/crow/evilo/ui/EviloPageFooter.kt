package crow.evilo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when (state) {
            PageFooterState.Error -> error()
            PageFooterState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            PageFooterState.More -> OutlinedButton(onClick = onMore, enabled = enabled) { Text(moreLabel) }
            PageFooterState.End -> if (endLabel != null) Text(endLabel, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            PageFooterState.Hidden -> Unit
        }
    }
}

@Composable
internal fun EviloInlineRetry(message: String, retryLabel: String, enabled: Boolean, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = onRetry, enabled = enabled) { Text(retryLabel) }
    }
}
