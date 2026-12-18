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
| Plugin SDK JVM tests (in `evilo-library`) | `./gradlew :jvmTest` |

## Automated verification

[Verify Kotlin Multiplatform](../.github/workflows/verify.yml) runs on pull
requests, pushes to main and manual dispatch. It uses a fixed public test
fixture for app configuration so fork PRs can run without repository secrets.
The manual Android development build remains separate. Only use the official
verification key for a distributable build.

The matrix checks both JVM suites, desktop compilation, the
[example catalog](example-catalog.json), Android shared code, JS and WasmJS
shared code, and the ARM64 iOS simulator target on macOS. JVM test failures
upload test reports for seven days. The matrix does not install apps or
exercise playback on a device.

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
| library-window | Calculate the fetch limit and slice a list with one extra row |

Run at least three times per revision on the same machine. Compare matching
workloads and checksums. Report the JDK, host, revisions and spread of the
results. Database I/O, network latency and rendered frames are outside these
measurements. Timings are diagnostic and have no CI pass threshold.

For local plugin validation, see the [plugin developer quickstart](plugin-quickstart.md).
