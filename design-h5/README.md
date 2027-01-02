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
  sticky tinted topbar with `中/EN` toggle, palette popover, light/dark
  reveal toggle, and component reference views).
- `styles/tokens.css`: MD3 color roles, `EviloStatusColors`, `EviloSpacing`,
  `EviloRadius`, `EviloLayout` geometry, `SYSTEM DEFAULT` single-weight
  typography, `EviloMotion` tokens, and `450ms` soft-edge circular View
  Transition rules.
- `styles/components.css`: Reusable Evilo component primitives (Buttons,
  Segmented Controls, Filter Chips, `EviloSortMenu` with a compact icon-only
  trigger beside search, MD3 Expressive & HSV Sliders,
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
- `scripts/choice.js`: shared anchored listbox for sorting, motion and scroll
  range. Focus stays on the trigger. Arrow keys, Home/End and typing move the
  active option; Enter or Space selects, Escape cancels and Tab moves on.
- `scripts/surfaces.js`, `styles/surfaces.css`: ten material swatches, plain
  AppBar titles, stacked search history, summary rows, paired count and accent
  colors, a retry action group, a determinate progress sample and four pinning
  ranges with overflow masks and a rounded floating action strip.
  The independently saved material is not affected by resetting motion.
- `scripts/motion.js`: `EviloMotion` timing/curves, sliding indicator sync,
  reduced-motion handling and theme reveals (circle with disc fallback,
  diamond, wipe, diagonal, dissolve, fade or none).
- `scripts/studio.js`, `styles/studio.css`: six interactive samples at `#motion`
  for text, icons, layout, panels, pages and theme. The page demo keeps both
  layers during a push/pop; the theme demo uses local light/dark colors without
  changing the shell. Defaults use the stacked page transition and bouncing
  icons. Classic short and offset slides are also selectable. The 0.50–2.00×
  speed and effects persist only in browser storage. Reduced motion and each
  channel's None option show the final state immediately. `#media-reader`
  demonstrates the 0–28dp cover radius, immediate and synchronized titles,
  animated local artwork, independent preset/custom colors, wrapping credits,
  borderless value and search surfaces, inset read-status selection, scroll ranges
  and live scrub feedback. Hold the artwork for the action-sheet example or the
  title for the full text and an explicit Copy action. Scroll, blur or an outside
  press dismisses the text. Save, share and wallpaper demonstrate presentation only.
  `#actions-inputs` includes a soft capsule heading with a type icon, equal-width
  filter tiles and high-contrast single choices. The media examples cover
  wrapping or centered credits, edge jumps with a return slot, a bounded alias
  summary, adaptive group tabs and a saved-work thumbnail. The language sample
  switches between two local excerpts, scripts and a translation, without a
  network request, key or language model. Switching excerpts clears the translation
  while retaining the selected script. The sheet keeps its heading and actions outside
  the edge-faded scroller.
  These are reusable primitives, not catalog or plugin logic.
- `scripts/hold.js`: Pointer ownership, cancellation, manual clipboard action and a local
  preview sheet with keyboard access.
- `scripts/components.js`: Structured metadata for reference views, surface
  tiers, radius scale, cross-platform breakpoints, and history chip palettes.
- `scripts/app.js`: Shell & interactive component controller.
- `server.mjs`: Zero-dependency Node static HTTP server.

## Checking changes

Run `node --test design-h5/tests/*.test.mjs` for the isolated primitives. The
search, menu and scroll tests drive the actual handlers with simulated events,
measurements and animation completions. They do not render CSS.

In a browser, check 360px and desktop widths in both tones, with keyboard,
touch and reduced motion. Confirm an IME candidate before pressing Enter to
save the term. Delete it and immediately submit it again. Hold Enter on a menu
trigger, then close and reopen the menu before its exit finishes. Change the
speed, replay each effect and drag both ranges to each endpoint. Check the
matching Compose interactions separately.
