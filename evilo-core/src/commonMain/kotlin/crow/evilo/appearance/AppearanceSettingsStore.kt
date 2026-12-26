package crow.evilo.appearance

import crow.evilo.architecture.MviStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AppearanceSettingsState(
    val settings: AppearanceSettings = AppearanceSettings(),
    val initialized: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    /** Completed mutations, including failures, let presentation release an old-theme frame. */
    val revision: Long = 0,
    /** In-memory acknowledgement; only successful ResetMotion commits increment it. */
    val resetSuccessCount: Long = 0L,
)

sealed interface AppearanceSettingsIntent {
    data object Refresh : AppearanceSettingsIntent
    data class SelectMode(val mode: ThemeMode) : AppearanceSettingsIntent
    data class SelectPreset(val preset: ThemePreset) : AppearanceSettingsIntent
    data class ApplyCustomColors(val colors: CustomThemeColors) : AppearanceSettingsIntent
    data class SelectPageTransition(val style: PageTransitionStyle) : AppearanceSettingsIntent
    data class SelectMotionPace(val pace: MotionPace) : AppearanceSettingsIntent
    data class SelectThemeReveal(val enabled: Boolean) : AppearanceSettingsIntent
    data object ResetMotion : AppearanceSettingsIntent
}

/** App-owned settings outlive the page; a palette changes only after persistence acknowledges it. */
class AppearanceSettingsStore(
    private val preferences: AppearanceSettingsRepository,
    parentScope: CoroutineScope,
) : MviStore<AppearanceSettingsState, AppearanceSettingsIntent> {
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val operations = Mutex()
    private val mutable = MutableStateFlow(AppearanceSettingsState())
    override val state = mutable.asStateFlow()

    suspend fun initialize() = operations.withLock {
        try {
            val saved = preferences.appearanceSettings.first()
            mutable.update { it.copy(settings = saved.copy(preset = saved.preset.currentPreset()), initialized = true, error = null) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            mutable.update { it.copy(initialized = false, error = detail(failure)) }
        }
    }

    override fun dispatch(intent: AppearanceSettingsIntent) {
        if (!lifetime.isActive) return
        if (intent == AppearanceSettingsIntent.Refresh) {
            scope.launch { initialize() }
            return
        }
        if (!mutable.value.initialized) return
        scope.launch {
            operations.withLock {
                mutable.update { it.copy(saving = true) }
                try {
                    currentCoroutineContext().ensureActive()
                    // Keep the applied state paired with a commit even when the owning scope closes.
                    withContext(NonCancellable) {
                        val saved = preferences.updateAppearanceSettings { current ->
                            when (intent) {
                                is AppearanceSettingsIntent.SelectMode -> current.copy(mode = intent.mode)
                                is AppearanceSettingsIntent.SelectPreset -> current.copy(preset = intent.preset.currentPreset())
                                is AppearanceSettingsIntent.SelectPageTransition -> current.copy(pageTransition = intent.style)
                                is AppearanceSettingsIntent.SelectMotionPace -> current.copy(motionPace = intent.pace)
                                is AppearanceSettingsIntent.SelectThemeReveal -> current.copy(themeReveal = intent.enabled)
                                AppearanceSettingsIntent.ResetMotion -> current.copy(
                                    motionPace = MotionPace.STANDARD,
                                    pageTransition = PageTransitionStyle.SLIDE_FADE,
                                    themeReveal = true,
                                )
                                is AppearanceSettingsIntent.ApplyCustomColors -> {
                                    require(intent.colors.isValid()) { "Custom theme colors must be six-digit RGB values." }
                                    current.copy(preset = ThemePreset.CUSTOM, customColors = intent.colors)
                                }
                                AppearanceSettingsIntent.Refresh -> current
                            }
                        }
                        mutable.update { it.copy(
                            settings = saved.copy(preset = saved.preset.currentPreset()),
                            error = null,
                            resetSuccessCount = if (intent == AppearanceSettingsIntent.ResetMotion) it.resetSuccessCount + 1L else it.resetSuccessCount,
                        ) }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { mutable.update { it.copy(error = detail(failure)) } }
                finally { mutable.update { it.copy(saving = false, revision = it.revision + 1) } }
            }
        }
    }

    override suspend fun close() { lifetime.cancelAndJoin() }

    private fun detail(failure: Exception): String = (failure.message ?: failure.toString()).take(4000)
}
