# evilo Shared UI Components & Primitives

`design-h5/` (`index.html`, `styles/components.css`, `scripts/components.js`, `scripts/app.js`) is the live interactive reference for reusable components and visual primitives in `evilo-app` across KMP App, Desktop, and Web — without implementing application business pages or routes.

## 1. TopAppBar (`HomeShellAppBar`, `EviloAppBarTitle`)
- Persistent tinted AppBar (`surface` mixed 8% toward `primary`, `3dp` shadow).
- Back button enters/exits with `fadeIn + expandHorizontally` / `fadeOut + shrinkHorizontally`.
- Subtitles slide symmetrically from the start edge (`EviloAppBarTitle`).
- **Menu Scrim**: Opening a capsule menu keeps the page visually enabled and fades in a blurred 9dp page copy + dim scrim behind the panel instead of flashing disabled-gray controls.
- **Contextual Actions**: Root-destination actions (e.g., Refresh on `HomeDestination.UPDATES`, `HomePage.PluginUpdates`, `InstalledPlugins`, `SourceCatalog`) animate in/out with `fadeIn + scaleIn(0.86f)` / `fadeOut + scaleOut(0.86f)` and use `EviloSpinningRefreshIcon` (`900ms` continuous linear rotation while checking).

## 2. Floating Navigation Capsule & Anchored Glass Popover (`PluginNavigation.kt`, `EviloNavigationGlass.kt`)
- `68dp` tall, `34dp` ends (`CircleShape`), `8dp` shell padding, `4dp` gaps, `52dp` slots with circular selection (`2dp` inset), `0.5 × 24dp` hairline divider separating root tabs (`Browse`, `History`, `Updates`, `Favorites`) from fixed end controls (`More`, `MediaKind`).
- `HomeDestination.UPDATES` uses `EviloIcons.Updates` (bell), never `EviloIcons.Refresh`.
- Selection indicator stretches by up to `30%` as lead/follow curves converge over `300ms`. Icons press to `88%` (`80ms`), spring back on release (`108%` selected / `100%` resting), and stay centered in their selector.
- Both viewport edges of the tab strip fade clipped content and drag overscroll over up to `16dp` by actual overflow; short overflows stay opaque. The capsule outer edge follows its rounded cap, while the divider edge is a straight gradient. The fade starts as soon as the lifted pill overflows an edge, including the lift scale itself before any overscroll, and eases on the `220ms` component transition. The mask layer grows past the slot height so the lifted pill and shadow are not clipped. Compose uses a `DstIn` mask and H5 uses `mask-image`, keeping the glass surface intact behind it.
- Anchored glass popover (`224dp` wide, `26dp` radius) scales from the active trigger center inside a `24dp` shadow-safe padding box.

## 3. Updates Feed Pattern (`MyUpdates` in `LibraryScreen.kt`, `PluginUpdatesScreen.kt`)
- **No stranded top-left refresh button**: Update checking lives in the TopAppBar (`EviloSpinningRefreshIcon`) and via `PullToRefreshBox` (`PullToRefreshDefaults.LoadingIndicator`).
- **Animated Status Banner (`MyUpdatesStatusBanner`)**: Mounted inside `AnimatedVisibility(expandVertically + fadeIn / shrinkVertically + fadeOut)` with `animateContentSize`. Appears only while checking, reporting a completed summary, or displaying failures/storage errors. Uses a flat `24dp` `surfaceContainerLow` card with `1dp` `outlineVariant`, smoothly interpolated `LinearProgressIndicator`, `EviloChangingText` counters, and smoothly collapsible failure details.
- **Date-grouped feed**: Updates group by discovery date with semantic `heading()` titles matching `MyHistory`, and rows animate with `Modifier.animateItem()`.
- **Empty State CTA**: When the updates list is empty, embed a centered `FilledTonalButton` inside `EviloEmptyState(EviloIcons.Updates, ...)` rather than placing an isolated button at top-left.

## 4. Buttons, Segmented Controls & Filter Chips
- **Hierarchy**: Shared `EviloButton` exposes `Role.Button` with Primary (`primary` / `onPrimary`), Tonal (`secondaryContainer` / `onSecondaryContainer`), Outlined (`surface`/`surfaceContainerLow` fill with `outlineVariant` stroke), Text, and Danger (`errorContainer` / `onErrorContainer` with subtle error stroke); standard actions use 48dp, compact pills use 40dp, and `EviloIconButton` is a 48dp circle.
- **Section Heads & Count Badges (`EviloSectionHeader`, `EviloCountBadge`)**: `titleMedium` title with optional semantic heading, compact neutral count pill (`surfaceContainerHigh`, `labelSmall`, pill shape), optional `bodySmall` subtitle, and trailing action; mirrors H5 `.ev-section-head` + `.ev-badge-neutral`. Used for History and Reading Statistics (with compact error-tonal Clear history / Clear statistics), Browse Installed plugins (count, current type, Manage sources), and Installed groups (source name title + count subtitle).
- **Segmented Controls & Filter Chips**: `EviloSingleChoice` renders equal-width pill segments when every label fits and full-width radio rows otherwise, matching H5 `.ev-seg` / `.ev-choice-options`. Selected fill (`secondaryContainer`), label and outline colors interpolate over the `220ms` component transition; an optional `labelStyle` lets numeric ranges keep tabular numerals. MD3 `FilterChip` animates its leading check. Scope/filter switches keep their search field and segmented control mounted — animate catalog items in place and reveal count or notice rows instead of crossfading the screen.
- **Compact Order Toggle (`EviloOrderToggle`)**: `40dp` outlined pill built on `EviloButton` with a rotating chevron and `labelMedium` Oldest/Newest label, used by the detail chapter action row; the chapter picker pairs a flat search field with a 48dp icon-only sort control (`Oldest first`/`Newest first` content descriptions). Disabled controls dim their whole surface and narrow rows wrap rather than compress.

## 5. MD3 Expressive Sliders & Color Sliders (`AppearanceColorPicker.kt`, `ReaderProgressScrubber.kt`, `AnimeStreamPlayer.kt`)
- Thick rounded pill track (`16–20dp` tall, pill outer ends, `4dp` inner corners facing the thumb), separated from the handle by a `6dp` gap on each side.
- Vertical pill thumb (`4dp × 32–34dp` at rest, morphing to `2.5dp × 38dp` on press/drag over `220ms`).
- HSV color gradient tracks include a `1dp` `outlineVariant` stroke so light/dark endpoints remain legible.

## 6. Dialogs, Modal Bottom Sheets & Long-Press Tooltips
- **Dialogs (`EviloDialog`)**: Wasmline-style 460dp panel (640 wide / 780 large) with 28dp corners, `surface`, 1dp `outlineVariant` border and dialog shadow over a blurred 42%/58% scrim; 34dp tinted header icon tile (error-container for danger), 16sp title with close action, scrollable secondary `onSurfaceVariant` body, and a divided footer with right-aligned pill actions (outlined Cancel, primary or error-container danger confirm). Locks close/outside/back and actions while busy; mirrors H5 `.ev-dialog-card`.
- **Modal Bottom Sheets**: `28dp` top corners, `EviloSheetAppearance` (`94%` container, `24%` scrim, `18%` drag-handle highlight), bound to `400ms` `EviloMotion.SheetScheme`.
- **Long-Press Tooltips (`EviloEllipsisText`, `EviloFullTextTooltip`)**: Translucent `EviloGlassSurface` anchored above ellipsized text; pointer release dismisses with retained `180ms` fade + `0.96` scale.

## 7. Search Field, History Capsules & Settings Groups
- Flat 14dp-rounded control-surface search bar (`surface` in light, `surfaceContainerLow` in dark, `outlineVariant` border turning `primary` on focus, no elevation, `48dp` minimum height) + borderless colorful `CircleShape` history capsules with separate pick and close targets.
- `EviloSettingsGroup`: `24dp` rounded `Surface`, `1dp` `outlineVariant`, `primary` heading, leading rounded outline icon, single-line ellipsized description, trailing `Switch` or chevron. Standalone `EviloSettingSwitch` rows may add an optional single-line ellipsized description under the title, matching H5 `.ev-row-sub`.
- **Settings Error Banner (`SettingsErrorBanner`)**: Appearance, Motion and Font settings render load/save failures and redacted font download diagnostics in a full-width `errorContainer` card (`16dp` corners, `EviloSpacing.Large` padding) with `bodySmall` `onErrorContainer` message and a compact zero-horizontal-padding Retry `TextButton`; `expandVertically + fadeIn` / `shrinkVertically + fadeOut` retain the last message through exit and lock Retry while the page is inactive or saving/refreshing. Per-font row errors use a matching `errorContainer` surface without duplicating the row's Retry action.

## 8. Work Cards, Downloads, Reading Stats & Media Readers
- **Cover Grid vs. Coverless Dynamic-Tag Rows (`MediaCatalogCard.kt`)**: `4:5` portrait covers (`16:9` video, `18dp` radius) with transparent caption below; coverless rows use `24dp` cards with `FlowRow` metadata/tag pills. Mode switches crossfade smoothly without snapping.
- **Downloads (`DownloadsScreen.kt`)**: Centered responsive `LazyColumn`, `AnimatedContent` between empty state and active list, `EviloSectionHeader` blocks with count pills, storage subtitles and compact actions that stack under the title on narrow or large-text layouts, responsive work cards (stacked below 480dp or at large text) whose wide info block and stacked header each remain a labeled `Role.Button` open-offline target while Read/Delete keep independent actions with no clickable ancestor, `animateFloatAsState` task progress bars, `EviloChangingText` page counters, and `Modifier.animateItem()`.
- **Reading Stats (`ReadingStatsScreen.kt`)**: Centered responsive layout, single-weight KPI cards (`EviloAnimatedText`, no `FontWeight` overrides), a full-width `EviloSingleChoice` 7/14/30-day range selector with tabular numerals under the aligned title/detail block, and `animateDpAsState` activity bars.
- **Readers & Anime Player**: Media-type-specific chrome (`16:9` edge-to-edge video stage + Episodes/Comments smooth tab switch; typography-first novel bar; thumbnail-strip manga scrubber). Both novel and manga reader controls expose the 48dp `PageJump` action, opening the shared numeric `EviloDialog` with live validation and immediate inline errors; compact novel controls wrap navigation and action icons into two rows, while manga keeps the page label plus jump action clear of the scrubber. The anime scrubber exposes progress range, content description and `SetProgress` semantics while duration is known, and disables unknown-duration progress without a seek action.

## 9. Empty/Retry States & Floating Toast
- Centered borderless `EviloEmptyState` / `EviloRetryState` (`<= 480dp`), and single `5s` floating `EviloToast` (`<= 480dp`) with bottom capsule clearance.
