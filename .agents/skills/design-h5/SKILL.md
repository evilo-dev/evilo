---
name: design-h5
description: Maintain and apply evilo's standalone zero-dependency `design-h5/` visual reference as the global style, theme, color, typography, icon, surface, component, and motion baseline for `evilo-app`. Use when editing `design-h5/` or aligning Compose UI styling and theme transitions across Android, desktop, web, and iOS.
---

# evilo design-h5

`design-h5/` is the global visual reference for `evilo-app` across Android, desktop, web, and iOS. It defines themes, color palettes, typography scale, spacing, radii, glass/surface tiers, rounded outline icons, shared UI components, and motion/transition curves.

## Scope

- Keep `design-h5/` focused on reusable visual tokens, themes, palettes, styles, surfaces, icons, components, and motion demos.
- Do not add full application pages, mock business routes, Vue/Vite build chains, or npm dependencies to `design-h5/`.
- Keep `design-h5/index.html` self-contained so it runs directly in a browser as a single HTML file and can also be served via `node design-h5/server.mjs` on port `8081` (auto-incrementing on conflict).

## Visual alignment with `evilo-app`

When adding or adjusting shared UI styling in `evilo-app`, check `design-h5/index.html` and `docs/design-system.md` first and keep both consistent:

- **Palettes & tones**: 13 portable presets (`Default` Monochrome, Teal, Green Apple, Lavender, Midnight Dusk, Ocean, Rose, Sunset, Forest, Amber, Arctic, Plum, Sand) plus Custom RGB accents, each supporting independent Light and Dark tones (`EviloPalette.kt`, `EviloTheme.kt`).
- **Color roles**: Use `MaterialTheme.colorScheme` roles and `EviloStatusColors` instead of hardcoded literal colors.
- **Typography**: `SYSTEM DEFAULT` with single weight (`400` or `500`), zero letter spacing, and `FontSynthesis.None` / `font-synthesis: none`.
- **Spacing & shapes**: `EviloSpacing` (`4 / 8 / 12 / 16 / 24 / 32`) and `EviloRadius` (`8 / 12 / 16 / 24 / 28` + pill).
- **Surfaces & glass**: Flat `0dp` cards with `outlineVariant` borders, `EviloGlassSurface` single-layer translucent highlight, `EviloNavigationGlass` backdrop blur with opaque gradient fallback, and `EviloSheetAppearance` (`94%` container, `24%` scrim, `18%` handle highlight).
- **Icons**: `EviloIcons` rounded outline family (`24` viewport, `2.2` stroke, `StrokeCap.Round` / `StrokeJoin.Round`; hollow six-tooth `2.8` stroke Settings gear).
- **Theme & day/night transitions**: Soft-edge circular reveal over `450ms` with `cubic-bezier(0.455, 0.03, 0.515, 0.955)` and a `40%` radial gradient feather (`coverRadius = maxCornerDistance / 0.6`). Palette changes and light-to-dark transitions expand the new theme outward from the pressed control; dark-to-light transitions on the same palette contract the outgoing dark theme inward into the pressed control. `design-h5/index.html` uses View Transitions with a `720ms` neutral-tint disc fallback; `EviloThemeReveal.kt` masks the retained outgoing frame with `BlendMode.DstIn` radial gradients over a single live composition. Reduced motion skips the animation.

## Editing rules

- When changing shared tokens, presets, icons, glass treatments, or motion timings in `evilo-app`, update `design-h5/index.html` and `docs/design-system.md` in the same change.
- Keep `design-h5/` free of external project paths, third-party reference notes, or external CDN/font links.
- Do not start `node design-h5/server.mjs` or run builds/tests unless the user explicitly asks to run them.
