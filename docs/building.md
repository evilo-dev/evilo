# Building evilo

## Configuration

- [`gradle/libs.versions.toml`](../gradle/libs.versions.toml): dependency, compiler, JDK, and Android SDK versions.
- [`project.properties`](../project.properties): app identity, release version, and iOS deployment target.
- [`gradle.properties`](../gradle.properties) and [`gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties): Gradle settings and distribution.
- [`evilo-ios/Configuration/Config.xcconfig`](../evilo-ios/Configuration/Config.xcconfig): Xcode signing and shared property mappings.

App builds need the existing official public key, supplied via `EVILO_PUBLIC_KEY_HEX` or `~/.evilo/signing/public.key`. See [Plugin signing keys](plugin-key-setup.md) for setup and overrides. App builds do not generate keys or read a private key.

To compile against an unpublished SDK checkout, pass `-Pevilo.sdkPath=../evilo-library` to Gradle from this repository. Without that option, Gradle resolves the version pinned in `gradle/libs.versions.toml` from Maven Central, or from Maven Local when explicitly enabled with `-Pevilo.useLocalSdk`.

## Manual commands

Use JDK 21. Android builds also need the Android SDK level in the version catalog. For iOS, open `evilo-ios/iosApp.xcodeproj` in Xcode on macOS; it invokes `:evilo-app:embedAndSignAppleFrameworkForXcode`. See [browser deployment](application-architecture.md#browser-worker-and-deployment) for web requirements.

| Operation | Command |
| --- | --- |
| Android debug APK | `./gradlew :evilo-android:assembleDebug` |
| Desktop compilation | `./gradlew :evilo-desktop:compileKotlin` |
| Run desktop app | `./gradlew :evilo-desktop:run` |
| Web Wasm distribution | `./gradlew :evilo-web:wasmJsBrowserDistribution` |
| Web JS distribution | `./gradlew :evilo-web:jsBrowserDistribution` |
| iOS simulator framework (on macOS) | `./gradlew :evilo-app:linkDebugFrameworkIosSimulatorArm64` |
| Core JVM tests | `./gradlew :evilo-core:jvmTest` |
| App JVM tests | `./gradlew :evilo-app:jvmTest` |
| Web bridges and H5 primitives | `node --test evilo-web/src/test/js/*.test.mjs design-h5/tests/*.test.mjs` |
| Plugin SDK JVM tests (in `evilo-library`) | `./gradlew :jvmTest` |

### Optional runtime checks

For the desktop playback scene, install a compatible VLC runtime and set
`EVILO_TEST_VIDEO_FILE` to a **local** silent color clip longer than five seconds.
For example, generate a disposable clip outside the repository with
`ffmpeg -f lavfi -i testsrc2=size=320x180:rate=24:duration=8 -an -c:v mpeg4 preview.mp4`.
`DesktopVideoPlaybackSceneTest` checks real frames, time, pause, seek and release.

`WasmlineLivePluginsVerificationTest` accepts matching `EVILO_TEST_<PROVIDER>_MANIFEST`
and `EVILO_TEST_<PROVIDER>_PUBLIC_KEY` file paths for `AO3`, `HOTMANGA` and `COPYMANGA`.
Use the signed manifest with its adjacent release files and the publisher's **public**
key. No private key is needed. AO3 and HotManga have deterministic response fixtures.
Setting `EVILO_TEST_HOTMANGA_LIVE=true` also exercises the live catalog. The CopyManga
test makes live upstream requests when configured. Unconfigured tests are skipped.
The JS tests use simulated browser APIs; they do not download or evaluate real models.

## Automated verification

[Verify Kotlin Multiplatform](../.github/workflows/verify.yml) runs on pull
requests, pushes to main and manual dispatch. It uses a fixed public test
fixture for app configuration so fork PRs can run without repository secrets.
The manual Android development build remains separate. Only use the official
verification key for a distributable build.

The matrix checks both JVM suites, desktop compilation, the
[example catalog](example-catalog.json), Android shared code, JS and WasmJS
shared code, and the ARM64 iOS simulator target on `macos-15-intel`. The explicit
Intel host avoids ARM64 hosted-capacity cancellations without dropping the iOS
target. Navigation scene tests give each viewport/entry scenario its own default
coroutine timeout: software-rendered frames consume wall-clock time, not only
virtual animation time. Assertions and the default timeout remain unchanged.
The Android job
also builds an optimized ARM64 performance APK and checks its native
libraries and the Wasmline JNI callback in R8's keep report. JVM test failures
upload test reports for seven days. The matrix does not install apps or
exercise playback on a device.

## Officially signed Android APKs

The [Android signed build](../.github/workflows/android-development.yml) runs
automatically on every push to `main`, including merged pull requests. Automatic
runs build a debug universal APK; manual dispatch still selects the variant and ABI.
The workflow uploads Actions artifacts only and never creates a GitHub Release.
Selecting the release APK variant does not change that publication policy.

It uses the repository Secrets `ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`.
It restores the existing keystore under the runner's temporary directory, not
in the checkout. Missing or partial signing inputs fail instead of silently
using the default Android debug key. Both debug and release use this identity.
The restored key is removed even when building or certificate verification fails;
only APKs, checksums, and public build metadata are uploaded.

Debug installs as **Evilo Debug** (`crow.evilo.app.debug`), separate from release
(`crow.evilo.app`). They can coexist and use independent preferences, databases,
downloads and files. Release keeps its original application ID so installing a new
debug build never replaces it or requires uninstalling it. Do not add a version-name
suffix: the APK filename already distinguishes debug from release.

Older debug APKs used the release application ID. Leave that installation intact
to retain its data; the new Evilo Debug installation starts with its own empty
storage. Use the app's explicit backup/import controls if data needs to be copied.
No uninstall, data clearing or automatic migration is performed.

`EVILO_PUBLIC_KEY_HEX` is separate: it verifies media plugins and is not the
Android application signing certificate. The workflow needs both identities.

Choose `debug` or `release` and a native ABI when dispatching. `universal`
includes arm64-v8a, armeabi-v7a, x86 and x86_64. The workflow verifies the APK
signature and compares its certificate SHA-256 to the certificate exported
from the restored keystore, then names the verified file:

```text
evilo-<version>-<yyMMdd>-<release|debug>-<abi>.apk
```

The version comes from AGP output metadata; the date is the UTC build date,
for example `evilo-1.0.0-261231-debug-universal.apk`. A single-ABI filename is
accepted only when that is the APK's actual native architecture. `apk-info.json`
records the application ID, source commit, certificate and APK digests; `SHA256SUMS`
checks the uploaded bytes. Publication also checks the application ID against
`project.properties` and the selected variant, rejecting debug APKs without the
`.debug` suffix. The default workflow still builds a debug universal APK.

Local builds retain the gitignored `evilo.releaseStoreFile`,
`evilo.releaseStorePassword`, `evilo.releaseKeyAlias` and
`evilo.releaseKeyPassword` properties in `local.properties`. CI can instead
supply `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` as environment variables.
No password is passed as a Gradle command-line option. CI disables the Gradle
configuration cache while signing. Without either identity, an ordinary local
debug build still uses the default debug key and must not be described as an
official build.

```sh
./gradlew :evilo-android:assembleDebug -Pevilo.androidAbi=arm64-v8a
./gradlew :evilo-android:assembleRelease -Pevilo.androidAbi=universal
python3 -I .github/scripts/test_android_apk.py
```

Do not uninstall or clear application data to work around a certificate mismatch.
An APK signed with a different key cannot replace an existing installation;
use the matching signing identity for updates.

## Android performance APK

Build with the official plugin public key. The non-debuggable performance
variant enables R8 and resource shrinking. It installs as **Evilo Perf**
(`crow.evilo.app.performance`) with separate storage from the regular app.
It uses the debug signing configuration, which uses the configured keystore
when `evilo.releaseStoreFile` is set in `local.properties`. Keep the same
signing certificate for in-place upgrades. Do not distribute it as a release.

The default APK includes all four ABIs. To target one device, read its ABI
with `adb shell getprop ro.product.cpu.abi` and set `evilo.performanceAbi` to
`arm64-v8a`, `armeabi-v7a`, `x86` or `x86_64`. Only the performance build uses
this filter. Both commands write the same output path.

```sh
./gradlew :evilo-android:assemblePerformance
./gradlew :evilo-android:assemblePerformance -Pevilo.performanceAbi=arm64-v8a
```

For smaller native libraries, install the NDK version selected by the Android
Gradle plugin or pass an installed revision such as
`-Pevilo.ndkVersion=30.0.16248370`. Without a matching `llvm-strip`, Gradle
can package native debug symbols in the APK. Keep the matching
`evilo-android/build/outputs/mapping/performance/mapping.txt` for crash reports.

Check the final APK after the build. Use `--abi universal` for the default
build. Add `--max-bytes` with a byte limit to enforce a size budget.

```sh
python3 scripts/check-performance-apk.py \
  evilo-android/build/outputs/apk/performance/evilo-android-performance.apk \
  --abi arm64-v8a --seeds evilo-android/build/outputs/mapping/performance/seeds.txt
```

## Android navigation benchmark

On a test phone, install the APK, unlock the screen and open Browse in portrait
with the English or Simplified Chinese bottom navigation visible. Run from the
repository root with Python 3 and Android platform tools on PATH.

```sh
adb -s SERIAL install -r evilo-android/build/outputs/apk/performance/evilo-android-performance.apk
python scripts/benchmark-navigation.py --serial SERIAL --output navigation.csv
```

The script taps History, Favorites and Browse. Leave the phone untouched until
it finishes. It samples Android gfxinfo counter differences without resetting
them and excludes warmup round 0 from the printed totals. Use a new output
path for every run. Pass `--debug` for the regular app. Compare identical
data sets, refresh rates, temperatures and compilation states. The janky-frame
ratio measures missed deadlines, not display refresh rate or average FPS.

To test profile-guided compilation separately on a supported device, run these
commands on the performance app before repeating the benchmark.

```sh
adb -s SERIAL shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n crow.evilo.app.performance/androidx.profileinstaller.ProfileInstallReceiver
adb -s SERIAL shell cmd package compile -f -m speed-profile crow.evilo.app.performance
adb -s SERIAL shell am force-stop crow.evilo.app.performance
```

The app profile in `evilo-android/src/main/baseline-prof.txt` supplements
dependency profiles. Recheck method descriptors against the built DEX after
changes to Compose signatures or compiler upgrades.

## JVM benchmarks

Run `:evilo-app:benchmarkMedia` with the same JDK and app configuration as the
JVM tests. Close other CPU-intensive work before measuring.

```sh
./gradlew :evilo-app:benchmarkMedia --no-configuration-cache --console=plain
```

The task uses deterministic in-memory inputs, five warmup batches and fifteen
measured batches. It reports median and interpolated p95 nanoseconds per
operation, iteration counts and a checksum.

| Workload | One operation |
| --- | --- |
| catalog-filter-sort-10000 | Filter 10,000 titles by author and sort matches by title |
| chapter-groups-2000 | Project 2,000 chapters into groups and read a display title |
| reader-spreads-5000 | Project 5,000 pages into spreads and read a source page index |
| library-window | Calculate the fetch limit and slice a list with one extra row |
| image-state-lookup | Read the transfer state and key for one of 128 repeated icon requests |
| image-progress-2048 | Replay a synthetic 16 MiB transfer in 2,048 chunks through the transfer state, without network or pixel decoding |

Run at least three times per revision on the same machine. Compare matching
workloads and checksums. Report the JDK, host, revisions and spread of the
results. Database I/O, network latency and rendered frames are outside these
measurements. Timings are diagnostic and have no CI pass threshold.

For local plugin validation, see the [plugin developer quickstart](plugin-quickstart.md).
