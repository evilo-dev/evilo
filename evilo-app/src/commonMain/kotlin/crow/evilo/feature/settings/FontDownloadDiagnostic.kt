package crow.evilo.feature.settings

import androidx.compose.runtime.Composable
import crow.evilo.app.resources.*
import crow.evilo.network.ktor.FontDownloadException
import crow.evilo.network.ktor.FontDownloadOperation
import crow.evilo.network.ktor.FontDownloadRule
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun fontDownloadDiagnostic(failure: FontDownloadException): String = stringResource(
    Res.string.font_download_failure_diagnostic,
    stringResource(when (failure.operation) {
        FontDownloadOperation.MANIFEST -> Res.string.font_operation_manifest
        FontDownloadOperation.LOCK -> Res.string.font_operation_lock
        FontDownloadOperation.MANIFEST_SIGNATURE -> Res.string.font_operation_manifest_signature
        FontDownloadOperation.LOCK_SIGNATURE -> Res.string.font_operation_lock_signature
        FontDownloadOperation.FILE -> Res.string.font_operation_file
    }), failure.hop, failure.origin ?: stringResource(Res.string.image_info_unknown),
    stringResource(when (failure.rule) {
        FontDownloadRule.URL_POLICY -> Res.string.font_rule_url_policy
        FontDownloadRule.REDIRECT_LIMIT -> Res.string.font_rule_redirect_limit
        FontDownloadRule.MISSING_LOCATION -> Res.string.font_rule_missing_location
        FontDownloadRule.HTTP_STATUS -> Res.string.font_rule_http_status
        FontDownloadRule.RESPONSE_LIMIT -> Res.string.font_rule_response_limit
        FontDownloadRule.TIMEOUT -> Res.string.font_rule_timeout
        FontDownloadRule.NETWORK -> Res.string.font_rule_network
    }),
) + listOfNotNull(
    failure.statusCode?.let { stringResource(Res.string.font_download_failure_http, it) },
    failure.timeoutMillis?.let { stringResource(Res.string.font_download_failure_timeout, it) },
).joinToString(separator = "")
