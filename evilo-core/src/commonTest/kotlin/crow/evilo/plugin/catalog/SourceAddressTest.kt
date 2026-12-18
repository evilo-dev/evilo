package crow.evilo.plugin.catalog

import kotlin.test.Test
import kotlin.test.assertEquals

class SourceAddressTest {
    private val validator = SourceAddressValidator(listOf("https://example.org/"))

    private fun checkUrl(value: String, http: Boolean = false) =
        validator.status(value, http)

    @Test fun formUsesTheSamePolicyAndIdentityAsSubscription() {
        assertEquals(SourceAddressStatus.EMPTY, checkUrl("  "))
        assertEquals(SourceAddressStatus.INVALID, checkUrl("https://example.org/#fragment"))
        assertEquals(SourceAddressStatus.INVALID, checkUrl("https://"))
        assertEquals(SourceAddressStatus.INVALID, checkUrl("https:///catalog"))
        assertEquals(SourceAddressStatus.INVALID, checkUrl("file:///catalog"))
        assertEquals(SourceAddressStatus.CREDENTIALS, checkUrl("https://user@example.org/feed"))
        assertEquals(SourceAddressStatus.NEEDS_HTTP_CONSENT, checkUrl("http://example.org/feed"))
        assertEquals(SourceAddressStatus.READY, checkUrl("http://example.org/feed", true))
        assertEquals(SourceAddressStatus.DUPLICATE, checkUrl(" https://EXAMPLE.org:443 "))
        assertEquals(SourceAddressStatus.READY, checkUrl("https://example.org/?catalog=2"))
    }
}
