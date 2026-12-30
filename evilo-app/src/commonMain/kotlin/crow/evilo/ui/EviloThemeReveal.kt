package crow.evilo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import crow.evilo.appearance.ThemeTransitionStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

internal const val ThemeRevealDurationMillis = 450
internal val ThemeRevealEasing = CubicBezierEasing(0.455f, 0.03f, 0.515f, 0.955f)
internal const val ThemeRevealSoftEdge = 0.4f
internal const val ThemeRevealHardStop = 1f - ThemeRevealSoftEdge
private const val ThemeRevealMinRadius = 0.01f
private const val ThemeRevealMaxPixels = 8_000_000L

internal enum class ThemeRevealDirection { EXPAND, CONTRACT }

/** Move the whole feather past both edges so the last frame leaves no old-theme strip. */
internal fun themeWipeBoundary(progress: Float, direction: ThemeRevealDirection): Float {
    val fraction = progress.coerceIn(0f, 1f)
    return (if (direction == ThemeRevealDirection.EXPAND) fraction else 1f - fraction) * 1.12f - 0.06f
}

/** Presentation only: the preference store still decides whether a theme is committed. */
internal class EviloThemeRevealState {
    var running by mutableStateOf(false)
        internal set
    internal var request: ((Offset?, () -> Unit) -> Unit)? = null
    internal var finishRequest: (() -> Unit)? = null

    /** Navigation skips the visual reveal, but still applies the accepted appearance action once. */
    fun finishForNavigation() { finishRequest?.invoke() }

    fun change(origin: Offset? = null, action: () -> Unit) {
        if (running) return
        val handler = request
        if (handler == null) action() else handler(origin, action)
    }
}

internal val LocalEviloThemeReveal = staticCompositionLocalOf { EviloThemeRevealState() }

internal fun themeRevealOrigin(origin: Offset?, size: Size): Offset {
    val candidate = origin?.takeIf { it.x.isFinite() && it.y.isFinite() }
        ?: Offset(size.width / 2f, size.height / 2f)
    return Offset(candidate.x.coerceIn(0f, size.width), candidate.y.coerceIn(0f, size.height))
}

/** Distance from [origin] to the farthest corner of [size]. */
internal fun themeRevealRadius(origin: Offset, size: Size): Float = hypot(
    maxOf(origin.x, size.width - origin.x), maxOf(origin.y, size.height - origin.y),
)

/** Outer gradient radius so the inner hard stop (60%) reaches the farthest corner. */
internal fun themeRevealCoverRadius(origin: Offset, size: Size): Float =
    themeRevealRadius(origin, size) / ThemeRevealHardStop

/**
 * Palette changes and light-to-dark transitions expand the new theme outward from
 * the trigger point; dark-to-light transitions on the same palette contract the
 * outgoing dark theme inward into the trigger point.
 */
internal fun themeRevealDirection(
    before: AppearanceSettings,
    after: AppearanceSettings,
    beforeDark: Boolean,
    afterDark: Boolean,
): ThemeRevealDirection {
    val paletteChanged = before.preset != after.preset ||
        (after.preset == ThemePreset.CUSTOM && before.customColors != after.customColors)
    return if (paletteChanged) ThemeRevealDirection.EXPAND
    else if (beforeDark && !afterDark) ThemeRevealDirection.CONTRACT
    else ThemeRevealDirection.EXPAND
}

internal fun themeRevealHasVisualChange(
    before: AppearanceSettings,
    after: AppearanceSettings,
    beforeDark: Boolean,
    afterDark: Boolean,
): Boolean = beforeDark != afterDark ||
    before.preset != after.preset ||
    (after.preset == ThemePreset.CUSTOM && before.customColors != after.customColors)

internal fun themeRevealAnimatedRadius(
    origin: Offset,
    size: Size,
    direction: ThemeRevealDirection,
    progress: Float,
): Float {
    val cover = themeRevealCoverRadius(origin, size)
    val clamped = progress.coerceIn(0f, 1f)
    return when (direction) {
        ThemeRevealDirection.EXPAND -> cover * clamped
        ThemeRevealDirection.CONTRACT -> cover * (1f - clamped)
    }
}

private class ThemeFrameRequest(val completion: CompletableDeferred<IntSize> = CompletableDeferred())
private class ThemeDrawRequest(
    val appearance: AppearanceSettings,
    val revision: Long,
    val completion: CompletableDeferred<Unit> = CompletableDeferred(),
)

/**
 * Drawing-only theme reveal over a single live app/session composition.
 *
 * Captures one old-theme frame using alternating display-list layers and optional
 * bitmap readback, then masks the retained old frame with a 40% radial gradient
 * feather over 450ms:
 * - [ThemeRevealDirection.EXPAND]: new theme grows outward from the press point
 *   (dark mode or palette change).
 * - [ThemeRevealDirection.CONTRACT]: old dark theme shrinks inward into the press
 *   point, uncovering the light theme around it.
 *
 * Failed writes, zero motion scale, oversized windows, or resizes release retained
 * drawing data without altering the committed theme.
 */
@Composable
internal fun EviloThemeRevealHost(appearance: AppearanceSettings, revision: Long, saving: Boolean,
    content: @Composable () -> Unit) {
    val firstLayer = rememberGraphicsLayer()
    val secondLayer = rememberGraphicsLayer()
    var useFirstLayer by remember { mutableStateOf(true) }
    val liveLayer = if (useFirstLayer) firstLayer else secondLayer
    val scope = rememberCoroutineScope()
    val state = remember { EviloThemeRevealState() }
    val latestAppearance by rememberUpdatedState(appearance)
    val latestRevision by rememberUpdatedState(revision)
    val latestSaving by rememberUpdatedState(saving)
    val latestDark by rememberUpdatedState(LocalEviloDarkTheme.current)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var frozenLayer by remember { mutableStateOf<GraphicsLayer?>(null) }
    var frozenFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    var frozenSize by remember { mutableStateOf(IntSize.Zero) }
    var frameRequest by remember { mutableStateOf<ThemeFrameRequest?>(null) }
    var drawRequest by remember { mutableStateOf<ThemeDrawRequest?>(null) }
    var center by remember { mutableStateOf(Offset.Zero) }
    var direction by remember { mutableStateOf(ThemeRevealDirection.EXPAND) }
    var revealStyle by remember { mutableStateOf(ThemeTransitionStyle.CIRCLE) }
    val progress = remember { Animatable(1f) }
    val layerPaint = remember { Paint() }

    SideEffect {
        state.request = { requestedOrigin, action ->
            if (!state.running) {
                val pixels = viewport.width.toLong() * viewport.height.toLong()
                val scale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                if (!latestAppearance.themeReveal || latestAppearance.motion.theme == ThemeTransitionStyle.NONE || EviloMotion.durationScale <= 0f ||
                    pixels !in 1..ThemeRevealMaxPixels || scale == 0f) action()
                else {
                    state.running = true
                    var applied = false
                    fun applyOnce() {
                        if (!applied) { applied = true; action() }
                    }
                    fun clearReveal() {
                        frameRequest = null
                        drawRequest = null
                        frozenLayer = null
                        frozenFrame = null
                        frozenSize = IntSize.Zero
                        state.finishRequest = null
                        state.running = false
                    }
                    var job: Job? = null
                    lateinit var finish: () -> Unit
                    finish = {
                        try { applyOnce() }
                        finally {
                            job?.cancel()
                            if (state.finishRequest === finish) clearReveal()
                        }
                    }
                    state.finishRequest = finish
                    job = scope.launch {
                        try {
                            val before = latestAppearance
                            revealStyle = before.motion.theme
                            val beforeDark = latestDark
                            val beforeRevision = latestRevision
                            val frame = ThemeFrameRequest()
                            frameRequest = frame
                            val drawnSize = withTimeoutOrNull(1_000) { frame.completion.await() }
                            frameRequest = null
                            if (drawnSize == null || drawnSize != viewport) {
                                applyOnce()
                                return@launch
                            }
                            frozenFrame = try {
                                withTimeoutOrNull(2_000) { liveLayer.toImageBitmap() }
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                            if (drawnSize != viewport) {
                                applyOnce()
                                return@launch
                            }
                            center = themeRevealOrigin(requestedOrigin,
                                Size(drawnSize.width.toFloat(), drawnSize.height.toFloat()))
                            direction = ThemeRevealDirection.EXPAND
                            progress.snapTo(0f)
                            frozenSize = drawnSize
                            frozenLayer = liveLayer
                            useFirstLayer = !useFirstLayer
                            applyOnce()
                            val completed = withTimeoutOrNull(5_000) {
                                snapshotFlow { latestRevision to latestSaving }
                                    .first { (number, busy) -> number != beforeRevision && !busy }
                            }
                            val after = latestAppearance
                            val afterDark = latestDark
                            if (completed != null &&
                                themeRevealHasVisualChange(before, after, beforeDark, afterDark) &&
                                viewport == drawnSize) {
                                direction = themeRevealDirection(before, after, beforeDark, afterDark)
                                val nextDraw = ThemeDrawRequest(after, latestRevision)
                                drawRequest = nextDraw
                                if (withTimeoutOrNull(1_000) { nextDraw.completion.await(); true } == true) {
                                    progress.animateTo(1f, tween(EviloMotion.scaledDuration(ThemeRevealDurationMillis), easing = ThemeRevealEasing))
                                }
                            }
                        } finally {
                            // A canceled old request cannot clear a newer reveal's drawing or input state.
                            if (state.finishRequest === finish) clearReveal()
                        }
                    }
                }
            }
        }
    }
    DisposableEffect(state) { onDispose {
        state.request = null
        state.finishRequest = null
        state.running = false
    } }
    CompositionLocalProvider(LocalEviloThemeReveal provides state) {
        // The old-theme frame is drawing-only. Ordinary Back must remain reachable during capture or saving.
        Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }
            .drawWithContent {
                liveLayer.record { this@drawWithContent.drawContent() }
                val blur = if (frozenLayer != null && revealStyle == ThemeTransitionStyle.DISSOLVE)
                    12f * density * (1f - progress.value) else 0f
                liveLayer.renderEffect = if (blur > 0.5f) BlurEffect(blur, blur).takeIf { it.isSupported() } else null
                drawLayer(liveLayer)
                frameRequest?.completion?.complete(IntSize(size.width.toInt(), size.height.toInt()))
                drawRequest?.let { request ->
                    if (appearance == request.appearance && revision == request.revision && !saving)
                        request.completion.complete(Unit)
                }
                val oldLayer = frozenLayer
                if (oldLayer != null && frozenSize.width == size.width.toInt() && frozenSize.height == size.height.toInt()) {
                    val radius = themeRevealAnimatedRadius(center, size, direction, progress.value)
                    val frame = frozenFrame
                    if (direction == ThemeRevealDirection.EXPAND && radius <= ThemeRevealMinRadius) {
                        if (frame != null) drawImage(frame) else drawLayer(oldLayer)
                    } else if (radius > ThemeRevealMinRadius) {
                        drawIntoCanvas { canvas ->
                            canvas.saveLayer(Rect(Offset.Zero, size), layerPaint)
                            try {
                                if (frame != null) drawImage(frame) else drawLayer(oldLayer)
                                val mask = when (direction) {
                                    ThemeRevealDirection.EXPAND -> Brush.radialGradient(
                                        0f to Color.Transparent,
                                        ThemeRevealHardStop to Color.Transparent,
                                        1f to Color.Black,
                                        center = center,
                                        radius = radius,
                                        tileMode = TileMode.Clamp,
                                    )
                                    ThemeRevealDirection.CONTRACT -> Brush.radialGradient(
                                        0f to Color.Black,
                                        ThemeRevealHardStop to Color.Black,
                                        1f to Color.Transparent,
                                        center = center,
                                        radius = radius,
                                        tileMode = TileMode.Clamp,
                                    )
                                }
                                when (revealStyle) {
                                    ThemeTransitionStyle.DIAMOND -> {
                                        val w = size.width * progress.value
                                        val h = size.height * progress.value
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        drawPath(Path().apply {
                                            moveTo(cx, cy - h); lineTo(cx + w, cy); lineTo(cx, cy + h)
                                            lineTo(cx - w, cy); close()
                                        }, Color.Black, blendMode = BlendMode.DstOut)
                                    }
                                    ThemeTransitionStyle.DIAGONAL -> {
                                        val end = (progress.value * 1.1f).coerceAtMost(1f)
                                        val start = (progress.value * 1.1f - 0.1f).coerceAtLeast(0f)
                                        drawRect(Brush.linearGradient(0f to Color.Transparent, start to Color.Transparent,
                                            end to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn)
                                    }
                                    ThemeTransitionStyle.DISSOLVE -> drawRect(Color.Black.copy(alpha = 1f - progress.value),
                                        blendMode = BlendMode.DstIn)
                                    ThemeTransitionStyle.CIRCLE -> drawRect(brush = mask, blendMode = BlendMode.DstIn)
                                    ThemeTransitionStyle.FADE -> drawRect(Color.Black.copy(alpha = 1f - progress.value), blendMode = BlendMode.DstIn)
                                    ThemeTransitionStyle.WIPE -> {
                                        val boundary = themeWipeBoundary(progress.value, direction)
                                        val start = (boundary - 0.06f).coerceIn(0f, 1f)
                                        val end = (boundary + 0.06f).coerceIn(0f, 1f)
                                        val left = if (direction == ThemeRevealDirection.EXPAND) Color.Transparent else Color.Black
                                        val right = if (direction == ThemeRevealDirection.EXPAND) Color.Black else Color.Transparent
                                        drawRect(Brush.horizontalGradient(0f to left, start to left, end to right, 1f to right), blendMode = BlendMode.DstIn)
                                    }
                                    ThemeTransitionStyle.NONE -> Unit
                                }
                            } finally {
                                canvas.restore()
                            }
                        }
                    }
                }
            }) { content() }
    }
}
