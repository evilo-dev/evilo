package crow.evilo.feature.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal enum class PlaybackPolling(val intervalMs: Long?) {
    IDLE(null), VISIBLE(250L), HIDDEN(750L),
}

/** Cancel the active ticker before publishing the final idle position. */
internal suspend fun pollPlaybackProgress(polling: Flow<PlaybackPolling>, sample: () -> Unit) {
    var wasActive = false
    polling.distinctUntilChanged().collectLatest { mode ->
        val intervalMs = mode.intervalMs
        if (intervalMs != null) {
            wasActive = true
            while (true) {
                sample()
                delay(intervalMs)
            }
        } else if (wasActive) {
            wasActive = false
            sample()
        }
    }
}
