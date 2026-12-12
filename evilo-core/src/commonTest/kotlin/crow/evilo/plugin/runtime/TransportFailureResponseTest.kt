package crow.evilo.plugin.runtime

import crow.evilo.network.ktor.HttpNetworkException
import crow.evilo.network.ktor.HttpResponseLimitException
import crow.evilo.network.ktor.HttpTransportTimeoutException
import crow.evilo.plugin.api.SourceRequest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransportFailureResponseTest {
    private val request = SourceRequest("https://mapi.example.club/api/v3/comic2/example?platform=1")

    @Test
    fun networkFailuresResumeOnlyWhenThePluginDeclaresTheCapability() {
        val failure = HttpNetworkException(IOException("Unable to resolve host"))
        val response = transportFailureResponse(declared = true, request = request, failure = failure)
        assertEquals(TRANSPORT_FAILURE_STATUS, response?.statusCode)
        assertEquals(request.url, response?.url)
        assertTrue(response?.headers.orEmpty().isEmpty())
        assertEquals("", response?.body)
        // Without the declaration the host keeps the old fail-fast behavior.
        assertNull(transportFailureResponse(declared = false, request = request, failure = failure))
    }

    @Test
    fun timeoutsAreTransportFailuresButPolicyRejectionsAreNot() {
        assertTrue(resumableTransportFailure(HttpTransportTimeoutException(5_000)))
        assertTrue(resumableTransportFailure(HttpNetworkException(IOException("boom"))))
        assertNull(transportFailureResponse(declared = true, request = request,
            failure = HttpResponseLimitException(1024, 200)))
        assertNull(transportFailureResponse(declared = true, request = request, failure = IOException("boom")))
    }
}
