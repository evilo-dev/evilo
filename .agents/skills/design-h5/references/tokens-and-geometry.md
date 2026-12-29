# evilo Design Tokens, Surfaces & Rounded Icons

## 1. Color System & Palettes (`EviloPalette.kt` ↔ `design-h5/scripts/palettes.js`)

- **13 portable presets**: `Default` (cobalt-slate, fresh-install default), `Teal` (curated M3 baseline), `Green Apple`, `Lavender`, `Midnight Dusk`, `Ocean`, `Rose`, `Sunset`, `Forest`, `Amber`, `Arctic`, `Plum`, `Sand`, plus **Custom RGB** (3 accent seeds: Primary / Secondary / Tertiary).
- **Independent Light & Dark tones**: `Default` uses explicit cobalt-slate role tables from `docs/design-system.md`, with cool slate-neutral light surfaces and layered deep-blue dark surfaces; every foreground role pair and accent-on-surface pairing keeps >=4.5:1 contrast. Its historical `MONOCHROME`, `BLACK`, and `WHITE` keys resolve to the same Default scheme. Other portable presets retain the `3.5%` primary neutral tint and 20-step contrast solver; retain readable text and semantic error roles in both modes.
- **Role discipline**: Never hardcode literal hex colors in UI components; always consume `MaterialTheme.colorScheme` (or `--ev-*` in `design-h5`), `eviloAppBarColor(colors)` (`surface` mixed 8% toward `primary`), and `EviloStatusColors` (success/warning/info/installed container pairs).

## 2. Typography (`EviloTheme.kt` ↔ `design-h5/styles/tokens.css`)

- **Default family**: `SYSTEM DEFAULT` (`FontFamily.Default`).
- **Single weight, zero synthesis**: Uniform weight (`400` or `500`), `FontSynthesis.None` / `font-synthesis: none`, `letterSpacing = 0.sp`. Never apply ad-hoc `FontWeight.SemiBold` / `Bold` overrides in screens or KPI cards.
- **Scale (`size / lineHeight` in sp)**:
  - Display: `40/48`, `34/42`, `30/38`
  - Headline: `28/36`, `24/32`, `22/30`
  - Title: `20/28`, `16/24`, `14/20`
  - Body: `16/26`, `14/22`, `12/18`
  - Label: `14/20`, `12/16`, `11/16`

## 3. Spacing, Radii & Layout Constants (`EviloLayout.kt`)

- **Spacing (`EviloSpacing`)**: `4 / 8 / 12 / 16 / 24 / 32 dp` (`ExtraSmall` → `Section`).
- **Layout widths & breakpoints (`EviloLayout`)**:
  - `RailBreakpoint = 600dp`, `ExpandedBreakpoint = 840dp`
  - `PagePadding = 16dp`, `WidePagePadding = 24dp`
  - `ContentMaxWidth = 1200dp`, `ReaderMaxWidth = 900dp`
  - `SheetMaxWidth = 640dp`, `ToastMaxWidth = 480dp`, `PageStateMaxWidth = 480dp`
  - `MinimumTouchTarget = 48dp`, `BorderWidth = 1dp`
- **Radii (`EviloRadius`)**: `10dp` (`ExtraSmall`), `14dp` (`Small`), `18dp` (`Medium`), `24dp` (`Large`), `28dp` (`ExtraLarge`), `CircleShape` / `999px` (`Pill`).
- **Elevation**: `0dp` flat cards with `1dp` `outlineVariant`; `3dp` AppBar; `6dp` floating controls & toasts.

- **Media geometry**: `--ev-cover-radius` defaults to 16px, independent of the general radius scale. `--ev-cover-gap` is 12px. The stroke stays inside the common perimeter, not on a separate square caption layer.

## 4. Glass & Surface Tiers

1. **Ordinary canvas & panels**: `surfaceContainerLow` → `background` with a subtle 5%-primary veil on ordinary pages only. Settings groups use an 80%-surface fill with a quiet outline and inset highlight; opaque `surface` / `surfaceContainerLow` controls remain readable with `0dp` shadow.
2. **`EviloGlassSurface`**: Single-layer `92%` `surfaceContainer` with interior top vertical highlight (`0dp` shadow).
3. **`EviloNavigationGlass`**: `16dp` backdrop `BlurEffect` (dense gradient fallback where unsupported), bright top rim highlight, and `dropShadow` isolated outside the clipped `graphicsLayer`.
4. **`EviloSheetAppearance`**: `94%` `surfaceContainerLow` container, `24%` scrim, `24%` nested group fill, `18%` top handle highlight, `28dp` top corners.

## 5. Rounded Outline Icons (`EviloIcons.kt` ↔ `design-h5/scripts/icons.js`)

- Uniform `24 × 24` viewport (`18dp` inline, `24dp` standard, `32dp` state emblem).
- `2.2` rounded stroke (`StrokeCap.Round`, `StrokeJoin.Round`, quadratic `Q/q` corner softening).
- `EviloIcons.Updates` is a dedicated rounded outline bell (`HomeDestination.UPDATES`); `EviloIcons.Refresh` is a tangent-aligned circular refresh arrow; `EviloIcons.Settings` is the shared rounded gear at `2.1` stroke.
- All glyphs in `design-h5/scripts/icons.js` stay 1:1 synchronized with `EviloIcons.kt`.
