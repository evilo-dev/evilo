# evilo design-h5

Zero-dependency cross-platform visual, component, layout, icon, and motion
reference for evilo across Android, iOS, Windows, Linux, macOS, and Web.

This directory is the unified visual standard for `evilo-app`. It intentionally
omits full application routes so visual tokens, adaptive layout rules, and
reusable interactive primitives stay decoupled from business flows. See
`.agents/skills/design-h5/SKILL.md` and `docs/design-system.md` for usage rules.

## Run

Open the self-contained HTML file directly in any browser:

```sh
design-h5/index.html
```

Or serve it locally with Node on port `8081` (auto-increments if `8081` is in
use):

```sh
node design-h5/server.mjs
```

Open `http://127.0.0.1:8081/`. Override host or port with `HOST` and `PORT`.

## Contents

- `index.html`: Self-contained single-file visual reference (inline CSS and JS,
  zero external dependencies):
  - **Cross-Platform Baseline (`#standards`)**: Interactive Compact / Medium /
    Expanded breakpoint simulator (`EviloLayout`), adaptive margins (`16dp` /
    `24dp`), `ContentMaxWidth` (`960dp`), `EviloAppBarTitle` symmetric subtitle
    slide, animated Back expansion, and TopAppBar contextual spinning refresh.
  - **Themes & Palettes (`#themes`)**: All 13 portable evilo presets (`Default`
    Monochrome through `Sand`) plus Custom RGB accents, each rendered in Light
    and Dark tones using the exact contrast and neutral-tint formulas from
    `EviloPalette.kt`.
  - **Color Tokens (`#colors`)**: Live computed M3 roles and status colors
    (`EviloStatusColors`) with one-click hex copy.
  - **Typography (`#typography`)**: System default font stack
    (`font-synthesis: none`, single weight, zero letter spacing) and the full
    `EviloTheme` type scale (`displayLarge` through `labelSmall`).
  - **Surfaces, Spacing & Glass (`#surfaces`)**: Spacing scale (`4`–`32`),
    radius scale (`8`–`28` + pill), and interactive comparison of flat cards,
    `EviloGlassSurface`, `EviloNavigationGlass`, `EviloSheetAppearance`, and
    tinted AppBar surfaces.
  - **Icon System (`#icons`)**: Full 1:1 synchronized `EviloIcons` rounded
    outline glyphs (`24×24` viewport, `2.2` stroke, `Updates` bell glyph,
    tangent-aligned `Refresh` arc, hollow six-tooth `2.8` stroke `Settings`
    gear) with `18dp` / `24dp` / `32dp` sizing, 24×24 construction grid toggle,
    and one-click Kotlin reference copy.
  - **Shared Components & Patterns (`#components`)**: Buttons, MD3 Expressive
    sliders & gradient color sliders, search field with colorful history
    capsules, `EviloSettingsGroup`, floating navigation capsule with elastic
    30% stretch-slide indicator and anchored glass popover, redesigned
    `MyUpdates` pattern (TopAppBar refresh + animated status banner + date
    grouping), Reading Stats 14-day animated bar chart, cover grid vs. coverless
    dynamic-tag rows (zero-snap crossfade), anime player primitives, dialogs,
    sheets, pull-to-refresh, long-press tooltips, empty/retry states, and
    floating toast.
  - **Motion Lab (`#motion`)**: `EviloMotion` timing tokens plus interactive
    demos for the 450ms soft-edge circular theme reveal, `EviloPageTransition`
    stack push/pop, `EviloChangingText` character-diff counter, modal sheet,
    and simulated `prefers-reduced-motion`.
- `server.mjs`: Zero-dependency Node static server on port `8081`.
- `package.json`: `dev` and `start` scripts invoking `node server.mjs`.
