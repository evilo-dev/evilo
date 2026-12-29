package crow.evilo.feature.reader

import crow.evilo.architecture.MviStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ReaderSettingsState(
    val settings: ReaderSettings = ReaderSettings(),
    val initialized: Boolean = false,
    val saving: Boolean = false,
    val storageError: Boolean = false,
    val error: String? = null,
    val workOverrides: List<ReaderWorkOverride> = emptyList(),
    /** In-memory acknowledgement; only successful ResetDefaults commits increment it. */
    val resetSuccessCount: Long = 0L,
) {
    fun forWork(work: ReaderWorkKey): ReaderSettings = workOverrides.firstOrNull { it.work == work }?.applyTo(settings) ?: settings
}

sealed interface ReaderSettingsIntent {
    data object Reload : ReaderSettingsIntent
    data class Layout(val value: ReaderLayout) : ReaderSettingsIntent
    data class Direction(val value: ReaderDirection) : ReaderSettingsIntent
    data class Fit(val value: ReaderFit) : ReaderSettingsIntent
    data class Background(val value: ReaderBackground) : ReaderSettingsIntent
    data class PageIndicator(val value: Boolean) : ReaderSettingsIntent
    data class TextSize(val value: Int) : ReaderSettingsIntent
    data class TextLineHeight(val value: Int) : ReaderSettingsIntent
    data class TextMargin(val value: Int) : ReaderSettingsIntent
    data class ParagraphSpacing(val value: Int) : ReaderSettingsIntent
    data class Spread(val value: ReaderSpread) : ReaderSettingsIntent
    data class Crop(val value: ReaderCrop) : ReaderSettingsIntent
    data class PageGap(val value: Int) : ReaderSettingsIntent
    data class KeepScreenOn(val value: Boolean) : ReaderSettingsIntent
    data class Orientation(val value: ReaderOrientation) : ReaderSettingsIntent
    data class VolumeKeys(val value: Boolean) : ReaderSettingsIntent
    data class Brightness(val value: Int?) : ReaderSettingsIntent
    data class TtsSpeed(val value: Int) : ReaderSettingsIntent
    data object ResetDefaults : ReaderSettingsIntent
}

/** Publish settings only after the host preference transaction commits. */
class ReaderSettingsStore(
    private val repository: ReaderSettingsRepository,
    parentScope: CoroutineScope,
) : MviStore<ReaderSettingsState, ReaderSettingsIntent> {
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(ReaderSettingsState())
    override val state = mutable.asStateFlow()

    suspend fun initialize() = mutex.withLock {
        try {
            val restored = repository.readerSettings.first().normalized()
            val overrides = (repository as? ReaderWorkSettingsRepository)?.readerWorkOverrides?.first().orEmpty()
            mutable.update { it.copy(settings = restored, workOverrides = ReaderWorkOverrideLimits.normalized(overrides),
                initialized = true, storageError = false, error = null) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { mutable.update { it.copy(initialized = true, storageError = true, error = detail(failure)) } }
    }

    override fun dispatch(intent: ReaderSettingsIntent) {
        if (!lifetime.isActive || mutable.value.saving) return
        if (intent == ReaderSettingsIntent.Reload) {
            scope.launch { initialize() }
            return
        }
        if (!mutable.value.initialized || mutable.value.storageError) return
        mutable.update { it.copy(saving = true) }
        scope.launch {
            mutex.withLock {
                try {
                    val next = when (intent) {
                        is ReaderSettingsIntent.Layout -> mutable.value.settings.copy(layout = intent.value)
                        is ReaderSettingsIntent.Direction -> mutable.value.settings.copy(direction = intent.value)
                        is ReaderSettingsIntent.Fit -> mutable.value.settings.copy(fit = intent.value)
                        is ReaderSettingsIntent.Background -> mutable.value.settings.copy(background = intent.value)
                        is ReaderSettingsIntent.PageIndicator -> mutable.value.settings.copy(showPageIndicator = intent.value)
                        is ReaderSettingsIntent.TextSize -> mutable.value.settings.copy(textSizeSp = intent.value)
                        is ReaderSettingsIntent.TextLineHeight -> mutable.value.settings.copy(textLineHeightPercent = intent.value)
                        is ReaderSettingsIntent.TextMargin -> mutable.value.settings.copy(textMarginDp = intent.value)
                        is ReaderSettingsIntent.ParagraphSpacing -> mutable.value.settings.copy(paragraphSpacingDp = intent.value)
                        is ReaderSettingsIntent.Spread -> mutable.value.settings.copy(spread = intent.value)
                        is ReaderSettingsIntent.Crop -> mutable.value.settings.copy(crop = intent.value)
                        is ReaderSettingsIntent.PageGap -> mutable.value.settings.copy(pageGapDp = intent.value)
                        is ReaderSettingsIntent.KeepScreenOn -> mutable.value.settings.copy(keepScreenOn = intent.value)
                        is ReaderSettingsIntent.Orientation -> mutable.value.settings.copy(orientation = intent.value)
                        is ReaderSettingsIntent.VolumeKeys -> mutable.value.settings.copy(volumeKeyNavigation = intent.value)
                        is ReaderSettingsIntent.Brightness -> mutable.value.settings.copy(brightnessPercent = intent.value)
                        is ReaderSettingsIntent.TtsSpeed -> mutable.value.settings.copy(ttsSpeechRatePercent = intent.value)
                        ReaderSettingsIntent.ResetDefaults -> ReaderSettings()
                        ReaderSettingsIntent.Reload -> return@withLock
                    }.normalized()
                    // An in-flight DataStore commit and the published setting must agree at shutdown.
                    withContext(NonCancellable) {
                        repository.setReaderSettings(next)
                        mutable.update { it.copy(settings = next, storageError = false, error = null,
                            resetSuccessCount = if (intent == ReaderSettingsIntent.ResetDefaults) it.resetSuccessCount + 1L else it.resetSuccessCount) }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { mutable.update { it.copy(storageError = true, error = detail(failure)) } }
                finally { mutable.update { it.copy(saving = false) } }
            }
        }
    }

    /** Save the explicit work-local reading controls; device and other text settings stay global. */
    fun setWorkSettings(work: ReaderWorkKey, settings: ReaderSettings) {
        val normalized = settings.normalized()
        saveWorkOverride(work, ReaderWorkOverride(work, normalized.layout, normalized.direction, normalized.fit,
            normalized.background, normalized.textLineHeightPercent, normalized.pageGapDp))
    }

    fun clearWorkSettings(work: ReaderWorkKey) = saveWorkOverride(work, null)

    val supportsWorkSettings: Boolean get() = repository is ReaderWorkSettingsRepository

    private fun saveWorkOverride(work: ReaderWorkKey, value: ReaderWorkOverride?) {
        val workRepository = repository as? ReaderWorkSettingsRepository ?: return
        if (!lifetime.isActive || mutable.value.saving || !mutable.value.initialized || mutable.value.storageError) return
        mutable.update { it.copy(saving = true) }
        scope.launch {
            mutex.withLock {
                try {
                    require(work.isValid()) { "Invalid reader work identifiers." }
                    withContext(NonCancellable) {
                        if (value == null) workRepository.clearReaderWorkOverride(work)
                        else workRepository.setReaderWorkOverride(value)
                        val restored = workRepository.readerWorkOverrides.first()
                        mutable.update { it.copy(workOverrides = ReaderWorkOverrideLimits.normalized(restored), storageError = false, error = null) }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { mutable.update { it.copy(storageError = true, error = detail(failure)) } }
                finally { mutable.update { it.copy(saving = false) } }
            }
        }
    }

    override suspend fun close() = withContext(NonCancellable) {
        lifetime.cancelAndJoin()
        mutable.update { it.copy(saving = false) }
    }

    private fun detail(failure: Exception): String = (failure.message ?: failure.toString()).take(4000)
}
