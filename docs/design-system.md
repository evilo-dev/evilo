# Evilo Design System

## Scope and direction

Evilo uses one restrained Material Design 3 design system for Android, desktop,
web, and iOS. Page implementations stay in `evilo-app`; platform launchers do not
duplicate them. The fresh-install Default palette pairs a clear cobalt primary
with cool slate neutrals and stronger surface/border contrast. Preset accents identify selection and
primary actions, neutral surfaces separate groups, and content supplies most of
the visual detail. Do not mix
neumorphic shadows, promotional gradients, and unrelated component libraries.
The theme grid's Back control and floating catalogue controls use translucent
Material surfaces with a soft highlight. Below-cover metadata stays on the page
background; overlaid titles share the cover's four-corner clip with the image,
gradient and rim. One tinted Surface owns the background and rounded clip;
its highlight is painted inside that Surface, never
behind a transparent shadow-bearing Surface. Ordinary cards are flat; the
floating detail actions share one rounded rim without per-button shadows. Anchored menus have elevation. Cards never blur
text or capture another page. Only the floating navigation backdrop samples
the underlying content, with a tinted fallback when blur is unavailable.

Layout references inform structure, not copied implementation:

- [Material Design 3](https://m3.material.io/): color roles, navigation, shapes,
  interaction states, and accessible controls.
- Content-led pages keep a fixed AppBar. A floating capsule overlays the root
  content on both compact and expanded windows.
- Settings groups stay rounded, with readable separation between titles,
  descriptions, and actions.
- Mobile layout references add no second component library.

Implementation owners:

| File | Responsibility |
| --- | --- |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloTheme.kt` | Light/dark colors, typography, Material shapes |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloLayout.kt` | Spacing, radii, elevation, component dimensions, breakpoints |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloIcons.kt` | Shared rounded Outline icons and the hollow six-tooth gear |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloMotion.kt` | Motion durations/easing, Material motion scheme, page/content transitions |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloToast.kt` | Single floating notification, timeout, dismissal, optional action |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloComponents.kt` | Search fields, section headings, empty states, settings rows |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloButton.kt` | Shared button tones, compact tools, 52dp floating buttons and 48dp icon buttons |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloChoiceMenu.kt` | App-drawn option and command menus, focus and placement |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloAppBarTitle.kt` | Plain title, subtitle slot and text handover |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloAppBarActions.kt` | Appearing and replaced action slots with animated widths |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloMotionLayers.kt` | Paint effects driven by the owning transition clock |
| `evilo-app/src/commonMain/kotlin/crow/evilo/feature/reader/MediaDetailLayout.kt` | Header pinning, list scrolling, edge fades and a separately measured floating action group |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloValueSlider.kt` | Synchronous live values, circular scrubber and press/drag halo |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloMotionEffects.kt` | Independent text, icon and panel replacement transforms |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloCanvas.kt` | Cached, lightly tinted ordinary-page canvas; excludes reading backgrounds |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloBackKeyState.kt` | Completed hardware Back presses, repeat/cancellation handling |
| `evilo-android/src/main/kotlin/crow/evilo/app/MainActivity.kt` | Native key-to-dispatcher adaptation after pre-IME handling, without route logic |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloGlassSurface.kt` | Theme-aware translucent cards and soft highlights |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloNavigationGlass.kt` | Backdrop blur, tint, edge, shadow, and selected fill for the capsule and its menus |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloEdgeFade.kt` | Transparent vertical edge masks for works lists |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloAsyncImage.kt` | Shared Coil loading, retry, errors, and natural-ratio rendering |
| `evilo-app/src/commonMain/kotlin/crow/evilo/ui/EviloImageError.kt` | Localized, redacted image diagnostics and copy/retry actions |
| `evilo-app/src/commonMain/kotlin/crow/evilo/feature/browse/PluginNavigation.kt` | Floating home capsule, its menus and selected indicator, root scroll visibility |
| `evilo-web/src/webMain/resources/styles.css` | The HTML loading screen before shared Compose content is ready |
| `design-h5/` | Modular zero-dependency H5 visual reference (`index.html`, `styles/*.css`, `scripts/*.js`, `server.mjs`) for themes, palettes, tokens, icons, surfaces, components, and motion |

## Interactive reference

Start with `design-h5` shared examples, not replicas of app screens. The reference
shell uses a cool tinted canvas, a frosted rail with a leading selection mark,
translucent section surfaces, inset tool groups and opaque controls. Palette
samples display the active tone; the check and outline indicate selection. Keep
text contrast and the system font when translating this hierarchy to Compose.

| Example | Interaction contract | App owner |
| --- | --- | --- |
| `#motion` | Replay text, icon, layout, panel, page and theme effects. Change speed, disable an effect, simulate reduced motion or reset. | `EviloMotion`, `MotionSettingsSection` |
| `#actions-inputs` | One flexible filled action and independent tools. Press feedback stays inside the hit area; selection, focus, busy and disabled states preserve size. | `EviloButton`, `MediaDetails` |
| `#foundations` · Glass | Ten live material swatches update the same cards and floating surfaces. | `EviloGlassSurface`, `EviloNavigationGlass` |
| `#actions-inputs` · Sort order | A 48dp Tune trigger beside search announces the order. The app-drawn menu marks the selected choice and keeps keyboard focus visible. | `EviloSortMenu`, `EviloChoiceMenu` |
| `#media-reader` | Cover radius, immediate or synchronized captions, adaptive facts, four scrolling ranges, overflow fades, floating action strip and live scrubber feedback. | `MediaCatalogCard`, `MediaDetailFacts`, `MediaDetailLayout`, `ReaderProgressScrubber` |
| `#navigation-surfaces` | Both end buttons share one panel. Repeat taps during opening, switching or closing are ignored, not queued. The refresh sample drives a determinate wave and its count from the same value. | `HomeNavigationCapsule`, `HomeCapsuleMenu`, `PluginInstallProgress` |

## Colors

Use `MaterialTheme.colorScheme` roles in pages, not literal colors. The tables below
record Default's explicit cobalt-slate light/dark schemes. Appearance offers thirteen
portable presets: Default, Teal, Green Apple, Lavender, Midnight Dusk, Ocean, Rose,
Sunset, Forest, Amber, Arctic, Plum, and Sand, plus three custom RGB accents.
Default is the new-install choice and keeps the serialized `MONOCHROME` enum slot.
Historical `BLACK`/`WHITE` slots remain decodable and render/select as the same
Default palette; no enum indices or stored preferences change. Other saved
selections remain unchanged, including missing-field Teal decoding. Only Android
12+ shows the dynamic-color option. Unsupported saved dynamic preferences retain
their deterministic teal fallback.

Default caches one explicit `ColorScheme` per mode and uses curated cobalt-slate
error and scrim roles. Its preview seeds are `#2957D2`, `#52607A`,
and `#805A1E`; they do not generate its role schemes or change the custom RGB defaults.
Teal uses aligned explicit teal roles; other color presets retain their 3.5% neutral
tint and 20-step contrast solver, while Custom and Dynamic keep the shared teal neutral
base. `design-h5/scripts/palettes.js` and the light/dark startup roles in
`design-h5/styles/tokens.css` use the same Default and Teal values. Text uses readable
role pairs, while labels, checks, and selection semantics convey state in addition to color.
Shared status roles provide success, warning, and info container/on-container pairs in
addition to the installed badge pair.

| Role | Light | Dark |
| --- | --- | --- |
| `primary` | `#2957D2` | `#85ACFF` |
| `onPrimary` | `#FFFFFF` | `#081D4D` |
| `primaryContainer` | `#DCE6FF` | `#1B356B` |
| `onPrimaryContainer` | `#123280` | `#DAE6FF` |
| `secondary` | `#52607A` | `#9FB1CE` |
| `onSecondary` | `#FFFFFF` | `#1B273D` |
| `secondaryContainer` | `#E1E7F3` | `#242F45` |
| `onSecondaryContainer` | `#23304A` | `#DCE5F5` |
| `tertiary` | `#805A1E` | `#E5BE78` |
| `onTertiary` | `#FFFFFF` | `#412D08` |
| `tertiaryContainer` | `#F5E7CC` | `#4B3814` |
| `onTertiaryContainer` | `#4B3308` | `#FAEBCD` |
| `background` | `#E8EDF5` | `#0E131E` |
| `surface` | `#FFFFFF` | `#171E2E` |
| `onSurface` / `onBackground` | `#182030` | `#E8EEF8` |
| `surfaceVariant` | `#DCE3F0` | `#273248` |
| `onSurfaceVariant` | `#56627A` | `#9AA7BF` |
| `surfaceBright` | `#FFFFFF` | `#32405C` |
| `surfaceDim` | `#D7DFEE` | `#0E131E` |
| `surfaceTint` | `#2957D2` | `#85ACFF` |
| `outline` | `#7B879E` | `#6B7A96` |
| `outlineVariant` | `#A9B4C7` | `#364561` |
| `inverseSurface` | `#242D40` | `#E8EEF8` |
| `inverseOnSurface` | `#EDF1F9` | `#182030` |
| `inversePrimary` | `#6D9BFF` | `#2B5CE6` |
| `error` | `#B8282C` | `#FF8A8E` |
| `onError` | `#FFFFFF` | `#540B10` |
| `errorContainer` | `#FDE4E4` | `#69151B` |
| `onErrorContainer` | `#5C1013` | `#FFDAD9` |
| `scrim` | `#000000` | `#000000` |

Surface levels provide hierarchy without stacking shadows. `surfaceVariant` has
its own role between `surfaceContainer` and `surfaceContainerHigh`; dark
`surfaceBright` uses the highest container and `surfaceDim` uses the background.
Light `surfaceBright` uses the surface, with a separate dim tone:

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| `surfaceContainerLowest` | `#FFFFFF` | `#0B0F18` | Lowest neutral level |
| `surfaceContainerLow` | `#F4F7FC` | `#1B2335` | Search fields, settings details |
| `surfaceContainer` | `#ECF0F8` | `#212B40` | App bars, neutral badges |
| `surfaceContainerHigh` | `#E2E8F3` | `#29354E` | Higher neutral level |
| `surfaceContainerHighest` | `#D7DFEE` | `#32405C` | Image placeholders |

Use primary roles for selection and enabled primary actions. Use
`onSurfaceVariant` for authors, dates, counts, and descriptions. Use error roles
for failures, HTTP warnings, NSFW warnings, and destructive actions. Installed
badges use the shared success status pair (`EviloStatusColors`), and the same
status roles expose warning and info container/on-container pairs, with a visible
installed label. Tertiary is reserved for
occasional emphasis, not a different accent for every media type.

Ordinary pages use `eviloCanvas`: a cached vertical gradient from
`surfaceContainerLow` to `background` and a subtle 5%-primary radial veil.
Explicit reading backgrounds remain untinted. Settings groups start with an
80%-surface fill, a restrained outline and an inset highlight. Theme settings
provide ten independent glass materials: Satin (default), Soft glow, Frosted,
Liquid, Reflective, Blurred, Mica, Acrylic, Prism and Crystal. Each combines a
surface tint, edge and highlight. Show the material on the trigger and beside
its menu label against a consistent two-tone backing. The navigation blur radii are
16, 20, 28, 20, 14, 36, 4, 24, 14 and 8dp. Keep floating menu fills dense enough
for text over artwork. Plugin-detail cards retain opaque surfaces. Below-cover
titles/authors stay on the page background.
Dark mode uses the same structure and shapes with its own readable role colors.
`EviloTheme()` defaults to the system preference. Settings -> Appearance contains
three navigation links: Theme; Fonts; Motion. Secondary toolbar subtitles use the canonical
Settings - Appearance - Theme/Fonts/Motion path, never a search keyword or a verbose row description. The first opens
`SettingsSection.THEMING`, which persists System, Light, or Dark mode with 48dp mode
segments, a preset,
and custom primary/secondary/tertiary RGB accents; the custom-color Edit, Cancel, and
Apply actions keep the 48dp touch height. Fonts keeps its dedicated page.
Motion opens `SettingsSection.MOTION`. It retains the Off, Quick, Standard and
Gentle presets (duration scales 0, 0.65, 1 and 1.35), and adds a 50–200% custom
speed slider; custom duration scale is `100 / speedPercent`. Presets use two
columns on phones and four only when space permits. Label measurement switches
to full-width rows when the active font cannot fit two columns. The 48dp Reset
motion action restores every motion channel without changing the theme or colors. On narrow windows or
large text, Reset moves to a separate aligned row; preset cells measure their
labels at the active scale instead of clipping or splitting words.
Image settings keeps its Clear cache action at the same touch height.

| Channel | Choices |
| --- | --- |
| Text | Roll, Wipe, Dot matrix, Blur, Decode, Wave, Flip, Elastic pop, Glitch shift, Fade, Zoom, Off |
| Icon | Bounce, Pop, Rotate and scale, Flip, Blur, Slide, Fade, Off |
| Layout | Smooth, Snappy, Spring, Glide, Linear, Off |
| Panel / state | Slide and fade, Fade, Zoom, Blur and rise, Off |
| Page | Slide and fade, Classic short slide, Offset slide, Slide, Fade, Rise, Zoom, Blur, Flip, Wipe, Off |
| Theme | Circle, Diamond, Wipe, Diagonal sweep, Blur dissolve, Fade, Off, plus the enable switch |

The first option is the default for each channel. New and reset configurations
use Bounce for icons and the stacked Slide and fade for pages. An explicit
Pop remains Pop. Motion reset does not change the glass material. Painted
text effects preserve the actual text, spans and semantics; blur effects keep
a fade on renderers without filters.

Each channel has a real, bounded preview stage and a 48dp Play control. Effect
selection persists that channel and replays its sample; Play itself changes only
local preview state. Theme preview uses an unsaved local theme scope, not a second
app composition or a global appearance change. Turning off one channel does not
disable the others. Pace scales the shared specs and springs; Off and system
reduced motion make transitions immediate. Motion settings append protobuf fields
and enum members without renumbering historical data; invalid speeds are rejected.
The mode control is segmented; a centered snapping pager shows theme
previews, lower neighboring cards, an active capsule that tracks continuous pager
position, and circular previous/next controls. The viewport fades at its left/right
edges. The centered card is opaque; neighboring cards fade toward 0.6 and have
smaller scale, lower placement, and lower elevation. Outline width/color and title
color follow the continuous distance from the viewport center, without waiting for
pager settling or adding a second tween. A separate upper-right check marks the
applied preset even when that card is off-center. The indicator sits close below the pager
and does not jump only when the page settles. Indicator and arrow circles share
one row's vertical center, with no child top-alignment override. Arrow circles
paint at 32dp inside 48dp touch targets; the clickable/ripple layer is clipped to
the painted circle, not the outer layout. The preview's rounded corner contains
the View all color schemes action, which fades in/out as the nearest card changes
and is non-interactive during pager motion. It opens a Material modal bottom sheet
with its standard drag handle, title and scrollable two-column preset grid. The sheet
and every preview card render at alpha 1, including unselected cards; only the carousel
uses neighboring-card opacity. Selected outlines/checks remain visible. There is no
fullscreen root overlay or floating Back control. The sheet uses the shared 400ms
motion scheme and stays composed until `SheetState.hide()` completes. A pending
selection disables repeated taps, drag, Back and outside dismissal; after hide completes,
the selector closes and applies the selected preset through the existing theme-reveal owner.
Cancel/Back/outside dismissal without a pending selection changes no preference. Custom colors use
labeled swatches and MD3 Expressive hue/saturation/brightness sliders (thick pill track with split thumb gap, morphing vertical pill handle, and animated value pill feedback) with a live preview and an
explicit Apply action, not hexadecimal input fields. Android system-bar and sheet
icon appearance uses the resolved mode.

Explicit appearance changes reveal the committed theme over 450ms (scaled by
motion pace) with `CubicBezierEasing(0.455, 0.03, 0.515, 0.955)`. Circle uses a
40%-soft-edge radial mask from the selected control; its radius reaches
`farthestCornerDistance / 0.6` so the hard inner stop clears the viewport.
Palette changes and light-to-dark transitions expand outward; dark-to-light
transitions on the same palette contract the outgoing dark frame into the control.
Wipe uses a horizontal feathered mask that passes beyond both viewport edges.
Diamond opens from the center, Diagonal sweeps across the frame, Blur dissolve
sharpens the new theme while fading the old one, and Fade dims the old frame.
One in-memory old-theme frame overlays a single live app composition. Only that
retained drawing is masked with `BlendMode.DstIn` or `BlendMode.DstOut`; it
is never exported to a file or external service. Failed saves, no-op mode
switches with the same resolved tone, zero motion scale, Motion pace Off, the
theme reveal disabled or its effect set to Off, an unavailable first
draw, or windows above eight million pixels apply directly without animating.
Capture waits for an actual old-theme draw; two alternating display-list layers
prevent recording over the retained old drawing. The immutable bitmap preserves
nested child drawings, with a display-list mask fallback if readback is
unavailable. Resize/disposal releases retained drawing data. Theme-reveal
progress changes drawing, not a second page/session tree. Its drawing layer does
not intercept Back. Navigation ends a pending capture or reveal immediately,
applies the accepted appearance action at most once, and removes the old frame.
Canceled old requests cannot clear a newer request's drawing or input state.

## Typography

The default is **SYSTEM DEFAULT**, represented by Compose `FontFamily.Default`.
It does not request the historical bundled ChillRoundM resource. Settings ->
Appearance -> Fonts opens a dedicated returnable page with separate Download and
Apply controls for ChillRoundM, ChillRoundF, and LXGW WenKai Lite Medium, plus a
SYSTEM DEFAULT action that retains downloaded files. Sizes use decimal MB for
files at least 1,000,000 bytes and binary KiB for smaller files.
Downloads do not apply a font automatically. Startup/page-entry/explicit refresh
can update the environment-owned signed catalog without replacing the applied font.
Manifest, lock, and both signatures are persisted together before publication;
failed refresh retains the previous list and offers retry. Font files and decoded
families are revision-qualified. Changed bytes under the same ID offer Download
update followed by explicit Apply; locale/mirror changes alone are not updates.
Removed downloaded fonts remain usable through their saved verified metadata.

Every standard and emphasized Material typography role uses the selected family,
its declared single-face weight (400 or 500), zero letter spacing, and
`FontSynthesis.None`. There are no local serif or monospace overrides, including
revision hashes and chapter numbers. Hierarchy comes from size, line height,
spacing, and color, not fake bold or italic. Font sizes and line heights are in
`sp` and follow font scaling.

| Role | Size | Line height |
| --- | --- | --- |
| `displayLarge` | 40 | 48 |
| `displayMedium` | 34 | 42 |
| `displaySmall` | 30 | 38 |
| `headlineLarge` | 28 | 36 |
| `headlineMedium` | 24 | 32 |
| `headlineSmall` | 22 | 30 |
| `titleLarge` | 20 | 28 |
| `titleMedium` | 16 | 24 |
| `titleSmall` | 14 | 20 |
| `bodyLarge` | 16 | 26 |
| `bodyMedium` | 14 | 22 |
| `bodySmall` | 12 | 18 |
| `labelLarge` | 14 | 20 |
| `labelMedium` | 12 | 16 |
| `labelSmall` | 11 | 16 |

Emphasized variants retain the corresponding size and line height. App-bar
titles use `titleLarge`, section/card titles use `titleMedium` or `titleSmall`,
descriptions use `bodyMedium`, and long-form reading uses `bodyLarge`. Do not use
display typography as an oversized catalog banner. Source URLs and revisions
remain readable and can wrap; card titles and navigation labels may
ellipsize where space is limited. Section heads use `EviloSectionHeader`:
a `titleMedium` semantic heading and a nearby `EviloCountBadge` pill (24dp
minimum, `labelMedium`, `primaryContainer` / `onPrimaryContainer`), an optional
`bodySmall` subtitle and a trailing action. The heading and count stay together
when the trailing tools wrap; see `.ev-count-heading` / `.ev-badge-primary`.

Missing characters and emoji may still use platform fallback fonts. Android
creates a native `Typeface` from actual font bytes in a temporary file. JVM, iOS,
JS, and Wasm JS parse actual bytes through Skia `FontMgr.makeFromData`, then wrap
the decoded face for Compose. Native typefaces are cached by font ID and byte
digest and released with the app environment. iOS registration is Compose-local,
not an installation for UIKit or other applications. Browser SYSTEM DEFAULT is
Compose/Skia's platform fallback, not the HTML page's CSS font preference.

Font metadata follows the repository's schema-v2 `fonts.json` and generated
`fonts.lock.json`: file tags/names and localized text belong to the manifest;
size, SHA-256, and weight belong to the lock. Remote documents require detached
Ed25519 signatures using the public key/domain from the repository's public
publishing tool. A signature authenticates the documents; downloaded font bytes
still require exact size/hash, valid font header, and actual platform decoding.
The bounded font body limit accommodates the updated repository's larger fonts.
Native files use private/app-data/Application Support storage; JS/Wasm use OPFS.
Browsers still require CORS access and are subject to quotas and eviction; signed
catalog metadata does not bypass Gitee's missing browser CORS headers.

The historical bundled ChillRoundM face and its SIL OFL 1.1 attribution remain in
resources but are not the default or the downloadable asset. Its provenance is
[ChillRound](https://github.com/Warren2060/ChillRound), based on
[Zen Maru Gothic](https://github.com/googlefonts/zen-marugothic); the historical
license is `evilo-app/src/commonMain/composeResources/files/ChillRound-OFL.txt`.

## Spacing, shapes, and elevation

All dimensions below are in `dp`, except the HTML loading screen's equivalent
CSS pixel values. Use the shared constants instead of introducing page-specific
spacing scales.

| Rule | Values / use |
| --- | --- |
| Spacing scale | 4, 8, 12, 16, 24, 32 |
| Page padding | 16; 24 when the content region is at least 840 wide |
| Grid/card gaps | Works use 12 between rows/columns in two- and three-column grids; plugin rows 12, plugin columns 16; section gaps 24 or 32 |
| Works metadata gaps | 4 cover-to-title, 4 title-to-author; compact lists use 4 between cover and metadata |
| Plugin row padding | 12 |
| Settings row padding | 16 |
| Radius scale | 10, 14, 18, 24, 28 |
| Medium shape, 18 | Standard shared actions and general Material surfaces |
| Cover shape, 16 default | Independently adjustable 0–28 cover radius, shared by image, overlaid caption and rim |
| Large shape, 24 | Plugin cards, grouped settings, empty states, selector choices |
| Extra-large shape, 28 | Material dialogs and sheet top corners |
| Pill/circle | Navigation capsule, count badges, history capsules and non-tonal icon actions |
| Control shape, 14 | Search fields, inputs, chapter rows, compact shared actions and tonal icon tools |
| Outline | 1, using `outlineVariant`; selected choices use `primary` |
| Elevation | Flat cards and buttons within the detail action strip at 0; app bars at 3; other floating controls at 6 |
| Icons | 24 viewport/action size, 18 inline size; 2.2-unit rounded outlines, 2.1 for Settings. Favorite fills the same heart path when selected. |
| Plugin avatar | 48 with medium rounded shape |
| Plugin row action | One independent 48dp circular Info target without a solid tile or trailing chevron |
| Action height | Standard and icon-only targets ≥48, compact tools ≥40, floating detail actions ≥52 |

`EviloIcons` owns all app glyphs, including carousel arrows, fullscreen, chapter
navigation, Updates, Refresh, Save, Share, Zoom, Font, Search, Close, and Info. Do not define thin
page-local replacements. Ordinary strokes retain the original 2.2-unit rounded
joins, turns and endpoints; `EviloIcons.Updates` renders a rounded outline notification bell for the
Work Updates destination and empty state, while `EviloIcons.Refresh` uses a clean open circular arc
whose arrowhead aligns to the circle tangent for refresh actions. Settings uses the
rounded gear at 2.1 units with no solid fill and no alternate local variants. Back/Forward and
carousel chevrons mirror with layout direction; PreviousChapter remains left and NextChapter right
so chapter order is explicit even in RTL reading. Their drawings reuse the same rounded arrow forms,
with localized action descriptions supplied by each caller.

Do not give every card a shadow. Borders and surface levels separate content;
floating controls and Material modal scrims communicate elevation. Never encode
selection or a warning only through color: retain labels, checks, or state
semantics.

## Dialogs

Shared dialogs use `EviloDialog`: centered 460dp panel (640dp wide,
780dp large) with 28dp corners, `surface` fill, 1dp `outlineVariant` border and dialog
elevation, over a blurred 42%/58% scrim. The header has a 40dp tinted icon tile
(`primaryContainer` or `errorContainer` for danger), 16sp title with heading semantics,
and a matching inset close tile inside a 48dp target. Body copy uses `onSurfaceVariant` inside a scrollable
12dp-gap column; options/detail text stay readable. A divided footer right-aligns
rounded rectangular actions: tonal Cancel and primary (or error-container danger) confirm buttons.
Category management keeps creation and its plus button centered on the same line.
Returning to assignment retains unsaved choices; creating a category selects it.
Only Save commits the assignment. Confirm removal separately from the list.
Dismiss/back, outside tap, close, and actions share the busy/disabled gating.
Dialog windows apply their own keyboard insets to the centered panel, keeping
its footer usable while a field is focused. The scrim still fills the window.
`design-h5/` demonstrates the same layout and scrim.

## Startup

- Android uses AndroidX Core SplashScreen for cold launch; iOS uses a static launch
  storyboard. Both show the evilo wordmark on adaptive light/dark theme colors.
- Android permission resolution shows the common startup surface without opening
  application storage or starting source requests. The permission decision still
  precedes `App()` initialization.
- Android, iOS, desktop, JS, and Wasm JS share `AppStartupSurface`: wordmark,
  expressive loading indicator, and localized loading label. Startup errors use
  a scrollable centered retry state whose 48dp Retry pill includes a Refresh icon.
  Desktop does not create a separate fake OS
  splash window.
- Web's initial HTML shell uses matching branding and honors reduced motion.
  Storage initialization and restoration/decoding of an explicitly selected
  downloaded font share the Compose startup surface; SYSTEM DEFAULT needs no font request.
- Once the environment and required font are ready, the splash fades away over
  220ms to reveal the app. There is no fixed startup delay and no closed environment
  retained solely for an outgoing animation.

## Navigation and responsive layout

- All root destinations share the same floating icon bar on compact and wide
  windows, not a full-width bar or rail. In left-to-right layouts the order is
  Browse, History, Work Updates, and Favorites, followed by More and the current
  media type in the two fixed end slots. A short round-ended divider separates
  the groups. All controls share the same unselected appearance; More and Type
  have a filled background only while their own menu is open. More contains
  Settings, Plugin Sources, Installed Plugins, Plugin Updates, and Downloads. Both menus open above the bar and align with
  its end edge as one panel: pressing the other fixed control swaps the panel's
  content in place while the bar stays put. Both triggers accept the next event
  only after the shared finite opening, switching or closing transition settles;
  a synchronous pending latch also ignores multiple taps in the same frame.
  Repeated trigger taps are dropped, never queued. Pressing a settled open trigger,
  clicking outside, Escape or Back closes it; real dismissal can interrupt entry. The type menu shows the current selection and installed counts
  for other types. While a capsule menu is open the page content stays visually enabled
  (no abrupt disabled-gray flash) and is covered by an animated blurred dim scrim
  (9dp page blur on supported platforms, fading over the component duration); the
  page remains input-blocked behind the menu. Escape, Back, and outside dismissal close the menu without
  changing the destination. In keyboard mode Compose requests focus on the
  selected row or first entry on open, and requests focus on the trigger again
  if the root stays active after dismissal.
- The type descriptor supplies the ordered visible destinations and the default.
  Browse is the default for manga, novel, and anime. Film/TV is retired from the
  type selector (stored data and legacy plugin kinds remain readable). Selecting another
  type keeps the current destination by ID when the new type supports it;
  otherwise it uses the new default. A retained destination reads the new type's
  data without starting a provider check. A failed preference write restores the
  committed type.
- The Compose bar is a full pill with 34dp ends, 68dp height, 52dp
  controls, 8dp shell padding, and 4dp gaps. It sits 12dp above the safe drawing
  inset. The 0.5 × 24dp hairline divider is decorative and does not accept focus
  or taps. The selection and controls share a 2dp inset. The first group can
  narrow to 48dp per control before it scrolls. Both tab-strip viewport edges
  fade clipped content or drag overscroll over up to 16dp in proportion to the
  overflow; the capsule outer edge fades along its rounded cap while the divider
  edge uses a straight gradient. The fade begins as soon as the lifted pill
  overflows the edge and eases on the 220ms component transition. The fade layer
  is taller than the slot so the lifted pill and its shadow are never clipped.
  The divider, More and Type stay in place.
  Underdamped spring physics (`CapsuleLead`, `CapsuleFollow`, `CapsuleLift`, `CapsuleSquish`)
  drive the selection pill with elastic overshoot, trailing liquid stretch (up to 32%), and a
  subtle jelly settle; rapid reversals settle on the latest destination. Holding for 140ms or
  dragging horizontally lifts the pill (`1.12×` with a specular rim highlight), applies smooth
  magnetic pull toward tab centers with progressive rubber-band resistance at either edge, and
  snaps to the nearest tab with velocity-scaled overshoot on release. Zero motion scale skips
  spring overshoot and intermediate jelly deformation.
  Touch presses shrink the icon to 88% over 80ms. On release the selected icon
  springs to 26dp while staying centered in its selector. The hit area stays fixed.
  Keyboard navigation
  keeps the platform focus indication. More and Type fade and scale their fills
  in place; their animated selection container reserves shadow padding and isolates
  its clipped interior from the shadow so edges are never cut during alpha/scale.
  The bar has a bright upper edge, a softer lower reflection and a translucent
  center. The selected fill retains its solid tone if transparency would reduce
  icon contrast below 4.5:1. Anchored panels retain a denser tint. The type
  panel uses 52dp rows with a selected fill and checkmark. The
  anchored panel reserves outer shadow padding inside its `AnimatedVisibility`
  wrapper and isolates its clipped `graphicsLayer` interior from `dropShadow` so
  enter/exit scale and fade never produce rectangular shadow artifacts. Compose
  blurs the page under those controls with a 16dp `BlurEffect` when supported. It
  records the page's drawing commands, not a bitmap readback, and filters only the
  control bounds and a small buffer around them. When blur is unsupported (including
  Android below API 31), it uses a denser tint with the same edge and shadow. `design-h5` demonstrates the same surface with
  CSS `backdrop-filter` and an opaque gradient fallback.
  This does not change the appearance of ordinary bottom sheets.
- Scroll toward later rows by 24dp to hide the Compose capsule, or back by 16dp to
  show it; returning to the top also shows it. Its vertical slide runs for 260ms,
  separately from opacity. An open menu or keyboard focus keeps it visible. Root
  lists reserve 92dp plus the applicable bottom inset even when the capsule hides,
  and the fading capsule does not receive or intercept touches. Secondary pages
  do not show it.
- Main content is centered and capped at 1200. Reading and work details are
  capped at 900. Page padding is based on the remaining content width, not the
  platform name.
- Adaptive grids use minimum row widths of 300 for source-catalog and installed
  plugins. Connected works default to two fixed columns, offer three columns or
  a one-column compact list, and persist global preferences with source-qualified
  per-plugin overrides. Coverless plugins (declaring `evilo.catalog.coverless = "true"`
  in `PluginDescriptor.extensions`, or returning items without cover URLs) switch
  automatically to a single-column dynamic-tag row layout (title + dynamic author/stat/tag
  pills + optional 2-line summary) and use a clean typographic detail header without
  placeholder cover boxes. Settings home places Appearance first (`Appearance`, `Browse`,
  `Plugins`, `Images`, `Data`, `Network`, `About`). About spans the last row on wide windows.
  Settings groups keep a 340 minimum and use one or two
  equal-width columns independently of the installed-plugin grid. Work details
  default to a full-width 224–360dp hero with a two-line title; their
  display-settings action can select a 104dp-wide compact cover with vertically
  centered text. The full-width hero has no rounded corners and extends under the
  transparent status bar; Back and Settings stay on its upper fade even while
  loading. Use quiet rounded-square backplates with 14dp corners and 48dp touch
  targets. As the cover scrolls up, move its title inside the safe space between
  the fixed controls before it reaches them. Keep the bottom gradient and title
  visible as the artwork fades in behind them.
  On failure, place the plain title and retry/diagnostic controls below the
  toolbar, or between its hit targets in very short landscape headers.
  A full-width cover uses a single borderless credit card with separate source and
  author rows (up to two and three lines). Compact mode centers the title and
  credits in one column alongside the cover without a card. Keep the language
  and kind in a wrapping row. A missing cover leaves the full width to the text. Keep
  the explicit source language label in accessibility descriptions; never infer it
  from a work's region. All four use an 18dp icon column, 8dp gap (4dp compact) and 13sp/20sp
  first line. Omit missing credits without empty slots. Keep status and region
  only when present. Divide each date/popularity/progress strip row equally
  between the available values, centering each icon/label and number together.
  Allow labels to break at spaces and reserve the tallest label height per row.
  Short custom facts can join the strip. Long labels or prose stay in wrapping
  rows below it. Never insert blank columns. Count reads across the complete work, not the visible
  subset, and show the saved title only when it resolves. Give latest chapter a
  distinct `primaryContainer` row with a filled bell and matching high-contrast
  text above the genre tags. Prefer the provider's title. Infer a highest-numbered
  chapter only for a complete single sequence with comparable numbers and a unique
  maximum. Only an unambiguous match in the complete original list gets a chevron
  and an Open action. Do not resolve a target by visual order or current filters.
  Deduplicate aliases against the title and each other by whitespace, case and
  simplified Chinese comparison keys. Keep the first spelling. One compact row
  previews the names and opens the full scrollable list. The synopsis clips at the
  measured bottom of its third line and masks only overflowing text; remove the
  mask when expanded. Keep the same 8dp gap before the chapter tools in either state.
  Only pending chapters use shimmering row placeholders, with one accessible
  loading description and no secondary background or looping linear bar.
  The scroll range defaults to the entire page. The other options pin just the
  cover, the cover and labels, or those plus the description. For a coverless
  work, pin the title instead. In pinned modes the author and source belong to
  the labels. Bound the cover height on short windows, reduce the title to one
  line if needed and let overflowing labels/expanded descriptions scroll above
  the remaining list. Each piece has one scroll owner; every scrollable region
  uses transparent edge masks only on sides with hidden content. A source may
  override the global display settings, including this range. Separate stable shared
  registrations own catalog-to-details, header-layout changes and cover-to-fullscreen preview.
  The header switch shares the cover, title, author and source labels, and Back and Settings
  actions. The full-width gradients fade on the same transition. Fullscreen preview reuses
  the decoded cover while the Fit image loads; opening and closing animate between the cover
  and preview bounds, with any preview zoom easing out during the return. Catalog and
  global-search previews use the same Fit, zoom, retry and diagnostics in an app-window
  overlay without a detail-header transition. 48dp controls offer supported original-byte
  actions only. The first tap verifies the image; a second tap authorizes the handoff.
  Android wallpaper always opens the system crop and confirmation UI. Never report
  completion from opening a chooser. Narrow windows keep one plugin/settings column.
- Long metadata and button groups wrap. Works metadata reserves a two-line title
  slot and one-line author slot; actual single-line text is vertically centered.
  Setting entrances use concise single-line 13.5sp subtitles with ellipsis rather
  than uneven wrapped rows. Selector cards have a minimum, not fixed, height of 128.

Browse filters installed plugins by the current media type; source catalogs and
installation management are not restricted to that type. Browse preserves each
kind's query, source filter, and scroll position. Opening an installed plugin
leaves the root capsule behind for catalog, search, work details, and reading.

History, Updates, and Favorites show only the current type. Show artwork, title,
authors, plugin and reading or chapter context together. Group independent actions
beneath the summary. Reuse the 4:5 thumbnail (16:9 for films) for downloads and a
smaller slot for queue items. A missing cover retains the same footprint and a
media-kind emblem. Never hide the title when artwork is absent. History uses the shared
soft heading with an adjacent accent count and a trailing 48dp Clear history
action (Delete icon and error-container fill). If space is tight, wrap
the action as a unit and keep the count with the heading.
Date groups use localized Today/Yesterday or month-day labels with a primary dot
instead of raw ISO date headings. Clearing History removes that type's history and retains reading and playback positions. Reading Statistics uses a compact, left-aligned error-tonal pill action (delete icon, `labelMedium`, 40dp minimum height) for Clear statistics and a 48dp outlined Copy summary pill with a Copy icon, keeping its confirmation dialog and clearing/error flow unchanged; disabled and busy states dim the action. Anime and
legacy film/TV history shows readable position/duration or Watched captions reported by the inline player, never raw source chapter IDs. Opening a link
in an external player leaves the saved progress unchanged. Manga and novel Favorites switch between Bookshelf (favorite works)
and Chapters (independent chapter bookmarks). Work details has a separate bookmark button beside each supported chapter. Video Favorites lists works only.
Center the floating detail actions above the bottom inset. Favorite, Categories
and Start/Resume are separate targets, each at least 52dp high. Favorite works
without a readable chapter. Disable it during lookup and saving. A filled heart
and accent surface mark a favorite and reveal the folder action. Keep the saved
heart and folder icon-only. Also collapse the unsaved heart to its icon below
318dp of available row width or above 1.25× text scale, with or without a reading
action. Keep full action descriptions. A failed favorite lookup gets a full-width
retry in the body.
Wait for position lookup before introducing Start reading/Start watching or
Resume/Replay. Keep the 8dp gap to adjacent actions as the reading button
expands or collapses. Missing or blocked content removes only the reading action.

Measure the group separately from the chapter viewport. Leave 12dp above the
buttons and the page inset below. When hidden by scrolling, transfer that space
to the end of the list so the scroll range stays stable. Scrolling toward later
rows hides the group; reversing direction restores it after 8dp or a row crossing.
The top takes priority on short lists; the bottom otherwise hides the group.
An open IME or multi-select suppresses the entire group.

The Chapters/Episodes heading counts filtered rows. Its soft capsule shares the
leading edge of the status track. Center the icon, text and contrasting count
vertically with Download all and Select. Drop the two decorative action icons
before wrapping the pair onto a new line. The toolbar uses 8dp horizontal insets
and a 4dp icon gap, preserving compact 14dp corners, 40dp minimum visual height
and separate touch targets. Standard buttons have 18dp corners and a 48dp
minimum height. Chapter groups occupy a single 18dp-rounded surface. If every
name with its count fits, divide the available pixels equally. Otherwise use a
horizontal list with content-sized, capped tabs and faded overflow edges. Keep
the selected group visible when the list or viewport changes. Never add a check
slot or a synthetic group, and omit the entire control for a single group.
The value strip, chapter toolbar actions, status track, chapter search and rotating
order button use borderless `surface` in light mode or `surfaceContainer` in dark
mode. Only focused search shows its focus outline. The three read/watched targets
are equal width. Inset the single sliding fill (primary container tinted 10% toward
primary) by 4dp on all sides; text uses `onPrimaryContainer`. Use the same inset
and 14dp corners for ripples without shrinking the 48dp targets.
Search and the 48dp order button stay mounted. A reversal fades out the
visible rows, swaps their source order and fades them in; it never flies each row
across the viewport. Chapter rows use a transparent resting fill, rounded clipped
ripples, an inset highlight for the saved position, ordinal badges, 48dp
download/bookmark/read actions and 8dp vertical padding. Work-details chapter multi-select is entered from the chapter action row and keeps the active group, read-status filter, and search context visible but disabled; its compact action row offers Download (selected count), Select all (visibly switching to All selected with CheckCircle when every visible chapter is selected), Clear selection, and Done. Select all only adds chapters in the current filtered group, Clear selection empties the set, and submission still uses original source order.

Library backups include appearance settings (theme mode, preset/custom colors,
independent motion effects, custom speed and material), the selected font
(SYSTEM or a downloaded font ID plus its verified revision metadata), image
reading settings (prefetch page count, page fade, preview toggle, memory cache
budget), and catalog display settings (global and source-scoped layout/card
choices, cover radius and detail scroll range). Schema 6 added motion and
radius, 7 added work-local reader appearance, 8 added glass and detail
scrolling, 9 added cover placeholders and title timing, and 10 adds an optional
24-bit placeholder tint and local motion toggle. Missing fields in an older
settings section take their defaults (Satin, whole-page scrolling, immediate
titles and animated shimmer following the theme); an absent section leaves local settings intact. Merges apply incoming settings and keep unrelated local source overrides; replacement restores the backup's settings exactly. Imported font selections apply only when the target already has the same verified revision, activate that font, and persist the selection; missing or version-mismatched fonts keep the current font and show a readable notice without changing font files or preferences. Image settings validate the allowed prefetch and cache-budget values, apply in both merge and replace modes, and reload the image settings store so the cache budget updates; backups missing these fields leave current appearance, image, catalog display, and font selection unchanged, repeated imports are idempotent, and the Settings Data page descriptions and replacement confirmation name the included scope. The Downloads page keeps its 48dp Cancel all (Close) and Clear finished (Delete) queue actions with matching icon spacing. Task cards place Pause or Resume and Cancel actions on a right-aligned row below the title with 48dp touch targets; paused cards keep determinate page progress and show a Paused page-count caption without counting as finished or automatically restarting after the app reloads. The queue header adds Pause all while any task is active and Resume all while any task is paused, with accurate downloading/paused counts; Pause all atomically cancels the active transfer and parks queued work with persisted progress, while Resume all resumes paused tasks in queue order, leaves restored tasks without a live session paused, and reports that notice. The queue header also shows Retry all while any failed or cancelled task still has a live retry session; it requeues those tasks in queue order, leaves paused, active, completed, and sessionless tasks untouched, and reports when some retryable entries could not be restored. The queue header also provides a single-choice status filter (All, Active, Paused, Failed & cancelled, Completed) with per-status counts, 48dp chips and selected semantics; filtering changes only the visible task list, keeps queue actions and scheduling intact, follows the visible header count and shows the visible/total subset, and an empty filter state offers a Clear filter action that restores the full list.

The Downloaded works header offers Recently updated, Title, Largest size and Most
chapters. Apply the order after search. The badge counts matching works, while
storage size covers all downloads. Keep Clear all downloads in the same place
across choices, wrapping the actions on narrow windows or at large text sizes.
Sorting never writes to storage, schedules a download or changes the qualified
key used for reading, chapter management or deletion.

Downloaded-work cards also expose a 48dp Manage downloaded chapters action that opens a dialog listing offline chapters with page/size metadata, Open chapter and Delete chapter controls; deleting a chapter requires confirmation, refreshes the work summary, and when it removes the final chapter it closes the dialog, clears the empty work, and returns to the downloads empty state, while a failed delete keeps the chapter, work row, and confirmation available with an error toast. A direct
Resume or chapter launch returns to the originating list; opening a reader from
details returns to details first. Library search fields filter the complete persisted
store (title, author and chapter terms) and show the exact matching total instead of
only the currently loaded prefix.

Favorites and History keep independent Newest first, Oldest first and Title
choices. Search and sort share a row at every width. Below 600dp or above
1.3× font scale, a 48dp Tune icon at the trailing edge announces the order.
Wider layouts reserve the longest label's width. Changing order returns the list to the top without
clearing the query or favorite category. Use addition time for Favorites and
reading time for History. Sort all matching works before taking the page; keep
the normal newest-first query bounded. Without a query, show the loaded count
with `+` while another page exists. Search shows the exact match count. In
Title order, show the localized date and time on each History row instead of
regrouping by day. Time-based orders retain date headings.

Updates checks favorited works of the current
type via pull-to-refresh (`PullToRefreshBox`), displaying progress, summary, and
expandable failures inside an animated `MyUpdatesStatusBanner` rather than a
stranded top-left button in the list body; discovered updates are grouped by
day. The centered empty-state refresh action uses the accent pair
`primaryContainer` / `onPrimaryContainer`, a 35%-primary hairline, the Refresh
icon and a 48dp minimum touch height. Expanded update failures expose a 48dp outlined retry pill with a Refresh icon. History, Favorites,
Chapters, and Updates empty-filter Clear actions are 48dp outlined pills with a Close icon;
an empty category uses a 48dp outlined Show all pill with a folder icon, and the Updates
empty refresh action keeps its 48dp minimum touch target. Favorites switches
between Bookshelf and Chapters with `EviloContentTransition`; the two saved-list
tabs use the shared `EviloSingleChoice` segmented control (stacking as full-width
rows on narrow screens or large text). Media types without chapter bookmarks keep
the category filter as the first Favorites control with the same 12dp top breathing
room below the app bar. The All chip has its own grid icon. Selected categories
use primary fill and `onPrimary` text and icons. Category management stays a
separate neutral action, not another choice. Plugin release
checks remain in More → Plugin Updates / Plugin Management and installation
still requires approval. Expandable release notes expose one `Role.Button` target
with expand/collapse action label and expanded/collapsed state description; notes
that fit without overflow stay non-clickable.

## Portable reader

- Continuous reading uses lazy vertical/horizontal lists; paged reading uses vertical
  or horizontal pagers with no extra beyond-viewport pages. RTL changes movement,
  not source page order. Text, external streams, and images retain their source order.
  On Android immersive pages, image content extends under the top display cutout while
  side and bottom cutout insets remain protected; reflowed text chapters keep the full
  cutout-safe padding. Toolbars, page indicators, floating controls, and the first-use
  guide keep cutout-safe insets and do not cover notches.
- Reader starts in full-screen immersive mode: each chapter enters with controls
  and system bars hidden. Tap content to toggle toolbar and chapter/page controls.
  Keyboard arrows and
  Page Up/Down use the selected direction. Page jumps commit when slider dragging
  finishes, not on every pointer movement. A drag-only popup follows the slider
  thumb and composes only the selected unit: images use approved requests capped
  at 384x576, with the strip and scrubber sharing one 240x360 FIT-decoded, center-cropped
  cache variant. Preview memory reads/writes are enabled and retry-qualified. An
  approved cached full page of the same retry generation can serve a first preview
  without refetching. Text/video use labeled placeholders.
  Cancelled dragging clears the target without navigation. The shared scrubber
  uses a stable 20dp circular node with a 2dp surface border, a 6dp settings / 8dp
  reading track and an expanding press/drag halo. Live numeric labels use plain,
  fully opaque Text on every move, not a queued replacement animation. Settings
  commit once on release; reading scrubs navigate once on release.
- Reader settings reuse `EviloSettingsGroup` with an optional leading 18dp icon,
  an in-surface heading, 24dp corners, a 1dp `outlineVariant` border and 16dp body
  padding. Row labels use `titleSmall`; related controls have 8–12dp separation.
  The title and Reset action wrap onto separate lines when they cannot fit together.
  `EviloSingleChoice` measures labels with the active font and density: when every
  label fits, choices are equal-width, equal-height segments with 48dp minimum touch
  targets and no leading check that squeezes or moves text. Otherwise all choices
  become full-width radio rows with complete labels and the same minimum height,
  calculated from the tallest label. Both forms expose single-choice semantics,
  retain selection while disabled, and ignore a repeated tap on the current value.
  Enabled selected segments and rows use `primary` with `onPrimary` text against
  an idle `surface`, including light, dark and custom themes. Preserve the chosen
  value with a quieter `primaryContainer` when disabled. Fill, label and outline
  colors interpolate over the 220ms component transition instead of snapping.
  Background, spread, layout, fit, crop and platform-orientation controls share this
  primitive; direction uses the shared anchored choice menu. The H5 reference
  demonstrates adaptive native radios and a separate custom listbox, visible
  keyboard focus and reduced-motion transitions, without implementing a reader page.
- A grouped rounded settings sheet configures layout, direction, page/width fit,
  theme/light/dark background, page indicator, and text size/line height/margins.
  It shares the 400ms sheet scheme. The default panel background is 94% opaque, and
  the scrim outside the panel is 24% opaque. Nested groups remain translucent.
  All modal sheets share `EviloSheetAppearance` and `LocalEviloSheetStyle` for container,
  scrim, nested group and interior-highlight opacity; this is translucency, not a captured blur.
  The effective reader palette covers the page,
  toolbar, bottom controls, safe navigation area, and settings sheet, including the
  LocalEviloDarkTheme value used for sheet icon appearance. Reader bottom controls
  hide with the shared bar transition while the keyboard is visible. The active
  reader opts out of home IME padding: the page-jump dialog's keyboard must not
  repaginate the chapter, change the target or clear a draft. Browser routes omit the home capsule
  clearance and width cap; reader content still respects its 900dp viewport bound.
  The root alone applies Android system-bar icon mode from the exact active
  online or offline work registration; exiting/disconnecting restores application
  mode, and retained outgoing pages never write window appearance. Fonts open from
  Appearance, not inside reader.
- Novel text uses bounded cancellable Compose measurement against the actual padded
  viewport. Paged text has no inner chunk scroll; continuous text reports the visible
  source character. Font/viewport changes preserve logical anchors. The SDK order is
  text, streams, then images; no arbitrary inline-image placement is claimed.
- **Chinese script** in Appearance and the novel typography sheet controls the same
  global display choice. It changes strings after formatting, not the locale,
  original plugin metadata, editable queries or image pixels. Long-press previews
  match the displayed script; the explicit Copy button preserves the original value.
- The novel panel uses a quiet raised surface, chapter title, measured page progress,
  and rounded chapter buttons. On narrow screens place **Translate** between
  the chapter arrows. On wider screens use the inset language action. An active
  translation has a selected treatment and switches back without resubmission.
  The dialog names the chosen provider and language pair before any request. Never
  hide a local failure behind a remote fallback. Busy replaces the form with progress
  and Stop; errors return to the editable form with a visible explanation and Retry.
  See [translation providers and privacy](translation-platforms.md).
- Novel text chapters expose a Search (Search icon) action in the novel reader controls;
  chapters without source text omit it. Opening it replaces the top reader toolbar with
  a rounded top search panel containing the shared neutral search field, a live match
  count (no-match label, or a trailing `+` when the bounded match/scan limit truncates
  the result), 48dp Previous match (Up) and Next match (Down) icon buttons, and the
  field's 48dp Close search action. Queries are non-blank, case-insensitive, non-overlapping
  UTF-16 ranges in the displayed version; the current match adds an underline with a primary-tinted
  background while other matches use the tertiary container, clipped per rendered fragment.
  Previous/Next wrap around the matches. Paged mode jumps to the match page; continuous
  vertical mode scrolls to the match line, and the reported position and visible text
  follow the jumped viewport. While search is open, page-turn keys and volume keys do not
  turn pages; Escape closes search, and closing, changing chapters, or re-entering the
  reader clears the query, matches, highlights, and scroll target. The panel wraps without
  overlapping controls at 360dp and enlarged font scales.
- Both novel and manga reader controls expose a 48dp Jump to page action
  (`EviloIcons.PageJump`, the rounded hash glyph synced with `design-h5/scripts/icons.js`).
  It stays visible but disabled without measured pages or before the viewport is ready.
  On compact novel controls, chapter navigation and the action icons use two wrapping rows
  so the added action never crowds or overlaps existing controls at 360dp and enlarged fonts;
  manga controls place it beside the current page label without shrinking the scrubber.
  The shared dialog shows the current and total pages, focuses a numeric input prefilled with
  and fully selected on the current page so the first typed digit replaces it, validates only
  whole numbers in 1..total immediately, and disables Jump
  with an inline error for empty, non-numeric, or out-of-range input. Confirming jumps paged
  novels and comics to the target page and scrolls continuous novels and comics to that
  unit, keeping the reported position, visible-text report, and page indicator in sync.
  Cancel, the close button, outside dismissal, Escape, and Back close the dialog without
  moving or persisting a new position; reopening after a jump returns to the current page.
  The secondary novel control path passes its cancelable interaction source into the slider,
  clamps the dragged value, updates the live page label and slider semantics while dragging,
  and hides the group chapter caption when there is only one group.
- Chapter read state is stored per work and chapter in the library store (idempotent mark
  read/unread, per-work clear) and travels in backups. Work-details chapter rows show a 48dp
  read toggle beside download and bookmark actions using `EviloIcons.Circle` (unread) and
  `EviloIcons.CheckCircle` (read); read rows also show a visible Read caption under the title.
  The chapter picker shows a leading ordinal badge, the chapter title, a visible
  Read/Unread status line, and a separate Current chapter caption on the active row. Toggles expose the Mark ... as read/unread action label and Read/Unread
  state description, update optimistically, and roll back with an error toast when storage
  fails; toggling or selecting a chapter never marks another chapter. Reaching the last page
  (or a video end) records only the displayed work and chapter. `Circle` and `CheckCircle`
  are synchronized with `design-h5/scripts/icons.js`. Once a validated work has loaded read
  state, both details and the chapter picker show an All/Unread/Read filter that combines
  with the selected group, chapter search, and order. Detail ordinals stay tied to their
  original group positions before filtering; optimistic toggles and failed-write rollbacks
  update or restore filtered rows immediately. Both selectors expose radio
  semantics and keep 48dp targets. Details, picker and episode panels distribute
  the three centered labels across equal-width columns with a shared height and
  a single sliding inset surface. Labels wrap at large text sizes. Selection
  never shifts labels or reserves an empty icon slot.
  When the selected group already contains downloaded chapters, the picker additionally
  shows a Downloaded only checkbox filter above the read-status chips; it combines with the
  selected group, chapter search, read status, and order, and Clear filters resets it along with
  the query and read filter. A downloaded-only empty result uses its own compact notice.
  When a query or read filter leaves no rows in a non-empty group, both surfaces show a
  compact empty state and a compact Clear filters pill; clearing resets the query and read
  filter while keeping the selected group and order.
- Validated manga and novel readers expose a 48dp chapter-bookmark toggle in the
  reader toolbar (`EviloIcons.Bookmark` / `BookmarkChecked`). Its action label
  switches between Bookmark <chapter> and Remove bookmark for <chapter>, with
  Bookmarked/Not bookmarked state semantics. Writes update optimistically, ignore
  duplicate taps while saving, roll back with the bookmark error toast on failure,
  and retry from a load-error Refresh action. The toggle shares the library
  bookmark store with work details and the Favorites Chapters list; unvalidated
  works and video chapters do not show it.
- Image reading composes visible pages and optional Off/2/4 bounded lookahead; one
  speculative transfer is separated from foreground demand. Decode dimensions remain
  bounded, not `Size.ORIGINAL`; zoom does not imply tiled/subsampled decoding. Width
  fit allows vertical exploration; reversible edge crop fills the viewport instead.
  Pinch/double-tap zoom and bounded pan own movement while zoomed. Long press targets
  the touched page and offers Reload, Info and supported original-byte Save/Share.
  Menus never export automatically. Preparing bytes and the external action are
  separate explicit taps; cancellation/unsupported capabilities are not success.
- When enabled, virtualized thumbnails appear with the controls in portrait and use
  center crop, no image-card border/shadow, and small page labels on a subtle lower gradient.
  Landscape omits the strip but keeps the scrubber and its drag preview. Exactly one Previous
  chapter and one Next chapter arrow flank the scrubber; no duplicate page-arrow pair.
  Source identities survive wide paged spreads, including first-page-alone/odd pages;
  RTL reverses presentation once.
  Chapter picker and boundary labels are explicit, and failed chapter switches keep
  the currently displayed content until a replacement succeeds. The picker sheet uses a
  section header with Chapters, count, one-line Now reading context and a 48dp
  Close icon with a Cancel description. Its search row pairs the flat field with
  a 48dp icon-only sort action (`Oldest first`/`Newest first` descriptions), as in
  details. Underlined group tabs and equal-width read-status segments use 48dp
  touch targets, with no reserved check slot. Empty-filter clearing uses a compact
  40dp action. Keyed picker rows use inset, clipped ripples and ordinal badges,
  two-line titles, wrapping status/current captions and a trailing read toggle.
  The compact empty state keeps its clear action on one line. Detail chapter
  lists use a leading media glyph, Chapters/Episodes heading and count on the same
  margin as the controls. Download all and Select stay together at the trailing end
  or wrap below. Only show a group selector for two or more groups, before the
  independent read-status row. Prefer `MediaChapter.group`, then portable or
  unambiguous namespaced chapter extensions. Never infer editions from titles.
  Previous/next and chapter-position labels stay inside the current group;
  exact picker/resume indices still address the original source list. Legacy chapters without
  extensions remain flat.
- Room stores verified work positions and recent reading outside plugin KV. A
  manga sample needs a drawn, visible image and stores its source index and scroll
  offset; novels store a UTF-16 offset from drawn text, not a rendered page number.
  Preloaded or failed content and external playback do not record reading. Removing
  history leaves the position available for Resume. Work-local mode, direction,
  image fit, background, text line height and image page spacing are explicit in
  the This work group. Turning off or clearing the override restores globals;
  historical overrides missing the new fields inherit global appearance unchanged.
  Text-only works omit image spacing. Protobuf appends optional fields without
  renumbering. Schema 7 introduced these overrides; schema 8 preserves them
  alongside glass material and detail scroll mode in merge and replacement.
  Invalid line-height/spacing values are rejected before import writes.
  Other text/device preferences remain global. Paragraph spacing, page spacing/crop and
  actual platform-capability controls appear in the settings sheet. Keep-screen-on,
  orientation, volume keys and temporary brightness are applied only where supported
  and previous native state is restored on exit; failures use localized notices. One live-browser
  lease owns native window state outside animated chapter copies, so chapter changes or theme-reveal
  input suspension cannot restore/reapply orientation. Android handles orientation/size configuration
  changes without recreating its App environment; this is not a claim of process-death restoration.
  First-use and layout/direction changes show a non-modal reader-area gesture
  overlay for three seconds. It draws the actual swipe/scroll direction and tap-for-
  controls regions, not fictional page-turn tap zones. It never blocks reading or
  system Back. Local timeout/dismissal is independent of guide persistence, so a
  failed write cannot repeatedly reopen a dialog. Reader chrome and settings adapt
  dynamically by `MediaKind`:
  - **Anime / Film & TV** use a dedicated `AnimePlayerScreen` with a full-width 16:9
    top video player (Media3 `ExoPlayer` with HLS/headers on Android, `AVPlayer` on iOS,
    VLC on desktop and native browser video on the web where supported), auto-hiding custom controls (play/pause,
    ±10s seek, MD3 Expressive video scrubber with buffered track, mute, fullscreen landscape
    mode, and playback speed/scale settings sheet), and a below-player area with Episodes
    grid (`选集`) plus a conditional Comments (`评论`) tab shown only when declared by the plugin.
    Resume opens the most recently watched episode at the saved time. Replay
    starts a finished episode at zero. A loading ring surrounds the Pause icon
    during buffering. Pausing immediately shows Play. Switching streams preserves the
    playback request, playhead (including a seek to zero), speed, mute and scale.
    Native players sample progress every 250 ms with controls visible and 750 ms
    with controls hidden. Continuous playback updates the library every three
    seconds, with immediate updates on seek, pause, stream change, exit and end.
    Retry uses the selected stream and rechecks authorization. The settings sheet's external-player
    action is a full-width 48dp tonal pill. Theatre fallback Retry and Copy stream URL
    actions also use 48dp pills with Refresh and Link icons beside Open in external player. Automatic advance is enabled
    by default and can be disabled in player settings. It follows source order
    within the current episode group and stops at the end of the group.
    For a validated work, each episode cell shows a Watched/Unwatched caption and
    a 48dp CheckCircle/Circle toggle with Mark ... as watched/unwatched and
    Watched/Unwatched semantics; compact-width two-column cells keep titles readable,
    toggles update optimistically and roll back with an error toast on failure, and
    playback completion records the current episode and refreshes the grid through
    the shared library store. A fixed panel header keeps Search episodes and
    All/Unwatched/Watched choices reachable while the grid follows a distant current
    episode. Title/episode-number search combines with the current group and watched
    filter without changing source order, playback indices or stored watched state.
    Pending toggles update filtered rows immediately and failed writes restore them.
    Empty filter results provide Clear filters without changing the group or stream.
    Focused episode editors do not trigger player keyboard shortcuts.
    Unvalidated works allow local search but keep the episode grid without watched
    choices or toggles.
  - **Novels** use a typography-first bottom bar (chapter title, page + percentage, MD3
    slider, and quick chapter/typography controls) and place text appearance before reading
    mode in settings without manga-only image controls or "区块" labels.
  Appearance Edit colors (Palette icon), Apply custom colors (Check icon), and Cancel
  (Close icon), Image Clear cache (Delete icon), Motion Reset motion (Refresh icon), and Font Cancel
  (Close icon) / Apply (Check icon, including FontUpdateApplyAction) actions keep 48dp touch targets and icon spacing.
  Images settings change real cache/preview/fade/lookahead behavior;
  memory budgets are 16/32/64 MiB and disk cache is still disabled.
- Frame-time claims require a measured, repeatable device benchmark. Scene tests,
  screenshots, emulator interactions and source-level allocation reductions do not
  establish a latency or frame-rate benchmark.

## Component and interaction rules

- Ordinary routes share one fixed AppBar outside the body transition. Both home
  and media titles reserve room for a title and subtitle at the current font scale.
  Put plain text at the logical start of the title slot. Do not add a leading
  pill, local gradient or extra inset to the home, media or reader title. Keep
  the bar's continuous background. Compact and coverless details use the localized
  Work details title here; the work name belongs in the content header.
  Reserve one subtitle line and center the title by half a line when alone.
  The default 320ms handoff retreats through 45% and enters from 35%, staggered
  by character where enabled. Other styles use the selected text channel. The
  subtitle slides in and out at the logical start without vertical drift.
  Back and trailing actions enter, exit and exchange places using the icon
  channel and animated slot widths. Each button keeps its 48dp target. Only
  the current group owns input and semantics; Off snaps to the new group.
  Plugin Management (`Installed Plugins`, subtitle All types) lists installed copies across
  types, checks their enabled sources for new releases through pull-to-refresh, and
  has no app-bar cross-link. Plugin Sources (subtitle Subscriptions and sources) is
  reachable from the More menu and from the Browse source-filter dialog's Manage
  sources action; plugin source catalogs use the Plugin catalog subtitle. App bars do not
  carry duplicate refresh buttons. Installed groups use the shared section head with
  the source name as title and the installed count as subtitle, never a middot title.
  A source catalog uses pull-to-refresh and a
  Source Settings app-bar action, not a media-type selector. Source-management
  Add plugin source, Subscribe (Check icon), Copy source URL, Check updates, and Remove source
  actions keep the 48dp touch height. Inline retries and empty-state refreshes
  use outlined buttons with a Refresh icon; page failures use the shared
  `EviloRetryState` with a filled primary action. Its All plugins /
  Installed scope uses the connected `EviloSingleChoice` segmented control:
  beside search from the 600dp rail breakpoint, full-width beneath it on
  compact widths, and radio rows when large text cannot fit the segments. Switching
  scope keeps the search field and segmented control mounted: catalog entries and
  load/empty/failure states animate in place through `animateItem` (new rows wait for
  existing rows to settle before fading in), while the hidden-NSFW notice and result
  section head expand and collapse through `EviloBarTransition` instead of crossfading
  the whole screen. Search history sits below the search/scope controls and appears
  on an empty draft or on reverse scroll. Scrolling forward folds it away. The result section head uses the shared count pill
  ("Search results" or "Filtered results") with a compact Clear filters action; clearing
  search keeps the scope filter and hidden-NSFW notice stable and animates the rows
  back into place. Media catalog, search, and compact details
  supply the shared bar's title and actions; full-width details, the reader, and
  fullscreen cover preview draw their own controls. The ordinary bar paints the
  status inset with the same `surface` + 8% `primary` fill and casts a 3dp shadow.
- Anchored single-choice controls use `EviloChoiceMenu` or the icon/label sort
  trigger and `EviloMenuPopup`, not a platform picker. Use 48dp minimum rows,
  radio semantics, a paired selection fill and a Check. Commands share the panel
  but expose button semantics. Align to the logical start/end, open above when
  needed and clamp to an 8dp window margin. Scroll long menus independently,
  keeping keyboard focus visible. Arrows skip disabled rows; Escape, Back and
  outside presses dismiss. Exiting menus and AppBar groups are not actionable.
  H5 mirrors the trigger with a keyboard-operated combobox and drawn listbox.
  Holding an arrow key moves through options. Enter and Space act once per
  press; confirming an IME candidate must not open the menu or select an option.
- Connected works omit the loaded-work count. A new Search opens its own route
  with editor focus. Use source-scoped history and local matches while typing; choosing
  a term submits it, records it and dismisses the keyboard just like the Search
  action. The input has a border but no fill or shadow, and the search area uses
  the same page background as the catalogue.
  Catalogue and search retain separate query/results/scroll/filter state. Returning
  to a loaded list does not refresh it; restoring submitted results must not request
  editor focus or reopen the keyboard.
  The in-field Search action and IME share submission; Close returns without clearing
  saved results. Repeating an identical normalized submission is a no-op. Empty
  catalogue results retain a Search entrance because the floater is absent. The works grid has transparent
  top/bottom edge fades and leaves room for a translucent floating control card.
  The card appears once works are visible. Its left side shows a Position label and
  the first visible work's number in a small badge, without a source page number or
  loaded count. The card uses the grid's horizontal page padding, remains centered when
  capped at 480dp, and sits 12dp above the bottom of the content area. Filter works
  (Tune) sits next to Search. Never insert an action above the search field. An
  unsubmitted search has no filter action. When results are empty, reserve a bottom
  row for the 48dp Filter works action if supported, below the scrollable recovery
  content. Errors close the sheet and hide filtering even over retained results.
  Use primary Retry and, outside search, an outlined Search action on first-load failure.
  If a provider rejects an active filter, offer Clear filters alongside Retry so an
  invalid selection cannot trap the user in a failed request.
  Catalogue, search, inline loading and their footers fade over the same page canvas
  (`EviloContentTransition` with `inlineContent`, H5 `.ev-swap-stage.is-inline`).
  Filter works shows only usable provider fields declared for the current surface,
  not transport page sizes, local controls or scope labels. Warm dynamic choices
  after the first page, share pending lookups and paint cached results on the
  opening frame. Fade between placeholders, results and inline retry; keep search
  mounted for long lists. Compare simplified and traditional Chinese without
  rewriting labels or submitted IDs. Successful empty fields disappear. Use the
  sheet heading with a tinted 36dp Tune tile, title and a quiet inset Close button.
  Keep the header and actions outside the scroll viewport. Fade only edges with
  more content. Stop excess list drag and fling at the boundary, without stretch
  or transferring it to the sheet; the handle remains draggable.
  Field and chapter headings use rounded Outline icons on a capsule of primary tint
  (18% at the leading end fading to 8%, with a 4dp feather on every edge). Keep
  the text and icons sharp. Use equal-width 14dp-rounded choices, including the
  last row, with 8dp gaps on both axes. Select with primary fill and `onPrimary`
  text, as in the shared single-choice control. Prefer fewer columns over splitting words.
  Optional choices show Any. Small single-select sets with defaults use equal-width segments. Reset
  edits only the draft; Show results applies it. Closing without applying discards it.
  A draggable rounded edge scrollbar (without tick marks) tracks
  and scrubs the scroll position across manga, novel, anime, and film/TV catalogs. No unconditional local-filter action is shown. Scrolling toward later
  works hides the card; reversing or stopping restores it. Tap the position for a
  numeric jump. Double-tap to alternate between the top and a retained item/offset.
  Show explicit jump-to-start, jump-to-loaded-end and return actions when useful;
  an edge jump does not request the entire remote catalog. On refresh only an
  explicit return reloads the previously viewed range to find the saved work ID.
  Long chapter lists keep a contextual jump in the reading strip and independent
  jumps at the end. A jump over more than 40 items skips intermediate layouts.
  Local author/keyword filters and title ordering apply only to loaded results.
  Approaching the last two visible rows automatically requests the next source page.
  Loading, errors, inactive/unsubmitted search, mismatched retained result identities
  and local author/keyword filters suppress automatic append; Retry repeats the exact
  failed request and manual Load more remains available for a committed identity. A source
  page returning no new qualified IDs stops automatic append instead of draining
  duplicate pages. This is viewport-driven pagination using the existing controller,
  not an Android-only Paging dependency. Genuine errors retain prior results.
  Work titles reserve two line heights in the classic below-cover slot with single/two-line
  text vertically and horizontally centered; authors reserve one centered line, including
  empty authors. Slots use a minimum height, not a hard clip, so taller downloaded/fallback
  glyph metrics can grow; metadata has independent 4dp bottom padding. Titles and authors
  ellipsize and expose full text on long press and through accessibility actions. One merged
  work activation includes the cover, title, and author; image retry/details remain
  independent actions. Hold a visible work title, including a fallback title, for its
  unabridged text. Release leaves Copy available. Only activating it writes the
  original value; denied writes show a retryable failure. Scroll, outside press,
  backgrounding, replacement or leaving the route dismiss the popup. Apply this
  to detail fields, category tags and authors too. The synopsis is selectable. Keep the full-title accessibility action and Ctrl/Cmd+C
  path for manual copying. A separate hold on a covered card or Shift+F10 opens
  its cover sheet (Preview, Save, Share, Set as wallpaper, as supported); text-only
  results never expose image actions. This also applies in global search.
  Manga, novel and anime cards use the same 4:5 frame and list
  thumbnail width. Only legacy film cards keep 16:9. The player is unchanged.
  Only the cover owns rounded clipping and shared bounds; the BELOW grid layout paints
  no enclosing Surface behind the title/author. Cover-to-title and title-to-author gaps are
  4dp, and both grid axes use 12dp gaps in two- and three-column modes. A quiet
  inside rim separates adjacent covers without adding a shadow to every work.
  Vertical list cards use a bordered rounded Surface row with a left-aligned inline title
  and metadata pills instead of unpainted metadata.
  The display sheet offers grid/list,
  two/three columns (grid only), card title layout in both layouts (on cover by
  default with authors hidden, or below cover as the classic card column) with a
  short localized hint explaining the author visibility rule, and cover lookahead
  off/two/four, plus a 0–28dp cover-radius slider with a live thumbnail and a
  moderate 16dp default. Global and source-qualified overrides persist the radius
  with the other display preferences, including all four detail scroll ranges.
  Coverless sources retain scope and scroll controls without image-only settings.
  On-cover image, scrim, title and rim share one matching four-corner clip.
  Titles are immediate by default, with a legible scrim for overlaid captions.
  With cover defers them until painter success or failure, without collapsing
  the caption slot. Missing covers never block titles. Shimmer, Peaks, Orbit and
  Solid are local vector or color previews. Style and color opens a scrollable
  dialog, not fullscreen. Offer theme-following, the 13 portable palette seeds and
  a custom HSV color. Solid uses the exact RGB. Other styles derive legible ink
  and sky colors from the seed. Keep orbit paths and satellites inset. Animate
  only the selected preview or active loading covers; honor the local toggle,
  app pace, disabled panel motion and system reduced motion. Cancel discards the
  draft. Apply saves once in the same global or per-installation scope used by
  the catalog and global search.
  Below-cover captions remain outside the clip.
  Vertical list cards keep their inline title row and follow the same setting by
  hiding author pills in on-cover mode and showing them in below-cover mode.
  Coverless catalog rows follow the same setting by hiding their AUTHOR pill in
  on-cover mode and restoring it below cover, including coverless global search results. Global search result cards reuse each source's effective title layout, cover radius, placeholder and title timing preferences. After a query is submitted, global search shows horizontally scrolling source-filter chips for All sources and each installed plugin group, with 48dp targets and selected Check semantics; duplicate plugin names append their source name or ID. Switching the source filter is local: it preserves the query, media type, Matches only, visible group load-more/retry actions, and search sessions without restarting providers. An unavailable selected source falls back to All, and a source plus Matches only empty result clears both filters through the Show all plugins recovery action. Its summary
  and progress Clear actions use outlined 48dp pills with the Close icon. The Matches
  only empty-state Show all plugins action is an outlined 48dp pill with the Browse icon.
  Group and pagination error Retry actions use outlined 48dp pills with the Refresh icon,
  and the no-plugins Sources action is a 48dp primary pill with a Link icon.
  Lookahead defaults off, is sequential and bounded, cancels when inactive, and
  never loads remote pages.
- Browse starts with the flat local search field (short "Search plugins" hint)
  and a Tune action for All sources or the current source. Below 320dp of usable
  width or above 1.25× text, keep a 48dp icon target and announce the current
  selection. In the transfer host, lay out one column: the complete controls row,
  then the history heading with Clear, then history terms. Only the flying text
  copy overlays the field. Hide recent terms during forward scroll or typing.
  The corner search action in the app bar opens global plugin search. Global
  search result cards follow the same catalog title layout preference (on-cover
  title with authors hidden by default, or below-cover with authors shown).
  Installed plugins and its count share the soft capsule heading, opposite the
  quieter current type with a media-kind icon. Wrap the latter below as a unit
  when space runs out. Keep the adaptive plugin list flat; source
  names are captions, not collapsible parents. Source management retains rounded
  initial avatars.
  Empty Browse, installed-plugin, settings-search, and open-source-library filter Clear
  actions use outlined pills with the Close icon and keep the 48dp touch height, matching
  source-catalog recovery actions; other Browse and Installed Plugins empty-state primary
  actions also keep 48dp, and their Sources actions use the Link icon.
  Browse has no All/Installed switch or statistics banner.
  The More menu exposes Settings, Plugin Sources, Installed Plugins, Plugin Updates,
  and Downloads so source management does not hide behind installed-plugin actions.
- Available versions use independent full-width rounded selectable cards with
  date, status, a selected outline, and selection semantics. Installed badges have
  no checkmark and do not tint the entire card. Badge height follows the same
  typography line height and all badge text is vertically centered. Plugin details
  refresh through pull-to-refresh, without a duplicate Check updates app-bar button.
  Pull-to-refresh checks only the current enabled source and rejects repeated
  requests. The fixed action area puts Browse last when the installed copy can
  open. If the source is disabled, it offers Enable instead. A selected release
  that differs from the installed one still requires review before installation.
  The action surface paints through the bottom system inset. Actions use equal
  widths and heights in a row, or full widths in a column on narrow windows and
  at larger font scales. Copy source URL uses a full-width outlined 48dp pill with
  the Link icon, Copy ID is a 48dp text action with a Copy icon, and icon-error details
  use a 48dp text action with an Image icon. Plugin update cards keep their Manage (Info icon) and Update (Download icon) actions at 48dp, the
updates page keeps Update selected and empty-state Check updates at the same touch height,
and the Installed Plugins updates banner entry is also 48dp.
- `PluginRow` groups a 48dp avatar, name and wrapping version badge on a light
  glass surface. Compact Browse rows omit the introduction and redundant Installed
  badge. Center the avatar and independent Info target against the full text
  column, including its badge row. In compact rows only, paint a quiet 36dp
  secondary tint at 11% with 10dp corners inside Info's 48dp target. Keep the
  card itself unchanged. Show the source only for multiple installed
  copies, or a source-choice prompt when required. Source catalog and
  installation cards use 16dp insets and 12dp between sections. In place of a
  source caption, show the installed (or available) version beneath the name,
  followed by a two-line description and a separate wrapping row of status badges.
  Activating the rest opens the work list, offers source choice or explains a
  block. Names can use two lines at larger text sizes; height is not fixed.
- Except for the filled chapter tools above, search fields use a flat control surface (`surface` in light mode,
  `surfaceContainerLow` in dark mode), a 14dp rounded control shape, a restrained
  `outlineVariant` border that turns `primary` on focus, readable on-surface text,
  and space below the app bar; their fill is not a saturated primary container and
  they carry no app-bar elevation. Focus and enabled colors transition in place.
  The field and its decoration row have a 48dp minimum, not a fixed height or
  viewport-filling height; enlarged text can grow without pushing sibling actions
  offscreen. Below the full controls row, history terms use borderless colored
  capsules. Each has a text-width pick region and an independent Close region
  at least 48dp wide. Both have 48dp hit height. Disable automatic horizontal
  touch expansion so targets do not overlap. Close removes only that term
  without selecting it or changing focus. A term deterministically retains one
  subdued capsule-color slot with its matching readable on-container color.
  Capsule palettes remain colorful under Default, using stable subdued
  light/dark containers with matching readable content; no stroke is drawn.
  Full-term pick/delete descriptions and explicit delete accessibility actions remain.
  Long-press deletion and its instructional label are not required. Fade the section
  out, replace the terms while invisible, then fade it back in. Expanding or collapsing
  unchanged terms animates only the visible height, not individual chip placement.
  Center the 32dp painted capsule on the hit row and size the Close glyph to the
  text. Ellipsize long terms before reducing the Close target.
  Settings, Browse, installation management, source catalogues, global search
  and connected works retain separate persistent history scopes. Keep the search
  field above results. Reveal recent terms on reverse scroll without waiting for
  the first row. Limit the header to 55% of the window and scroll its overflow.
  While typing, local suggestions ignore spaces, case and Chinese script, rank
  prefixes first and omit the exact draft. In fields with built-in history the IME,
  search icon and history selection follow one submit path: record once, notify
  the caller, then dismiss the keyboard. A drawing-only overlay moves a copy
  of measured label text into the field's editable slot
  before submitting the exact term. The original term stays visible during
  transfer; typing, replacement and page exit cancel it.
  Missing measured counterparts apply directly. The editor retains local cursor/IME
  composition while the owner
  acknowledges edits; external text, history picks, and renewed focus place the
  cursor at the end, without forcing it there on every keystroke. Accepted history
  writes finish before normal store disposal. Browse scrolling has no
  Android IME nested-scroll connection: a scroll must not reopen a keyboard without
  a focused editor. Search actions request the TextField's own focus target.
- In More, Settings and Plugin Management open as separate pages and return to
  the originating list. Settings uses rounded category cards with single-line
  subtitles and contains a direct About entry. The identity panel uses the shared
  book mark, app name, introduction and runtime version. Keep the project,
  library licenses, dictionary attribution and font license reachable from both
  About and indexed settings search. Plugin Management links to Plugin Sources.
  Privacy/security keeps short signature/network consent guidance, not hashes or
  offline-capability essays; installation consent and host checks remain mandatory.
  AboutLibraries exports actual dependency/license definitions during builds into
  shared Compose resources. About opens `HomePage.Libraries`, a normal returnable page,
  not an AlertDialog. It reads `files/aboutlibraries.json` locally and uses bounded lazy
  MD3 library rows with saved expansion state and selectable license text. Loading,
  empty definitions and failed local reads have distinct states; Reload retries only
  the packaged resource. Toolbar/system/Escape Back returns to About, or to settings
  search when an indexed result opened the list. No dependency metadata is fetched at runtime.
  Settings root and categories expose one standalone Search icon at the app-bar
  top right, not an in-content Search settings card. `HomePage.SettingsSearch` owns draft/submitted query and saveable result
  position independently of the landing grid. Results filter the current draft live,
  without enter-then-search instructions; Search/IME records the current query and
  does not delay result display. Its actual text editor receives focus
  only on the active page. The in-field Search icon and IME Search/Done submit through
  the same callback; Close clears focus/hides IME and returns without clearing the query.
  Search covers the declared index and retains settings-scoped history. Results open
  the indexed page and highlight the exact row with matching shared bounds. Lazy groups
  are positioned before the precise row is brought into view; inactive outgoing pages
  never scroll or receive new search actions. Opening a result in the originating category
  uses a distinct saved-page key, so Back returns result -> search -> unchanged category.
  The index targets the separate THEMING and Libraries routes and functional Images controls.
  Only the root capsule's type selector changes the selected-kind preference.
  Manga is the fresh default; a write failure restores the previous selection.
  Root content switches share the shell; source catalogs, source settings, plugin
  details, and raw installation management have their own returnable pages.
- Use grouped settings with a heading, icon, title, description, and one trailing
  control. Fonts and Images use the same `EviloSettingsGroup` surface, 24dp corners,
  outlineVariant border and heading as the appearance/settings cards, rather than
  a separate borderless detail-card style. Font rows put preview/title/status left and
  rounded-rectangle Download/Cancel/Retry/Apply actions right. Font lists refresh
  through pull-to-refresh, not a permanent Refresh button. User-facing fonts omit
  release/source/public-key/signature essays; actual verification remains enforced.
  Images settings switches are activated only by the Switch; their surrounding row and dividers are not clickable.
  Plugin source cards make the name/domain/count block the sole catalog-opening button
  (labeled Open source catalog); the enable Switch and settings IconButton sit beside it
  as independent actions with no clickable ancestor.
- `EviloAnimatedText` owns discrete display replacements throughout shared controls:
  default 4dp roll/fade over 320ms with unclipped leading, no first-paint/equal-value
  animation, stable item identity and reduced-motion handling. Cache usage,
  font status and discrete display changes reuse the full text channel independently
  of icon replacement. Live reader/settings slider
  labels, editors, selectable full text and novel body text stay direct rather than
  restarting animations under continuous input. `EviloEllipsisText` exposes
  long-press/full-text accessibility actions through a selectable translucent popup
  tooltip without a dialog scrim or Close button. Held popups keep the source pointer and
  dismiss on release with retained enter/exit animation unless they offer Copy.
  Copyable popups stay interactive with a reachable action below the scrollable text. Accessibility-opened
  popups retain recommended reading time and keyboard/Back dismissal. Outside/page/geometry
  changes also dismiss them.
- Empty states and recoverable page failures use centered content on the open page
  surface, not a bordered card. `EviloEmptyState` uses a primary-container icon;
  `EviloRetryState` uses an error-container emblem, a centered title announced
  as a polite live region and selectable failure text. Center the filled Retry
  or Reload button (Refresh icon) and any outlined secondary action in one
  wrapping row with 8dp gaps. Preserve 48dp targets. Limit content to 480dp
  and allow scrolling for short windows or large text. Distinguish no installations, sources added without
  installation, disabled sources, unsupported media kind, search/source misses,
  and NSFW-hidden entries without exposing names. Hidden-NSFW notices use a compact
  single-row `surfaceContainerLow` action card with a shield icon, count, and an
  Adjust action; fully hidden Browse and installed empty states expose a single 48dp
  Adjust pill with the same Shield icon instead of duplicating the notice. They do not use a loose sentence plus a settings-page title button.
  A disabled source shows a full-width 48dp Enable source action with a Check icon in its catalog. Source entry accepts an HTTP URL directly, shows the transport warning, and no longer
  requires a separate HTTP-consent checkbox. Actual content/settings retain cards.
  Catalog failures also support pull-to-refresh with Material's expressive loading
  indicator. Chapter and detail failures use the same retry state without a second
  error panel. Chapter reload reuses already loaded work details rather than repeating
  a successful details request. Do not replace a failure with an empty successful
  result or hide retry just because a toast disappears.
- Plugin details use separate rounded identity, introduction, and installation
  cards with inline icons and selectable metadata. Types/languages/installation
  states use badges. Only Chinese UI shows an overseas badge; domestic plugins
  have no region badge, and other UI languages show no region badge.
  Source copies appear only when multiple sources contain the ID, with explicit
  manage/install and installed-default selection actions. Each source updates its
  own installation. Do not show source settings/removal from plugin details.
  Source code links, revisions, archive URLs, manifest hashes, and a safety essay
  do not appear in ordinary details or installation approval. Approval still shows
  the exact version, publisher fingerprint/consent, and necessary request/HTTP
  warnings; signature and provenance verification remain mandatory.
  Installation shows the active phase in the fixed action area, in pending browse
  and in plugin updates. Only a known, comparable artifact length enables a wavy
  determinate bar and percentage. Always show received bytes once known and speed
  when sampled. A cache hit or verification phase never simulates a transfer.
  Browse and uninstall stay in the fixed bottom action area. Destructive confirmation
  names the exact source copy. Versions retain explicit review actions without
  repeating selected-version metadata. Source settings retain removal confirmation
  but do not contain an All Plugins shortcut.
  Source refresh uses a local expressive indicator with at least 600ms presentation,
  not transient checking text or an app-bar progress line; errors remain visible
  and detailed check dates are retained. This delay never delays the request itself.
- `PluginHomeStore` separates its `HomePage` return stack from one `HomeOverlay`.
  Only temporary selectors and approval/uninstall/source-removal confirmations
  are overlays; closing them retains the initiating page. Approval rechecks the
  exact reviewed release. Keep dialog body text scrollable and bottom actions separate.
- Approval/source panels use the same type, spacing, shapes, and semantic
  colors as normal pages. Keep signing and HTTP warnings explicit.
- Icon-only actions have localized content descriptions. The capsule's type button
  announces the current type; its menu marks the selected type, and primary slots
  expose their selected state. Keep keyboard focus in the capsule when changing
  destinations with its buttons.
- AppBar Back, system Back and Escape dismiss the active overlay before returning
  to the preceding page. The exact live online/offline browser owns its nested
  return; retained animation copies cannot consume it. Page Back commits immediately
  and retargets the transition, without waiting for media, network, a spinner or
  theme capture. Existing short same-route duplicate suppression remains; it is
  not a navigation queue. Opening a browser, chapter or Resume clears the previous
  search focus and hides its IME, preventing an unrelated editor from swallowing
  the first Back. A genuinely open IME or overlay retains its own dismissal behavior.
  A chapter opened from details returns to those details;
  a direct saved-list launch returns to its original list. Pending plugin catalog
  recovery exposes a 48dp Plugin Details text action with an Info icon. Details opened from a
  catalog or search return to that list. Local queries, filters and saveable list
  positions belong to their respective pages.
- Missing icons use initials. Missing covers keep a readable title over the configured
  illustration or a neutral fallback. Initial lists use non-interactive placeholders
  in the chosen grid or row geometry. Pending covers use the configured artwork
  and share one animation clock for the grid. Each incoming state fills the viewport
  independently so a fading grid cannot move the Retry action. Appending never
  replaces existing cards. A known cover transfer may show a round-ended progress
  ring when it clears the toolbar and two lines of title. On smaller covers, keep
  the title and omit the ring. No transient 0% label is drawn. Unknown catalogue
  totals use the selected placeholder without a second looping indicator. Reader
  transfers keep their existing indicator.
  The first measured fraction initializes directly and later measurements animate
  without decreasing. There are no invented elapsed-time percentages.
  Catalogue covers and full-width headers use a single 220ms image fade. Optionally
  place the catalogue caption inside that same fade. Wait for painter success,
  not a byte count or transfer READY; never crossfade the painter a second time. Memory hits stay
  opaque. Respect motion pace and the system duration scale; zero is immediate.
  Reader pages and icons do not inherit the cover fade.
  Catalog/detail covers share bounds over 460ms using the same image scope,
  source key, media ID, list origin (catalog/search) and URL. Both endpoints
  use the page transition's visibility scope. Page Off suppresses these bounds
  without disabling header-layout switches or cover preview. The shortened catalogue frame can transition into the
  selected hero or compact 2:3 detail cover with rounded overlay clipping; requests remain approved through
  the normal Coil path. Placeholder/error differences crossfade inside those bounds.
  Changed URLs or missing/offscreen counterparts fall back to ordinary transitions.
  Details-to-catalog Back commits the route before starting the ordinary shared
  cover and body transition. Toolbar Back, Escape and completed system Back use
  the same non-predictive action; gesture progress never reveals another page.
  Cover errors
  show a compact category and individual actions, with Details retaining retry
  when two 48 targets do not fit. A narrow cover prioritizes Retry over Info.
  Transient typed cover network/HTTP 408/5xx failures may automatically retry twice
  per mounted identity (750ms, 1500ms), canceled on request/inactive-page replacement;
  manual Retry stays available. Policy/authentication/404/429/decode/limit failures
  never trigger automatic retries, and automatic retries never apply to reader pages. Reader errors retain page numbers and separate
  retry/reopen actions. Original exception text never appears on covers.
- Image details are collapsed by default and copy only redacted category/status,
  origin, limits, and advice. Normal reader images use Fit without cropping text;
  extreme aspect ratios retain the existing 1:32..32:1 layout bound to avoid
  unbounded Compose constraints, while Fit still displays the entire image.
- Transient operation failures and installation notices use one non-modal popup,
  not a card or list item inserted into page content. Phone notifications sit at
  the bottom center of the content region, above a visible capsule; wide layouts
  use the bottom end. Width is capped at 480. Notifications use a rounded MD3
  surface, floating elevation, a localized Close action, and optional Browse/Retry.
  Showing or dismissing a notification must not change page padding or list position.
- A notification starts closing after 5 seconds. New notifications replace the old
  one and receive a fresh timeout, including repeated identical messages. Hovering,
  holding or dragging pauses only the active notification and release resumes its
  remaining time. Retained outgoing content cannot update a replacement's pause.
  The H5 primitive also pauses while a control inside it has keyboard focus; its
  countdown and progress callbacks belong to one notification and one running timer.
  Dismissal is keyed to the displayed notification so an old timeout cannot close a new one.
  `DismissTransientError` clears only the matching action/connection error; it
  does not clear source-check diagnostics or a plugin-browser connection failure.
  Popup focus and Back/Escape interception stay disabled. Source-check errors,
  image failures, blocked installs, and empty-content Retry states remain persistent;
  hiding a notification must not turn a failed request into a successful empty result.
  Apply IME padding once around the home layout, except for the active reading
  viewport described above. Home and media browsing/search
  app bars remain mounted at their normal height, position, surface and elevation
  while the keyboard opens/closes; do not animate their visibility from IME state.
  The home capsule and reader bottom controls may hide for the keyboard.
  Android uses target IME visibility for layout and controls, not page Back
  enablement; ordinary Browse scrolling does not drive IME visibility. Other
  platforms use their provided IME inset height. Notifications follow the resized
  content anchor, keep clear of a visible capsule, and add no IME padding of their own.
  Android keeps `adjustResize` and AndroidX edge-to-edge window setup. Status bars
  are transparent from API 24; navigation bars are transparent from API 26 with
  light/dark icon appearance following the resolved appearance mode. API 24-25 retain a dark
  navigation surface in light mode because they cannot draw dark navigation icons.
  API 29+ platform status/navigation contrast scrims are disabled; shared Compose
  surfaces and their existing insets remain responsible for the background.
  The ordinary AppBar surface paints the status-bar area before insetting its
  controls. Its body reserves the same top space even when it is only being
  previewed from an immersive route. Immersive work details, cover preview and
  the reader manage their own insets without that space. The ordinary AppBar's
  shadow begins below the toolbar, not below the status bar.
  Platform launchers do not consume IME insets. Android registers its root-only first-Back callback before Compose; nested page
  handlers retain priority. After native pre-IME handling, completed Back key presses
  enter that same dispatcher before Compose's default focus-exit key handling can
  consume them. Key repeats, canceled releases and loss of foreground do not add
  page returns; other hardware keys keep normal Compose dispatch.
- `EviloMotion` defines 460 ms shared spatial transitions, 220 ms component
  effects, 180 ms component/text exits, 320 ms text replacements and title
  morphs, 240 ms icon replacements with 160 ms exits, 400 ms sheet transitions,
  and 560 ms slow Material spatial transitions.
  The shared cubic easing is `(0.4, 0, 0.2, 1)`, with no overshoot; the page
  stack and its title morph use their own curves described below.
  The persisted Motion pace scales every shared tween and spring from these
  defaults (Quick 0.65, Standard 1, Gentle 1.35 duration scale, or custom
  `100 / speedPercent`); Off makes them snap. Independently disabled channels
  use immediate transitions without disabling unrelated effects.
  Reader settings use the
  separate `EviloMotion.SheetScheme` so the sheet does not close with the shorter
  component fade. The type and More popups are not sheets.
- The default body stack moves the foreground a full width and the background
  18% in the opposite direction over 400ms with `(0.48, 0.19, 0.05, 1.03)`.
  Translate the whole painted body on the page clock, independently of the
  shared cover's bounds. The deeper route is in front; at equal depth the new
  route enters in front. On an ordinary pop from rest, restore and lay out the
  incoming list at zero progress before starting the visible exit. Do not rewind
  an interrupted transition. Page Off or disabled motion snaps to the destination.
  Push settles the foreground from 1.15 to 1 and the background from 1 to 0.95
  over 500ms with `(0.55, 0.55, 0, 1)`. On Back, keep the departing page in front
  even for direct entries. It grows to 1.06 and waits 100ms before its 300ms fade;
  the destination returns from 0.95 scale and 68% opacity. Fade easing is
  `(0.4, 0.4, 0.17, 0.9)`. Each successive pop goes under the preceding layer.
  Classic uses opposed 20dp slides with a 460ms fade. Offset uses the original
  56/28dp, 380ms swap below, reversing the travel distances on Back. Also offer
  Slide, Fade, Rise, Zoom, Blur, Flip, a foreground-only Wipe and Off. Mirror
  horizontal movement in RTL. The ordinary AppBar stays mounted and morphs
  its title and actions independently of the body. In-screen content
  swaps (root destinations of the same type, loading states, favorites sections) keep the
  local 380ms slide: the incoming content travels 56dp and the outgoing 28dp in the
  opposite direction, the incoming opacity changes over 200ms after 32ms, and the
  outgoing over 150ms after 48ms. Filter and scope switches are not whole-screen swaps:
  their controls stay mounted, list items and state entries animate in place, and
  appearing count/notice rows reveal through the shared bar transition. Changes between root destinations of the same
  type use their visible slot order. Type changes use a 220ms fade without a
  slide by default. The panel channel can select fade, zoom, blur-rise or instant replacement
  instead of the default local slide/fade; bar entry/exit follows the same channel.
  The bar's title follows the committed page. Back commits navigation immediately
  and retargets the ordinary body transition; it never waits for animation idle.
  Same-route data updates do not restart navigation.
  Keep the root shell key stable and save each list under its type and destination key.
  `design-h5/` serves as the cross-platform visual standard (Android, iOS, Windows,
  Linux, macOS, and Web) documenting adaptive breakpoints, shared tokens, themes,
  palettes, typography, 1:1 synchronized `EviloIcons`, glass surfaces, components,
  canonical patterns (including TopAppBar contextual refresh, Updates feed, and
  Stats primitives), and zero-frame-jump motion demos (including reduced-motion
  simulation) without implementing full app routing.
  Animation maps use identity-hashed payload holders, not full page data. Same-route
  updates refresh the holder's observable content without restarting a transition;
  route changes retain the outgoing snapshot and its saveable page key.
  Outgoing pages must not receive pointer, keyboard, or Back actions. Clip slides
  to the content bounds. Keep the home focus target outside animated page copies;
  keep focus requests on active pages, not retained outgoing copies.
- Application navigation uses ordinary `BackHandler`; predictive page previews
  are disabled, and Android's manifest opts out of predictive system animations.
  `EviloPageTransition` retains outgoing bodies only for ordinary route animation.
  Published routes, the ordinary AppBar and input ownership change immediately.
  AppBar Back and Escape never wait for an enter or prior return to settle.
  Toolbar and system Back share a 100ms duplicate-click window per navigation key;
  a new route is available immediately, and completion or cancellation releases the
  old token. A rejected return cannot leave the route permanently locked.
  If returning needs a fresh saved-work session, resolve it after accepting Back.
  Offer the shared 48dp primary Retry alongside any source recovery action.
  Reader and details own nested media returns; direct saved
  launches, catalog, disconnected Back and browser Close use the home transition.
  The parent disables its own platform callback while the browser registers the
  appropriate handler. Session, page, overlay and callback identity checks reject
  callbacks whose origin changed. Toolbars use the same enablement as their Back
  actions. A theme reveal remains interruptible by Back and cannot cover the new
  route after navigation.
  Preserve saveable page keys and sessions until the ordinary outgoing page leaves.
  `AppPluginController.retainSession()` gives each mounted browser a closeable session
  lease. Navigation detaches the original active session immediately, while its approved
  requests remain available until every mounted lease releases during route disposal.
  Controller/image work uses the lease; reader-theme registrations retain the original
  session identity. Lease close is idempotent and never closes a still-active owner.
  Source disable/removal, uninstall and invalidation force closure of matching sessions;
  application shutdown force-closes every active/detached owner and attempts later closes
  even after one fails. No timer or assumed animation duration decides session disposal.
  At root the first Back shows a localized exit prompt. A second within two seconds
  exits; Android leaves that second native Back to the OS back-to-home animation.
  Navigation, keyboard visibility, and foreground changes reset the prompt.
  Root and page callbacks must not be disabled by IME visibility: Android's IME
  consumes its dismissal Back before default-priority app callbacks. While its
  hide/inset update is pending, a subsequent system Back remains owned by the
  current page/root, never the Activity's unhandled-Back exit. Page return clears
  search focus/hides IME only after gesture completion; cancellation keeps focus
  and route intact. Visible toolbar Back/Close may return while IME is open.
  Desktop closes its window; web/iOS explain that the host window must be closed instead.
  Overlays retain Material dismissal behavior. Older devices and instant Back/Escape
  use the same completed-return action without gesture progress. The root lists keep
  their bottom safe area and capsule clearance when the capsule hides.
- Media-type/source-filter content, app-bar titles, selector icons, search-clear
  actions, progress visibility, selection colors, and changing footer
  sizes use shared component specs. Progress indicators overlay the content edge,
  rather than inserting a row that moves the page. A newly populated media grid
  fades in over 220ms; restored results and ordinary scrolling do not replay it.
  Media cards and chapter rows use keyed lazy-item appearance/placement animation
  for appended results. Reader content fades in once when its response arrives.
  Do not add staggered delays or decorative entrance motion to every badge.
  Installation keeps progress in the detail footer.
  Opening mounts the works route immediately with its title, version, Back/Close,
  and a disabled Search action, while `EviloLoadingState` shows Material3 `LoadingIndicator`
  inside the content area with the stable localized label "Loading content…".
  Package phase details remain in diagnostics, not rapidly changing page text.
  Keep the same route/title when the session arrives;
  do not crossfade a separate loading page or animate another app-bar replacement.
  Initial catalog, chapter/details, and pagination loads use expressive indicators;
  preserve surrounding content. Each catalog operation chooses one presentation:
  center for an initial/search load, footer for pagination, or top for pull-refresh.
  The top pull indicator is mounted only during a gesture or pull-refresh, not
  alongside center/footer loading. An observed content request keeps its loading
  presentation for at least 400ms before showing success/failure; this is a UI-only
  delay, not extra network time or delayed cancellation. Retry/loading/error states
  crossfade; the indicator itself fades in. Navigation cancels obsolete presentation
  delays, and a completed error shows no indeterminate indicator.
  Suppress the global progress bar throughout the plugin-browser route, including
  package failures, even if an unrelated source refresh is also running.
  Compose specs respect a supplied motion-duration scale; the HTML loading spinner
  stops when the browser requests reduced motion.

These are implementation rules, not a claim that every platform has been built
or visually inspected. Offline downloads use the shared reader and return ownership;
cloud synchronization is not implemented by these component rules.
