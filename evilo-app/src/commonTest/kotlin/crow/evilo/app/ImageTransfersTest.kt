package crow.evilo.app

import crow.evilo.network.ktor.HttpTransferProgress
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ImageTransfersTest {
    private fun pngHeader() = ByteArray(24).apply {
        byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 13, 10, 26, 10).copyInto(this)
        "IHDR".encodeToByteArray().copyInto(this, 12)
        this[19] = 1
        this[23] = 1
    }
    @Test fun visiblePageReplacesCancelledPrefetchBeforeCleanup() = runTest {
        val transfers = ImageTransfers()
        val url = "https://example.invalid/page"
        try {
            // More cycles than admission permits also check that superseded entries release theirs.
            repeat(10) {
                val started = CompletableDeferred<Unit>()
                val cleanup = CompletableDeferred<Unit>()
                val old = async {
                    transfers.obtain("a", url, true) {
                        started.complete(Unit)
                        try { awaitCancellation() }
                        finally { withContext(NonCancellable) { cleanup.await() } }
                    }
                }
                started.await()
                var release: (() -> Unit)? = null
                try {
                    transfers.obtain("b", url, false) { pngHeader() }
                    val page = transfers.obtain("a", url, false, { release = it }) { pngHeader() }
                    cleanup.complete(Unit)
                    old.join()
                    assertTrue(old.isCancelled)
                    val second = transfers.obtain("a", url, false) { error("Lost replacement") }
                    assertSame(page, second)
                } finally {
                    cleanup.complete(Unit)
                    release?.invoke()
                }
            }
        } finally { transfers.close() }
    }

    @Test fun lateProgressAndFailureFromCancelledPrefetchCannotClobberVisiblePage() = runTest {
        val transfers = ImageTransfers()
        val url = "https://example.invalid/page"
        val started = CompletableDeferred<Unit>()
        val cleanup = CompletableDeferred<Unit>()
        val state = transfers.observe("page", url)
        try {
            val old = async { runCatching {
                transfers.obtain("page", url, true) { progress ->
                    started.complete(Unit)
                    try { awaitCancellation() }
                    finally {
                        withContext(NonCancellable) {
                            cleanup.await()
                            progress(HttpTransferProgress(90, 100))
                            error("Late network failure")
                        }
                    }
                }
            } }
            started.await()
            transfers.obtain("other", url, false) { pngHeader() }
            transfers.obtain("page", url, false) { progress ->
                progress(HttpTransferProgress(24, 24))
                pngHeader()
            }
            transfers.decoded("page", url, 1f)
            cleanup.complete(Unit)
            val cause = old.await().exceptionOrNull()
            assertEquals(ImageLoadPhase.READY, state.value.phase)
            assertEquals(HttpTransferProgress(24, 24), state.value.progress)
            assertNull(state.value.failure)
            assertIs<CancellationException>(cause)
        } finally {
            cleanup.complete(Unit)
            transfers.close()
        }
    }

    @Test fun finalUnknownLengthProgressSurvivesDecodeAndFailure() = runTest {
        val transfers = ImageTransfers()
        val url = "https://example.invalid/page"
        try {
            for (fail in listOf(false, true)) {
                val state = transfers.observe("page", url)
                val result = runCatching {
                    transfers.obtain("page", url, false) { progress ->
                        repeat(24) { progress(HttpTransferProgress(it + 1L)) }
                        if (fail) error("Connection lost")
                        pngHeader()
                    }
                }
                assertEquals(fail, result.isFailure)
                assertEquals(if (fail) ImageLoadPhase.FAILED else ImageLoadPhase.DECODING, state.value.phase)
                assertEquals(HttpTransferProgress(24), state.value.progress)
            }
        } finally { transfers.close() }
    }

    @Test fun visibleCoverKeepsSharedDownloadWhenPreloadWindowCloses() = runTest {
        val transfers = ImageTransfers()
        val url = "https://example.invalid/cover"
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        try {
            val preload = async {
                transfers.obtain("cover", url, background = true) {
                    started.complete(Unit)
                    finish.await()
                    pngHeader()
                }
            }
            started.await()
            // Join before the scrolling grid cancels its speculative request.
            val visible = async(start = CoroutineStart.UNDISPATCHED) {
                transfers.obtain("cover", url, background = false) { error("Duplicate cover download") }
            }
            preload.cancelAndJoin()
            transfers.obtain("other", "https://example.invalid/other", background = false) { pngHeader() }
            finish.complete(Unit)
            assertEquals(24L, visible.await().metadata.byteSize)
        } finally {
            finish.complete(Unit)
            transfers.close()
        }
    }

    @Test fun thumbnailAndPageJoinRawTransferUntilDecodeLeaseReleases() = runTest {
        val transfers = ImageTransfers()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val calls = crow.evilo.storage.StoreLock()
        var count = 0
        var release: (() -> Unit)? = null
        suspend fun fetch(progress: (HttpTransferProgress) -> Unit): ByteArray {
            calls.withLock { count++ }
            started.complete(Unit)
            finish.await()
            return pngHeader().also { progress(HttpTransferProgress(it.size.toLong())) }
        }
        try {
            val first = async { transfers.obtain("session:image:0", "https://example.invalid/image", false,
                retainUntilDecoded = { release = it }, fetch = ::fetch) }
            started.await()
            finish.complete(Unit)
            first.await()
            val thumbnail = transfers.obtain("session:image:0", "https://example.invalid/image", false, fetch = ::fetch)
            assertEquals(1, calls.withLock { count })
            assertEquals(24L, thumbnail.metadata.byteSize)
            release?.invoke()
        } finally { transfers.close() }
    }
}
