---
name: design-h5
description: Maintain and enforce evilo's standalone zero-dependency `design-h5/` visual, layout, icon, component, and motion standard across Android, iOS, Windows, Linux, macOS, and Web (`evilo-app`). Use whenever editing `design-h5/`, designing or refactoring UI screens, adding icons, or aligning transitions and responsive layout across platforms.
---

# evilo design-h5

`design-h5/` is the unified cross-platform visual, component, layout, icon, and motion standard for `evilo-app` across **Android, iOS, Windows, Linux, macOS, and Web**. Keep `design-h5/index.html` a self-contained, zero-dependency single HTML file directly openable in any browser or served via `node design-h5/server.mjs` (default port `8081`).

## Core Rules

1. **Single Source of Visual Parity**: Whenever shared color roles, typography, radii, glass tiers, icons (`EviloIcons.kt`), reusable components, or `EviloMotion` transitions change in `evilo-app`, update `design-h5/index.html` and `docs/design-system.md` in the same change.
2. **Zero External Dependencies or References**: Keep `design-h5/` free of npm build chains, Vue/Vite wrappers, external CDN/font links, or references/paths to external projects.
3. **Zero Frame Jumps**: Every interactive transition in both `evilo-app` and `design-h5/index.html`—tab switches, TopAppBar contextual actions, progress/status banners, empty/content swaps, sliders, dialogs, modal sheets, glass popovers, tooltips, and layout toggles—must animate smoothly on enter, update, drag, and exit. Never toggle `hidden` or swap conditional branches abruptly mid-transition.
4. **No Full Business Routing in `design-h5/`**: Showcase reusable tokens, layouts, icons, components, and canonical UI patterns (such as the Updates feed pattern or Stats primitives) rather than mocking full application navigation stacks.

## Reference Guides

Read the relevant reference file before changing `design-h5/` or shared `evilo-app` UI:

- **[Tokens, Surfaces & Rounded Icons](references/tokens-and-geometry.md)**: 13 presets + Custom RGB, M3 roles, `SYSTEM DEFAULT` single-weight typography, `EviloSpacing`/`EviloRadius`, glass/surface tiers, and `EviloIcons` construction rules (including `Updates` bell, tangent-aligned `Refresh`, and `2.8` hollow six-tooth `Settings` gear).
- **[Shared Components & Patterns](references/components.md)**: TopAppBar contextual actions, Floating Navigation Capsule & glass popovers, redesigned Updates feed + `UpdatesStatusBanner`, MD3 Expressive sliders, dialogs & sheets, search & colorful history capsules, settings groups, cover vs. coverless work rows, downloads & reading stats primitives, reader/player chrome, and empty/retry/toast states.
- **[Motion, Drag & Zero-Jump Transitions](references/motion-and-interactions.md)**: `EviloMotion` curves, `450ms` soft-edge circular theme reveal, spinning refresh actions, `EviloChangingText` character-diff counters, `animateItem()`, `animateFloatAsState` progress bars, exit retention, shadow-safe layer clipping, and reduced-motion rules.
- **[Cross-Platform Standards](references/cross-platform-standards.md)**: Breakpoints (`Compact` / `Medium` / `Expanded`), `ContentMaxWidth` (`960dp`) & `ReaderMaxWidth` (`720dp`), safe areas, backdrop blur fallbacks, pointer vs. touch vs. keyboard focus/Escape semantics across Android, iOS, Windows, Linux, macOS, and Web.
