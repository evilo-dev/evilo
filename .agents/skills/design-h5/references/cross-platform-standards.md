# evilo Cross-Platform Standards (KMP App / Desktop / Web)

`design-h5/` defines one shared design language implemented by `evilo-app` across **Android, iOS, Windows, Linux, macOS, and Web**.

## 1. Adaptive Breakpoints & Container Geometry (`EviloLayout.kt`)

| Window Class | Width Range | Primary Targets | Horizontal Padding | Max Width | Grid Density |
| --- | --- | --- | --- | --- | --- |
| **Compact** | `< 600dp` | Android / iOS phones, narrow Web | `16dp` (`PagePadding`) | Full width | 1 col list / 2–3 col covers |
| **Medium** | `600–839dp` | Foldables, tablets, small windows | `16dp` (`PagePadding`) | `1200dp` centered | Adaptive plugin rows; configured 2–3 cover columns or 1 list column |
| **Expanded** | `≥ 840dp` | Windows, Linux, macOS, Desktop Web | `24dp` (`WidePagePadding`) | `1200dp` (`900dp` reader/detail, `640dp` sheet) | Adaptive plugin rows; configured 2–3 cover columns or 1 list column |

- Center scrollable lists inside `BoxWithConstraints(..., contentAlignment = Alignment.TopCenter)` with `Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize()` and responsive `PagePadding` / `WidePagePadding`.
- Keep `HomeCapsuleClearance` bottom padding on root lists so floating navigation never obscures the last item.

## 2. Platform Safe Areas, Glass & Input Parity

- **Safe areas**: Respect `WindowInsets.safeDrawing` and `imePadding()` on Android/iOS; avoid redundant mobile inset gaps on Desktop; use `viewport-fit=cover` on Web.
- **Backdrop blur fallback**: Where `BlurEffect.isSupported()` is false, render the dense translucent vertical gradient (`92–98%`) with top specular rim rather than a flat opaque box.
- **Input modes**:
  - Touch: `48dp` minimum target; capsule feedback uses `88% → 108%` icon spring rather than rectangular ripples.
  - Pointer / Desktop / Web: subtle hover surface elevation, draggable scrollbar, pointer-captured slider drag.
  - Keyboard: visible focus ring in `InputMode.Keyboard`, Arrow navigation in capsule menus, `Escape` dismissal, and focus restoration to trigger on popover close.
- **Reduced motion**: Respect `MotionDurationScale == 0f` in Compose and `prefers-reduced-motion: reduce` on Web across all transitions.
