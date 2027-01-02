package crow.evilo.feature.reader

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import android.view.translation.TranslationCapability
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationResponseValue
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** An API level alone does not imply that the device has an active translation service. */
@Composable
fun AndroidTranslationHost(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val provider by produceState<DeviceTranslation?>(null, context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            value = withContext(Dispatchers.IO) { androidTranslationProvider(context) }
        }
    }
    CompositionLocalProvider(LocalDeviceTranslation provides provider, content = content)
}

@TargetApi(31)
private fun androidTranslationProvider(context: Context): DeviceTranslation? {
    val manager = try { context.getSystemService(TranslationManager::class.java) } catch (_: RuntimeException) { null }
        ?: return null
    val capabilities = try {
        manager.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { return null }
    val installed = capabilities.filter { it.state == TranslationCapability.STATE_ON_DEVICE }
    if (installed.isEmpty()) return null
    return DeviceTranslation { source, target ->
        // Only use an installed pair, retaining the provider's full locale (e.g. zh-Hant).
        fun TranslationSpec.accepts(code: String) = locale.toLanguageTag().equals(code, true) ||
            locale.language.equals(code, true)
        val pair = installed.firstOrNull { it.sourceSpec.accepts(source) && it.targetSpec.accepts(target) }
            ?: throw TranslationException(TranslationFailure.UNAVAILABLE)
        val translation = TranslationContext.Builder(pair.sourceSpec, pair.targetSpec).build()
        AndroidTextTranslator(context, manager, translation)
    }
}

@TargetApi(31)
private class AndroidTextTranslator(
    private val context: Context,
    private val manager: TranslationManager,
    private val specs: TranslationContext,
) : LocalTextTranslator {
    private var translator: Translator? = null
    private var closed = false

    private suspend fun open(): Translator = suspendCancellableCoroutine { result ->
        manager.createOnDeviceTranslator(specs, context.mainExecutor) { created ->
            when {
                !result.isActive || closed -> created?.destroy()
                created == null -> result.resumeWithException(TranslationException(TranslationFailure.UNAVAILABLE))
                else -> {
                    translator = created
                    result.resume(created)
                }
            }
        }
    }

    override suspend fun translate(paragraphs: List<String>): List<String> {
        check(!closed)
        return withTimeoutOrNull<List<String>>(30_000) {
            val client = translator ?: open()
            val request = TranslationRequest.Builder()
                .setFlags(TranslationRequest.FLAG_TRANSLATION_RESULT)
                .setTranslationRequestValues(paragraphs.map { TranslationRequestValue.forText(it) }).build()
            suspendCancellableCoroutine { result ->
                val cancel = CancellationSignal()
                result.invokeOnCancellation { cancel.cancel() }
                client.translate(request, cancel, context.mainExecutor) callback@{ response ->
                    if (!result.isActive || !response.isFinalResponse) return@callback
                    val values = response.translationResponseValues
                    val translated = paragraphs.indices.mapNotNull { index ->
                        values[index]?.takeIf { it.statusCode == TranslationResponseValue.STATUS_SUCCESS }?.text?.toString()
                    }
                    if (response.translationStatus == TranslationResponse.TRANSLATION_STATUS_SUCCESS && translated.size == paragraphs.size) {
                        result.resume(translated)
                    } else result.resumeWithException(TranslationException(TranslationFailure.UNAVAILABLE))
                }
            }
        } ?: throw TranslationException(TranslationFailure.UNAVAILABLE)
    }

    override fun close() {
        closed = true
        translator?.destroy()
        translator = null
    }
}
