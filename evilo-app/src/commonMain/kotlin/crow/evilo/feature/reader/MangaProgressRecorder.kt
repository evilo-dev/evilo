package crow.evilo.feature.reader

internal data class ReaderMangaViewport(val imageIndex: Int, val offset: Int, val scrolling: Boolean = false)

/** Coalesce same-page movement before the library computes daily stats and copies its maps. */
internal class MangaProgressRecorder(private val record: (ReaderMangaViewport, Long) -> Unit) {
    private var saved: ReaderMangaViewport? = null
    private var savedAt = 0L
    private var pending: ReaderMangaViewport? = null
    private var pendingAt = 0L

    fun observe(viewport: ReaderMangaViewport, observedAt: Long) {
        val previous = saved
        if (previous?.imageIndex == viewport.imageIndex && previous.offset == viewport.offset) {
            // The user dragged back to the saved position. Discard the intermediate offset.
            pending = null
            return
        }
        pending = viewport
        pendingAt = observedAt
        if (!viewport.scrolling || previous?.imageIndex != viewport.imageIndex ||
            observedAt - savedAt !in 0L until 250L) flush()
    }

    /** Preserve the observation timestamp even when disposal or a lifecycle event triggers the save. */
    fun flush() {
        val viewport = pending ?: return
        pending = null
        saved = viewport
        savedAt = pendingAt
        record(viewport, pendingAt)
    }
}
