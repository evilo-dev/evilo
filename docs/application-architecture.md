# Application architecture

## Module ownership

The application has two shared modules plus one external SDK artifact. Features
are packages, not additional Gradle projects:

| Module | Responsibilities | Project dependency |
| --- | --- | --- |
| `evilo-app` | Compose pages, MD3 theme/font, Coil, resources, app composition, platform storage bindings | `evilo-core` |
| `evilo-core` | MVI stores, catalogs, HTTP policy/transport, persistence contracts, signed loading, media sessions | `evilo-library` artifact |

The `evilo-library` artifact (portable media models, JSON envelopes, synchronous
Wasmline services, legacy manga adapter) is built and versioned in the separate
[`evilo-library`](https://github.com/evilo-dev/evilo-library) repository and
resolved from Maven Central. It targets WASI in addition to the platforms below.

`evilo-android`, `evilo-desktop`, `evilo-web`, and the Xcode-only `evilo-ios` are
launchers. Shared modules retain Android, JVM, iOS ARM64/simulator ARM64, JS, and Wasm JS. Host storage, HTTP clients, and
Compose must not enter guest modules. Real providers belong in independent
`evilo-plugin-<provider>` repositories.

Dependency versions, including the Room3 alpha and Koin beta versions, are
specified in [the version catalog](../gradle/libs.versions.toml).

## Entry point and dependency lifetime

Every launcher uses `crow.evilo.app.App()`:

```kotlin
import androidx.compose.runtime.Composable
import crow.evilo.app.App

@Composable
fun ApplicationContent() {
    App()
}
```

`App.kt` creates platform storage through `rememberAppStorageFactory()`, then
calls the internal `AppEnvironment.create()`. `AppEnvironment.kt` owns one
isolated `koinApplication`; `KoinIsolatedContext` exposes it to Compose. Do not
call global `startKoin()` from platform launchers or pages.

`eviloCoreModule()` supplies the host descriptor, app-controlled trusted keys,
typed DataStore, catalog/library/signed-manifest DAOs, one Ktor client/transport,
preferences repository, catalog repository, session factory, connection controller,
home store, and appearance and reader stores. `ReaderExperienceStore` records
viewport positions and reading events in the library DAO. `MediaLibraryUpdates`
checks chapters independently of the active connection. The stores have no Compose
UI dependencies.
`eviloUiModule()` supplies one `EviloImages` instance and Coil loader, the platform
`FontFiles`, `AppFontLoader`, and `FontSettingsStore`. The font store restores saved
files before the environment is published; SYSTEM DEFAULT needs no font download.
`MediaBrowserController` is a Koin factory parameterized by the verified session,
requested media kind, and source-qualified installation key, not an application singleton.

Initialization loads Room records, retries pending plugin-data deletions, reads
preferences, and restores only stored subscriptions, cached catalogs, and
installations. Fresh storage has zero sources and plugins; startup never adds a
default source or catalog. Non-preview startup then dispatches
`PluginHomeIntent.RefreshInstalled`, which checks enabled sources needed by stored
installations and makes no requests when there are no installations. Explicit
source refresh remains available through `PluginHomeIntent.Refresh`. Compose previews use explicit memory
stores; production startup never silently switches to them after an error.
Startup failures show their message and a retry action. `AppStartupSurface` stays
mounted while storage/environment and any saved downloaded font are restored, then fades out
without a fixed delay. Android's native Core SplashScreen and iOS's launch storyboard
precede this common surface; desktop uses the common surface in its existing
window, and web uses matching HTML until Compose is ready. Pending Android LAN
permission uses `AppStartup()` without opening storage or starting requests.

One supervisor scope belongs to the environment. `AppEnvironment.close()` closes
home, cancels and joins work checks, closes app-owned settings stores, and drains
queued reading writes before closing storage. It also releases font faces, active
and detached plugin sessions, Coil, HTTP, the app scope, and Koin. `closeResources()` preserves later failures as
suppressed exceptions rather than skipping the remaining resources. A startup
retry waits for the previous environment to finish closing before opening the
same DataStore files.

## MVI conventions and usage

MVI means pages observe state and send typed intents; stores perform operations
and publish new state. The common `MviStore<State, Intent>` exposes
`StateFlow<State>`, `dispatch(intent)`, and suspending `close()`.

For example, the existing home entry resolves its store from Koin:

```kotlin
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeStore
import org.koin.compose.koinInject

@Composable
fun CatalogRefreshAction() {
    val store = koinInject<PluginHomeStore>()
    val state by store.state.collectAsState()
    Button(
        enabled = !state.catalog.refreshing,
        onClick = { store.dispatch(PluginHomeIntent.Refresh) },
    ) {
        Text("Refresh (${state.catalog.subscriptions.count { it.enabled }} sources)")
    }
}
```

Production labels use Compose string resources. Pages must not create
repositories, clients, databases, or private coroutine scopes for these actions.
Local unsubmitted form text and version selection may remain Compose state.

- `PluginHomeStore` owns the primary `HomeDestination`, the `HomePage` return stack,
  per-kind Browse queries and source filters, display projections/counts, mutation
  status, and one `HomeOverlay`. `MediaKind.homeNavigation` declares the ordered
  root destinations, the default, and whether Favorites offers chapter bookmarks.
  Selecting a kind retains the current destination by ID if present; otherwise
  the new kind's default applies. `pendingKind` closes the popup and displays
  cached Browse rows or the new kind's local library query while DataStore saves.
  A failed write restores the previously committed kind. Switching kinds does not
  start a chapter check or open a plugin. The bar links directly to Browse,
  History, Work Updates, and Favorites, and the root body saves list state by kind
  and destination. More opens Settings and Plugin Management on the page return stack.
  The two capsule menus and approval/source-removal/uninstall confirmations are
  overlays; Back dismisses an overlay before changing the page. Catalog checks have
  a separate operation scope, so local search and navigation remain usable during
  refresh. Returning from Add Source or source selection cancels obsolete work that
  would navigate, not unrelated preference commits. Catalogue entries and per-kind
  Browse projections are prepared on Default; status-only emissions reuse them.
  Source-qualified action keys and verification policies remain unchanged.
- `AppPluginController` owns installing/opening/closing signed media sessions and
  reports precheck, package verification, negotiation, and installation-recording
  phases. Approval rechecks the exact reviewed release against the current catalog.
  Install-only records then closes the verification session; install-and-browse
  retains it. Explicit source persistence is part of the cancellable open operation,
  with installation/kind/blocking checks before an active session is published.
- `MediaBrowserController` receives `MediaBrowserIntent` for search, pagination,
  details, chapters, retry, and back. After a successful first page, `FilterOptionCache`
  warms dynamic fields on that surface in declaration order. Each controller owns
  up to 64 results for five minutes, keyed by surface, field and resolved draft
  dependencies (including selections). Blank queries share in-flight work even when
  the sheet closes. Typed option searches and failures never enter the cache.
  `FilterOptionSearch.kt` compares simplified keys for short category labels (including
  localized alternatives) without changing provider IDs or displayed text. When a
  lookup is needed the plugin receives the original option query first. Only a miss
  with no newly matching IDs and no invalidations can trigger one alternate-script
  lookup. Both results use the same SDK validation. This is not translation of work
  searches or reading content. `scripts/generate-filter-chinese.py` generates sorted
  single-character BMP maps from OpenCC 1.4.2; clients do not load native OpenCC or
  use an online service. See `files/OpenCC-LICENSE.txt` in the app resources.
  Page changes cancel pending lookups, account changes evict results, and manual refresh
  invalidates the current surface. The route closes the controller, including pending
  lookups, the session and the image scope on disposal. `MediaBrowserState.backDestination()`
  supplies the same previous-page snapshot to both preview and committed Back.
  The home shell owns a single ordinary AppBar outside `EviloPageTransition`.
  Catalog, search, and compact work details publish their title/actions by route
  key through `MediaBrowserBarHost`; immersive pages keep their own controls.
  `EviloPredictiveBackHandler` can seek the ordinary body transition toward a
  read-only previous-page snapshot. It neither dispatches intents nor transfers
  input or AppBar ownership while swiping. A cancelled gesture restores the
  current body; successful completion dispatches Back once if its route still
  matches and adopts the already-mounted preview. Destinations that must resolve
  a saved work session have no preview. Identity-hashed holders keep catalogue
  contents out of animation map hashing; same-route updates do not restart motion. Back during a
  mounted forward enter waits for idle before returning; canceled/stale requests
  cannot discard that entry. App-bar/Escape and parent browser close use the queued
  action, while predictive handlers receive raw navigation dispatch. Catalog Back
  delegates to home. The first root Back shows an exit toast; an armed second
  native Android Back uses OS exit. Desktop supplies window exit; unsupported hosts
  show close-window guidance instead of claiming exit.
- `AppearanceSettingsStore` and `ReaderSettingsStore` are app-owned preferences,
  separate from source/session/plugin data. Protobuf fields 9–11 hold appearance;
  field 12 holds normalized reader settings, without renumbering fields 1–8.
  `ReaderScreen` uses lazy lists or pagers with explicit direction and bounded
  image decode requests. Text-block preparation runs on Default; individual text
  blocks cap Compose layout work. Only composed pages request images. Settings
  persist, but reading progress/history/downloads are not implemented by this store.
  `EviloThemeRevealHost` captures one in-memory root frame before an explicit theme
  mutation, awaits its transient completion revision and first committed draw,
  then reveals colors through a circular mask. It never mounts a second app/session
  tree or exports a frame. Reduced motion, unavailable/oversized capture, failure,
  resize, and disposal release or bypass the mask. The ordinary AppBar paints
  the status area before insetting its controls. Immersive details, cover preview
  and reading handle their own insets.
- `LatestOperation` cancels obsolete jobs and waits for their operation mutex
  before replacements execute. Generation checks prevent old failure/finalization
  callbacks from changing the new operation's state. Explicit `cancel()` preserves
  cleanup ordering while suppressing obsolete return/error callbacks.

Call `dispatch()` on the application's UI dispatcher. Controllers inherit that
dispatcher; their lifecycle fields are not a general concurrent API. Network,
Wasmline operations, and decoding move to their owning background implementations,
not by moving entire store actions off the UI dispatcher. Preserve cancellation
and close acquired sessions if negotiation or installation fails.

For new features, add a state/intent/store package in `evilo-core`, register it
in `eviloCoreModule()`, and add its Compose route in `evilo-app`. Reuse
`EviloTheme`, layout constants, components, and `EviloAsyncImage`; do not add a
feature module or duplicate platform pages. The component rules are in
[design-system.md](design-system.md).

## Installed Browse and source management

`BrowseProjection.kt` computes display-only rows from source-qualified installation
records. It checks installed-release kinds, enabled sources, conservative installed
NSFW classifications, the explicit source filter, and duplicate preferences before
matching the localized displayed name/source/tags. Search does not choose another
source. All-sources merging uses a saved installation key or the chronological
oldest installation with subscription order as a tie-breaker. An unavailable
default produces a source-selection row rather than automatic fallback.

Every open/update/uninstall still uses `sourceId:pluginId`; raw installation
management never merges records or limits them to the selected media kind.
Source catalogs retain All/Installed filtering and show uninstalled releases.
`refresh(sourceId)` records independent source results and keeps failed-source
caches without relabeling other successful checks. `lastSuccessAt` is session
state, separate from the publisher's catalog date; no Room column was added.

Compose's saveable state holders retain owning-page list/grid positions and local
input. Media details/back keep catalog results in `MediaBrowserController` rather
than executing another search. `HomePage.PluginBrowser` mounts `MediaBrowserRoute`
immediately, even before a verified session exists. The route displays the approved
plugin name/version and disabled search. `PluginLoadObserver` reports the current
phase separately from the artifact transfer. The package network client forwards
only artifact byte counts from the bounded transport; manifest and cache reads do
not simulate package progress. `PluginTransferSampler` measures byte deltas against
a monotonic clock before switching to the controller's dispatcher. The active
operation alone can update `PluginConnectionState.transfer`; phase changes and
cancellation clear it. The same progress view appears in installation, pending
browse and plugin updates. Detailed timings remain diagnostic-only.
A nullable session gates controller/image-scope creation; it never permits content
execution before signed loading and installation acceptance. Session arrival changes
content without changing the home/media catalog route key or replacing the app bar.
State collection is keyed to the controller and image scope, so a new scope starts
from its own current connection value rather than briefly reusing the absent
session's disconnected value. Genuine scope closure still shows Reopen.
Loading failures remain on that page with a centered Reload action; connected
catalogs additionally support pull-to-refresh. Catalog operations choose exactly
one loading location (initial card placeholders, pagination footer, or pull-refresh top). An observed
content load remains presented for at least 400ms before showing success/failure;
this does not delay network operations or cancellation. Loading/error states
crossfade, and the home progress bar stays hidden on this route.
`SharedTransitionLayout` surrounds the media page transition; its page visibility
scope connects catalog/detail cover bounds. Sharing matches image scope, media ID,
and URL. Details-to-catalog predictive Back seeks that same transition with gesture
progress and settles/cancels its cover geometry without replaying the forward
animation. An immersive route can preview an ordinary body without publishing
that body's AppBar.
The image still loads through the approved Coil request path; cached covers avoid
another fade. First results and reader responses fade in once; keyed lazy-item
animations handle pagination and chapter arrival without replaying during scroll.
Media-route state belongs to its session; closing
the browser removes its saved page state so a newly opened empty-query catalog
cannot restore text/results from an old session. App Bar/system/Escape return handling closes the
current confirmation or nested reader page before leaving the works session.
Source removal, uninstall, media-kind changes, and newly hidden NSFW routes cannot
retain an active browser for an invalid installation.

## Saved works and manual chapter checks

`MediaLibraryWorkKey` combines the original source ID, the qualified `MediaId`
(plugin ID, kind, provider work ID), and the verified publisher key's SHA-256
fingerprint. Neither a release version nor a URL identifies a work. Room stores
bounded display text and, when available, a provider-declared public reopening
URL. It does not store authenticated cover/playback URLs, headers, or credentials.
Disabling or uninstalling the plugin leaves the work, favorites, bookmarks, and
positions intact; installing a same-ID plugin from a different publisher does not
restore access. A manga or novel chapter bookmark stores a stable chapter ID,
display title and time for a verified work. Bookmarking a chapter does not favorite
its work, count a read, or affect update checks. `clearHistory(kind)` removes only
that kind's history and rejects delayed reads at or before its cutoff. It does not
remove reading positions or bookmarks.

Room version 9 adds an optional plugin display name to work snapshots and a
separate artwork table. Only works in history, favorites or bookmarks may receive
a cover; a delayed fetch cannot recreate a removed row. The key includes the
source, publisher, kind, plugin and work ID. The disposable cache is capped at
512 images, 2 MiB each and 64 MiB total. Removing the last visible association or
replacing the library prunes it. Backups include the name but never cover bytes.
The app captures a validated original from the active details/reader session or
fills an absent cover during a manual chapter check. Lists do not start network
requests. They read artwork only for visible rows, preferring downloaded bytes;
Coil uses an offline-only model and the same pre-decode checks as live images.
An offline chapter batch retains its own session until the last job exits. Its
single active job may preview the cover before the first chapter commits. The
queue does not attach copies of the image to each task. Apple, Android, desktop
and both browser targets register the same non-destructive migration.

Saved opens validate the installation and publisher for the requested work kind.
They do not change Browse's media kind or its preferred installation. The browser
uses the stored public reference to obtain `DETAILS` and `CHAPTERS`, without
scanning the catalog. Resume reads the latest committed position after flushing
queued writes; an exact chapter launch takes its ID from the bookmark or update row.
If the requested chapter is absent, only a complete result can establish that it
is missing. Both actions return to their originating list when launched directly;
opening a chapter or resuming from details returns to details.

`MediaLibraryUpdates.refresh(kind)` snapshots favorites and their generations,
then checks only that kind. One check runs at a time. It opens a separate session
for each pinned installation group with scratch guest storage and no transferred
foreground credentials. It requests only details
and chapters. The first complete success records a baseline; subsequent complete
lists record previously unseen stable chapter IDs. Partial responses, provider
failures and access requirements leave the baseline intact. Publication checks the
pinned installation, its enabled source, and the favorite generation before the
Room transaction can write. Removing/re-adding a favorite starts a new baseline.
This is a manual check, separate from plugin version checks; it neither logs in
nor schedules notifications or automatic upgrades.

## HTTP and image requests

`BoundedHttpTransport` owns the application Ktor client. Native clients use
OkHttp on Android/JVM and Darwin on iOS; browser clients use the JS engine.
Catalog, package, plugin API, and image requests all pass through bounded
transport and their corresponding URL policies. Requests reject redirects and
implicit credentials. Signing is not network authorization.

`EviloImages` configures Coil with validating request models, a custom
fetcher, and `PluginImageDecoderFactory`. Plugin images call `MediaSourceSession.imageBytes()`; catalog icons call
the same Ktor transport. Pages do not pass arbitrary URL strings to an automatic
Coil network component. Service-loader components and disk/weak-reference caching
are disabled; the shared memory cache is limited to 32 MiB.

An interceptor approves the URL/session before cache access and again before
returning a result. Cache keys hash approved URL/headers and use separate catalog
and per-session prefixes. `SessionImages.close()` immediately invalidates the
session's image scope, cancels supervised in-flight requests, publishes disconnection,
and evicts its entries. Retry attempts bypass memory-cache reads without changing
the approved URL/header key; blank URLs have no request. JPEG/PNG/WebP headers and dimensions
are checked before Coil decodes: icons have 1 MiB/512/262,144-pixel limits; media
has 16 MiB/16,384/33,554,432-pixel limits. Remote SVG is unsupported.

Platform decoder failures after header validation become typed format errors;
cancellation and limits retain their types. `NetworkFailures.kt` and
`ImageFailure.kt` preserve actual HTTP statuses/limits and distinguish policy,
network, redirect, format, and session failures without exception-string matching.
`EviloAsyncImage` separates icon/cover/reader presentations. Its diagnostic dialog
omits exception messages and all request data except a redacted HTTP(S) origin;
copy uses only those safe fields. Cover headers still use an empty map. Any SDK
cover-header extension requires a real failure sample and a protocol decision.

`MediaCatalogCard` owns the selected cover menu, scoped to the live cell, item,
URL and `SessionImages`. Catalog and global search open the same app-window
`CoverPreviewContent` as details, without registering a nonexistent header endpoint.
The owner dismisses only its own preview on disposal. The menu and both preview
paths share `CoverExport`: fetching and decoding an approved original takes an
explicit tap, and an additional tap rechecks approval before handing bytes to the
platform. Dismissal, retry and disconnect invalidate that preparation. Outputs use
fixed names and a verified image extension, never provider strings. Only Android
exposes the wallpaper capability, when policy and the system cropper allow it.
Android 10 and newer save through scoped MediaStore; older versions use the
system Create Document picker without broad storage permissions. Shares and crop
requests use temporary read access to a FileProvider URI. A
successful handoff does not claim the user completed it. The bounded 32 MiB
cache prunes entries older than an hour on subsequent exports rather than deleting
an image while the receiving app still needs it.

## DataStore and synchronous plugin KV

`EviloPreferences` is a typed Protobuf model. `EviloPreferencesCodec` validates
schema version 1, nonnegative namespace revisions, and bounded preferred-installation
IDs/keys, and limits the serialized
file to 32 MiB. Malformed or unsupported data raises `CorruptionException`; there
is no automatic reset handler. `EviloPreferencesRepository` supplies selected
media kind, NSFW and duplicate-display preferences, default installation choices,
and plugin storage sessions. Existing Protobuf fields 1..4 are unchanged;
`mergeDuplicatePlugins` and `preferredInstallations` use fields 5 and 6 with
deterministic defaults. Failed preference writes leave the published value unchanged.

Wasmline services stay synchronous. Do not add `suspend`, overloads, generics, or
new bridge signatures to make DataStore calls from a guest. The existing host
service methods operate on staged memory:

1. `PluginStorageSession.transaction()` acquires the shared mutex for the
   host-selected publisher/plugin storage key and reads its durable values from
   DataStore. `PluginSessionFactory` supplies that key through
   `EviloPreferencesRepository.pluginSession(pluginId, storageKey)`.
2. The guest's `readValue`, `writeValue`, `removeValue`, and `listKeys` access only
   that staged namespace while the operation is active. The host applies consent
   and per-plugin key/value/count/total limits.
3. After the host operation succeeds, changed values commit through suspending
   `DataStore.updateData`. The update checks the initial namespace/revision to
   reject another app instance's conflicting write.
4. Operation failure or cancellation before commit discards staged changes. Once
   commit starts, it finishes under `NonCancellable` while retaining the mutex;
   cancellation cannot undo a completed durable write. Write failures propagate.

`writeValue(true)` acknowledges staged acceptance, not immediate disk durability.
Different versions/subscriptions of one verified publisher/plugin ID share data.
Official releases retain the legacy ID-only persistent key; third-party storage
uses `publisher:<public-key fingerprint>:<plugin ID>`. Guests still access only
`plugin.<plugin ID>` and cannot select the persistent key or read another
publisher's retained values. Erasing values keeps an empty persistent namespace
with an incremented revision, so stale operations cannot reuse an old
revision. Runtime disposal waits for operations but never reads DataStore or
permits guest KV callbacks. The protocol comments live in
`PluginProtocol.kt` in the [`evilo-library`](https://github.com/evilo-dev/evilo-library)
repository.

## Room3 catalog and work records

`EviloDatabase.kt` defines the version-4 Room3 database. `RoomPluginCatalogStore`
stores subscriptions, cached catalog JSON, installation metadata, mandatory
version floors, and pending plugin-data deletions. Version 2 added the signed
manifest cache; version 3 added saved works, and version 4 adds chapter bookmarks.
Android, iOS, JVM, JS, and Wasm JS register the explicit 1 → 2, 2 → 3, and 3 → 4
migrations. Version codes are indexed as decimal text because the current SQLite
Web driver transports numbers through JavaScript doubles; installation JSON is
checked against its indexed identity and version.

`PluginCatalogRepository.initialize()` retains user-added sources and installations.
It removes the known historical automatically subscribed `official`/`bundled`
ID-and-URL pairs and their cached catalogs/floors. A user-added source on the same
GitHub host is not removed. Historical installations, approved manifests, timestamps,
and plugin KV remain; orphaned installations require a source to be added again
or explicit removal from installation management. Custom historical `official`
records still migrate their source ID/cache key without losing data. No subscription
or catalog is seeded. This is not a migration from the removed JSON/localStorage
storage implementations.

`PluginCatalogRepository` validates catalog/release metadata before mutations.
Room writes complete before new repository state is published. Once a mutation's
commit begins, cancellation cannot interrupt the commit/publication pair and
leave the live state behind durable records. An identical installed release
retains its original record and timestamp.

Before disabling/removing/uninstalling or replacing the release of an implicit
duplicate default, the repository
pins that installation key in DataStore so display cannot silently move to another
source. A replacement's new installation timestamp cannot change that default.
Removed-source preference tombstones remain while another installed copy
exists, requiring explicit selection; preferences are pruned only when no copy of
that signed ID remains. This does not alter Room installation keys or merge floors.

Room and DataStore do not share a transaction. Uninstall with data erasure first
atomically removes the installation and, only for the last owner of its
publisher/plugin storage key, records pending KV deletion in Room. It then erases
that DataStore namespace and clears the marker. Another publisher's same-ID copy
does not retain or lose those values. Startup, refresh, and installation preparation
retry unfinished deletion under the repository operation mutex; pending deletion
blocks recording only the affected storage key. Installation preparation retries
only the selected publisher/plugin namespace; startup and refresh retry all pending
namespaces. Removing a JSON subscription
removes its catalog/installation records but retains plugin KV.

KSP generates `EviloDatabaseConstructor` and DAO/database implementations for
Android, JVM, both iOS targets, JS, and Wasm JS. `evilo-core/build.gradle.kts`
uses the `androidx.room3` plugin and exports schemas to `evilo-core/schemas`.
The checked-in version-4 schema includes the bookmark table. A JVM migration test
covers v3 library data and bookmark persistence after reopening. The schema has
not yet been compared with a KSP export or exercised by that test.

This app is unreleased. Old snapshot JSON and localStorage implementations are
removed without migration or legacy-format compatibility code.

## Platform storage

| Platform | DataStore | Room3 |
| --- | --- | --- |
| Android | `OkioStorage`, app-private `evilo.preferences.pb` | App-private `evilo.catalogs.db`, `BundledSQLiteDriver` |
| JVM | `OkioStorage`, Windows APPDATA/macOS Application Support/XDG app data | Same app-data directory, `BundledSQLiteDriver` |
| iOS | `OkioStorage`, Application Support/evilo | Same directory, `BundledSQLiteDriver` |
| JS / Wasm JS | `WebOpfsStorage`, `evilo.preferences.pb` | `WebWorkerSQLiteDriver`, persistent SQLite SAH pool in OPFS |

`AppStorage` owns the DataStore job, Room database, and browser worker when
present. Closing is serialized/idempotent and waits for the DataStore job before
closing the database/backend. Native multi-process and cross-device
synchronization are not implemented.

## Browser worker and deployment

[Room3 release notes](https://developer.android.com/jetpack/androidx/releases/room3)
document JS/Wasm JS support and `androidx.sqlite:sqlite-web`. Room3 does not ship
a default SQLite worker; `evilo-web` supplies it without adding another module.

`evilo-web/src/webMain/resources/sqlite-worker/worker.js` implements the AndroidX
`open`, `prepare`, `step`, and one-way `close` message protocol. It serializes
commands, resets bindings, buffers rows, checks numeric transport limits, and
closes statements/databases before releasing storage ownership.

The worker loads `@sqlite.org/sqlite-wasm` and installs the `evilo-opfs` SAH pool
in `/evilo-sqlite`, with initial capacity 6 and no clear-on-init behavior. It
preserves existing files on initialization failure. One lifetime Web Lock,
`evilo-sqlite-owner`, prevents another evilo tab on the same origin from opening
a second pool over these files. The app waits for startup/shutdown replies, with
30-second/10-second timeouts respectively; final shutdown terminates the worker.
Room uses TRUNCATE journaling and one Web database connection. This SAH-pool
configuration does not require SharedArrayBuffer or cross-origin isolation.

The web build declares the npm version in the catalog. Separate JS/Wasm copy
tasks depend on their npm installation and add `index.mjs`, `sqlite3.wasm`, and
`sqlite3-opfs-async-proxy.js` to generated resources. After a requested distribution
build, deploy the complete output, including this relative asset layout:

```text
index.html
app.js
translation.js
styles.css
*.wasm
composeResources/
sqlite-worker/
  worker.js
  NOTICE.txt
  APACHE-2.0.txt
  sqlite3/
    index.mjs
    sqlite3.wasm
    sqlite3-opfs-async-proxy.js
```

The npm package requires Node.js 22 or newer at build time. Serve the complete
distribution over HTTPS or localhost with JavaScript/Wasm MIME types and a CSP
that permits same-origin module workers and WebAssembly compilation. Workers
resolve relative to `document.baseURI`; do not deploy only `app.js` or rely on a
CDN URL for the database runtime. The worker notices include the npm license and
upstream SQLite/Emscripten provenance; copied runtime headers must remain intact.

Production storage requires OPFS, Web Workers, and Web Locks. Unsupported/private
browser modes report startup failures, not an in-memory/localStorage fallback.
Close the other evilo tab before retrying an ownership failure. Browser quotas,
eviction, CORS, and mixed-content restrictions still apply. A worker or Wasm
module cannot bypass them.

## Implementation status

This document describes ownership and API contracts, not the runtime coverage
of a particular build. Manual commands and platform prerequisites are in
[the build guide](building.md#manual-commands). Test a target's native services
and device permissions separately from shared compilation.

## Content routing and playback

`MediaBrowserRoute` owns navigation and dispatches intents. `MediaDetails` owns
the work and episode actions. `MediaCover` holds the shared transition keys, and
`MediaLoadPresentation` handles loading phases and failure presentation.

`MediaContentRoute` verifies the work, installation and publisher before passing
a library snapshot to a content screen. Anime, film and stream-only chapters
open the player. Text and image chapters stay in `ReaderScreen`, including
chapters with embedded video. Only anime and film save video positions.
`VideoPlaybackSession` owns the episode and replaces the native controller on
stream changes and retries. Both players request external playback permission
separately. A rejected external URL or a stream with headers disables handoff.

## Reading languages

`AppearanceSettings.chineseScript` (preference field 31) defaults to `ORIGINAL` and
is part of appearance backup/restore. The shared theme provides `LocalChineseScript`.
Use `eviloStringResource` for UI labels and `displayText` for dynamic display strings.
Text entry, search submissions, plugin IDs, URLs, stored metadata and exported files
stay source values. This is separate from the alternate-script filter lookup above.
`ChineseScript` applies longest-first phrase exceptions and character maps that
preserve UTF-16 length. The phrase data comes from OpenCC 1.4.2 `STPhrases` and
`TSPhrases` via `scripts/generate-display-chinese.py`; keep the license with it.
A long chapter converts in cancellable chunks before pagination; a phrase may
cross a chunk boundary. No native dictionary or network request is required.

`NovelTranslationDialog` owns each request, its model and cancellation. The user
chooses a device translator or a [LibreTranslate-compatible service](translation-platforms.md).
Neither is a guest capability. The host uses the bounded transport without HTTP
tracing. Only the endpoint, language choices and optional key for this reading
session are used, never a plugin's account. Translation processes sequential batches
of at most 16 parts and 3,000 UTF-16 units, preserving whitespace between parts.
The reader publishes only a complete result (at most 2,000,000 UTF-16 units).

`TranslatedChapter` maps source and display offsets in both directions. The reader
keeps an exact source anchor for an in-place switch, converts subsequent visible
positions back to source coordinates, then uses the usual `ReaderExperienceStore`.
Image and stream indices remain relative to the trailing units. The home shell
receives the active browser's reading state so a dialog's soft keyboard cannot
resize the underlying Android reader and change the requested page.

## Paging and retries

Library lists use `WindowPaging` to save the visible limit. The first query reads
one extra row. Later queries round up to four-page blocks and retain one extra
row to detect more results. `WindowQuery` keeps the last successful rows during
a larger read and retries the failed window once per user action. Cancellation
propagates to the caller.

Catalog and search retain request identity checks in `MediaCatalogAppend`.
They share `EviloPageFooter` with library lists. Pull refresh hides the footer
indicator. Catalog failures retain selectable diagnostics, while short library
and resume errors use `EviloInlineRetry`. Each caller owns the retry operation.
