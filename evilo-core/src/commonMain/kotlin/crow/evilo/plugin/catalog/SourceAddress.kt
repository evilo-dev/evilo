package crow.evilo.plugin.catalog

import crow.evilo.network.ktor.NetworkPolicyException
import crow.evilo.network.ktor.NetworkPolicyViolation
import crow.evilo.network.ktor.PluginUrlPolicy

enum class SourceAddressStatus { EMPTY, INVALID, CREDENTIALS, NEEDS_HTTP_CONSENT, DUPLICATE, READY }

/** Local feedback only. The repository rechecks policy and uniqueness before and after fetching. */
class SourceAddressValidator(subscribed: List<String>) {
    private val identities = subscribed.mapTo(mutableSetOf(), ::sourceUrlIdentity)

    fun status(input: String, allowHttp: Boolean): SourceAddressStatus {
        val value = input.trim()
        if (value.isEmpty()) return SourceAddressStatus.EMPTY
        val checked = try {
            PluginUrlPolicy.check(value, allowHttp)
        } catch (failure: NetworkPolicyException) {
            return when (failure.violation) {
                NetworkPolicyViolation.CLEARTEXT_NOT_APPROVED -> SourceAddressStatus.NEEDS_HTTP_CONSENT
                NetworkPolicyViolation.URL_CREDENTIALS -> SourceAddressStatus.CREDENTIALS
                else -> SourceAddressStatus.INVALID
            }
        }
        val identity = sourceUrlIdentity(checked.toString())
        return if (identity in identities) SourceAddressStatus.DUPLICATE
        else SourceAddressStatus.READY
    }
}

internal fun sourceUrlIdentity(value: String): String {
    val url = PluginUrlPolicy.check(value, allowHttp = true)
    // Host spelling/default ports/root slash are equivalent; paths and queries remain server-owned.
    return PluginUrlPolicy.origin(url) + url.encodedPath.ifEmpty { "/" } +
        if ('?' in value) "?${url.encodedQuery}" else ""
}
