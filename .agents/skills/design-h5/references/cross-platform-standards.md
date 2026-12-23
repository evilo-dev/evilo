# evilo Cross-Platform Design Standards (Android / iOS / Windows / Linux / macOS / Web)

`design-h5/index.html` defines one unified standard implemented by `evilo-app` across all six target platforms. Follow these mapping rules so every platform feels native without breaking visual or behavioral consistency.

## 1. Adaptive Breakpoints & Container Geometry (`EviloLayout.kt`)

| Window Class | Width Range | Primary Targets | Horizontal Page Padding | Max Content Width | Grid Density |
| --- | --- | --- | --- | --- | --- |
| **Compact** | `< 600dp` | Android phones, iOS phones, narrow Web | `16dp` (`PagePadding`) | Full width (`<= 960dp`) | 1 column list / 2–3 column covers |
| **Medium** | `600–839dp` | Foldables, tablets (portrait), small desktop windows | `16dp` (`PagePadding`) | `960dp` centered | 2 columns / 3–4 column covers |
| **Expanded** | `>= 840dp` | Windows, Linux, macOS, Desktop Web, landscape tablets | `24dp` (`WidePagePadding`) | `960dp` centered (`720dp` reader/settings detail) | 3+ columns / 4–6 column covers |

- Every scrollable page (`LazyColumn` / `LazyVerticalGrid`) must sit inside `BoxWithConstraints(..., contentAlignment = Alignment.TopCenter)` with `Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize()` and responsive `PagePadding` / `WidePagePadding`—never hardcode flush-left uncentered lists on wide desktop/web screens.
- Preserve bottom clearance (`HomeCapsuleClearance`) on root destinations so the last item never hides behind the floating navigation capsule.

## 2. Platform Safe Areas & System Bars

- **Android / iOS**: Respect `WindowInsets.safeDrawing` (status bar, display cutout, gesture navigation bar, IME `imePadding()`). Immersive details, fullscreen cover preview, and readers draw edge-to-edge while painting their own status scrim.
- **Windows / Linux / macOS**: Preserve uniform top/bottom padding without adding redundant mobile inset gaps; keep TopAppBar height consistent (`eviloOrdinaryAppBarHeight()`).
- **Web (JS / WasmJs)**: Include `viewport-fit=cover`, smooth scroll containment, and responsive horizontal centering within the browser viewport.

## 3. Glass & Backdrop Blur Fallbacks (`EviloNavigationGlass.kt`)

- Where `BlurEffect.isSupported()` is true (Android 12+, Skia Desktop/iOS/Web), sample the page `GraphicsLayer` with `16dp` blur radius and `32dp` bleed outside the capsule/popover clip path.
- Where backdrop blur is unsupported or in inspection mode, automatically render the dense translucent vertical gradient fallback (`92–98%` opacity) with top specular edge highlight—never fall back to a flat unstyled rectangle.

## 4. Input Modes: Touch, Pointer & Keyboard

- **Touch (Android / iOS)**: Minimum `48dp` interactive targets. Inside `HomeNavigationCapsule`, touch feedback comes from the `88% -> 108%` icon press/release spring rather than a clipped rectangular ripple.
- **Pointer & Hover (Windows / Linux / macOS / Web)**: Provide subtle hover surface elevation (`surfaceContainerLow` / `surfaceContainerHigh`), draggable scrollbars (`MediaCatalogScrollbar`), and synchronous `setPointerCapture` / continuous pointer drag on sliders.
- **Keyboard & Focus (All Platforms)**:
  - Retain visible focus indication when `InputMode.Keyboard` is active.
  - Arrow keys navigate capsule popovers; `Escape` dismisses fullscreen overlays, popovers, dialogs, sheets, or pops the current route.
  - Restoring focus after closing a popover/dialog returns focus to the triggering control only in keyboard mode.

## 5. Typography & Reduced Motion Parity

- Use `FontFamily.Default` (`SYSTEM DEFAULT`) across all six platforms with `FontSynthesis.None` and zero letter spacing so CJK and Latin glyphs render cleanly without synthetic bold artifacts on Linux/Windows/Web.
- Honor system reduced-motion settings (`MotionDurationScale == 0f` in Compose; `prefers-reduced-motion: reduce` on Web) uniformly across theme circular reveals, page stacks, content swaps, and icon animations.
