package crow.evilo.feature.browse

import crow.evilo.plugin.catalog.SourceAddressStatus
import crow.evilo.plugin.catalog.SourceAddressValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceInputPolicyTest {
    @Test
    fun httpUrlsAreAcceptedWithoutASeparateConsentToggle() {
        assertTrue(sourceAllowsHttp("http://example.org/catalog.json"))
        assertTrue(sourceAllowsHttp("  http://example.org/catalog.json  "))
        assertFalse(sourceAllowsHttp("https://example.org/catalog.json"))
        assertFalse(sourceAllowsHttp("HTTP://example.org/catalog.json"))
        assertFalse(sourceAllowsHttp(""))
        val validator = SourceAddressValidator(emptyList())
        val url = "http://example.org/catalog.json"
        assertEquals(SourceAddressStatus.READY, validator.status(url, allowHttp = sourceAllowsHttp(url)))
    }
}
