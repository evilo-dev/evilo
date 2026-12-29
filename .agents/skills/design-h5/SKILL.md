---
name: design-h5
description: Maintain and apply evilo's modular, zero-dependency `design-h5/` design-system reference for KMP App (Android / iOS), Desktop (Windows / Linux / macOS), and Web (`evilo-app`). Covers themes, color palettes, typography, surfaces/glass, rounded outline icons, shared UI components, and motion/transitions — strictly as a reusable design reference without implementing application business pages.
---

# evilo design-h5

`design-h5/` is the unified **design-system and shared component reference** for `evilo-app` across **KMP App (Android / iOS), Desktop (Windows / Linux / macOS), and Web**.

## Purpose & Strict Boundary

- **What `design-h5/` IS**: A modular, zero-dependency HTML/CSS/ESM interactive showcase (`node design-h5/server.mjs` on port `8081`) defining Evilo's authoritative baseline for:
  - Themes & color palettes (`scripts/palettes.js` ↔ `EviloPalette.kt`)
  - Typography, spacing, radii & glass/surface tiers (`styles/tokens.css` ↔ `EviloTheme.kt`, `EviloLayout.kt`, `EviloGlassSurface.kt`, `EviloNavigationGlass.kt`, `EviloSheetAppearance.kt`)
  - Rounded outline icons (`scripts/icons.js` ↔ `EviloIcons.kt`)
  - Shared UI component primitives (`styles/components.css`, `scripts/components.js`)
  - Motion curves, theme reveals and live previews (`scripts/motion.js`, `scripts/studio.js`, `styles/studio.css` ↔ `EviloMotion.kt`, `EviloAnimatedContent.kt`, `EviloAnimatedText.kt`, `EviloThemeReveal.kt`)
  - Shared action groups, clipped cover/caption layers and continuous scrubbers (`#actions-inputs`, `#media-reader`)
- **What `design-h5/` IS NOT**: It must **never** implement application business pages, feature screens, domain workflows, or full app routing (e.g., no mock Browse/Library/Plugin Store/Reader business pages). Keep it strictly focused on reusable tokens, styles, components, and interaction/motion primitives.
- **No build chain or external dependencies**: Use plain CSS + native ES Modules + `design-h5/server.mjs`. Do not add Vite/Vue/React/npm packages, external CDN/font links, or references to external projects.

## Directory Map

| File | Responsibility |
| --- | --- |
| `design-h5/index.html` | Collapsible glass reference shell + 6 pure reference views (`foundations`, `motion`, `actions-inputs`, `navigation-surfaces`, `media-reader`, `feedback-icons`) |
| `design-h5/styles/tokens.css` | `--ev-*` MD3 color roles, spacing, radii, layout bounds, typography, motion tokens, and View Transition radial reveal |
| `design-h5/styles/components.css` | Shared reusable UI component primitives |
| `design-h5/styles/shell.css` | Reference shell layout, responsive breakpoints, motion stages, and icon gallery |
| `design-h5/scripts/palettes.js` | 1:1 port of `EviloPalette.kt` (13 presets + Custom RGB + WCAG 4.5:1 solver) |
| `design-h5/scripts/icons.js` | 1:1 synchronized `EviloIcons.kt` vector path registry |
| `design-h5/scripts/motion.js` | `EviloMotion` specs, circle/wipe/fade reveal, character-diff counter, sliding indicators |
| `design-h5/scripts/studio.js`, `design-h5/styles/studio.css` | Six independent live motion previews, custom speed, reduced-motion simulation and reset |
| `design-h5/scripts/components.js` | Reference view metadata, surface/radius specs, breakpoint specs, chip palettes |
| `design-h5/scripts/app.js` | Shell & interactive component controller (`evilo_ref_*` storage keys) |
| `design-h5/server.mjs` | Zero-dependency Node HTTP server (`127.0.0.1:8081`, auto-increment on conflict) |

## Maintenance & Alignment Rules

1. **Reference first, sync in the same change**: Whenever shared color roles, typography, radii, glass tiers, `EviloIcons.kt` glyphs, shared components, or `EviloMotion.kt` curves change in `evilo-app`, update the corresponding module in `design-h5/` and `docs/design-system.md` in the same change.
2. **Zero frame jumps**: Every interactive primitive in both `evilo-app` and `design-h5/` must animate enter, drag, state change, and exit cleanly (retained exits, `0fr↔1fr` reveals, layered crossfade swaps, elastic indicators) and respect reduced-motion settings.
3. **Keep examples independent**: use locally authored markup, tokens and glyphs. Do not add upstream names, filesystem paths, imports, copied samples, screenshots or assets. Describe a primitive by its behavior, not by where an idea came from.
4. **Check the interaction, not only the final frame**: when validation is requested, exercise the controls at 360px and desktop width in both tones, with fast repeated input and reduced motion. Verify the equivalent Compose scenes separately.
5. **Read the targeted reference before editing**:
   - **[Tokens, Surfaces & Rounded Icons](references/tokens-and-geometry.md)**
   - **[Shared Components & Primitives](references/components.md)**
   - **[Motion, Drag & Zero-Jump Transitions](references/motion-and-interactions.md)**
   - **[Cross-Platform Standards (KMP / Desktop / Web)](references/cross-platform-standards.md)**
