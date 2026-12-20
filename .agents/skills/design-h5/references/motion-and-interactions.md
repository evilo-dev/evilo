# evilo Motion, Drag & State Transition Rules

Every visual change in both `evilo-app` and `design-h5/index.html` must transition smoothly without abrupt frame jumps, clipped shadows, or abruptly unmounted exits.

## 1. Timing & Easing Tokens (`EviloMotion.kt`)

| Role | Duration | Curve / Behavior |
| --- | --- | --- |
| Theme / Tone Reveal | `450ms` | `cubic-bezier(0.455, 0.03, 0.515, 0.955)` — 40% soft-edge radial gradient mask (`coverRadius = maxCornerDistance / 0.6`). `expand` on dark or palette change; `contract` on dark-to-light same palette. |
| Page Stack Slide | `400ms` | `cubic-bezier(0.48, 0.19, 0.05, 1.03)` |
| Page Stack Fade / Scale | `300 / 500ms` | `(0.4, 0.4, 0.17, 0.9)` / `(0.55, 0.55, 0, 1)` (`1.15 -> 1.0`, `1.0 -> 0.95`) |
| Shared Spatial | `460ms` | `cubic-bezier(0.4, 0, 0.2, 1)` |
| Modal Sheet (`SheetScheme`) | `400ms` | `cubic-bezier(0.4, 0, 0.2, 1)` — independent of shorter component exits |
| Content Swap | `380ms` | `cubic-bezier(0.48, 0.19, 0.10, 1)` (`56dp` in / `28dp` out) |
| Text / Icon Replace | `320ms` | `EviloAnimatedText` `4dp` vertical settle + fade |
| Capsule Selection | `300ms` | Lead `(0.34, 0.20, 0.08, 1)` and follow `(0.48, 0.04, 0.24, 1)` finish together |
| Capsule Icon | `80ms` press | Press to 88%, spring to 108% if selected or 100% otherwise |
| Capsule Slide | `260ms` | `cubic-bezier(0.48, 0.19, 0.10, 1)` |
| Component Enter / Exit | `220 / 180ms` | `cubic-bezier(0.4, 0, 0.2, 1)` |
| Loading Minimum Presentation | `400ms` | UI-only minimum hold so fast responses don't flash |
| Floating Toast Timeout | `5000ms` | Keyed to active toast ID; replaced toasts reset timer |

## 2. Slider & Pointer Drag Rules
- **No jump frames on drag**: Track fill, thumb position, and floating value/time tooltip update synchronously on every pointer move (`setPointerCapture` in H5; `MutableInteractionSource` + continuous state in Compose).
- **Thumb morph**: Animate handle width/height smoothly (`4dp -> 2.5dp`, `32dp -> 38dp`) on press/drag start and release.
- **Commit vs preview**: Heavy jumps (manga/video seeking) update the local preview target continuously while dragging and commit navigation cleanly on drag end; cancelled drags discard the target without jumping.

## 3. Exit Animation Retention & Layer Safety
- **Never hide before exit finishes**: Popovers, dialogs, modal sheets, and long-press tooltips stay mounted while their exit fade/scale/slide runs (`MutableTransitionState` in Compose; `.is-closing` + `transitionend` in H5), and only unmount/hide after completion.
- **Shadow bleed safety**: Any animated layer carrying `dropShadow` (such as `HomeCapsuleMenu`) must reserve outer shadow padding (`24dp`) inside its `AnimatedVisibility` container and isolate `graphicsLayer { shape; clip = true }` from `dropShadow` so Android HWUI never clips the shadow into a right-angle rectangle while `alpha < 1f`.

## 4. Layout & State Transitions
- Use smooth size/placement animations (`animateContentSize`, `animateItem`, `AnimatedContent` in Compose; CSS transitions / `grid-template-rows` / FLIP in H5) when switching between grid/list layouts, tabs (Episodes/Comments), expanding sections, or toggling empty/loading/error/content phases.
- **Reduced motion**: Honor `MotionDurationScale == 0f` in Compose and `prefers-reduced-motion: reduce` in `design-h5/index.html` by applying theme/state changes immediately without animation.
