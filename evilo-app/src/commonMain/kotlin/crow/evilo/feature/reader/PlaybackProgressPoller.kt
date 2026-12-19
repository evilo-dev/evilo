package crow.evilo.feature.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Cancel the ticker before publishing the final paused position. */
internal suspend fun pollPlaybackProgress(active: Flow<Boolean>, sample: () -> Unit) {
    var wasActive = false
    active.distinctUntilChanged().collectLatest { running ->
        if (running) {
            wasActive = true
            while (true) {
                sample()
                delay(250L)
            }
        } else if (wasActive) {
            wasActive = false
            sample()
        }
    }
}
