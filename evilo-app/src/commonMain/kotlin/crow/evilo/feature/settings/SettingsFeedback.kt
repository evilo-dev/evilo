package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.app_retry
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

/** Shared readable settings error banner with an explicit retry action. */
@Composable
internal fun SettingsErrorBanner(
    message: String,
    onRetry: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.errorContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onErrorContainer,
            )
            TextButton(
                onClick = onRetry,
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onErrorContainer),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            ) {
                Text(stringResource(Res.string.app_retry), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
