---
name: design-h5
description: Maintain and apply evilo's standalone zero-dependency `design-h5/` visual reference as the global style, theme, color, typography, icon, surface, component, and motion baseline for `evilo-app`. Use when editing `design-h5/` or aligning Compose UI styling, components, and transitions across Android, desktop, web, and iOS.
---

# evilo design-h5

`design-h5/` is the global visual and component reference for `evilo-app` across Android, desktop, web, and iOS. Keep `design-h5/index.html` a self-contained, zero-dependency single HTML file (directly openable in any browser or via `node design-h5/server.mjs` on port `8081`).

## Scope

- Cover evilo's reusable visual tokens, themes, palettes, surfaces, rounded outline icons, shared UI components, and interactive motion/drag/state transitions.
- Do **not** add full application pages, mock business routes, Vue/Vite build chains, or npm/CDN dependencies to `design-h5/`.
- Keep `design-h5/index.html`, `docs/design-system.md`, and `evilo-app` aligned in the same change whenever shared tokens, components, icons, or transitions change.

## Reference Guides

Read the relevant reference file before editing `design-h5/` or shared `evilo-app` UI:

- **[Tokens, Surfaces & Rounded Geometry](references/tokens-and-geometry.md)**: 13 presets + Custom RGB, M3 roles, `SYSTEM DEFAULT` typography, `EviloSpacing`/`EviloRadius`, glass/surface tiers, and `EviloIcons` balanced rounded-path rules (`2.2` stroke, `StrokeCap.Round`/`StrokeJoin.Round`, `2.8` hollow six-tooth gear).
- **[Shared Components](references/components.md)**: Buttons, MD3 Expressive sliders & color sliders, dialogs, modal sheets, pull-to-refresh & loading rings, long-press tooltips, search & history capsules, settings groups, floating navigation capsule & glass popovers, cover grid vs. coverless dynamic-tag rows, and anime/novel/manga reader primitives.
- **[Motion, Drag & State Transitions](references/motion-and-interactions.md)**: `450ms` soft-edge circular theme reveal, `EviloMotion` curves, smooth slider/pointer dragging, exit-animation retention, shadow-safe layer clipping, layout transitions, and reduced-motion fallbacks.

## Editing Rules

- Keep `design-h5/` free of external project paths, third-party attribution notes, or external CDN/font links.
- Every interactive component in `design-h5/index.html` (sliders, popovers, dialogs, sheets, tooltips, tabs, capsule indicator, layout switches) must animate smoothly on enter, drag, state change, and exit — never jump frames or snap `hidden` mid-transition.
- Do not start `node design-h5/server.mjs` or run builds/tests unless the user explicitly asks to run them.
