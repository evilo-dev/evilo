@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package crow.evilo.feature.reader

import kotlin.js.js

internal actual fun browserSupportsSpeechSynthesis(): Boolean =
    js("typeof window !== 'undefined' && typeof window.speechSynthesis !== 'undefined' && typeof SpeechSynthesisUtterance !== 'undefined'")

internal actual fun browserSpeechSpeak(text: String, rate: Double, onDone: () -> Unit, onError: () -> Unit): Unit = js("""
(function () {
    try {
        const synth = window.speechSynthesis;
        const seq = (globalThis.__eviloSpeechSeq = (globalThis.__eviloSpeechSeq || 0) + 1);
        synth.cancel();
        const utterance = new SpeechSynthesisUtterance(text);
        utterance.rate = rate;
        utterance.onend = () => { if (globalThis.__eviloSpeechSeq === seq) onDone(); };
        utterance.onerror = (e) => {
            if (globalThis.__eviloSpeechSeq !== seq) return;
            if (e && (e.error === 'canceled' || e.error === 'interrupted')) return;
            onError();
        };
        globalThis.__eviloSpeechUtterance = utterance;
        synth.speak(utterance);
    } catch (_) {
        onError();
    }
})()
""")

// Wasm embeds each js() literal after `=>`; statements need a function body, not a bare try.
internal actual fun browserSpeechPause(): Unit = js("{ try { window.speechSynthesis?.pause(); } catch (_) {} }")
internal actual fun browserSpeechResume(): Unit = js("{ try { window.speechSynthesis?.resume(); } catch (_) {} }")
internal actual fun browserSpeechCancel(): Unit = js("""{
    try {
        globalThis.__eviloSpeechSeq = (globalThis.__eviloSpeechSeq || 0) + 1;
        globalThis.__eviloSpeechUtterance = null;
        window.speechSynthesis?.cancel();
    } catch (_) {}
}""")
