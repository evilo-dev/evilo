package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloChoiceMenu
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal interface LocalTextTranslator : TextTranslator {
    fun close()
}

internal fun interface DeviceTranslation {
    fun create(source: String, target: String): LocalTextTranslator
}

internal fun interface TranslationService {
    fun create(endpoint: String, source: String, target: String, apiKey: String): TextTranslator
}

internal val LocalDeviceTranslation = staticCompositionLocalOf<DeviceTranslation?> { null }
internal val LocalTranslationService = staticCompositionLocalOf<TranslationService?> { null }

private val languages = listOf(
    "zh" to "中文", "en" to "English", "ja" to "日本語", "ko" to "한국어", "ru" to "Русский",
    "es" to "Español", "pt" to "Português", "vi" to "Tiếng Việt", "fr" to "Français", "de" to "Deutsch",
    "it" to "Italiano", "id" to "Bahasa Indonesia", "th" to "ไทย", "uk" to "Українська", "pl" to "Polski",
    "ar" to "العربية", "tr" to "Türkçe", "nl" to "Nederlands", "hi" to "हिन्दी",
)

/** Plugin metadata can be a language tag, a native name or an English label, never a service address. */
private fun languageHint(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.length in 2..96 } ?: return null
    val base = value.substringBefore('-').substringBefore('_').substringBefore('(').substringBefore('（').trim()
    return languages.firstOrNull { it.first.equals(base, true) || it.second.equals(base, true) }?.first
        ?: when (base.lowercase()) {
            "chinese", "简体中文", "繁體中文", "繁体中文", "普通话", "國語" -> "zh"
            "japanese" -> "ja"
            "korean" -> "ko"
            "russian" -> "ru"
            "spanish" -> "es"
            "portuguese" -> "pt"
            "vietnamese" -> "vi"
            "french" -> "fr"
            "german" -> "de"
            else -> null
        }
}

/** Never save a service choice, text or key in navigation state, backups or plugin storage. */
@Stable
internal class TranslationOptions(language: String?, useDevice: Boolean) {
    var device by mutableStateOf(useDevice)
    private val hint = languageHint(language)
    var source by mutableStateOf(hint ?: if (device) "en" else "auto")
    var target by mutableStateOf(if (source == "zh") "en" else "zh")
    var endpoint by mutableStateOf("")
        private set
    var key by mutableStateOf("")

    fun editEndpoint(text: String) {
        // Do not silently contact a different URL by truncating a pasted address.
        val next = text.trim()
        if (endpoint != next) key = ""
        endpoint = next
    }
}

/** The browser replaces the chapter scene on each turn. Keep options above those scenes, not in saved state. */
@Composable
internal fun rememberTranslationOptions(
    state: MediaBrowserState,
    session: MediaSourceSession?,
    installationKey: String,
): TranslationOptions? {
    val item = state.selectedItem ?: return null
    if (session == null || state.kind != crow.evilo.model.MediaKind.NOVEL || state.page != MediaBrowserPage.READER) return null
    val useDevice = LocalDeviceTranslation.current != null
    return remember(session, installationKey, item.id, state.accountGeneration) {
        TranslationOptions(item.extensions["ao3.language"], useDevice)
    }
}

/** Every request is owned by this dialog. Closing it or changing chapters cancels unfinished work. */
@Composable
internal fun NovelTranslationDialog(
    options: TranslationOptions,
    original: String,
    translated: Boolean,
    hasResult: Boolean,
    onDismiss: () -> Unit,
    onSwitch: () -> Unit,
    onTranslated: (TranslatedChapter) -> Unit,
) {
    val device = LocalDeviceTranslation.current
    val service = LocalTranslationService.current
    val active = LocalEviloPageActive.current
    var failure by remember { mutableStateOf<TranslationFailure?>(null) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var running by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val busy = progress != null
    val local = options.device && device != null
    val endpointValid = local || validTranslationEndpoint(options.endpoint, options.key.isNotEmpty())
    val languagesValid = validTranslationLanguages(options.source, options.target, allowAuto = !local)
    val canStart = active && !busy && endpointValid && languagesValid && (local || service != null)
    val dismiss = { running?.cancel(); onDismiss() }
    DisposableEffect(Unit) { onDispose { running?.cancel() } }
    val start: () -> Unit = {
        if (canStart && progress == null) {
            failure = null
            progress = 0 to 0
            // Browser model creation must run in the button's user-activation turn.
            running = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var model: LocalTextTranslator? = null
                try {
                    val translator = if (local) {
                        checkNotNull(device).create(options.source, options.target).also { model = it }
                    } else checkNotNull(service).create(options.endpoint, options.source, options.target, options.key)
                    val result = translateChapter(original, translator) { done, total -> progress = done to total }
                    currentCoroutineContext().ensureActive()
                    onTranslated(result)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: TranslationException) { failure = error.reason }
                catch (_: Exception) { failure = TranslationFailure.UNAVAILABLE }
                finally {
                    model?.close()
                    progress = null
                }
            }
        }
    }
    EviloDialog(onDismissRequest = dismiss, title = stringResource(Res.string.translate_open), icon = EviloIcons.Language,
        actions = {
            val focus = LocalFocusManager.current
            EviloDialogButton(stringResource(if (busy) Res.string.translate_stop else Res.string.my_cancel),
                onClick = dismiss, primary = false)
            if (!busy) EviloDialogButton(stringResource(when {
                failure != null -> Res.string.translate_try_again
                hasResult -> Res.string.translate_another
                else -> Res.string.translate_chapter
            }), enabled = canStart, onClick = { focus.clearFocus(force = true); start() })
        }) {
        progress?.let { (done, total) ->
            if (total > 0) {
                Text(stringResource(Res.string.translate_progress, done, total), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator({ done.toFloat() / total }, Modifier.fillMaxWidth())
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
            return@EviloDialog
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            failure?.let { reason ->
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(reason) { withFrameNanos { }; requester.bringIntoView() }
                TranslationWarning(stringResource(when {
                    reason == TranslationFailure.LIMIT -> Res.string.translate_limit
                    local -> Res.string.translate_browser_failed
                    reason == TranslationFailure.ACCESS -> Res.string.translate_access
                    else -> Res.string.translate_failed
                }), Modifier.bringIntoViewRequester(requester).semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (hasResult) EviloButton(stringResource(if (translated) Res.string.translate_original else Res.string.translate_show),
                onSwitch, Modifier.fillMaxWidth(), icon = EviloIcons.Book, tone = EviloButtonTone.TONAL, maxLines = 2)
            if (device != null && service != null) {
                EviloSingleChoice(stringResource(Res.string.translate_engine), local, listOf(
                    true to stringResource(Res.string.translate_browser), false to stringResource(Res.string.translate_custom),
                ), enabled = !busy, onSelect = { useDevice ->
                    options.device = useDevice
                    if (useDevice && options.source == "auto") options.source = "en"
                    failure = null
                })
            }
            LanguageMenu(stringResource(Res.string.translate_source), options.source, !local, !busy) {
                options.source = it; failure = null
            }
            LanguageMenu(stringResource(Res.string.translate_target), options.target, false, !busy) {
                options.target = it; failure = null
            }
            if (options.source.equals(options.target, true)) TranslationWarning(stringResource(Res.string.translate_same))
            if (local) {
                Text(stringResource(Res.string.translate_browser_note), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(stringResource(Res.string.translate_privacy), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(value = options.endpoint, onValueChange = { options.editEndpoint(it); failure = null },
                    label = { Text(stringResource(Res.string.translate_endpoint)) },
                    placeholder = { Text("https://…/translate") }, singleLine = true, enabled = !busy,
                    isError = !endpointValid && options.endpoint.isNotBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                if (!endpointValid && options.endpoint.isNotBlank()) TranslationWarning(stringResource(Res.string.translate_invalid))
                Text(stringResource(Res.string.translate_local_note), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = options.key, onValueChange = { value ->
                    if (value.length <= 512 && value.none { it.isISOControl() }) options.key = value
                    failure = null
                }, label = { Text(stringResource(Res.string.translate_key)) },
                    singleLine = true, enabled = !busy && options.endpoint.startsWith("https://"),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                Text(stringResource(Res.string.translate_key_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TranslationWarning(message: String, modifier: Modifier = Modifier) {
    Text(message, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun LanguageMenu(label: String, code: String, auto: Boolean, enabled: Boolean, change: (String) -> Unit) {
    val choices = (if (auto) listOf("auto" to stringResource(Res.string.translate_auto)) else emptyList()) +
        languages + ("" to stringResource(Res.string.translate_unknown))
    // A partial tag like "pt" must not close the editor before the user can finish "pt-BR".
    var custom by remember(auto) { mutableStateOf(choices.none { it.first == code && code.isNotBlank() }) }
    EviloChoiceMenu(label, if (custom) "" else code, choices, enabled, showTitle = true, onSelect = {
        custom = it.isEmpty()
        change(it)
    })
    if (custom) OutlinedTextField(code, onValueChange = { change(it.trim()) },
        label = { Text(stringResource(Res.string.translate_custom_code)) }, singleLine = true, enabled = enabled,
        supportingText = { Text(stringResource(Res.string.translate_code_hint)) },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth())
}
