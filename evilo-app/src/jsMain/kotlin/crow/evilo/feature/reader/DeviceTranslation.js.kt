package crow.evilo.feature.reader

internal actual fun hasBrowserTranslator(): Boolean = js("!!globalThis.eviloTranslator")
internal actual fun openBrowserTranslator(source: String, target: String): Int =
    js("globalThis.eviloTranslator.open(source, target)")
internal actual fun translateInBrowser(id: Int, text: String, done: (Boolean, String) -> Unit): Unit =
    js("globalThis.eviloTranslator.translate(id, text, done)")
internal actual fun closeBrowserTranslator(id: Int): Unit = js("globalThis.eviloTranslator.close(id)")
