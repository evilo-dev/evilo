@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package crow.evilo.feature.reader

import kotlin.js.js

internal actual fun browserVideoMount(
    id: String,
    url: String,
    startSeconds: Double,
    autoPlay: Boolean,
    muted: Boolean,
    playbackRate: Double,
    objectFit: String,
    onPlay: (Boolean) -> Unit,
    onPaused: () -> Unit,
    onBuffering: (Boolean) -> Unit,
    onSeek: (Double) -> Unit,
    onProgress: (Double, Double, Double) -> Unit,
    onEnded: () -> Unit,
    onError: (String) -> Unit,
): Boolean = js("""
(function () {
    try {
        if (typeof document === 'undefined' || !document.body) return false;
        const map = (globalThis.__eviloVideos = globalThis.__eviloVideos || {});
        if (map[id]) {
            try { map[id].pause(); map[id].remove(); } catch (_) {}
            delete map[id];
        }
        const video = document.createElement('video');
        video.id = id;
        video.src = url;
        video.controls = true;
        video.playsInline = true;
        video.preload = 'metadata';
        video.muted = muted;
        video.playbackRate = playbackRate;
        video.style.position = 'fixed';
        video.style.zIndex = '10';
        video.style.backgroundColor = '#000';
        video.style.objectFit = objectFit;
        video.style.display = 'none';
        const reportProgress = () => {
            const dur = isFinite(video.duration) ? video.duration : 0;
            let buf = 0;
            try {
                if (video.buffered && video.buffered.length > 0) {
                    buf = video.buffered.end(video.buffered.length - 1);
                }
            } catch (_) {}
            onProgress(video.currentTime || 0, dur, buf);
        };
        video.addEventListener('loadedmetadata', () => {
            if (startSeconds > 0 && isFinite(video.duration) && startSeconds < video.duration) {
                try { video.currentTime = startSeconds; } catch (_) {}
            }
            reportProgress();
        });
        video.addEventListener('play', () => { if (!video.paused) onPlay(false); });
        video.addEventListener('playing', () => {
            if (!video.paused) { onBuffering(false); onPlay(true); }
        });
        video.addEventListener('pause', () => {
            if (video.paused) { reportProgress(); onPaused(); }
        });
        video.addEventListener('seeking', () => { onSeek(video.currentTime); });
        video.addEventListener('waiting', () => { onBuffering(true); });
        video.addEventListener('canplay', () => { onBuffering(false); });
        video.addEventListener('timeupdate', reportProgress);
        video.addEventListener('progress', reportProgress);
        video.addEventListener('ended', () => { onEnded(); });
        video.addEventListener('error', () => {
            const err = video.error;
            const msg = (err && err.message) ? err.message : (err ? ('Media error ' + err.code) : 'Playback failed');
            onError(msg);
        });
        document.body.appendChild(video);
        map[id] = video;
        if (autoPlay) {
            const p = video.play();
            if (p && typeof p.catch === 'function') p.catch(() => { if (video.paused) onPaused(); });
        }
        return true;
    } catch (_) {
        return false;
    }
})()
""")

internal actual fun browserVideoLayout(
    id: String,
    leftPx: Double,
    topPx: Double,
    widthPx: Double,
    heightPx: Double,
    visible: Boolean,
): Unit = js("""
(function () {
    const map = globalThis.__eviloVideos;
    const video = map && map[id];
    if (!video) return;
    if (!visible || widthPx <= 0 || heightPx <= 0) {
        video.style.display = 'none';
        return;
    }
    video.style.display = 'block';
    video.style.left = leftPx + 'px';
    video.style.top = topPx + 'px';
    video.style.width = widthPx + 'px';
    video.style.height = heightPx + 'px';
})()
""")

internal actual fun browserVideoPlay(id: String): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (!video) return;
    const p = video.play();
    if (p && typeof p.catch === 'function') p.catch(() => {});
})()
""")

internal actual fun browserVideoPause(id: String): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (video) try { video.pause(); } catch (_) {}
})()
""")

internal actual fun browserVideoSeek(id: String, seconds: Double): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (video) try { video.currentTime = seconds; } catch (_) {}
})()
""")

internal actual fun browserVideoSetRate(id: String, rate: Double): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (video) try { video.playbackRate = rate; } catch (_) {}
})()
""")

internal actual fun browserVideoSetMuted(id: String, muted: Boolean): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (video) try { video.muted = muted; } catch (_) {}
})()
""")

internal actual fun browserVideoSetObjectFit(id: String, objectFit: String): Unit = js("""
(function () {
    const video = globalThis.__eviloVideos && globalThis.__eviloVideos[id];
    if (video) try { video.style.objectFit = objectFit; } catch (_) {}
})()
""")

internal actual fun browserVideoUnmount(id: String): Unit = js("""
(function () {
    const map = globalThis.__eviloVideos;
    const video = map && map[id];
    if (!video) return;
    try {
        video.pause();
        video.removeAttribute('src');
        video.load();
        video.remove();
    } catch (_) {}
    delete map[id];
})()
""")
