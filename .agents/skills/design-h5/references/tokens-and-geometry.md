# evilo Design Tokens, Surfaces & Rounded Icons

## 1. Color System & Palettes (`EviloPalette.kt`, `EviloTheme.kt`)

- **13 portable presets**: `Default` (Monochrome, fresh-install default), `Teal` (curated M3 baseline), `Green Apple`, `Lavender`, `Midnight Dusk`, `Ocean`, `Rose`, `Sunset`, `Forest`, `Amber`, `Arctic`, `Plum`, `Sand`, plus **Custom RGB** (Primary / Secondary / Tertiary accents).
- **Independent Light & Dark tones**: Every preset computes separate Light and Dark schemes. Neutral surfaces carry a subtle `3.5%` accent tint (`0%` achromatic for `Default`), while primary/secondary/tertiary accents are contrast-checked to **WCAG 4.5:1** against both foreground ink and all surface containers.
- **Role discipline**: Never hardcode literal hex colors in UI code; always use `MaterialTheme.colorScheme` roles, `eviloAppBarColor(colors)` (`surface` mixed 8% toward `primary`), and `EviloStatusColors` (green installed badge).
- **Surface hierarchy**: `surfaceContainerLowest` -> `surfaceContainerLow` -> `surfaceContainer` -> `surfaceContainerHigh` -> `surfaceContainerHighest` separate layers without stacking shadows.

## 2. Typography (`EviloTheme.kt`)

- **Default family**: `SYSTEM DEFAULT` (`FontFamily.Default`).
- **Single weight, zero synthesis**: Use weight `400` or `500` uniformly across standard and emphasized roles with `FontSynthesis.None` / `font-synthesis: none` and `letterSpacing = 0.sp`. Never apply ad-hoc `FontWeight.SemiBold`/`Bold`, fake italic, or local monospace overrides in feature screens.
- **Scale (`size / lineHeight` in sp)**:
  - Display: `40/48`, `34/42`, `30/38`
  - Headline: `28/36`, `24/32`, `22/30`
  - Title: `20/28`, `16/24`, `14/20`
  - Body: `16/26`, `14/22`, `12/18`
  - Label: `14/20`, `12/16`, `11/16`

## 3. Spacing, Shapes & Layout Constants (`EviloLayout.kt`)

- **Spacing (`EviloSpacing`)**: `4 / 8 / 12 / 16 / 24 / 32 dp` (`ExtraSmall` through `Section`).
- **Layout widths & padding (`EviloLayout`)**:
  - `PagePadding = 16dp`, `WidePagePadding = 24dp`, `ExpandedBreakpoint = 840dp`
  - `ContentMaxWidth = 960dp`, `ReaderMaxWidth = 720dp`, `PageStateMaxWidth = 480dp`
  - `MinimumTouchTarget = 48dp`, `BorderWidth = 1dp`
- **Radii (`EviloRadius`)**:
  - `8dp` (`ExtraSmall`): compact tags, inline code pills
  - `12dp` (`Small`): icon buttons, compact metadata chips, work avatars, toast close buttons
  - `16dp` (`Medium`): media covers, work/chapter/episode rows, settings cards
  - `24dp` (`Large`): plugin cards, `EviloSettingsGroup`, status banners, KPI/chart cards, empty states
  - `28dp` (`ExtraLarge`): `AlertDialog` and `ModalBottomSheet` top corners
  - `CircleShape` / `999px` (`Pill`): floating navigation capsule and selection, search fields, standard Material buttons, filter/history capsules, MD3 slider tracks and thumbs
- **Elevation**: `0dp` flat cards with `1dp` `outlineVariant` border; `3dp` ordinary AppBar; `6dp` floating controls & toasts.

## 4. Glass & Surface Tiers

1. **Flat Opaque**: `surfaceContainerLow` or `surface` + `1dp` `outlineVariant`, `0dp` shadow.
2. **`EviloGlassSurface`**: Single-layer translucent `surfaceContainer` (`92%` alpha) with an interior vertical highlight gradient painted inside the clipped Surface (`0dp` shadow, no nested clipping box).
3. **`EviloNavigationGlass`**: Floating navigation capsule and anchored popovers — `16dp` backdrop `BlurEffect` (with dense opaque gradient fallback where unsupported), bright top edge highlight, vertical tint gradient, and outer `dropShadow` isolated from the clipped `graphicsLayer` interior so enter/exit transitions never clip shadows into rectangles.
4. **`EviloSheetAppearance`**: Modal bottom sheets — `94%` `surfaceContainerLow` container, `24%` `scrim`, `24%` nested group surface, `18%` top drag-handle interior highlight, `28dp` top corners.

## 5. Rounded Path & Icon Construction (`EviloIcons.kt`)

- **Viewport**: Uniform `24 × 24` coordinate space (`24dp` standard, `18dp` inline, `32dp` state emblem).
- **Balanced stroke weight**: `2.2` unit stroke for all standard icons — full and legible at `18dp` without feeling thin or heavy.
- **Rounded geometry**:
  - Always set `StrokeCap.Round` and `StrokeJoin.Round` (`stroke-linecap="round"`, `stroke-linejoin="round"`).
  - Soften sharp corners with short quadratic curves (`Q` / `q`).
- **Key Navigation & Action Icons**:
  - `EviloIcons.Browse` (compass), `EviloIcons.History` (clock), `EviloIcons.Updates` (rounded outline notification bell with top crown and bottom clapper arc), `EviloIcons.Favorite` (rounded heart).
  - `EviloIcons.Refresh`: open circular arc (`r = 7.5`, centered at `12,12`) with its arrowhead aligned smoothly to the upper-right arc endpoint (`M18.5,15.75a7.5,7.5 0,1 1,0 -7.5 M18.5,4.5v3.75h-3.75`). Never reuse `Refresh` as the bottom-capsule Updates destination icon.
  - `EviloIcons.Settings`: one shared hollow six-tooth outline gear at `2.8` stroke width with rounded teeth and an open circular center.
- **Sync invariant**: Every path in `EviloIcons.kt` used in navigation or shared components must match `EVILO_ICONS` in `design-h5/index.html` verbatim.
