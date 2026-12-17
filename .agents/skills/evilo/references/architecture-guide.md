# Application architecture and framework guide

Read this guide for shared features, framework integration, dependency wiring,
state, network/images, persistence, and resource lifetime. Paths are relative to
the evilo repository root. For module/source-set/build changes, use
[module-guide.md](module-guide.md). Configured dependency versions are owned by
`gradle/libs.versions.toml`, not this guide or individual module scripts.

## Framework owners

| Framework | Existing implementation | Constraint for changes |
| --- | --- | --- |
| Kotlin Multiplatform | `evilo-build-logic/base`, module `build.gradle.kts` files | Shared app features stay in `commonMain`; platform launchers supply entry points and real platform dependencies. |
| Compose Multiplatform / Material Design 3 | `evilo-app/src/commonMain/kotlin/crow/evilo/ui`, `feature`, and `composeResources` | Reuse `EviloTheme`, `EviloLayout`, shared components, localized resources, and SYSTEM DEFAULT/downloadable font settings; do not force the historical bundled ChillRoundM face. |
| MVI / kotlinx.coroutines | `evilo-core/src/commonMain/kotlin/crow/evilo/architecture/MviStore.kt`, `LatestOperation.kt`, core feature stores/controllers | Observe immutable `StateFlow`, send typed intents on the owning UI dispatcher, and preserve cancellation and replacement cleanup. |
| Koin | `evilo-app/src/commonMain/kotlin/crow/evilo/app/AppEnvironment.kt`, core/UI `EviloCoreModule.kt` and `EviloUiModule.kt` | Use the app's isolated `koinApplication`; do not start global Koin in launchers or pages. Reader controllers are parameterized factories, not singletons. |
| Ktor | `evilo-core/src/commonMain/kotlin/crow/evilo/network/ktor/BoundedHttpTransport.kt`, `PluginNetworkPolicy.kt` | Reuse one bounded transport and approved URL/origin/method/header policies; no automatic redirects, cookies, or ambient credentials. |
| Coil | `evilo-app/src/commonMain/kotlin/crow/evilo/app/EviloImages.kt`, `PluginImageDecoder.kt`, `ui/EviloAsyncImage.kt` | Use approved catalog/session request models and byte fetching, not unrestricted URL loading; preserve pre-decode limits and session-scoped cache invalidation. |
| kotlinx.serialization | `PluginProtocol.kt` in the separate `evilo-library` repository, core `storage/EviloPreferences.kt` | Keep JSON protocol/catalog models separate from Protobuf settings. Unknown optional JSON fields remain tolerated; format/protocol compatibility still applies. |
| DataStore / Okio | `evilo-core/src/commonMain/kotlin/crow/evilo/storage/EviloPreferencesRepository.kt`, app `AppStorage.kt` and platform bindings | Store settings/plugin KV as typed Protobuf. Guest callbacks access staged memory; host operations commit asynchronously. Do not reset corrupted data or fall back to memory. |
| Room3 / KSP / SQLite | `evilo-core/src/commonMain/kotlin/crow/evilo/storage/EviloDatabase.kt`, `evilo-core/build.gradle.kts`, app platform storage bindings | Catalog subscriptions/cache/installations/floors/deletion records use the transactional DAO. Preserve decimal-text version codes for Web numeric transport. |
| Wasmline | `evilo-core/src/commonMain/kotlin/crow/evilo/app/PluginSessionFactory.kt`, `plugin/runtime/WasmlinePluginLoader.kt`, `plugin/catalog/PluginPublisher.kt`, SDK service interfaces | Require signed remote manifests. Use the build-supplied official public key for legacy releases or a reviewed release's declared publisher key and pinned manifest digest. Catalog declarations never grant global trust; guest services remain synchronous and portable. |

The shared dependency direction is `evilo-app -> evilo-core -> evilo-library`.
Core returns models and image bytes, never Compose types. Provider code and
release artifacts belong in independent repositories, not app dependencies.

`EviloPreferencesCodec` retains `encodeDefaults = true` for historical fields.
Nullable reader fields use `@EncodeDefault(NEVER)` to omit default null values:
brightness (reader field 16), text-only resume image index (position field 4), and
partial per-work layout/direction/fit (override fields 2–4). Protobuf cannot encode
null optional properties; removing all default encoding would instead risk changing
historical absent-field semantics. `EviloPreferencesCodec.fresh()` initializes new
storage to Default (serialized MONOCHROME); old field 10 still defaults to Teal on
historical decoding. Historical BLACK/WHITE enum indices remain decodable and the
appearance store presents both as Default. Do not renumber fields or overwrite
other explicit saved presets.

## Startup and dependencies

`App()` calls `rememberAppStorageFactory()` and `AppEnvironment.create()`.
The environment opens storage, creates the host descriptor and official-key
lookup from `GeneratedEviloConfiguration`, and registers `eviloCoreModule()` plus
`eviloUiModule()`. `GenerateEviloAppConfiguration` embeds the official public key supplied through
`EVILO_PUBLIC_KEY_HEX` (which takes precedence) or an existing external `public.key`
in `~/.evilo/signing`, with its directory overridable through
`-Pevilo.signingKeyDirectory=/absolute/external/directory`. Missing or invalid
public material fails the build. Compilation never reads private keys, depends
on `generatePluginSigningKeys`, or creates an authority.
It then calls
`PluginCatalogRepository.initialize()` without a default subscription/catalog. Non-preview
startup dispatches `PluginHomeIntent.RefreshInstalled`; previews explicitly use memory
stores. `KoinIsolatedContext` exposes the environment to Compose.

Normal shutdown closes the home store, appearance store, reader settings store,
image settings store, reader experience store, font settings store and owned native
font faces, connection controller, Coil,
HTTP transport, app scope, storage, and Koin in
that order. Font operations finish before native faces and persistence are closed. Theme
selection uses visual preview cards and HSV controls, not hexadecimal entry.
`EviloThemeRevealHost` owns one transient in-memory old-theme frame and a 40%
soft-edge radial gradient mask (`BlendMode.DstIn`) over 450ms with
`CubicBezierEasing(0.455f, 0.03f, 0.515f, 0.955f)`: palette changes and
light-to-dark transitions expand the new theme outward from the pressed control,
while dark-to-light transitions on the same palette contract the outgoing dark
frame inward into the pressed control. Request an actual old draw before optional
bitmap readback and retain alternating display-list layers as the mask fallback.
Keep a single app/session composition, skip when the resolved theme has no visual
change, release retained drawings on failure/disposal, and honor reduced motion. App-bar surfaces paint status insets before padding the
controls; browser/reader own top insets rather than inheriting a parent spacer.
`closeResources()` attempts
all closes and preserves suppressed failures. Startup retry waits for the prior
environment to close before opening the same DataStore files.

## Feature and installation changes

MVI means Compose pages observe state and send typed intents; stores own actions
and publish new state. Feature edits normally change a core state/intent/store,
its Koin registration, and its Compose route, not a new Gradle module. Unsubmitted
form text and local version selection may stay in Compose state.

- `PluginHomeStore` combines catalog/connection state and owns Browse/More,
  the typed `HomePage` stack, local/source filters, display projections, errors,
  and one `HomeOverlay`. Sources/settings/plugin details are pages; only temporary
  selectors and permission/removal/uninstall confirmations are overlays. Refresh
  has an independent operation scope and does not block local search/navigation.
- `PluginHomeIntent.ApproveInstall` reaches `AppPluginController.install()` via
  `PluginHomeStore.dispatch()`. `PermissionReview` retains the exact release;
  approval rechecks it against current metadata. Third-party review explicitly
  accepts the exact version, public-key fingerprint, and permissions before execution.
  `PluginSessionFactory.connect()` selects the release-scoped verification key
  with `releaseVerificationKeys()`; `WasmlinePluginLoader.loadRemote()` checks the
  pinned manifest digest and descriptor, then Wasmline verifies the signature.
  `PluginCatalogRepository.recordInstallation()` requires and records the verified
  descriptor/digest alongside the approved release identity and permissions.
  Install-only closes the verification session and keeps the initiating page;
  install-and-browse reuses that session. Installed opens use `connectInstalled()`
  with the recorded signing declaration and digest; catalog edits cannot substitute
  another key or signed manifest. A same-key re-sign of changed bytes is rejected.
  Legacy records lacking a digest require explicit review/reinstall; an unchanged
  release preserves its original timestamp. Every new third-party version needs
  explicit approval. Each open revalidates the exact approved signed manifest;
  successfully accepted bytes can come from the host-only persistent cache, with
  remote fallback on a miss or rejected entry. The default Wasmline artifact cache
  reuses hash-checked modules. Debug builds
  retain observable phase timings in `PluginConnectionState`, while release UI
  shows generic progress. Keep acceptance checks before publishing active sessions.
- Installed Browse rows call `AppPluginController.open()`; their independent Info
  action opens full details without connecting a session. Source catalogs own
  All/Installed filters and first-install review. `BrowseProjection.kt` merges
  display only; all mutations keep `sourceId:pluginId`. Saved defaults or oldest
  installations determine source choice, never mirror version; unavailable
  defaults require explicit selection. Single-source filtering does not save a
  new default. Preserve timestamps for unchanged releases and conservative NSFW
  classifications across installed copies.
- `MediaBrowserController` handles typed search/detail/chapter/pagination intents.
  Its Koin factory receives a retained session view and selected `MediaKind`; the
  Compose route closes images, then the controller and retained view on disposal.
  `AppPluginController.retainSession()` keeps ordinary outgoing pages authorized
  until the last view releases; destructive source/install changes and shutdown
  force close. The original session, not its view, remains the home/theme identity. Nested Back retains
  catalog results/query and saveable list positions rather than searching again.
  `EviloPredictiveBackHandler` consumes platform gesture events without changing
  page targets. Only normal completion dispatches Back; app-bar/system/Escape then
  use the same ordinary 20dp/460ms slide-and-fade, including shared-cover matching.
  Cancellation retains the page/session. Home owns browser-to-home Back/Close;
  media owns nested Search/Details/Reader returns. Catalogue and submitted search
  retain separate list snapshots, provider-filter identities and failed-page retry
  requests. Stable navigation keys do not include response/loading payloads. Stale navigation/session keys cannot
  pop replacement pages, and root home Back remains available to the operating
  system. Keep the handler callback stable. Page/browser/root callbacks remain
  enabled according to route and overlay ownership, not IME visibility; Android's
  IME handles the first Back before the default-priority app callbacks. Pending
  keyboard-hide inset updates must not unregister or discard the next page Back.
  A completed page return clears search focus and hides IME; a canceled gesture
  does neither. Home/media app bars retain their normal geometry and elevation
  during keyboard changes; compact navigation and reader chrome keep their own
  visibility rules.
- `LatestOperation` cancels obsolete jobs and serializes replacements with a
  mutex. Keep its generation checks so older callbacks cannot overwrite the
  newer operation's error or busy state. Returning from Add Source/source selection
  cancels obsolete navigation-producing work; completed persistence still publishes.

## Catalog editing and parsing

`plugin-repository/plugin.json` is historical metadata, not a default catalog.
`GenerateBundledPluginCatalog` is not wired into application startup. The old
`official`/`bundled` ID-and-URL pairs are removed during stored-data restoration;
user-added subscriptions on the same host remain and approved installations/KV
are retained for explicit management.
Other subscriptions may use any filename or no `.json` suffix: their response
must pass `CatalogParser`; publishers need no PR to evilo or external schema file.
`CatalogParser.parse()` reads a JSON object, calls `normalizeCatalogJson()` in
`CatalogJson.kt`, decodes `PluginCatalog`, and applies existing cross-field rules.
Compact input inherits common plugin metadata into releases and derives omitted
summary dates/version without using the clock. Explicit overrides are whole-field
replacements, not merges; stored metadata remains full and release-specific.

Keep catalog status separate from trusted keys and user consent. There is no
review/certification field or filter. Third-party releases declare `signing` and
`manifestSha256`; `CatalogParser` requires a valid exact-manifest digest whenever
signing is present, including inherited signing. Omission of signing supports only
legacy official signatures. Declarations do not extend global trust: the user
approves a release's fingerprint (SHA-256 of raw public-key bytes), version, and
permissions. Compare fingerprints through an independent publisher channel;
initial acceptance alone does not authenticate a real-world identity.
`PluginCatalogRepository.releaseBlock()` reports `PUBLISHER_CHANGED` when an
installed source changes publisher; only that source's copy must be uninstalled
before approving the replacement. Independent sources may separately install the
same ID from different publishers after exact-release approval. Display merging,
default-source preferences, and conservative installed NSFW classification remain
ID-global, never publisher trust or shared-data authorization. Equal source names
are displayed with their subscription URLs. All mandatory version floors apply only to their own subscription. Preserve existing
Room records when changing source IDs/URLs and preserve recorded permissions when
catalog defaults change.

## HTTP, images, and persistence

Plugin HTTP request construction/parsing uses synchronous Wasmline services;
`WasmlineMediaSource` performs asynchronous host HTTP between service calls.
Keep explicit operation/continuation context, release permissions, bounded
responses, and cancellation. Do not add suspending bridge methods to accommodate
Ktor or DataStore.

`EviloImages` fetches catalog icons through Ktor and media through
`MediaSourceSession.imageBytes()`. Approval precedes cache lookup and returning
results. `SessionImages.close()` cancels its supervised requests, publishes
disconnection, and evicts its cache entries. Blank URLs have no request; retries
bypass cache reads. `validatePluginImage()` checks PNG/JPEG/WebP dimensions before
decoding; `PluginImageDecoderFactory` classifies platform decoder failures without
converting cancellation/limits. Typed `ImageFailure` diagnostics omit exception
messages, header values, credentials, paths, queries, and fragments. Debug-only
image details retain the typed policy rejection and a validated header name. Keep icon/cover/page
states separate and single-image retry; cover-header SDK changes need runtime evidence.
Video playback is external and cannot forward plugin headers; in-app video,
bookshelf/history/download management and synchronization are not implemented.
`ReaderExperienceStore` restores bounded qualified work/chapter resume positions and
versioned guide completion, commits debounced positions, and drains pending writes
before storage closes. `NovelReaderContent` measures viewport text pages and retains
UTF-16 character anchors; the SDK still orders text, streams, then images, without
inline-image positions. Page zoom and original-byte Save/Share/Info are app-owned.
`ImageSettingsStore` controls Off/2/4 bounded lookahead, page fade, thumbnail visibility
and the actual 16/32/64 MiB shared memory cache. Disk cache remains disabled.

Typed plugin forms and session-token access use the optional SDK configuration
contract. Only explicitly bound local metadata fields project loaded items; provider
fields enter immutable operation snapshots. Credential references and secrets remain
session memory. `PluginSessionCredentials` inserts a token only after exact HTTPS
origin/method/path/header grants and release request approval; image requests never
inherit account credentials. Required unsupported features are rejected before guest
operations. Persistent secure credentials and provider login/challenge services are
not implemented or advertised.

DataStore owns `evilo.preferences.pb`; Room3 owns `evilo.catalogs.db`.
`PluginSessionFactory` passes `publisherStorageKey()` to
`EviloPreferencesRepository.pluginSession(pluginId, storageKey)`:
legacy official storage keeps the plugin ID as its persistent key; third-party
storage uses `publisher:<public-key fingerprint>:<plugin ID>`. Guest callbacks
still access only `plugin.<plugin ID>`, not the host-selected persistent key.
`PluginStorageSession.transaction()` stages KV under a per-storage-key mutex and
commits successful changes with `DataStore.updateData()`. Versions/subscriptions
of one publisher/ID share KV; changing publisher cannot expose retained values.
Room commits finish before repository state publishes.
Room and DataStore do not share a transaction: uninstall of the last installation
using a publisher/plugin storage key records pending KV deletion in Room, then
erases only that DataStore namespace. Startup/refresh/install retry unfinished
deletion under the repository operation mutex; installation preparation retries
only the selected publisher/plugin key so another publisher's failed cleanup
cannot block it. Source removal retains KV.
New duplicate/default preferences use Protobuf fields 5/6; font selection and
file digests use fields 7/8, appearance mode/preset/custom accents use fields 9–11,
and reader settings use field 12. Image settings, guide completion, reading positions
and work overrides append fields 23–26. Existing fields are not renumbered.
`AppearanceSettingsStore` and `ReaderSettingsStore` restore before environment
publication and commit preferences before publishing applied changes; neither owns
plugin KV or reading progress. Font configuration is a nested FONTS settings page.
`FontSettingsStore`
restores host-owned font files; only explicit Download requests use the transport's
approved HTTPS asset redirects. `resolveApprovedAssetRedirect()` replaces signed query
parameters rather than inheriting them from the previous hop; each resulting font URL
still requires the exact repository/selected-filename policy. Font files use a
120-second request deadline rather than ordinary 30-second request deadlines,
with 30-second connect and 60-second idle bounds. Retry can re-register an already
saved file only after exact size/hash/header/decode verification; failed preference
commits never publish readiness. Ordinary
plugin/catalogue/image redirects remain rejected. Pin duplicate defaults before destructive source changes or release
replacement so a new installation timestamp cannot select another source; preserve a
removed default while another installation exists and prune only IDs with no copy.

Android uses private files, JVM uses app data, and iOS uses Application Support.
JS/Wasm JS use `WebOpfsStorage` and `WebWorkerSQLiteDriver`. The module worker in
`evilo-web/src/webMain/resources/sqlite-worker/worker.js` owns persistent SQLite
through an OPFS SAH pool and a lifetime Web Lock. Preserve its ownership/shutdown
protocol and full deployed SQLite assets; unsupported storage reports an error,
not a localStorage or memory fallback. Browser CORS, mixed-content restrictions,
quotas, and eviction still apply.

## Detailed references

- [Application architecture](../../../../docs/application-architecture.md): dependency lifetime, MVI usage, DataStore/Room semantics, platform bindings, and Web Worker deployment.
- [Design system](../../../../docs/design-system.md): shared MD3 colors/font/components, breakpoints, and interaction rules.
- [Plugin architecture](../../../../docs/plugin-architecture.md): synchronous protocol, signed loading, permissions, and runtime limits.
- [Catalog format](../../../../docs/plugin-catalog.md): independent hosting, compact fields/inheritance, releases, and source-scoped updates.
- [Manual commands](../../../../docs/building.md#manual-commands): platform prerequisites and commands to suggest, not automatic execution permission.
- [Browse/source/image progress](../../../../docs/browse-plugin-plan-progress.md): requirement ownership, test sources, and outstanding runtime/validation evidence.
