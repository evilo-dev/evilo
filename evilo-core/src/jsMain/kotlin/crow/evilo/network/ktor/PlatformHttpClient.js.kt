package crow.evilo.network.ktor

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.coroutines.CancellationException

actual val supportsLocalPluginManifests: Boolean = false
actual val supportsConcurrentPluginRuntime: Boolean = false
internal actual fun isPlatformNetworkThrowable(failure: Throwable): Boolean =
    failure !is CancellationException && failure !is AssertionError

actual fun createEviloHttpClient(): HttpClient = HttpClient(Js) {
    configureEviloHttp()
    engine {
        configureRequest {
            credentials = "omit"
            redirect = "error"
            referrerPolicy = "no-referrer"
        }
    }
}
