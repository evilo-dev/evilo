# evilo design-h5

Zero-dependency visual reference for evilo's Material Design 3 theme system,
palettes, typography, spacing, shapes, glass/surface tiers, rounded outline
icons, shared UI components, and motion tokens.

This directory is the global visual reference for `evilo-app`. It intentionally
omits full application pages and routing so visual styling, tokens, and
reusable primitives stay decoupled from screen flows. See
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
  - **Themes & Palettes**: All 13 portable evilo presets (`Default` Monochrome,
    Teal, Green Apple, Lavender, Midnight Dusk, Ocean, Rose, Sunset, Forest,
    Amber, Arctic, Plum, Sand) plus Custom RGB accents, each rendered in Light
    and Dark tones using the same contrast and neutral-tint formulas as
    `EviloPalette.kt`.
  - **Color Tokens**: Live computed M3 roles and status colors (`EviloStatusColors`)
    with one-click hex copy.
  - **Typography**: System default font stack (`font-synthesis: none`, zero
    letter spacing) and the full `EviloTheme` type scale (`displayLarge` through
    `labelSmall`).
  - **Surfaces, Spacing & Glass**: Spacing scale (`4`–`32`), radius scale
    (`8`–`28` + pill), and interactive comparison of flat cards,
    `EviloGlassSurface`, `EviloNavigationGlass`, `EviloSheetAppearance`, and
    tinted AppBar surfaces.
  - **Icon System**: Shared `EviloIcons` rounded outline glyphs (`24` viewport,
    `2.2` stroke, hollow six-tooth `2.8` stroke Settings gear).
  - **Components**: Buttons, search field with borderless colorful history
    capsules, segmented controls, `EviloSettingsGroup` rows/switches/sliders,
    status badges, standalone floating navigation capsule with anchored glass
    popover, empty/retry states, and floating toast notifications.
  - **Motion & Theme Transitions**: `EviloMotion` timing tokens and interactive
    demos for the 450ms soft-edge circular theme transition (`expand` on dark or
    palette changes, `contract` on dark-to-light, `cubic-bezier(0.455, 0.03, 0.515, 0.955)`
    with 40% radial feather and neutral-tint disc fallback), icon morph,
    `EviloAnimatedText` replacement, menu pop-in, and modal sheet transitions.
- `server.mjs`: Zero-dependency Node static server on port `8081`.
- `package.json`: `dev` and `start` scripts invoking `node server.mjs`.
