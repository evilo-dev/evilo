package crow.evilo.network.ktor

import crow.evilo.plugin.api.SourceRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ImageProgressDiagnosticsTest {
    @Test fun progressUsesReceivedBytesAndDeclaredTotalOnly() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine { respond("1234", headers = headersOf("Content-Length", "4")) }), requestTimeoutMillis = 0)
        try {
            val progress = mutableListOf<HttpTransferProgress>()
            transport.fetch(SourceRequest(url = "https://example.invalid/image"), 4, progress::add)
            assertEquals(HttpTransferProgress(0, 4), progress.first())
            assertEquals(HttpTransferProgress(4, 4), progress.last())
            assertTrue(progress.zipWithNext().all { (a, b) -> b.receivedBytes >= a.receivedBytes })
        } finally { transport.close() }
    }
    @Test fun unknownTotalRemainsIndeterminate() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine { respond("1234") }), requestTimeoutMillis = 0)
        try {
            val progress = mutableListOf<HttpTransferProgress>()
            transport.fetch(SourceRequest(url = "https://example.invalid/image"), 4, progress::add)
            assertEquals(4L, progress.last().receivedBytes)
            assertTrue(progress.all { it.totalBytes == null })
        } finally { transport.close() }
    }
    @Test fun packageStreamingReportsOnlyArtifactBytesWithoutBufferingTheManifestAsProgress() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            respond("x".repeat(9000), headers = headersOf("Content-Length", "9000"))
        }), requestTimeoutMillis = 0)
        try {
            val policy = PackageNetworkPolicy("https://example.invalid/test")
            val artifact = "https://example.invalid/test/artifacts/sha256/aa/${"a".repeat(64)}.wasm"
            val received = mutableListOf<HttpTransferProgress>()
            val client = PolicyPackageNetworkClient(transport, policy) { received += it }
            client.fetch(policy.manifestUrl)
            assertTrue(received.isEmpty())
            var delivered = 0
            client.fetchTo(artifact, crow.wasmline.loader.network.WasmlineNetworkSink { _, _, count -> delivered += count })
            assertEquals(9000, delivered)
            assertEquals(HttpTransferProgress(0, 9000), received.first())
            assertEquals(HttpTransferProgress(9000, 9000), received.last())
            assertTrue(received.any { it.receivedBytes in 1..8999 })
            received.clear()
            client.fetch(artifact)
            assertEquals(HttpTransferProgress(9000, 9000), received.last())
        } finally { transport.close() }
    }

    @Test fun fontPolicyFailureKeepsOperationAndHopWithoutSecrets() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine { error("No request may be sent.") }), requestTimeoutMillis = 0)
        try {
            val failure = assertFailsWith<FontDownloadException> {
                transport.download("https://example.invalid/fonts/file?token=secret", 4, { false }, FontDownloadOperation.MANIFEST_SIGNATURE) { }
            }
            assertEquals(FontDownloadOperation.MANIFEST_SIGNATURE, failure.operation)
            assertEquals(0, failure.hop)
            assertEquals("https://example.invalid:443", failure.origin)
            assertFalse(failure.message.orEmpty().contains("secret"))
            assertFalse(failure.message.orEmpty().contains("/fonts"))
        } finally { transport.close() }
    }
}
