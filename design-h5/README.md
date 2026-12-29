# evilo design-h5

Modular, zero-dependency design-system and shared component reference for
`evilo-app` across **KMP App (Android / iOS), Desktop (Windows / Linux / macOS),
and Web**.

`design-h5/` is strictly a **visual, token, component, icon, and motion
reference** — it intentionally does **not** implement application business pages
or routing.

## Run

Because `design-h5/` uses native ES Modules (`<script type="module">`), serve it
over HTTP with Node (zero npm install required):

```sh
node design-h5/server.mjs
```

Default address: `http://127.0.0.1:8081/` (override with `HOST` and `PORT`;
auto-increments if `8081` is occupied).

## Directory Structure

- `index.html`: Collapsible glass reference shell (sliding active nav indicator,
  sticky tinted topbar with `中/EN` toggle, Palette popover, Light/Dark circular
  reveal toggle, and 6 pure reference views).
- `styles/tokens.css`: MD3 color roles, `EviloStatusColors`, `EviloSpacing`,
  `EviloRadius`, `EviloLayout` geometry, `SYSTEM DEFAULT` single-weight
  typography, `EviloMotion` tokens, and `450ms` soft-edge circular View
  Transition rules.
- `styles/components.css`: Reusable Evilo component primitives (Buttons,
  Segmented Controls, Filter Chips, `EviloSortMenu` with a native single-choice
  picker, MD3 Expressive & HSV Sliders,
  `EviloSearchField` + Colorful History Capsules, `EviloSettingsGroup` +
  `Switch`, Floating Glass Navigation Capsule + Anchored Popover, Smooth
  `0fr↔1fr` Reveal & Crossfade Swaps, Cover vs. Coverless Work Cards, Player
  Chrome, Retained-Exit Dialogs/Sheets, Glass Tooltips, Empty/Retry, Toast).
- `styles/shell.css`: Reference shell layout, responsive breakpoints, motion lab
  shell framing and 1:1 `EviloIcons` gallery styling.
- `scripts/palettes.js`: Exact port of `EviloPalette.kt` (13 presets + Custom
  3-seed RGB, explicit cobalt-slate Default light/dark role tables, and the existing
  3.5% neutral tint / 20-step contrast solver for other derived presets).
- `scripts/icons.js`: Full 1:1 synchronized `EviloIcons.kt` vector path registry
  (`24×24`, `2.2` rounded stroke, dedicated `Updates` bell, tangent-aligned
  `Refresh`, `2.1` rounded `Settings` gear).
- `scripts/motion.js`: `EviloMotion` timing/curve specs, `450ms` circular View
  Transition reveal + disc fallback, wipe and fade,
  sliding indicator sync, and reduced-motion discipline.
- `scripts/studio.js`, `styles/studio.css`: six interactive motion samples at
  `#motion`, a 0.50–2.00× speed range, reduced-motion simulation and reset.
  Effects and speed persist in browser storage only. `#media-reader` demonstrates
  the shared 0–28dp cover radius, title placement and live scrub feedback.
- `scripts/components.js`: Structured metadata for reference views, surface
  tiers, radius scale, cross-platform breakpoints, and history chip palettes.
- `scripts/app.js`: Shell & interactive component controller.
- `server.mjs`: Zero-dependency Node static HTTP server.

## Checking changes

Run `node --test design-h5/tests/*.test.mjs` for the isolated primitives. For a
visual check, compare light and dark, narrow and wide, keyboard and touch, and
reduced motion. Change the speed, replay each effect, switch rapidly between
menu triggers, and drag both ranges to each endpoint. A preview is not evidence
that the matching app interaction has been tested.
