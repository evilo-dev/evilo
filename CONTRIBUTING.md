# Contributing to evilo

Start from the current `main` branch and create a focused feature or fix branch.
Use a fork if you do not have write access. See [Building](docs/building.md)
for the toolchain and public key setup. Windows users can substitute
`.\gradlew.bat` for `./gradlew` in the commands below.

## Before opening a pull request

- Put portable logic in `evilo-core` and Compose UI in `evilo-app`. Keep
  provider implementations in separate plugin projects.
- Add a regression test for changed behavior. Provide matching English and
  Simplified Chinese strings for UI text.
- Run the JVM suites and compile the affected platforms. Include the commands
  and any untested targets in the PR. For visible changes, include screenshots
  or steps to reproduce. Remove credentials and private URLs from logs.
- For storage changes, include a migration, exported Room schema and an
  upgrade test that exercises existing records.

```sh
./gradlew :evilo-core:jvmTest :evilo-app:jvmTest --no-configuration-cache
git diff --check
```

Open the PR against `evilo-dev/evilo` on `main`. Explain what changes for
users, how you verified it and any dependency on an earlier PR. The
[verification workflow](.github/workflows/verify.yml) checks JVM, desktop,
Android, web and iOS simulator compilation. Its public test key is for
verification only. Do not distribute builds made with it.

For performance work, follow the [benchmark procedure](docs/building.md#jvm-benchmarks).
