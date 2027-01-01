package crow.evilo.feature.reader

import crow.evilo.plugin.api.PluginFilterOptions
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginFilterValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Owned by one browser on its UI dispatcher. Never retain search terms or credential references. */
internal class FilterOptionCache(parent: CoroutineScope) {
    data class Key(val surface: PluginFilterSurface, val field: String, val values: Map<String, PluginFilterValue>)
    private class Entry(val options: PluginFilterOptions, val received: TimeMark = TimeSource.Monotonic.markNow())

    private val lifetime = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + lifetime)
    private val ready = linkedMapOf<Key, Entry>()
    private val pending = mutableMapOf<Key, Deferred<PluginFilterOptions>>()
    private var warmup: Job? = null

    fun peek(key: Key): PluginFilterOptions? = ready[key]?.takeIf { it.received.elapsedNow() < 5.minutes }?.options

    suspend fun load(key: Key, fetch: suspend () -> PluginFilterOptions): PluginFilterOptions {
        peek(key)?.let { return it }
        pending[key]?.let { return it.await() }
        // A sheet leaving composition only cancels its wait, not the browser's request.
        val task = scope.async(start = CoroutineStart.LAZY) {
            try {
                val options = fetch()
                currentCoroutineContext().ensureActive()
                ready.remove(key)
                if (ready.size >= 64) ready.remove(ready.keys.first())
                ready[key] = Entry(options)
                options
            } finally {
                if (pending[key] === coroutineContext[Job]) pending.remove(key)
            }
        }
        pending[key] = task
        return task.await()
    }

    fun warm(fields: List<String>, fetch: suspend (String) -> Unit) {
        warmup?.cancel()
        // Sequential lookups let providers reuse a shared response across fields.
        warmup = scope.launch {
            for (field in fields) {
                currentCoroutineContext().ensureActive()
                try { fetch(field) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Optional choices can retry in the sheet; never fail the works list. */ }
            }
        }
    }

    fun cancelQueries() {
        warmup?.cancel()
        pending.values.toList().forEach { it.cancel() }
        pending.clear()
    }

    fun invalidate(surface: PluginFilterSurface? = null) {
        cancelQueries()
        ready.keys.removeAll { surface == null || it.surface == surface }
    }

    suspend fun close() {
        invalidate()
        lifetime.cancelAndJoin()
    }
}
