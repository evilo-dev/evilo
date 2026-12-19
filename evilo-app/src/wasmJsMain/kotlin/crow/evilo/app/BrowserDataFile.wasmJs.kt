@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package crow.evilo.app

import kotlin.js.js

internal actual fun startBrowserTextSave(text: String, filename: String, mime: String, completion: (Int) -> Unit): Unit = js("""
(function () {
    try {
        const blob = new Blob([text], {type: mime});
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        const urls = globalThis.__eviloDataExportUrls || (globalThis.__eviloDataExportUrls = new Set());
        urls.add(url);
        link.href = url;
        link.download = filename;
        document.body.appendChild(link);
        link.click();
        link.remove();
        setTimeout(() => { URL.revokeObjectURL(url); urls.delete(url); }, 30000);
        completion(1);
    } catch (_) {
        completion(3);
    }
})()
""")

internal actual fun startBrowserTextOpen(accept: String, maxBytes: Int, onResult: (Int, String) -> Unit): Unit = js("""
(function () {
    try {
        let settled = false;
        function done(code, payload) {
            if (settled) return;
            settled = true;
            input.remove();
            onResult(code, payload || '');
        }
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = accept;
        input.style.display = 'none';
        input.addEventListener('change', () => {
            const file = input.files && input.files[0];
            if (!file) { done(1, ''); return; }
            if (file.size > maxBytes) { done(2, 'Selected file exceeds size limit.'); return; }
            file.text().then(content => done(0, content), () => done(2, 'Failed to read selected file.'));
        });
        input.addEventListener('cancel', () => done(1, ''));
        document.body.appendChild(input);
        input.click();
    } catch (_) {
        onResult(2, 'File picker is unavailable.');
    }
})()
""")

internal actual fun cleanBrowserDataFileUrls(): Unit = js("""
{
    const urls = globalThis.__eviloDataExportUrls;
    if (urls) {
        urls.forEach(url => URL.revokeObjectURL(url));
        urls.clear();
    }
}
""")
