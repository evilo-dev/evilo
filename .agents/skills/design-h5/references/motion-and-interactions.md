# evilo Motion, Drag & Zero-Jump Transition Rules

Every visual change in `evilo-app` and `design-h5/index.html` must transition smoothly without frame jumps, clipped shadows, or abruptly unmounted exits. The user's Settings -> Appearance -> Motion page sets a shared pace (`EviloMotion.durationScale`: Off 0, Quick 0.65x, Standard 1x, Gentle 1.35x), page transition style (Slide and fade, Slide, Fade, Off), and circle theme reveal; system reduced-motion settings still apply.

## 1. Timing & Easing Tokens (`EviloMotion.kt`)

| Role | Duration | Curve / Behavior |
| --- | --- | --- |
| Theme / Tone Reveal | `450ms` | `cubic-bezier(0.455, 0.03, 0.515, 0.955)` — 40% soft-edge radial gradient mask (`coverRadius = maxCornerDistance / 0.6`). `expand` on dark or palette change; `contract` on dark-to-light same palette. |
| Page Stack Slide | `400ms` | `cubic-bezier(0.48, 0.19, 0.05, 1.03)` |
| Page Stack Fade / Scale | `300 / 500ms` | `(0.4, 0.4, 0.17, 0.9)` / `(0.55, 0.55, 0, 1)` (`1.15 -> 1.0`, `1.0 -> 0.95`) |
| Shared Spatial / Bar Growth | `460ms` | `cubic-bezier(0.4, 0, 0.2, 1)` |
| Modal Sheet (`SheetScheme`) | `400ms` | `cubic-bezier(0.4, 0, 0.2, 1)` — independent of shorter component exits |
| Content Swap (`EviloContentTransition`) | `380ms` | `cubic-bezier(0.48, 0.19, 0.10, 1)` (`56dp` in / `28dp` out) |
| Text / Icon Replace (`EviloAnimatedText`, `EviloAnimatedIcon`) | `320ms` | `4dp` (`6dp` icon) vertical settle + fade |
| Capsule Selection (`CapsuleLead` / `CapsuleFollow`) | `300ms` | Lead `(0.34, 0.20, 0.08, 1)` and follow `(0.48, 0.04, 0.24, 1)` finish together with up to 30% stretch |
| Capsule Icon | `80ms` press | Press to 88%, spring (`damping = 0.5, stiffness = 550`) to 108% if selected or 100% otherwise |
| Capsule Slide | `260ms` | `cubic-bezier(0.48, 0.19, 0.10, 1)` |
| Component Enter / Exit | `220 / 180ms` | `cubic-bezier(0.4, 0, 0.2, 1)` |
| Refresh Icon Spin (`EviloSpinningRefreshIcon`) | `900ms` | Linear infinite rotation while checking; returns to `0°` when idle |
| Loading Minimum Presentation | `400ms` | UI-only minimum hold so fast responses do not flash |
| Floating Toast Timeout | `5000ms` | Keyed to active toast ID; replaced toasts reset timer |

## 2. Zero-Frame-Jump Checklist

- **No raw `if/else` phase snaps**: Use `AnimatedContent` or `EviloContentTransition` when switching between empty/populated views, sub-tabs (e.g., Bookshelf ↔ Chapter Bookmarks), or view modes (Cover Grid ↔ Coverless Row). In `design-h5/index.html`, use layered `.swap-stage` / `.swap-pane` transitions instead of toggling `hidden`. Filter and scope switches keep their search field and segmented control mounted: animate keyed list items and state entries in place (`animateItem`) and reveal or collapse count/notice rows (`EviloBarTransition` / H5 `.ev-reveal`) instead of crossfading the whole page.
- **No abrupt banner or error jumps**: Wrap status banners, batch progress areas, and dialog validation errors in `AnimatedVisibility(expandVertically + fadeIn / shrinkVertically + fadeOut)` paired with `Modifier.animateContentSize(EviloMotion.componentSpec())`. In H5, use CSS `grid-template-rows: 0fr -> 1fr` + opacity transitions.
- **Smooth progress & counters**: Interpolate determinate `LinearProgressIndicator` values via `animateFloatAsState(EviloMotion.componentSpec())`, animate bar charts via `animateDpAsState(EviloMotion.spatialSpec())`, and render live numeric progress strings via `EviloChangingText` so unchanged characters stay still while only changed digits animate.
- **List mutations**: Apply `Modifier.animateItem()` on keyed `LazyColumn` items (updates, history, favorites, bookmarks, downloads, plugin updates, aggregated search groups) so insertions, removals, and reorders animate smoothly.
- **Contextual AppBar icons**: Animate appearing/disappearing TopAppBar actions with `AnimatedVisibility(fadeIn + scaleIn(0.86f) / fadeOut + scaleOut(0.86f))`.

## 3. Slider, Drag, Exit Retention & Layer Safety

- **Pointer drag**: Update track fill, thumb position, and floating value tooltip synchronously on every pointer move (`setPointerCapture` in H5; `MutableInteractionSource` + continuous state in Compose); morph thumb smoothly on press/release.
- **Exit animation retention**: Popovers, dialogs, modal sheets, and long-press tooltips must remain mounted until their exit transition completes (`MutableTransitionState` in Compose; `.is-open` opacity/transform transitions in H5 without premature `hidden`).
- **Ordinary Back**: Commit the current route immediately and let the body transition retarget. Application page previews are disabled; Back does not wait for animation idle. Theme reveal is drawing-only and ends on navigation without dropping an accepted appearance action.
- **Shadow bleed safety**: Reserve outer shadow padding (`24dp`) inside any animated container carrying `dropShadow`, and isolate `graphicsLayer { shape; clip = true }` from `dropShadow` so Android HWUI never clips shadows into rectangles while `alpha < 1f`.
- **Reduced motion**: Honor `MotionDurationScale == 0f` in Compose and `prefers-reduced-motion: reduce` (plus the interactive simulator toggle in `design-h5/index.html`) by committing state and theme changes immediately without animation.
