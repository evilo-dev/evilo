# Plugin experience changes — 2026-11-23

Implementation record for the requested source management, plugin information,
motion, system-bar, and font updates. This is not a test or device-validation
record. No new build, test, APK install, device command, image inspection, or
publication is authorized by this implementation record.

## Source installation and identity

`PluginCatalogRepository.releaseBlock()` previously rejected any installed
same-ID plugin whose publisher data namespace differed, even in another source.
Historical generated public catalogues and the current ten-plugin catalogue
contain the same `com.example.plugin001` ID with different publisher fingerprints.
This is consistent with the reported refusal; the installed device records were
not inspected for this change.

Install/update policy now belongs to the source-qualified installation key:

- Different sources may independently install the same ID, including different
  publishers, after separate exact-version publisher approval.
- A publisher change inside one installed source still requires uninstall and
  explicit reapproval. It reports `PUBLISHER_CHANGED`, not a generic metadata error.
- Manifest signature, pinned bytes, signed descriptor, same-version replacement,
  and source-specific minimum version checks remain enforced.
- Plugin KV is shared only by the same publisher and ID. Cleanup checks the last
  owner of that namespace, not the last installation with the same global ID.
- Identical subscription URLs are rejected, including normalized host/default-port
  spelling. Different entry URLs remain distinct. Equal source names display an
  address so users can distinguish them.
- Display merging is still optional and does not authorize installation/data
  sharing. The installed default is explicit or the oldest recorded choice.

## Presentation

- Only Chinese UI shows the overseas badge; domestic/other-language region badges
  are absent. Installed status uses a labeled green badge.
- Browse now uses one Installed plugins heading and a flat adaptive plugin list
  with source captions and a source filter. It supersedes the initial collapsible
  source-header design; source management retains rounded initial avatars.
- Plugin details have identity/description/installation cards, selectable metadata,
  compact types/languages, and explicit copy-management/default-source actions.
- Source-code links, archive/revision/hash metadata, the repeated selected-version
  block, and the safety essay are not ordinary plugin-detail/install-dialog content.
  Approval retains publisher fingerprint/version consent and required HTTP warnings.
- Source settings are not linked from plugin details; the redundant All Plugins
  shortcut is removed from source settings.
- Browse/uninstall are fixed bottom actions. Source checks use a local expressive
  indicator with at least 600ms presentation, including very fast clicked requests;
  no checking-text flash or app-bar progress line. Actual request results are not
  delayed and failures remain visible. Source-check request IDs survive completion
  so conflated fast results still trigger the indicator; empty catalogues show only
  the indicator, not a checking-text card.
- Home/reader app bars use a 3dp elevation.

## Motion and Android

`EviloAnimatedIcon` / `EviloAnimatedText` encapsulate
bounded fade/scale/slide replacement over 320ms. Pages, shared bounds, and directional
Browse/More transitions use 460ms; sheet open/close/scrim use a scoped 400ms scheme.
Predictive commit/cancel settling uses 320ms and retains capture/cancellation ownership.
Sheet selection still waits for actual hide completion before changing the FAB.

Android uses transparent bars and disables extra contrast scrims on supported
versions. API 24–25 retains a dark navigation surface when dark navigation icons
are unavailable. Existing `adjustResize` and common IME insets remain; edge-to-edge
system bars and keyboard avoidance are separate concerns. OEM sheet/system-bar
appearance has not been observed for this change.

## Downloaded fonts — historical 2026-11-23 baseline

The bullets in this section record the earlier implementation. Current signed font
catalogue/lock handling, 32 MiB limit, four assets, redirect-query repair and authorized
HTTP observations are recorded in [the 2026-11-24 implementation record](plan-implementation-2026-11-24.md#authorized-gitee-font-observations).

- SYSTEM DEFAULT is the initial selection and uses `FontFamily.Default`; startup
  does not preload or download the historical bundled face.
- Appearance -> Fonts opens a dedicated page with MD3 cards, descriptions,
  attribution, previews, download progress/cancel, and separate Apply actions for ChillRoundM,
  ChillRoundF, and LXGW WenKai Lite Medium from the supplied Gitee v1.0.0 release.
- `FontSettingsStore` owns one download at a time and does not apply it automatically.
  Protobuf fields 7/8 retain the selected ID and downloaded-file digests without
  renumbering existing settings. Restore verifies files, size, digest, font header,
  and real platform decoding; damaged/missing files fall back to SYSTEM DEFAULT
  with an error rather than silently downloading replacements.
- Downloads allow at most three redirects through approved HTTPS release/attachment
  paths on Gitee and its attachment CDN, with no forwarded credentials. The byte
  limit is 16 MiB and the whole operation has a 120-second deadline. Existing plugin,
  catalogue, and image redirect rejection remains unchanged.
- Android decodes a native Typeface from a temporary file. JVM/iOS/JS/Wasm JS decode
  outlines through Skia. The decoded cache and Skia aliases include the byte digest;
  superseded faces remain owned until environment disposal.
- Native files publish via a temporary file and atomic move; browser files use OPFS.
  File publication precedes digest persistence. Browser CORS, storage quotas, and
  eviction still apply. The supplied release does not publish checksums/license text;
  a recorded digest detects later local changes, not publisher identity.

## Follow-up interaction, appearance, and reader changes

- Available versions are full-width rounded selection cards with selected outlines,
  dates, and status badges. The heading's refresh icon is removed; Check updates is
  a text-only outlined action. Fixed bottom uninstall remains.
- Android target IME visibility hides/restores app bars and compact navigation via
  the shared bar transition. One home `imePadding` owns keyboard avoidance; common
  helpers keep Android-only IME visibility/nested-scroll APIs out of portable code.
- The selector awaits real sheet hide, then starts replacement without waiting on
  window focus or a DataStore write. `pendingKind` uses prepared per-kind Browse
  projections immediately; a failed preference commit restores persisted selection.
- Catalogue preparations run on Default. Status-only emissions reuse entry maps
  and Browse projections; obsolete preparations are discarded. UI no longer copies
  entire catalogue state and recomputes projections during type transitions. These
  are source-level changes, not a measured frame-time improvement.
- Back during forward enter waits for the mounted transition to settle, including
  parent browser Close. Cancellation preserves entry and repeated requests do not
  duplicate navigation. Root Back shows a localized prompt before a second Back
  within two seconds exits. Android preserves OS second-Back exit animation;
  Desktop closes its window; web/iOS show host-window guidance. Native timeout
  rearming follows UI coroutine scheduling, not a background-thread deadline.
- Appearance persists System/Light/Dark mode, five portable presets, optional
  Android 12+ dynamic colors, and custom primary/secondary/tertiary RGB accents.
  Unsupported dynamic color falls back to teal. Custom/preset accents adjust
  contrast against retained neutral surfaces. Platform bars use resolved dark mode.
- Font sizes use decimal MB for files at least 1,000,000 bytes, binary KiB below
  that. Download/cache/apply rules remain unchanged on the dedicated font page.
- Reader supports lazy continuous/paged vertical/horizontal reading, explicit RTL,
  page/width image fit, background, page indicator, keyboard/page/chapter controls,
  and a grouped settings sheet. Text size/line height/margins persist in field 12;
  appearance occupies fields 9–11. No existing Protobuf field is renumbered.
- Long text is prepared as bounded blocks off the UI dispatcher. Only composed
  pages create approved image requests, with bounded decode sizes and the existing
  cache. No whole-chapter original-resolution decode or app-owned prefetch loop
  was added. Streams retain external-player actions; no persistent reading progress,
  library history, offline download system, or built-in video player is claimed.
  Paged text uses scrollable chunks, not print-style pagination. Double-page spread,
  image zoom, Android orientation/volume/brightness controls are not implemented.
- Interaction and settings structure stayed within this repository. No reference
  project was edited and no image was inspected or sent.

## App-bar and theme follow-up

- App-bar status insets previously belonged to an unpainted parent Box, while the
  toolbar Surface/shadow began below it. Home now paints one Surface around both
  status padding and controls. Browser/reader pages own their top inset instead of
  inheriting a parent spacer, so their background also extends behind status icons.
  Android transparency, older-device fallback, and single IME avoidance remain.
- A segmented mode selector and horizontally scrolling theme-preview cards carry
  selected outlines/checks.
  Manual hexadecimal fields are removed. Custom accent swatches open an inline
  hue/saturation/brightness editor with live preview, Apply, and Cancel.
- Explicit theme mutations use an expanding circular mask from the triggering
  control, covering the farthest corner over 560ms. The old appearance is one local
  in-memory frame; the new theme has one live composition with the existing owners.
  No screenshot file, image inspection/export, duplicate plugin session, or external
  frame storage is used. Reduced motion skips capture/animation; large windows above
  eight million pixels and unavailable capture apply directly. Failed saves and
  cancellation release presentation state. Mutation revision is transient, not a
  new persisted Protobuf field. Automatic system-theme changes still apply directly.
- New regression sources cover reveal geometry, mutation completion revisions,
  and HSV/RGB conversion. They are not executed for this change.

## Search, theme pager, versions, and navigation follow-up

- Theme previews use a centered snapping pager with lower neighboring cards,
  indicators, and previous/next actions. The corner action opens a root overlay
  containing every preset in a scrollable two-column grid. The rounded Back
  control uses a translucent surface without background blur. The overlay owns
  keyboard focus and restores focus when it closes.
- Search fields have distinct surfaces, outlines, shadows, and app-bar spacing.
  Browse history is outside the search/filter row. Connected works submit the
  selected history term explicitly instead of invoking a callback with stale query
  state. History expansion uses the common non-overshooting animation; normal store
  shutdown drains accepted persistence operations.
- Appearance retains slide, fade, and default slide-and-fade preferences. Both
  ordinary navigation and non-shared predictive Back use that choice. A completed
  predictive return reuses its mounted destination rather than snapping an active
  subsequent transition; shared-cover seeking keeps its own bounds transition.
- Settings search covers the declared index, including font cards. History terms
  share bounds with the results summary, and result rows share bounds with indexed
  destination markers. Navigation publishes the page and search target together;
  lazy groups are positioned before bringing a precise item into view.
- Version rows are independent full-width neutral cards, with an outline and text
  for selection. Installed badges have no checkmark; badge height and text centering
  use one typography-based rule. Bottom actions are equal-width/equal-height rows
  or full-width columns. Pull-to-refresh checks the current enabled source; the
  store rejects duplicate refreshes before repository state is published.
- Chapter errors show the saved failure detail. Retry reuses successfully loaded
  work details and requests chapters again. No provider-specific interface change
  was made: no plugin ID, work ID, device error, or HTTP response was supplied or
  requested during this follow-up. The reported persistent API failure remains
  unconfirmed without that evidence.
- No app run, screenshot, interface request, build, test, or validation command was
  performed for this follow-up. Pager visuals, shared bounds, navigation timing,
  and provider responses are not runtime-verified.

## Catalogue controls and tab-style motion follow-up

- Ordinary page navigation now shares the Browse/More tab movement: equal 20dp
  entering/exiting offsets and the same non-overshooting 460ms slide/crossfade.
  Back reverses direction. Predictive Back seeks that timeline without a second
  scale/rounded-window transform; shared-cover bounds remain enabled.
- Theme cards distinguish applied presets with opacity, and the viewport fades
  at both horizontal edges. Capsule indicators read continuous pager position,
  including during a drag; circular arrows have a thicker stroke and less spacing
  separates the indicator from the pager.
- Android Browse no longer attaches `imeNestedScroll()` to the plugin list. That
  connection could reveal a keyboard during a scroll without focusing the search
  field. Search controls now target the actual TextField through a separate modifier.
- Media-type selection publishes sheet dismissal, the pending displayed kind, and
  its cached Browse projection together before saving preferences. FAB icon/label
  observe that kind directly. Source-catalogue display also uses the pending kind;
  type-only updates do not recompute all four cached Browse projections. Background
  release-block preparation remains intact, and open/approval stays disabled until
  persisted kind and prepared entries agree. Failure restores the persisted choice.
  No fixed wait was added or claimed to remove a measured device delay.
- App bars, including painted status padding and reader chrome, use the same
  `surfaceContainer` role as bottom navigation. Theme and dark-mode resolution remain
  unchanged; this does not change platform permission or inset ownership.
- Connected catalogues omit the loaded-work count and open their search editor from
  the app-bar icon or floating Search action. The TextField receives focus; closing
  the editor releases focus and hides the keyboard. Query/history, local filters,
  grid position, and the top/previous-position double-tap target use saveable state.
- The translucent floating card shows the last loaded source page, local filters,
  and Search. It hides while scrolling toward later results and returns on reverse
  scrolling or at the top. Double-tapping the page label toggles top/retained item
  position; long press explains the action. There is no invented total source-page
  count. Author/keyword filtering and title ordering apply only to loaded data.
- The shared works-card/floating-control treatment uses a theme-colored translucent
  surface and a soft highlight, not captured background blur or platform liquid glass.
  Vertical masks fade list edges without painting an unrelated opaque strip. Titles
  reserve two centered lines and authors one line with ellipsis; long press opens
  selectable full text. Real source error/loading/retry/pagination footer remains.
- The CopyManga failure has a concrete legacy input: details metadata can contain
  `free_type` as an object, while provider release `1.0.0` parsed it using `LenientInt`.
  Its chapter discovery parses details before requesting chapter lists, so this
  field can raise `Expected a CopyManga primitive value.` before chapter HTTP starts.
  The separate provider repository already contains commit `a83c5a9`, preserving
  that field as `JsonElement`; its local catalogue still lists the older release.
  No provider package was built, replaced, signed, or published here. The installed
  device version and response were not inspected; other inputs may fail separately.
- No build, test, application run, screenshot, API request, or validation command
  was performed for this follow-up. Source-level timing changes are not a measured
  frame-time improvement.

## Reader and presentation corrections — 2026-11-24

- Reader progress dragging composes one thumb-anchored preview at a time. The
  selected image uses the approved session loader with a 384x576 decode cap and
  disabled thumbnail caching; text/streams show placeholders. Release navigates,
  cancellation clears the target. Reader settings use compact MD3 mode/fit controls,
  direction menu, background choices, and unit-labeled text sliders.
- Catalogue titles now reserve a two-line slot while centering actual one-line
  text vertically; authors reserve one line. The translucent surface paints its
  rounded full outline rather than a rectangular highlight child. Catalogue covers
  are shorter 4:5 portraits or 16:9 video frames; compact list covers are bounded.
- The catalogue toolbar owns one settings gear, not duplicate Search/Close actions.
  The floating controls appear only after nonempty works and a positive source page
  have loaded. Empty/error results retain a Search action outside the absent floater.
  Filter controls use grouped sort chips, fields, and fixed header/footer actions.
  Request failures show their saved detail in a labeled error surface beside Retry.
- Typed catalogue display preferences append Protobuf fields 16/17, retaining
  existing fields (including independently added font-lock field 18). Defaults are
  two-column grid and no cover lookahead. The sheet offers two/three columns, list,
  and bounded off/two/four cover lookahead. Global settings apply to installations
  without an override; switching off global creates a source-qualified override.
  Preloading requests only subsequent loaded covers, sequentially, through approved
  session requests; it never fetches work details or remote catalogue pages.
- Ten portable palette enums are appended without renumbering existing entries.
  Teal remains default; Black/White/Monochrome use achromatic surfaces and other
  presets have subtle neutral tints. Dynamic color is visible only on Android 12+. Centre-page opacity,
  layering, and animated settled-page outline are independent of the applied check.
- Ordinary and predictive navigation both use the home-tab 20dp slide/crossfade.
  The old fade-only shared-cover branch and persisted-style UI selection are removed.
  Gesture progress never dispatches Back; cancelled collector jobs restore the
  mounted page in a bounded non-cancellable section. Commit/cancel duration uses
  460ms. Existing device reports remain unmeasured here.
- Settings entrances use short single-line subtitles without terminal punctuation;
  About stays in More rather than duplicating the settings root. The redundant More
  security essay entrance is removed; privacy/security retains concise guidance.
  Publisher approval, signature/digest verification, and network policy are unchanged.
- AboutLibraries 15.0.4 core and Gradle export are configured from local reference
  source evidence. Exported definitions merge into shared Compose resources; About
  opens a local MD3 dependency/license list, not a handwritten list or runtime fetch.
  Dependency publication/variant resolution and generated resource output are not
  verified because no build or external dependency request was run.
- No build, test, validator, app, screenshot, device command, API request, or
  publication was run for these corrections. Regression sources are not executed.

## Reported catalogue frame and alignment corrections — 2026-11-24

- The supplied device image shows a dark inner band around catalogue metadata and
  a bright strip across the floating controls. The prior glass helper painted its
  fill outside a transparent shadow-bearing Surface. It now uses one tinted,
  zero-shadow Surface with the highlight inside its rounded clip, avoiding shadow
  ink beneath transparent content. No background capture or blur was introduced.
- Catalogue metadata slots use minimum line-height space instead of hard heights,
  retaining centered one-line titles while allowing taller font glyphs to grow.
  Additional vertical padding separates authors from the card's lower edge.
- Theme capsules now use the row's existing vertical centre, removing their
  explicit top alignment and padding that offset them above the arrow centres.
  This changes alignment only; pager snapping, applied checks, and focus outlines
  retain their independent behavior.
- Return handling no longer applies easing twice to predictive completion or
  changes endpoints when canceling a preview. App-bar/instant Back mount the same
  return segment; browser-to-home Back and Close belong only to the home transition,
  while Reader/Details own their nested return. The parent platform handler is
  disabled on browser routes, stale session/controller/installation callbacks are
  rejected, and concurrent waiters are reserved once per route. Ordinary animation
  resolves the adopted destination at execution rather than replaying a stale holder.
- The local fonts repository now defines schema-v2 manifest plus generated
  size/hash/weight lock and detached signatures. Font refresh verifies the pinned
  repository Ed25519 key/domain over the exact document bytes, validates the pair,
  and saves all four documents in one transaction before publishing an
  environment-owned catalog. Failure/CORS retains the prior list with retry.
- Downloaded font revisions are keyed by digest; downloading replacement bytes
  does not switch an active same-ID family. Explicit Apply persists/activates the
  selected metadata, and App theme family/weight observe that selected revision.
  Removed downloaded fonts remain usable; locale/mirror-only changes do not
  advertise a binary update. The font-only 32 MiB bound accommodates the updated
  repository's larger files; image/plugin limits remain unchanged.
- A new unexecuted JVM metadata scene source covers the reserved title slot and
  an author whose font metrics exceed its nominal line height. It is not rendering
  evidence for this revision.
- No application run, new screenshot, build, test, validator, or interface request
  was performed for these source changes; the screenshot is user-supplied evidence.

## Search, fixed returns, and viewport append — 2026-11-24

- The latest request replaces gesture-driven page previews with one ordinary
  return transition. Platform flows are consumed without changing page targets;
  only normal completion dispatches Back. App-bar/system/Escape share the
  20dp/460ms slide-and-fade. Canceled gestures retain the route and its enter.
- Theme outline width/color and title color use the continuous center-distance
  fraction. Arrow ripple clips to the painted 32dp circle while preserving the
  minimum hit area. The corner fullscreen action fades as the nearest card
  changes. The root theme grid mounts hidden before its shared slide/fade entrance.
- Catalogue append watches the last two visible rows and uses the existing
  source-page controller. Busy/error/end/inactive/search states suppress requests;
  local author/keyword filtering suppresses automatic append to avoid draining
  unrelated source results. The existing manual append/Retry actions remain.
  A page adding no new qualified IDs stops automatic append. Works cards now use
  a lighter translucent neutral fill and a low-opacity diagonal accent highlight,
  not the app-bar gray container.
- Search fill now uses neutral surface roles and a restrained outline. History
  uses compact badge-like labels with independent minimum touch targets and
  long-press/accessibility deletion. A drawing-only measured text transfer reaches
  the editable field before the selected term is submitted; typing/replacement,
  changed measurements, and inactive/disposed owners cancel stale submissions.
  Local TextFieldValue preserves cursor/IME composition during owner acknowledgement;
  renewed focus and external/history replacement place selection at the end.
- Reader theme now covers chrome, settings sheet, and safe navigation area. A
  root-owned registration of the existing route flows resolves system-bar mode
  for the current installation/session/kind only. The home browser spacer/width
  cap no longer exposes application-colored edges. Reader controls hide on IME;
  home retains one IME-padding owner, with no duplicate keyboard gap.
- Added unexecuted source coverage for append thresholds, repeated in-flight
  append, stale append on Details, explicit Retry after append failure, and
  overlay entrance state. No rendered/device observations were made.

## Validation

New/updated regression sources cover independent publisher installation, data
namespace cleanup, source URL collisions, source-copy choices, region visibility,
initials, minimum source-check presentation and retained request identities, motion
durations, font download/application/restore/cancellation, persistent font files,
native decoding rejection, redirect limits, font preference compatibility, pending
kind failure rollback, projection reuse, Fonts return navigation, appearance
persistence/contrast/fallback, queued/canceled Back, root exit timing, and reader
settings/text/order/direction/error handling. They have **not been run** for this change. Prior validation results apply to the prior revision,
not these new changes.
